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
| `app/src/main/jniLibs/arm64-v8a/libadb.so` | The Android Open Source Project + android-sdk-tools contributors; **Apache-2.0**, official CI static adb | `lzhiyong/android-sdk-tools` tag `34.0.3`, commit `a850415c060bd3a329a83e817bb215bd648aab35`; AOSP adb gitlink `3a50c1dbd74f48700fd24ea8b5adceb6b7c1fa72`; our binary `e568988a…93c4`, 7 994 344 B, `Version 34.0.3-52433670048800520`; asset zip `de81621c…ecca`; rebuilt from pinned tag by upstream CI (not self-built here); full notice `LICENSES/Apache-2.0-NOTICE.txt` |
| AndroidX / Compose / Material3 / Activity / Lifecycle / Core, Kotlin, Coil | respective authors; Apache-2.0 | Maven artifacts pinned in `app/build.gradle.kts` |
| Gradle wrapper (`gradlew`, `gradle/wrapper/`) | Gradle, Inc.; Apache-2.0 | https://gradle.org |
| `assets/scripts/rainbow.sh` (v0.9.1), `assets/scripts/buildtype.sh`, `assets/scripts/nometa.sh`, `cleanroom/prop.sh`, `start-rootd.sh`, `tools/*` (remaining) | Cleanroot contributors; GPL-3.0 | Own clean-room Rainbow LED cycler (own 24-step RGB + marker; no upstream text) and own/modified project scripts; not upstream copies (hash-audited against ggman9191/tiramisu @ dbe7a07) |
| `docs/RELEASE-v0.8.*`, `docs/CHANGELOG.md` historical entries | Cleanroot contributors; GPL-3.0 | Historical text; mention removed legacy engine/fork only as history — not present in this tree |

## Removed for licensing hygiene (not present in this repo or APK)

- `tiramisu-rs/` — 10 upstream files from `ggman9191/tiramisu` @ `dbe7a07` (no LICENSE).
- `tools/` upstream files: `apk_check.py`, `authorize_test_key.sh`, `build-q2.sh`, `fetch-frida-inject.ps1`, `gen_adb_key.py`, `seed_settings.xml`, `socktest/main.c`, `tweak_audit.sh`, `tweak_audit2.sh`.
- upstream `app/src/main/assets/scripts/rainbow.sh` (byte-identical, unlicensed); the Rainbow LED feature was **restored in v0.9.1** with our own clean-room script at the same path.
- `app/proguard-rules.pro` (upstream one-liner); build uses `proguard-android-optimize.txt` only.
- `engine/` research sources (removed in v0.8.3), Q2 engine/frida/SukiSU runner branches, and `Q2Root.kt`.
- `gradle.properties` was rewritten with an own header/config so it is no longer byte-identical to upstream.

## Hash audit

Against `ggman9191/tiramisu` @ `dbe7a07` (`git ls-tree -r` blob SHA-1 compared
with every working-tree file of this repository): **0 matching blobs**.
`gradle.properties` was rewritten; `libadb.so` is now the official
android-sdk-tools 34.0.3 build; upstream `rainbow.sh` was replaced by our
own clean-room script.  All unlicensed matches are gone.

Cleanroot 2 was created as a fresh repository with a single initial commit
and no old tags/releases/history.  The old repository is now
`Roboct424/cleanroot-legacy` (archived/private) and is not part of this
distribution.
