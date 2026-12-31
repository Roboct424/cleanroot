# Third-party notices / THIRD-PARTY-NOTICES

**Cleanroot 2** — clean-room root for Meta Quest 3 / 3S.
Repository license: **GPL-3.0** (`LICENSE`).  Own cleanroom code
(`cleanroom/cleanroot.c`, `cleanroom/capfix_clean.c`) is
**GPL-3.0-or-later**.  This file lists only components actually present in
this repository / APK.  Full provenance table: `PROVENANCE.md`.

## In this repository / APK

### Timers — Rootbeer / Pisces-Lantern (MIT)

`third_party/timer_clean*.c`, compiled assets `cleanroom/timer`,
`timer_v29`, `timer_public`, `timer_public_3s`; unchanged origin snapshots
in `third_party/origin/`, diffs in `third_party/diffs/`.

Credits: **Jammantech / Rootbeer group**, mlsplays, byteful0xFF,
Jamman101213, misavv, ggman9191 and community contributors.  MIT license
notices are preserved in the source headers and origin snapshots.

### Lightning Launcher (GPL-3.0)

`app/src/main/assets/launcher/LightningLauncher.apk`, bundled with
`assets/launcher/LICENSE` (GPL-3.0) and `assets/launcher/NOTICE.txt`.
Upstream: https://github.com/threethan/LightningLauncher — © threethan.

### resetprop (GPL-3.0)

`cleanroom/resetprop` — Magisk resetprop applet (v30.7 lineage), © topjohnwu
and Magisk contributors; https://github.com/topjohnwu/Magisk (GPL-3.0).
Source is available from upstream; binary is bundled unmodified in function.

### libadb.so (Apache-2.0, modified distribution)

`app/src/main/jniLibs/arm64-v8a/libadb.so` — 5 142 600 bytes,
SHA-256 `eb7f20c1e4c1007ba1ab542df28ece9b2ca3839b36510ffd66d8a045f3abf45d`,
build-id `9ace1dfd7f63db3e8bd9ccacd15259a84023e34c`.
Upstream: **Android Open Source Project**, `platform/packages/modules/adb`,
tag **`platform-tools-34.0.0`**, commit **`33e2d1afccc27777f69c33fca25f8fe2bfc77398`**
(https://android.googlesource.com/platform/packages/modules/adb/);
Termux build reference `rendiix/termux-adb-fastboot`,
tag `platform-tools-34.0.0`, commit `0d1311051cca0c6b2ae2282c24df379bd30cb9fe`
(built in `termux-android-tools/src-android-24`, NDK r25c; version output
`Version 34.0.0-vanzdobz@gmail.com`); © 2007-2024 The Android Open Source
Project.  **Modified/repackaged:** adb banner changed to
`tiramisu  adb bridge version`; renamed to `libadb.so`, embedded in the APK
and launched as a subprocess by `AdbBin.kt`.  It is **not** bit-identical
to the public termux-adb-fastboot 34.0.0 asset (5 025 472 B,
SHA-256 `ba0e334d…a0972`).  Full license text: `LICENSES/Apache-2.0.txt`;
notice/modification statement with commits/hashes:
`LICENSES/Apache-2.0-NOTICE.txt`; root `NOTICE`.

### AndroidX / Compose / Kotlin / Coil / Gradle (Apache-2.0)

AndroidX Compose BOM 2024.09.03 (ui, ui-graphics, material3,
material-icons-extended), activity-compose 1.9.2, core-ktx 1.13.1,
lifecycle-runtime-ktx 2.8.6, Coil 2.7.0 (coil-compose, coil-svg), Kotlin
stdlib/compiler, Gradle wrapper — Apache-2.0 by their respective authors.

### Cleanroot's own components (GPL-3.0-or-later / GPL-3.0)

- `cleanroom/cleanroot.c` + `cleanroom/cleanroot` — own clean-room rootd/su
  with static app allowlist.
- `cleanroom/capfix_clean.c` + `cleanroom/capfix_488` — own clean-room
  CVE-2026-143466 UAR helper (facts from GPL-2.0 kernel/BTF + public CVE
  write-up; no copied exploit code).
- `cleanroom/prop.sh`, `start-rootd.sh`, `assets/scripts/buildtype.sh`,
  `assets/scripts/nometa.sh`, remaining `tools/*`, `app/` UI — project code.

## Not in this repository or APK

- **No unlicensed upstream code:** `engine/` research (ggman9191/tiramisu),
  `tiramisu-rs/`, `tools/apk_check.py`, `authorize_test_key.sh`,
  `build-q2.sh`, `fetch-frida-inject.ps1`, `gen_adb_key.py`,
  `seed_settings.xml`, `socktest/`, `tweak_audit*.sh`,
  `assets/scripts/rainbow.sh`, `proguard-rules.pro`.
- No Rootbeer-Lantern scripts/binaries (`auto488.sh`, `session.sh`,
  `guard.sh`, `rb_su`, `rb_daemon`, `asuid`, `busybox`,
  `singularity-Magisk.apk`), no Bingsu payload, no V4bel/UAR code.
- No libtiramisu/libtiramisu-q2/libfrida-inject/tiramisu-root.

## Hash audit / license hygiene

Compared every file to upstream `ggman9191/tiramisu` @ `dbe7a07`
(blob SHA-1): **only `libadb.so` matches** (Apache-2.0, attributed above).
`gradle.properties` was rewritten; `engine/`, `tiramisu-rs/`, unlicensed
tools, rainbow.sh and proguard-rules.pro were removed.  `tiramisu-rs/` was
previously used for the experimental Q2/Pro engine; Cleanroot 2 supports
only the cleanroom profiles and no longer has any engine/q2/SukiSU runner
code.  The old repository is archived/private and is not referenced for
downloads.

## License texts

- `LICENSE` — GPL-3.0 (project).
- `LICENSES/Apache-2.0.txt` — Apache License 2.0 (libadb.so and Apache-2.0
  dependencies).
- `LICENSES/Apache-2.0-NOTICE.txt` — libadb attribution/modification.
- `third_party/origin/` — MIT snapshots with original notices.
- `app/src/main/assets/launcher/LICENSE`, `NOTICE.txt` — Lightning Launcher.
- `NOTICE` — root attribution summary.
