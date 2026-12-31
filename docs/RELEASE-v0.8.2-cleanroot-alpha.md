# Cleanroot v0.8.2-cleanroot-alpha — deterministic CAP_SYS_MODULE + CAP_SYS_BOOT

- APK: `Cleanroot-v0.8.2-cleanroot-alpha.apk` — **11 896 203 bytes**, code **20**,
  versionName `0.8.2-cleanroot-alpha`.
- SHA-256: `8851ad9a1159e0ed96a8992e7e0cd334ef717b3e8c3857cee2b56125d31d4bdd`
- Package `dev.roboct.cleanroot`, 16 assets, no rootbeer scripts/binaries.

## Fix: timer masks now require the capabilities the handoff actually needs

The 488 timer (`third_party/timer_clean_488.c`) writes the selected slab value
`X = slab_base + 0x1fe7` into `cred` (`CapInh/CapPrm/CapAmb`); `CapBnd` stays
`0xc0`, so `capset` cannot add missing bits. The old scratch selection only
checked bits 18/19/21 (`CAP_SYS_CHROOT`, `CAP_SYS_PTRACE`, `CAP_SYS_ADMIN`).
The EL1 handoff additionally needs:

- bit 16 — `CAP_SYS_MODULE` (`insmod quest_el1_kexec.ko`);
- bit 22 — `CAP_SYS_BOOT` (`quest-el1`, `kexec_drv.c:142`).

Both were previously random per boot (KASLR/slab layout), which forced the
`reboot-until-caps.py` roulette. Changes:

- selection now requires **bits 16, 18, 19, 21 and 22**;
- caps scratch log adds `b16` and `b22`;
- scratch attempts raised **48 → 256** (five required bits are rarer);
- rebuilt 488 timer: **2 265 520 bytes**, SHA-256
  `d6de86443b6221d4e9ee5497f78d1df3ad1cd8112ff26f80654e01ca6f5df33f`;
- Cleanroot now probes the root shell's `CapEff` after root: if bit 16 or 22 is
  missing, the sidebar says **“Rooted · limited caps”** (amber),
  BootRootService detail says `LIMITED CAPS (no CAP_SYS_MODULE/CAP_SYS_BOOT)`,
  and a `WARN` line is logged instead of a misleading plain “Rooted”.

Only the 488 `timer` asset changed. `timer_v29`, `timer_public`,
`timer_public_3s` and the 15 symbol-verified alpha profiles are unchanged.

## Verified on Quest 3 `eureka` (build 52433670048800520, stock kernel 5.10.246)

- Installed v0.8.2 APK; rebooted from the VA48 handoff kernel back to stock
  `5.10.246-gd018cc32fc4f`.
- Cleanroot auto-rooted this boot; new timer log showed the extended bits and
  a hit on scratch attempt **13/256**:
  `mask=0xffffff88e9ffdfe7 b16=1 b18=1 b19=1 b21=1 b22=1` → `caps scratch OK X=0xffffff88e9ffdfe7`.
- Rootd on the target: `CapEff: ffffff88e9ffdfe4`, `CapBnd: 00000000000000c0`;
  `CapEff & 0x500000 == 0x500000` → both `CAP_SYS_MODULE` and `CAP_SYS_BOOT`
  present.
- The app's own `probeCaps()` ran against rootd
  (`req peer=10054 ... grep CapEff /proc/self/status`).
- Earlier account rollback is intact: Oculus/Meta/Horizon accounts restored,
  shield on, account/store packages enabled. No account state changed here.

## Notes

- Still per-boot root; the fix removes the capability lottery, not the reboot
  reset. `set_all_caps()` from `engine/tiramisu.c` (writing the full mask,
  including `CapBnd`) is a future general improvement; the 488 timer binary
  does not include it yet.
- `reboot-until-caps.py` remains only as a fallback for old Cleanroot builds
  or if a future target changes the required mask.
- Root cause, evidence and verification details are mirrored in the Gate 4
  project as `GATE4-CAPS-FIX.md`.
