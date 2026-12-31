#define _GNU_SOURCE
/*
 * cleanroot — clean-room root daemon/su for Tiramisu 488 (M1)
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * No code from rootbeer is used.  The root primitive is the MIT-licensed
 * timer_clean_488.c (CVE-2026-98260); it launches this binary as root:
 *   timer caps run '/data/local/tmp/cleanroom-root/cleanroot daemon'
 *
 * Modes:
 *   cleanroot daemon                 listen on a Unix socket (run as root by timer)
 *   cleanroot su [-Z ctx] [uid] -c CMD
 *   cleanroot status
 *
 * Protocol (native endian, same device):
 *   request:  "uid=<u32>\nctx=<ctx|->\ntimeout=<u32>\ncmd=<u32>\n" + cmd bytes
 *   response: u32 exit_code, u32 out_len, out bytes (stdout+stderr combined)
 */
#include <arpa/inet.h>
#include <ctype.h>
#include <errno.h>
#include <fcntl.h>
#include <grp.h>
#include <poll.h>
#include <signal.h>
#include <stdarg.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/socket.h>
#include <sys/stat.h>
#include <sys/types.h>
#include <sys/un.h>
#include <sys/wait.h>
#include <time.h>
#include <unistd.h>

#define CR_DIR   "/data/local/tmp/cleanroom-root"
#define CR_SOCK  CR_DIR "/rootd.sock"
#define CR_LOG   CR_DIR "/rootd.log"
#define CR_POLICY CR_DIR "/allowed_packages"
#define CR_MAX_OUT (4u * 1024u * 1024u)
#define CR_DEFAULT_TIMEOUT 30u
#define CR_MAX_TIMEOUT 300u
#define CR_POLICY_MAX 256
#define CR_PKG_MAX 256
#define CR_DENY_EXIT 13u

enum peer_class {
    PEER_DENY = 0,
    PEER_TRUSTED = 1,
    PEER_ALLOWED_APP = 2,
};

/* Loaded per request / CLI invocation; rootd's accept loop is single-threaded. */
static char g_policy[CR_POLICY_MAX][CR_PKG_MAX];
static int g_policy_count;

static int64_t now_ms(void) {
    struct timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return (int64_t)ts.tv_sec * 1000 + ts.tv_nsec / 1000000;
}

/* The app UID is not stable across reinstall (u0_aNNN).  Resolve it from
 * the app data directory owner instead of hard-coding 10054. */
static uid_t detect_app_uid(void) {
    struct stat st;
    if (stat("/data/data/dev.roboct.cleanroot", &st) == 0 && st.st_uid >= 10000) return st.st_uid;
    FILE *f = fopen("/data/system/packages.list", "r");
    if (f) {
        char line[512];
        while (fgets(line, sizeof(line), f)) {
            unsigned u = 0;
            if (!strncmp(line, "dev.roboct.cleanroot ", 21) && sscanf(line + 21, "%u", &u) == 1 && u >= 10000) {
                fclose(f);
                return (uid_t)u;
            }
        }
        fclose(f);
    }
    return 0;
}

static void wr_all(int fd, const void *buf, size_t len) {
    const char *p = (const char *)buf;
    while (len > 0) {
        ssize_t n = write(fd, p, len);
        if (n < 0) {
            if (errno == EINTR) continue;
            return;
        }
        p += n;
        len -= (size_t)n;
    }
}

/* ---------------------------------------------------------------------- */
/* Allowlist policy (app authorization by package name, user 0 only)      */
/* ---------------------------------------------------------------------- */

static int valid_package_name(const char *s) {
    const char *p = s;
    size_t len;
    int comps = 0;

    if (!s) return 0;
    len = strlen(s);
    if (len < 3 || len >= CR_PKG_MAX) return 0;
    while (*p) {
        if (!isalpha((unsigned char)*p)) return 0;
        p++;
        while (*p && *p != '.') {
            if (!isalnum((unsigned char)*p) && *p != '_') return 0;
            p++;
        }
        comps++;
        if (*p == '.') {
            p++;
            if (!*p) return 0;
        } else {
            break;
        }
    }
    return *p == '\0' && comps >= 2;
}

/* Read CR_POLICY into g_policy.  Missing/unreadable/broken file => 0 entries
 * (fail closed for non-trusted peers; trusted peers bypass policy).  A
 * symlink or non-regular path is never followed. */
static int load_policy(void) {
    int fd, n = 0;
    FILE *f;
    char line[1024];

    g_policy_count = 0;
    fd = open(CR_POLICY, O_RDONLY | O_NOFOLLOW | O_CLOEXEC);
    if (fd < 0) return 0;
    f = fdopen(fd, "r");
    if (!f) { close(fd); return 0; }
    while (n < CR_POLICY_MAX && fgets(line, sizeof(line), f)) {
        char *s = line, *e;
        int dup = 0, i;

        while (*s && isspace((unsigned char)*s)) s++;
        e = s + strlen(s);
        while (e > s && isspace((unsigned char)e[-1])) *--e = 0;
        if (!*s || *s == '#') continue;
        if (!valid_package_name(s)) continue;
        for (i = 0; i < n; i++)
            if (!strcmp(g_policy[i], s)) { dup = 1; break; }
        if (dup) continue;
        snprintf(g_policy[n], sizeof(g_policy[n]), "%s", s);
        n++;
    }
    fclose(f);
    g_policy_count = n;
    return n;
}

/* Atomically replace CR_POLICY: temp file in same dir, fsync, chown/chmod,
 * rename, fsync directory.  The caller must be euid 0 (rootd or policy CLI). */
static int write_policy(void) {
    char tmp[sizeof(CR_DIR) + 64];
    int fd, i, dfd;

    mkdir(CR_DIR, 0755);
    /* Sticky world-writable dir: ADB staging still works, but another app
     * cannot unlink/replace the root-owned policy file. */
    (void)chmod(CR_DIR, 01777);
    snprintf(tmp, sizeof(tmp), "%s/.allowed_packages.tmp.%d", CR_DIR, (int)getpid());
    (void)unlink(tmp);
    fd = open(tmp, O_WRONLY | O_CREAT | O_EXCL | O_NOFOLLOW | O_CLOEXEC, 0600);
    if (fd < 0) {
        fprintf(stderr, "cleanroot: policy temp open: %s\n", strerror(errno));
        return -1;
    }
    for (i = 0; i < g_policy_count; i++) {
        wr_all(fd, g_policy[i], strlen(g_policy[i]));
        wr_all(fd, "\n", 1);
    }
    if (fsync(fd) != 0 || fchmod(fd, 0644) != 0 || fchown(fd, 0, 0) != 0) {
        fprintf(stderr, "cleanroot: policy temp finalize: %s\n", strerror(errno));
        close(fd);
        unlink(tmp);
        return -1;
    }
    close(fd);
    if (rename(tmp, CR_POLICY) != 0) {
        fprintf(stderr, "cleanroot: policy rename: %s\n", strerror(errno));
        unlink(tmp);
        return -1;
    }
    dfd = open(CR_DIR, O_RDONLY | O_DIRECTORY | O_CLOEXEC);
    if (dfd >= 0) { (void)fsync(dfd); close(dfd); }
    return 0;
}

struct pkg_uid {
    char name[CR_PKG_MAX];
    uid_t uid;
};

/* Parse /data/system/packages.list (user 0 entries; app UID range 10000..99999).
 * Work-profile / other UID ranges are intentionally not admitted. */
static struct pkg_uid *load_package_table(int *count_out) {
    FILE *f = fopen("/data/system/packages.list", "r");
    struct pkg_uid *tab = NULL;
    int cap = 0, n = 0;
    char line[1024];

    *count_out = 0;
    if (!f) return NULL;
    while (fgets(line, sizeof(line), f)) {
        char name[CR_PKG_MAX];
        unsigned u = 0;
        if (sscanf(line, "%255s %u", name, &u) != 2) continue;
        if (u < 10000u || u >= 100000u) continue;
        if (!valid_package_name(name)) continue;
        if (n == cap) {
            int ncap = cap ? cap * 2 : 256;
            struct pkg_uid *nt = realloc(tab, (size_t)ncap * sizeof(*nt));
            if (!nt) break;
            tab = nt;
            cap = ncap;
        }
        snprintf(tab[n].name, sizeof(tab[n].name), "%s", name);
        tab[n].uid = (uid_t)u;
        n++;
    }
    fclose(f);
    *count_out = n;
    return tab;
}

/* TRUSTED: uid 0, ADB shell 2000 and Cleanroot's own UID (unchanged).
 * ALLOWED_APP: peer UID resolves to an allowlisted package (user 0 only;
 * shared UID grants the whole UID).  Everything else is denied. */
static int classify_peer(uid_t peer, uid_t app_uid, char *pkg_out, size_t pkg_cap) {
    struct pkg_uid *tab;
    int n, i, j, allowed;

    if (pkg_out && pkg_cap) pkg_out[0] = 0;
    if (peer == 0 || peer == 2000 || (app_uid != 0 && peer == app_uid)) {
        if (pkg_out && pkg_cap) snprintf(pkg_out, pkg_cap, "%s",
            peer == 0 ? "uid0" : (peer == 2000 ? "adb_shell" : "cleanroot"));
        return PEER_TRUSTED;
    }
    if (peer < 10000 || peer >= 100000) return PEER_DENY;
    load_policy();
    if (g_policy_count == 0) return PEER_DENY;
    tab = load_package_table(&n);
    if (!tab || n == 0) { free(tab); return PEER_DENY; }
    allowed = 0;
    for (i = 0; i < g_policy_count && !allowed; i++) {
        for (j = 0; j < n; j++) {
            if (tab[j].uid == peer && !strcmp(tab[j].name, g_policy[i])) {
                if (pkg_out && pkg_cap) snprintf(pkg_out, pkg_cap, "%s", tab[j].name);
                allowed = 1;
                break;
            }
        }
    }
    free(tab);
    return allowed ? PEER_ALLOWED_APP : PEER_DENY;
}

static void send_error_frame(int fd, uint32_t code, const char *msg) {
    uint32_t hdr[2];
    hdr[0] = code;
    hdr[1] = (uint32_t)strlen(msg);
    wr_all(fd, hdr, sizeof(hdr));
    wr_all(fd, msg, hdr[1]);
}

/* Deny a peer without racing its request write: send the error frame, close
 * our write side, then briefly drain the request so the client never gets
 * SIGPIPE before it can read the message. */
static void deny_and_close(int fd, const char *msg) {
    char discard[1024];
    struct pollfd pf;
    int64_t deadline;

    send_error_frame(fd, CR_DENY_EXIT, msg);
    (void)shutdown(fd, SHUT_WR);
    memset(&pf, 0, sizeof(pf));
    pf.fd = fd;
    pf.events = POLLIN;
    deadline = now_ms() + 500;
    while (now_ms() < deadline) {
        int pr = poll(&pf, 1, 50);
        ssize_t r;
        if (pr <= 0) continue;
        r = read(fd, discard, sizeof(discard));
        if (r <= 0) break;
    }
    close(fd);
}

/* Read one line (without newline). Returns length, -1 on EOF/error. */
static int read_line(int fd, char *buf, size_t cap) {
    size_t n = 0;
    while (n + 1 < cap) {
        char c;
        ssize_t r = read(fd, &c, 1);
        if (r < 0) {
            if (errno == EINTR) continue;
            return -1;
        }
        if (r == 0) return n == 0 ? -1 : (int)n;
        if (c == '\n') break;
        buf[n++] = c;
    }
    buf[n] = 0;
    return (int)n;
}

static int read_exact(int fd, char *buf, size_t len) {
    size_t done = 0;
    while (done < len) {
        ssize_t r = read(fd, buf + done, len - done);
        if (r < 0) {
            if (errno == EINTR) continue;
            return -1;
        }
        if (r == 0) return -1;
        done += (size_t)r;
    }
    return 0;
}

static int set_selinux_ctx(const char *ctx) {
    if (!ctx || !*ctx || !strcmp(ctx, "-")) return 0;
    int fd = open("/proc/self/attr/exec", O_WRONLY);
    if (fd < 0) return -1;
    ssize_t n = write(fd, ctx, strlen(ctx));
    close(fd);
    return n == (ssize_t)strlen(ctx) ? 0 : -1;
}

/* ---------------------------------------------------------------- daemon */

static void handle_client(int fd, uid_t peer, int cls, const char *peer_pkg) {
    char line[2048];
    char ctx[512] = "";
    unsigned uid = 0, timeout = CR_DEFAULT_TIMEOUT;
    unsigned cmd_len = 0;
    char *cmd = NULL;
    uint32_t out_len = 0;
    uint32_t exit_code = 1;
    unsigned char *out = NULL;

    if (read_line(fd, line, sizeof(line)) < 0) goto done;
    if (sscanf(line, "uid=%u", &uid) != 1) goto done;
    if (read_line(fd, line, sizeof(line)) < 0) goto done;
    if (strncmp(line, "ctx=", 4) != 0) goto done;
    snprintf(ctx, sizeof(ctx), "%s", line + 4);
    if (read_line(fd, line, sizeof(line)) < 0) goto done;
    if (sscanf(line, "timeout=%u", &timeout) != 1) goto done;
    if (read_line(fd, line, sizeof(line)) < 0) goto done;
    if (sscanf(line, "cmd=%u", &cmd_len) != 1 || cmd_len == 0 || cmd_len > 1024 * 1024) goto done;
    if (timeout == 0 || timeout > CR_MAX_TIMEOUT) timeout = CR_DEFAULT_TIMEOUT;

    cmd = malloc(cmd_len + 1);
    if (!cmd) goto done;
    if (read_exact(fd, cmd, cmd_len) < 0) goto done;
    cmd[cmd_len] = 0;
    out = malloc(CR_MAX_OUT);
    if (!out) goto done;

    /*
     * Applications admitted by the allowlist get uid=0 only and may not
     * choose a SELinux context: the request fields are untrusted.  Trusted
     * callers (uid 0 / 2000 / Cleanroot's own UID) keep the historical
     * behaviour (arbitrary target uid and -Z context).
     */
    if (cls == PEER_ALLOWED_APP) {
        if (uid != 0) {
            fprintf(stderr, "[deny] peer uid=%u pkg=%s reason=target_uid_not_zero requested=%u\n",
                    (unsigned)peer, peer_pkg ? peer_pkg : "-", uid);
            send_error_frame(fd, CR_DENY_EXIT,
                "cleanroot: root access denied: applications may request uid 0 only\n");
            goto done;
        }
        if (ctx[0] && strcmp(ctx, "-") != 0) {
            fprintf(stderr, "[deny] peer uid=%u pkg=%s reason=context_not_allowed\n",
                    (unsigned)peer, peer_pkg ? peer_pkg : "-");
            send_error_frame(fd, CR_DENY_EXIT,
                "cleanroot: root access denied: context changes are not allowed for applications\n");
            goto done;
        }
        ctx[0] = 0; /* fixed empty context; request ctx ignored */
    }
    /* Never log full command lines: they can carry secrets. */
    fprintf(stderr, "[req] peer=%u class=%s pkg=%s target_uid=%u ctx=%s timeout=%u cmd_len=%u\n",
            (unsigned)peer,
            cls == PEER_TRUSTED ? "trusted" : "app",
            peer_pkg && peer_pkg[0] ? peer_pkg : "-",
            uid, ctx[0] ? ctx : "-", timeout, cmd_len);

    int p[2];
    if (pipe(p) != 0) goto done;
    pid_t pid = fork();
    if (pid < 0) {
        close(p[0]); close(p[1]);
        goto done;
    }
    if (pid == 0) {
        close(p[0]);
        setsid();
        close(fd);
        setenv("PATH", "/data/local/tmp:/data/local/tmp/cleanroom-root:/system/bin:/system/xbin:/vendor/bin", 1);
        if (set_selinux_ctx(ctx) != 0) _exit(126);
        if (uid != 0) {
            setgroups(0, NULL);
            if (setgid((gid_t)uid) != 0 || setuid((uid_t)uid) != 0) _exit(126);
        }
        dup2(p[1], STDOUT_FILENO);
        dup2(p[1], STDERR_FILENO);
        if (p[1] > 2) close(p[1]);
        execl("/system/bin/sh", "sh", "-c", cmd, (char *)NULL);
        _exit(127);
    }
    close(p[1]);
    int64_t deadline = now_ms() + (int64_t)timeout * 1000;
    int eof = 0, reaped = 0;
    unsigned char discard[4096];
    while (!reaped) {
        int64_t left = deadline - now_ms();
        if (left <= 0) {
            kill(-pid, SIGKILL);
            kill(pid, SIGKILL);
            exit_code = 124;
            break;
        }
        struct pollfd pf = { .fd = p[0], .events = POLLIN | POLLHUP };
        int pr = poll(&pf, 1, (int)(left > 200 ? 200 : left));
        if (pr > 0 && (pf.revents & (POLLIN | POLLHUP))) {
            unsigned char tmp[8192];
            ssize_t r = read(p[0], tmp, sizeof(tmp));
            if (r > 0) {
                size_t room = out_len < CR_MAX_OUT ? CR_MAX_OUT - out_len : 0;
                if (room > 0) {
                    size_t take = (size_t)r < room ? (size_t)r : room;
                    memcpy(out + out_len, tmp, take);
                    out_len += (uint32_t)take;
                }
            } else if (r == 0 || (r < 0 && errno != EINTR)) {
                eof = 1;
            }
        }
        int st = 0;
        pid_t w = waitpid(pid, &st, WNOHANG);
        if (w == pid) {
            reaped = 1;
            if (WIFEXITED(st)) exit_code = (uint32_t)WEXITSTATUS(st);
            else if (WIFSIGNALED(st)) exit_code = 128u + (uint32_t)WTERMSIG(st);
            else exit_code = 1;
        } else if (w < 0 && errno == ECHILD) {
            reaped = 1;
        }
        if (eof && !reaped) {
            /* drain nothing; child closed output; keep waiting with short poll */
            if (pf.revents & POLLHUP) {
                /* avoid busy loop */
                struct timespec ts = { .tv_nsec = 20000000 };
                nanosleep(&ts, NULL);
            }
        }
    }
    if (!reaped) {
        int st = 0;
        waitpid(pid, &st, 0);
    }
    /* drain any remaining bytes (child may have written before exit) */
    for (;;) {
        struct pollfd pf = { .fd = p[0], .events = POLLIN };
        if (poll(&pf, 1, 0) <= 0) break;
        ssize_t r = read(p[0], discard, sizeof(discard));
        if (r <= 0) break;
        size_t room = out_len < CR_MAX_OUT ? CR_MAX_OUT - out_len : 0;
        if (room > 0) {
            size_t take = (size_t)r < room ? (size_t)r : room;
            memcpy(out + out_len, discard, take);
            out_len += (uint32_t)take;
        }
    }
    close(p[0]);
    wr_all(fd, &exit_code, 4);
    wr_all(fd, &out_len, 4);
    if (out_len) wr_all(fd, out, out_len);
    (void)out_len;

done:
    if (out) free(out);
    if (cmd) free(cmd);
    if (fd >= 0) close(fd);
}

static int run_daemon(void) {
    mkdir(CR_DIR, 0755);
    /* Sticky world-writable: ADB staging can still create files, but other
     * apps cannot unlink/replace the root-owned policy file. */
    chmod(CR_DIR, 01777);
    int lf = open(CR_LOG, O_WRONLY | O_CREAT | O_APPEND, 0644);
    if (lf >= 0) {
        dup2(lf, STDOUT_FILENO);
        dup2(lf, STDERR_FILENO);
        if (lf > 2) close(lf);
    }
    fprintf(stderr, "\n=== cleanroot daemon start pid=%d uid=%d ===\n", (int)getpid(), (int)getuid());
    uid_t app_uid = detect_app_uid();
    {
        struct stat ps;
        if (lstat(CR_POLICY, &ps) == 0) {
            if (!S_ISREG(ps.st_mode) || ps.st_uid != 0) {
                /* A file planted by another UID before rootd started (or a
                 * symlink/FIFO) is never trusted: remove it and fail closed. */
                unlink(CR_POLICY);
            } else {
                (void)chown(CR_POLICY, 0, 0);
                (void)chmod(CR_POLICY, 0644);
            }
        }
        /* Always leave a root-owned policy file, even when empty.  Otherwise
         * an app could create its own allowed_packages in the shared dir. */
        if (stat(CR_POLICY, &ps) != 0) {
            g_policy_count = 0;
            (void)write_policy();
        }
    }
    load_policy();
    fprintf(stderr, "allowed peer uids: 0, 2000, app=%u; policy=%d package(s) from %s\n",
            (unsigned)app_uid, g_policy_count, CR_POLICY);
    FILE *st = fopen("/proc/self/status", "r");
    if (st) {
        char b[256];
        while (fgets(b, sizeof(b), st)) {
            if (!strncmp(b, "CapEff:", 7) || !strncmp(b, "CapBnd:", 7)) fputs(b, stderr);
        }
        fclose(st);
    }
    signal(SIGPIPE, SIG_IGN);
    int s = socket(AF_UNIX, SOCK_STREAM, 0);
    if (s < 0) { perror("socket"); return 1; }
    struct sockaddr_un sa;
    memset(&sa, 0, sizeof(sa));
    sa.sun_family = AF_UNIX;
    snprintf(sa.sun_path, sizeof(sa.sun_path), "%s", CR_SOCK);
    unlink(CR_SOCK);
    if (bind(s, (struct sockaddr *)&sa, sizeof(sa)) != 0) { perror("bind"); close(s); return 1; }
    chmod(CR_SOCK, 0666);
    if (listen(s, 16) != 0) { perror("listen"); close(s); return 1; }
    fprintf(stderr, "listening on %s\n", CR_SOCK);
    for (;;) {
        int c = accept(s, NULL, NULL);
        if (c < 0) {
            if (errno == EINTR) continue;
            perror("accept");
            break;
        }
        struct ucred cred;
        socklen_t cl = sizeof(cred);
        uid_t peer = 65534;
        if (getsockopt(c, SOL_SOCKET, SO_PEERCRED, &cred, &cl) == 0) peer = cred.uid;
        {
            char pkg[CR_PKG_MAX];
            int cls = classify_peer(peer, app_uid, pkg, sizeof(pkg));
            if (cls == PEER_DENY) {
                fprintf(stderr, "[deny] peer uid=%u reason=not_in_allowlist\n", (unsigned)peer);
                deny_and_close(c,
                    "cleanroot: root access denied: peer is not in the allowlist\n");
                continue;
            }
            if (cls == PEER_ALLOWED_APP)
                fprintf(stderr, "[grant] peer uid=%u pkg=%s\n", (unsigned)peer, pkg);
            /* Fork a worker per connection.  Without this, a root shell that
             * calls our su again (rainbow chmod, buildtype.sh, ...) deadlocks:
             * the single accept loop is still busy serving the outer request. */
            pid_t w = fork();
            if (w == 0) {
                close(s);
                handle_client(c, peer, cls, pkg);
                _exit(0);
            }
            if (w < 0) {
                fprintf(stderr, "[err] fork worker failed: %s\n", strerror(errno));
                close(c);
            } else {
                close(c);
                while (waitpid(-1, NULL, WNOHANG) > 0) { }
            }
            continue;
        }
    }
    close(s);
    unlink(CR_SOCK);
    return 0;
}

/* ---------------------------------------------------------------- client */

static int connect_daemon(void) {
    int s = socket(AF_UNIX, SOCK_STREAM, 0);
    if (s < 0) return -1;
    struct sockaddr_un sa;
    memset(&sa, 0, sizeof(sa));
    sa.sun_family = AF_UNIX;
    snprintf(sa.sun_path, sizeof(sa.sun_path), "%s", CR_SOCK);
    if (connect(s, (struct sockaddr *)&sa, sizeof(sa)) != 0) {
        close(s);
        return -1;
    }
    return s;
}

static int do_su(unsigned uid, const char *ctx, unsigned timeout, const char *cmd) {
    if (!cmd || !*cmd) { fprintf(stderr, "cleanroot: empty command\n"); return 2; }
    int s = connect_daemon();
    if (s < 0) {
        fprintf(stderr, "cleanroot: rootd not running (%s): %s\n", CR_SOCK, strerror(errno));
        return 1;
    }
    char hdr[1024];
    int n = snprintf(hdr, sizeof(hdr), "uid=%u\nctx=%s\ntimeout=%u\ncmd=%u\n",
                     uid, (ctx && *ctx) ? ctx : "-", timeout, (unsigned)strlen(cmd));
    wr_all(s, hdr, (size_t)n);
    wr_all(s, cmd, strlen(cmd));
    uint32_t code = 1, len = 0;
    if (read_exact(s, (char *)&code, 4) != 0 || read_exact(s, (char *)&len, 4) != 0) {
        fprintf(stderr, "cleanroot: bad response from rootd\n");
        close(s);
        return 1;
    }
    if (len > CR_MAX_OUT) { fprintf(stderr, "cleanroot: response too large\n"); close(s); return 1; }
    char *buf = malloc(len ? len : 1);
    if (!buf) { close(s); return 1; }
    if (len && read_exact(s, buf, len) != 0) { free(buf); close(s); return 1; }
    close(s);
    if (len) wr_all(STDOUT_FILENO, buf, len);
    free(buf);
    return (int)code;
}

static void usage(void);

static int policy_cli(int argc, char **argv) {
    const char *action;
    int i;

    if (argc < 3) { usage(); return 2; }
    action = argv[2];
    if (!strcmp(action, "list")) {
        load_policy();
        for (i = 0; i < g_policy_count; i++) printf("%s\n", g_policy[i]);
        return 0;
    }
    if (!strcmp(action, "allow") || !strcmp(action, "deny")) {
        const char *pkg;
        int found = -1;

        if (argc != 4) {
            fprintf(stderr, "cleanroot: policy %s needs exactly one package name\n", action);
            return 2;
        }
        pkg = argv[3];
        if (!valid_package_name(pkg)) {
            fprintf(stderr, "cleanroot: invalid package name: %s\n", pkg);
            return 2;
        }
        if (geteuid() != 0) {
            fprintf(stderr, "cleanroot: policy changes require root (euid 0)\n");
            return 1;
        }
        load_policy();
        for (i = 0; i < g_policy_count; i++)
            if (!strcmp(g_policy[i], pkg)) { found = i; break; }
        if (!strcmp(action, "allow")) {
            if (found < 0) {
                if (g_policy_count >= CR_POLICY_MAX) {
                    fprintf(stderr, "cleanroot: policy is full (%d entries)\n", CR_POLICY_MAX);
                    return 1;
                }
                snprintf(g_policy[g_policy_count], CR_PKG_MAX, "%s", pkg);
                g_policy_count++;
            }
        } else if (found >= 0) {
            for (i = found; i + 1 < g_policy_count; i++)
                memcpy(g_policy[i], g_policy[i + 1], CR_PKG_MAX);
            g_policy_count--;
        }
        if (write_policy() != 0) return 1;
        printf("%s %s\n", found >= 0 && !strcmp(action, "allow") ? "already allowed" : action, pkg);
        return 0;
    }
    if (!strcmp(action, "clear")) {
        if (argc != 3) {
            fprintf(stderr, "cleanroot: policy clear takes no arguments\n");
            return 2;
        }
        if (geteuid() != 0) {
            fprintf(stderr, "cleanroot: policy changes require root (euid 0)\n");
            return 1;
        }
        g_policy_count = 0;
        if (write_policy() != 0) return 1;
        printf("cleared\n");
        return 0;
    }
    fprintf(stderr, "cleanroot: unknown policy command: %s\n", action);
    usage();
    return 2;
}

static void usage(void) {
    fprintf(stderr,
        "cleanroot (clean-room M1)\n"
        "  cleanroot daemon                     run rootd (as root via timer caps run)\n"
        "  cleanroot su [-Z ctx] [uid] -c CMD   run CMD via rootd (default uid 0)\n"
        "  cleanroot status                     check rootd + id + policy count\n"
        "  cleanroot policy list                list packages allowed to request uid 0\n"
        "  cleanroot policy allow <package>     allow package (requires euid 0)\n"
        "  cleanroot policy deny <package>      deny package (requires euid 0)\n"
        "  cleanroot policy clear               clear allowlist (requires euid 0)\n");
}

static int su_cli(int argc, char **argv, int start) {
        unsigned uid = 0, timeout = 60;
        const char *ctx = "";
        const char *cmd = NULL;
        for (int i = start; i < argc; i++) {
            if (!strcmp(argv[i], "-c")) {
                if (i + 1 >= argc) { usage(); return 2; }
                cmd = argv[++i];
            } else if (!strcmp(argv[i], "-Z")) {
                if (i + 1 >= argc) { usage(); return 2; }
                ctx = argv[++i];
            } else if (!strcmp(argv[i], "--timeout")) {
                if (i + 1 >= argc) { usage(); return 2; }
                long t = atol(argv[++i]);
                if (t > 0) timeout = (unsigned)t;
            } else if (argv[i][0] == '-') {
                fprintf(stderr, "cleanroot: unknown option %s\n", argv[i]);
                return 2;
            } else if (cmd == NULL) {
                uid = (unsigned)strtoul(argv[i], NULL, 10);
            } else {
                fprintf(stderr, "cleanroot: unexpected arg %s\n", argv[i]);
                return 2;
            }
        }
        return do_su(uid, ctx, timeout, cmd);
}

int main(int argc, char **argv) {
    const char *prog = strrchr(argv[0], '/');
    prog = prog ? prog + 1 : argv[0];
    if (!strcmp(prog, "su")) return su_cli(argc, argv, 1);
    if (argc < 2) { usage(); return 2; }
    if (!strcmp(argv[1], "daemon")) return run_daemon();
    if (!strcmp(argv[1], "status")) {
        load_policy();
        printf("policy: %d allowed package(s) (%s)\n", g_policy_count, CR_POLICY);
        return do_su(0, "", 10, "id");
    }
    if (!strcmp(argv[1], "policy")) return policy_cli(argc, argv);
    if (!strcmp(argv[1], "su")) return su_cli(argc, argv, 2);
    if (!strcmp(argv[1], "--help") || !strcmp(argv[1], "-h")) { usage(); return 0; }
    usage();
    return 2;
}
