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

### libadb.so (Apache-2.0, official android-sdk-tools adb)

`app/src/main/jniLibs/arm64-v8a/libadb.so` — **7 994 344 bytes**,
SHA-256 **`e568988ab8f00d2ee043cb1d5781bd578ab66b9ecbdb8351efb68f4ecf6493c4`**,
version output `Version 34.0.3-52433670048800520`.
Source/build: **lzhiyong/android-sdk-tools** (Apache-2.0), tag **`34.0.3`**,
commit **`a850415c060bd3a329a83e817bb215bd648aab35`**;
AOSP adb gitlink `platform/packages/modules/adb` commit
**`3a50c1dbd74f48700fd24ea8b5adceb6b7c1fa72`**; built with NDK r27c
(CMake/Ninja, target `adb`, arm64-v8a, static bionic) from that tag;
protobuf source gitlink `ebefbd576aa2467ca95db4463367901ec97ac306`
(host protoc 3.9.1).  Official GitHub Actions asset
`android-sdk-tools-static-aarch64.zip` (19 314 650 B,
SHA-256 `de81621cf4502ef4f454be3e8ddf8a40117476212c9680e37ef95925de93ecca`);
our `libadb.so` is the `platform-tools/adb` entry from it, content unchanged,
renamed/repackaged for embedding and launched by `AdbBin.kt`.
**Not self-built in this repo** — upstream release/source gitlinks/asset
SHA are pinned; full notice `LICENSES/Apache-2.0-NOTICE.txt`,
license `LICENSES/Apache-2.0.txt`.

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
  `assets/scripts/nometa.sh`, **`assets/scripts/rainbow.sh`** (clean-room
  Rainbow LED cycler, own implementation, v0.9.1), remaining `tools/*`,
  `app/` UI — project code.

## Not in this repository or APK

- **No unlicensed upstream code:** `engine/` research (ggman9191/tiramisu),
  `tiramisu-rs/`, `tools/apk_check.py`, `authorize_test_key.sh`,
  `build-q2.sh`, `fetch-frida-inject.ps1`, `gen_adb_key.py`,
  `seed_settings.xml`, `socktest/`, `tweak_audit*.sh`,
  upstream `rainbow.sh` (replaced by our own clean-room script), `proguard-rules.pro`.
- No Rootbeer-Lantern scripts/binaries (`auto488.sh`, `session.sh`,
  `guard.sh`, `rb_su`, `rb_daemon`, `asuid`, `busybox`,
  `singularity-Magisk.apk`), no Bingsu payload, no V4bel/UAR code.
- No libtiramisu/libtiramisu-q2/libfrida-inject/tiramisu-root.

## Hash audit / license hygiene

Compared every file to upstream `ggman9191/tiramisu` @ `dbe7a07`
(blob SHA-1): **0 matching blobs**.
`gradle.properties` was rewritten; `engine/`, `tiramisu-rs/`, unlicensed
tools and proguard-rules.pro were removed; upstream `rainbow.sh` was
replaced by our own clean-room script (v0.9.1); `libadb.so` is now the
official android-sdk-tools 34.0.3 build. **0 matching blobs in the current
tree.**  `tiramisu-rs/` was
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
