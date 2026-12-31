# Provenance / PROVENANCE

Cleanroot 2 is a from-scratch licensing cleanup of the Cleanroot project.
This file records where each component in this repository came from.

| Path / component | Author / license | Source / evidence |
|---|---|---|
| `app/` Kotlin UI, `cleanroom/cleanroot.c`, `cleanroom/capfix_clean.c`, `tools/build-*.ps1`, `tools/*.sh`, `third_party/timer_clean*.c` modifications | Cleanroot contributors; repo GPL-3.0; new C helpers GPL-3.0-or-later (SPDX) | This repository; see LICENSE |
| `cleanroom/capfix_clean.c` / `cleanroom/capfix_488` | Cleanroot contributors, **GPL-3.0-or-later** | Independent clean-room implementation; facts from GPL-2.0 Linux kernel source/BTF and public CVE-2026-143466 write-up; `docs/cleanroom-uar/DESIGN.md`, `CLEANROOM-UAR.md`; no forbidden prototype/engine code |
| `cleanroom/cleanroot.c` / `cleanroom/cleanroot` | Cleanroot contributors, GPL-3.0-or-later | Own rootd/su + allowlist policy (`SO_PEERCRED`, `allowed_packages`) |
| `third_party/timer_clean*.c`, `third_party/origin/*` | Rootbeer / Pisces-Lantern group (Jammantech, mlsplays, byteful0xFF, Jamman101213, misavv, ggman9191 and contributors); **MIT** | MIT-derived timer sources; unchanged origin snapshots in `third_party/origin/`, diffs in `third_party/diffs/`; notices preserved in headers |
| `app/src/main/assets/launcher/LightningLauncher.apk` + `assets/launcher/LICENSE` / `NOTICE.txt` | threethan / Lightning Launcher contributors; **GPL-3.0** | https://github.com/threethan/LightningLauncher; license/notice bundled with the APK |
| `cleanroom/resetprop` | topjohnwu and Magisk contributors; **GPL-3.0** | Magisk applet (v30.7 lineage); https://github.com/topjohnwu/Magisk; source available from upstream |
| `app/src/main/jniLibs/arm64-v8a/libadb.so` | The Android Open Source Project; **Apache-2.0**, modified/repackaged | AOSP `platform/packages/modules/adb` tag `platform-tools-34.0.0`, commit `33e2d1afccc27777f69c33fca25f8fe2bfc77398`; Termux build `rendiix/termux-adb-fastboot` tag `platform-tools-34.0.0` commit `0d1311051cca0c6b2ae2282c24df379bd30cb9fe`; our binary `eb7f20c1…f45d`, 5 142 600 B, build-id `9ace1dfd…`; banner modified; not bit-identical to upstream asset `ba0e334d…a0972` (5 025 472 B); full notice `LICENSES/Apache-2.0-NOTICE.txt` |
| AndroidX / Compose / Material3 / Activity / Lifecycle / Core, Kotlin, Coil | respective authors; Apache-2.0 | Maven artifacts pinned in `app/build.gradle.kts` |
| Gradle wrapper (`gradlew`, `gradle/wrapper/`) | Gradle, Inc.; Apache-2.0 | https://gradle.org |
| `assets/scripts/buildtype.sh`, `assets/scripts/nometa.sh`, `cleanroom/prop.sh`, `start-rootd.sh`, `tools/*` (remaining) | Cleanroot contributors; GPL-3.0 | Own/modified project scripts; not upstream copies (hash-audited against ggman9191/tiramisu @ dbe7a07) |
| `docs/RELEASE-v0.8.*`, `docs/CHANGELOG.md` historical entries | Cleanroot contributors; GPL-3.0 | Historical text; mention removed legacy engine/fork only as history — not present in this tree |

## Removed for licensing hygiene (not present in this repo or APK)

- `tiramisu-rs/` — 10 upstream files from `ggman9191/tiramisu` @ `dbe7a07` (no LICENSE).
- `tools/` upstream files: `apk_check.py`, `authorize_test_key.sh`, `build-q2.sh`, `fetch-frida-inject.ps1`, `gen_adb_key.py`, `seed_settings.xml`, `socktest/main.c`, `tweak_audit.sh`, `tweak_audit2.sh`.
- `app/src/main/assets/scripts/rainbow.sh` (upstream-identical) and the Rainbow LED feature.
- `app/proguard-rules.pro` (upstream one-liner); build uses `proguard-android-optimize.txt` only.
- `engine/` research sources (removed in v0.8.3), Q2 engine/frida/SukiSU runner branches, and `Q2Root.kt`.
- `gradle.properties` was rewritten with an own header/config so it is no longer byte-identical to upstream.

## Hash audit

Against `ggman9191/tiramisu` @ `dbe7a07` (`git ls-tree -r` blob SHA-1 compared
with every working-tree file of this repository): **only one matching blob
remains — `app/src/main/jniLibs/arm64-v8a/libadb.so`**, which is
Apache-2.0-licensed AOSP adb and attributed above.  `gradle.properties` was
rewritten; all other matches are gone.

Cleanroot 2 was created as a fresh repository with a single initial commit
and no old tags/releases/history.  The old repository is not part of this
distribution and is archived/private.
