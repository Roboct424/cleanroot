# Cleanroot v0.8.3-cleanroot-alpha — clean-room deterministic capability fix

- APK: `Cleanroot-v0.8.3-cleanroot-alpha.apk` — **12 112 264 bytes**, code **21**,
  versionName `0.8.3-cleanroot-alpha`.
- SHA-256: `64718440aa1eb9e959d2f1a9cc425800f973950f75a55756c375b835d8efbc18`
- Package `dev.roboct.cleanroot`, **17 assets**, no Rootbeer scripts/binaries,
  no unlicensed exploit code.

## Deterministic caps without the slab lottery

The v0.8.2 timer still selected its capability mask from the random slab
address (`caps scratch`, 256 attempts). v0.8.3 replaces that normal path with
a clean-room **CVE-2026-143466** primitive:

1. The Lantern timer still clears uid/gid and euid/egid with its rb-tree
   write. For `caps` mode it clears SELinux enforcing first (perf/tracefs
   lookups are denied to the shell domain while enforcing; the timer already
   owns that write — the helper itself does not touch SELinux).
2. It runs `capfix_488 --capfix <cred> <pid> <slide>`. The helper converts a
   v4-mapped TCPv6 socket with `IPV6_ADDRFORM`, re-listens on IPv4 and takes
   the child that copies the parent's `pinet6`/`inet6_sock_destruct`; after
   freeing/reclaiming the parent's TCPv6 slab and placing a fake skb via
   `np->pktoptions`, closing the child reaches `sock_rmem_free`'s CFI stub and
   performs 32-bit decrements at arbitrary targets.
3. Five verified UAR runs (one per field) write **CapInh, CapPrm, CapEff,
   CapBnd and CapAmb** to `0x000001ffffffffff`; each field is read back from
   `/proc/<pid>/status` before moving on. Normal boot log has **no
   `caps scratch`**.
4. The old rb-tree scratch block is legacy-only: `CLEANROOT_LEGACY_CAPS=1` or
   argv `legacycaps`, logged `LEGACY rb-tree scratch mode`. If the clean-room
   helper fails, the timer logs `caps UAR FAILED` and continues with limited
   caps; Cleanroot's `probeCaps()` shows `Rooted · limited caps`.
5. Cleanroot stages/pushes the new `capfix_488` asset next to the timer.

## Assets / licensing

- `cleanroom/capfix_488` — **477 592 bytes**, SHA-256
  `9801d4eae9e9dabf67586176fc5284e9dea9adc6230ee10f714d243fa2323bd4`,
  built from **`cleanroom/capfix_clean.c`** (our
  clean-room implementation, **GPL-3.0-or-later**).
- `cleanroom/timer` — **2 267 528 bytes**, SHA-256
  `a96527de9b1b02a4ab8a1df01de1c0c25b668a6b71c3d50a5192b5ac79d16113`.
- **Licence audit:** the unlicensed `engine/` research sources (upstream
  ggman9191/tiramisu) and the engine-based prototype are **removed from this
  release tree and APK**; the public repository's v0.8.3 tree contains no
  engine fork, Bingsu/Rootbeer payload, V4bel PoC or other unlicensed exploit
  code. The new helper is independent source written from `DESIGN.md`, the
  GPL-2.0 Linux kernel source/BTF and the public CVE-2026-143466 write-up
  (facts only); credit to Hyunwoo Kim (@v4bel) for the vulnerability.
- Timer remains the MIT-derived Rootbeer/Lantern timer (diff/attribution
  updated; 227-line diff).

## Verification

- **Offline:** clean-room `--selftest` → **11/11 checks PASS**; helper rebuilds
  byte-identically from source; timer rebuild hash matches the asset.
- **On-device primitive:** `--decrement` at `sysctl_perf_event_paranoid`
  (correct address = link `0xffffffc00a6ea408` + slide; verified `/proc` -1 → -2)
  completed with verified capture and no panic.
- **End-to-end (one boot):** timer → helper: 5 UAR runs (CapInh/CapPrm/CapEff/
  CapBnd/CapAmb), all verified captures, `all five capability fields full`,
  root shell and rootd both `000001ffffffffff`; `caps scratch` absent.
- **20 fresh boots: 20/20 PASS, 0 failures** — every boot had all five fields
  full in root shell and rootd, `caps UAR OK`, zero `caps scratch`, no
  `LEGACY`; root 26–38 s from reboot. Results:
  `analysis/cleanroom-root/caps-determinism-results.txt`. One earlier clean-room
  run exposed a rare capture-miss path where the keeper retained pipe fds
  above 8192; fixed (keeper closes up to the real soft limit) and the final
  20/20 loop ran on the fixed helper (asset SHA `9801d4ea…`).
- **New-helper selftest on device:** 11/11 checks PASS; device asset hash is
  `9801d4ea…`.

## Correction carried from v0.8.2

The correct mask for bits 16|22 is **`0x410000`** (`CAP_SYS_MODULE |
CAP_SYS_BOOT`); v0.8.2 notes had `0x500000` (bits 20/22). Fixed in the
docs and in the v0.8.2 GitHub release body. The code has always used
`(1<<16)|(1<<22)`.

## Scope / caveats

- Only the 488 path changed; `timer_v29`, `timer_public`, `timer_public_3s`
  and the 15 symbol-verified alpha profiles are unchanged.
- The clean-room helper depends on the timer clearing SELinux enforcing before
  it runs (for tracepoint discovery); it performs no SELinux write itself.
- `quest-el1`/kexec end-to-end was not re-run for this validation; the
  capability prerequisite is now deterministic and verified.
- The Lantern primitive race remains probabilistic; only the capability
  lottery is removed.
