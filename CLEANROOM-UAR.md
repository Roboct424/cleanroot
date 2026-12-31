# Clean-room UAR cap-fix for 488 — specification and provenance

**Status: implemented and validated on 488 (2026-12-31).**
The clean-room helper is `cleanroom/capfix_clean.c` (asset `cleanroom/capfix_488`,
GPL-3.0-or-later); `cleanroom-uar` is the release branch for v0.8.3. The
earlier engine-fork prototype (`wip/uar-engine-fork` / tag
`exp-v0.8.3-uar-engine-fork`) is superseded and must not be pushed or released.
`engine/` research sources were removed from the v0.8.3 tree (license audit).
The primitive is **CVE-2026-143466**, not 143204 (see DESIGN.md §0).

## Why this work exists

The deterministic cap fix needs a 32-bit kernel decrement primitive (UAR) to
write the full capability set (`0x1ffffffffff`) to a target cred. **The
working prototype uses CVE-2026-143466** (the `IPV6_ADDRFORM` stale-`pinet6`
path: child cleanup runs `inet6_cleanup_sock()` on a reclaimed parent tail,
`xchg(np->pktoptions)` frees a fake skb whose destructor is the
`sock_rmem_free` CFI stub → `atomic_sub(truesize, sk_rmem_alloc)`), not the
CVE-2026-143204 cBPF/TCP_DEFER_ACCEPT/out-of-order race. The working prototype
reused `engine/tiramisu.c` (upstream
`ggman9191/tiramisu`). That upstream has **no explicit license**; the public
V4bel/UAR PoC and Bingsu harness likewise have no license (copyright only).
Therefore the prototype is not redistributable. We are replacing it with an
independent implementation owned by this project.

## Clean-room rules

**May be used as sources of facts/specification**

- Public vulnerability descriptions and kernel patches for CVE-2026-143466
  (and the separate CVE-2026-143204) — Hyunwoo Kim / V4bel write-ups and
  oss-security/linux kernel mailing-list posts — used as documentation only,
  not copied into the implementation.
- Linux kernel source (GPL-2.0) and our own BTF/`vmlinux` analysis for struct
  layouts, offsets, constants and object lifetimes.
- Our own timer (`third_party/timer_clean_488.c`) and Cleanroot code.
- Black-box observations of the working prototype on our own device (inputs,
  outputs, timing, observed behavior) — not its source expression.

**Forbidden in the new implementation**

- `engine/tiramisu.c`, `engine/capfix_488.c` and any fork/copy of them.
- `Bingsu-Quest-3-Root` sources/binaries (`uar_exp.c`, `bingsu_hold.c`,
  prebuilt `uar_exp_*`/`bingsu_*`), Rootbeer/Lantern code.
- `V4bel/UAR`, `xplicit-dev`, `AwesomeHyper`, `sofa7320`, `KeruxNeo`,
  `ChaYeWuu`/`XRING` source code (their licenses are absent or
  GPL-2.0-only, which is not compatible with combining into this GPL-3.0
  work).
- Copying constants/blobs verbatim from the prototype without deriving them
  from kernel source/BTF and recording the derivation.

## Required interface (to be implemented by the clean-room helper)

Working name: `capfix_clean` (final asset name decided at integration), built
static for aarch64 with the project's NDK, licensed
**GPL-3.0-or-later** (repository `LICENSE`), with an SPDX header and
attribution to the vulnerability reporter in THIRD-PARTY-NOTICES (no code).

CLI:

```
capfix_clean --capfix <cred_hex> <target_pid> <slide_hex>
capfix_clean --selftest
```

Required behavior:

1. Run as ordinary shell uid (no root required); no oracle, no SELinux write,
   no helper child/cred leak, no payload exec.
2. Using its own CVE-2026-143466 stale-`pinet6` lifecycle + reclaim +
   fake-skb destructor path,
   perform a 32-bit decrement at each target:
   `cred+0x28/0x2c` (CapInh), `+0x30/0x34` (CapPrm), `+0x38/0x3c` (CapEff),
   `+0x40/0x44` (CapBnd), `+0x48/0x4c` (CapAmb). The skill's `slide` is
   provided by the timer; use it for the CFI stub address, derive the rest
   from `vmlinux`/BTF.
3. For each 32-bit word, read the target's `/proc/<pid>/status`, compute
   `delta = current - 0xffffffff` (mod 2^32) (high word:
   `current - 0x1ff`), skip delta 0, perform writes, re-read, retry a bounded
   number of times; finish only when all five fields equal
   `0x000001ffffffffff`.
4. Exit 0 on success; non-zero on failure (target unreadable / not all full).
   Log the observed caps/fields and each write attempt. Do not require
   SELinux permissive. Do not write outside the cap fields.
5. `--selftest` with mocked target reads/writes must cover: both words,
   already full, mixed single/both word, injected write failure + retry,
   unreadable target.

## Integration (after the helper passes)

- Timer `caps` normal path calls the clean-room helper; legacy rb-tree
  scratch only by explicit flag (`CLEANROOT_LEGACY_CAPS=1`/`legacycaps`).
- Add the binary asset, stage and `chmod`; keep `probeCaps()` UI warning.
- Tests: selftest; on-device single boot + 20 fresh boots; verify all five
  fields in root shell and rootd, no `caps scratch`; negative UAR failure
  path. Re-run `quest-el1`/kexec only after the capability fix is green.
- License audit before any push: no engine-fork/Bingsu/V4bel-derived code in
  tree or APK; new files have SPDX GPL-3.0-or-later; THIRD-PARTY updated;
  `git diff main` reviewed for provenance.

## Milestones

- [x] License finding; quarantine unlicensed prototype; restore public
      v0.8.2; specification (this file).
- [x] CVE-2026-143466 stale-`pinet6` lifecycle — clean-room, standalone
      diagnostic (no race/cBPF needed).
- [x] Controlled reclaim + fake-skb decrement — verified on 488 with a
      harmless target (`sysctl_perf_event_paranoid` -1 → -2).
- [x] Five-field capfix + selftest + timer integration.
- [x] Device validation + license audit + publish v0.8.3.

Known effort: the stale-`pinet6`/reclaim path is still a real kernel exploit;
it is expected to take several debugging iterations and may cause test-device
reboots. No schedule or success claim is made until it passes the checks
above. The detailed behavioral specification is `DESIGN.md` (kept with the
clean-room work; see `docs/cleanroom-uar/DESIGN.md` once committed).
