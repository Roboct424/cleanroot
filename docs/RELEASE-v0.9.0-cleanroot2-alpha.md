# Cleanroot 2 v0.9.0-cleanroot2-alpha — licensing-clean repository

- **New repository:** `Roboct424/cleanroot` (clean tree, fresh history; old
  `Roboct424/cleanroot` archived/private and not used for downloads).
- APK: `Cleanroot2-v0.9.0-cleanroot2-alpha.apk` — **12 189 785 bytes**,
  code **24**, versionName `0.9.0-cleanroot2-alpha`.
- SHA-256: `b09125d026804afc283212a0b41151bd9ef981649713ae2c233b9ee7c4d8fc8a`
- Package `dev.roboct.cleanroot` (unchanged; key/settings preserved when
  updating from Cleanroot v0.8.x).  Old `tir.am.isu` app is separate and
  unsupported by Cleanroot 2.

## Licensing cleanup (the reason for Cleanroot 2)

The old repository had unlicensed upstream material reachable through public
history/objects.  Cleanroot 2 is a **fresh repository with no old history,
tags, releases or PR refs**, built from the cleaned tree:

- **Removed:** all of `tiramisu-rs/` (10 upstream files from
  `ggman9191/tiramisu` @ `dbe7a07`, no LICENSE); 9 upstream tools
  (`apk_check.py`, `authorize_test_key.sh`, `build-q2.sh`,
  `fetch-frida-inject.ps1`, `gen_adb_key.py`, `seed_settings.xml`,
  `socktest/`, `tweak_audit.sh`, `tweak_audit2.sh`); `rainbow.sh` and the
  Rainbow LED feature; `proguard-rules.pro`; `Q2Root.kt` and all Q2/SukiSU/
  frida/engine runner branches; `engine/` was already removed in v0.8.3.
- **Rewritten:** `gradle.properties` (own header/config; no longer
  byte-identical to upstream); `Runner.kt` is cleanroot-only (no engine,
  q2, SukiSU, frida); `BootRootService` has an explicit unsupported path
  instead of the old engine loop.  Quest 2/Pro and `tir.am.isu` are not
  supported.
- Also removed the last dead Frida/SukiSU UI hooks: `FridaTile` (tmsvc),
  unused `openSukiSu`, and the `ScriptEngine` injector implementation
  (now an explicit no-op: the script library stays, injection is
  unavailable — no `libfrida-inject.so`/`tmsvc`/`.tiramisu` staging).
- **libadb.so** (Apache-2.0, AOSP `packages/modules/adb`, modified/
  repackaged): full text `LICENSES/Apache-2.0.txt`, attribution/modification
  `LICENSES/Apache-2.0-NOTICE.txt`, root `NOTICE`, THIRD-PARTY/PROVENANCE.
  **Pinned:** AOSP `packages/modules/adb` tag `platform-tools-34.0.0` commit
  `33e2d1afccc27777f69c33fca25f8fe2bfc77398`; termux-adb-fastboot tag
  `platform-tools-34.0.0` commit `0d1311051cca0c6b2ae2282c24df379bd30cb9fe`
  (`termux-android-tools/src-android-24`, NDK r25c, build-id `9ace1dfd…`,
  adb version 34.0.0, banner `tiramisu  adb bridge version`).  Our binary
  `eb7f20c1…f45d` (5 142 600 B) is **not** bit-identical to the public
  termux-adb-fastboot asset `ba0e334d…a0972` (5 025 472 B); see NOTICE.
- **Documentation:** `PROVENANCE.md` (file → author/license/source),
  rewritten `THIRD-PARTY-NOTICES.md` (only components actually present:
  MIT timers, Lightning GPL-3.0, resetprop GPL-3.0, libadb Apache-2.0,
  AndroidX/Compose/Kotlin/Coil/Gradle Apache-2.0), updated README/README.ru.
- **Hash audit** of every working-tree file against upstream
  `ggman9191/tiramisu` @ `dbe7a07`: **1 matching blob —
  `app/src/main/jniLibs/arm64-v8a/libadb.so`** (Apache-2.0, attributed).
  `gradle.properties` no longer matches; all unlicensed matches are gone.

## Kept / changed functionality

- Clean-room UAR (CVE-2026-143466), 5-field capfix, 488 full caps;
  rootd asset unchanged (`3634343c…8ec0`), capfix `9801d4ea…`, timer `a96527de…`.
- Root apps allowlist: trusted `uid 0`/`2000`/Cleanroot UID; allowed apps
  only `uid=0`, no `-Z`; others explicit `root access denied` (13); policy
  CLI/atomic writes/sticky dir/fail-closed startup; `[req]` logs `cmd_len` only.
- Root apps UI: two columns (controls left, full-height list right),
  search, User apps only, **All / No access / With access**, Switch,
  **Revoke all** with confirmation, shared-UID warning; switch state fixed
  via `RootPolicy.withPolicy`.
- **New C2 logo:** elegant Constantia monogram, caramel `C` + soft teal `2`,
  warm dark rounded square; applied to mdpi/hdpi/xhdpi/xxhdpi/xxxhdpi
  launcher icons and splash (`docs/logo-c2.png`).
- Version `0.9.0-cleanroot2-alpha`, code 24.

## Verification

- `assembleRelease` from the clean tree **without `engine/` or
  `tiramisu-rs/`**: BUILD SUCCESSFUL.  `verifyCleanrootAsset` OK
  (`3634343c…8ec0`); `verifyReleaseApk` OK.
- `testReleaseUnitTest`: BUILD SUCCESSFUL.
- APK audit: **89 entries, 16 assets**; no `libtiramisu*`, `tiramisu-root`,
  `assets/rootbeer`, `engine/`, `assets/tiramisu.*`, `rainbow.sh`.
- Device 488 (stock `5.10.246-gd018cc32fc4f`): APK installed (code 24),
  root via the normal CleanRoot flow, timer/cleanroot up, all five caps
  `000001ffffffffff`; policy file preserved (`com.gate4.installer`).
- **20/20 fresh boots PASS, 0 failures** on v0.9.0 build `8b389884…`:
  every boot root 26–44 s, all five fields `000001ffffffffff` in shell and
  rootd, `caps UAR OK`, zero `caps scratch`, no legacy; results in
  `analysis/cleanroom-root/caps-determinism-results-cleanroot2.txt`.
  The final APK `b09125d0…` differs only by removal of dead Frida/SukiSU
  hooks and docs; it was installed on 488 and verified (root, five caps,
  `capfix_488 --selftest` **11/11 PASS**).
- The headset display was ON during root testing but UI interactions for
  the new logo/layout were not screenshotted; `docs/logo-c2.png` is the
  exact icon source.

## Repository setup still to confirm in GitHub UI

- New repo is public with only the new initial commit/tag/release; no old
  tags, releases, PR refs or forks.
- Old `Roboct424/cleanroot` is archived + private (or deleted); old SHA
  `c14731a/engine/tiramisu.c` must return 404 from the public web.
- Pinned testers issue, issue templates, topics and About are set on the
  new repo.
