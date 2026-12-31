# Cleanroot 2 v0.9.1-cleanroot2-alpha — licensed adb + clean-room Rainbow

- APK: `Cleanroot2-v0.9.1-cleanroot2-alpha.apk` — **13 576 040 bytes**,
  code **25**, versionName `0.9.1-cleanroot2-alpha`.
- SHA-256: `197845db051775b2bcbd4e7a186d50c4b3a7c3dcd1dc95a6490a239dfc41847e`
- Package `dev.roboct.cleanroot`, **90 entries / 17 assets**.
- New repo: https://github.com/Roboct424/cleanroot (legacy:
  `Roboct424/cleanroot-legacy`, private/archived).

## libadb.so — licensed analog, pinned

The old termux `libadb.so` (34.0.0, from an unknown
`termux-android-tools/src-android-24` build tree) is **replaced** by the
official static aarch64 `adb` from **`lzhiyong/android-sdk-tools`**:

- Android adb: **Apache-2.0**; AOSP `platform/packages/modules/adb` gitlink
  `3a50c1dbd74f48700fd24ea8b5adceb6b7c1fa72`;
- `android-sdk-tools` tag **`34.0.3`**, commit
  `a850415c060bd3a329a83e817bb215bd648aab35` (Apache-2.0);
- official release asset `android-sdk-tools-static-aarch64.zip`,
  19 314 650 B, SHA-256 `de81621cf4502ef4f454be3e8ddf8a40117476212c9680e37ef95925de93ecca`
  (`platform-tools/adb` = our `libadb.so`, content unchanged);
- our asset: **7 994 344 B**, SHA-256
  `e568988ab8f00d2ee043cb1d5781bd578ab66b9ecbdb8351efb68f4ecf6493c4`,
  `Version 34.0.3-52433670048800520`;
- source gitlinks in that tag include protobuf `ebefbd57…`, boringssl
  `2c044919…`, libbase `2d6a1a39…`; built with NDK r27c, CMake/Ninja,
  target `adb`, static bionic.
- **Honest status:** this is the upstream CI-built release binary pinned by
  tag/commit/asset SHA — **not a byte-for-byte self-build**.  A full local
  rebuild via `android-sdk-tools` was attempted; it needs the complete AOSP
  dependency tree (frameworks/base etc.) and was not completed in this
  session.  The source tag, gitlinks, build recipe and asset hashes above
  make the provenance reproducible via the upstream project; no claim of
  our own self-build is made.
- Full notice: `LICENSES/Apache-2.0-NOTICE.txt`; license:
  `LICENSES/Apache-2.0.txt`.

`adb version` on 488 returns `34.0.3-52433670048800520`; root after reboot
with the new binary works (5 caps full).

## Rainbow LED — clean-room restored

Upstream `rainbow.sh` was byte-identical to unlicensed code and was removed
in v0.9.0.  In v0.9.1 the feature is **back with our own implementation**:

- `app/src/main/assets/scripts/rainbow.sh` — original 24-step RGB sweep
  (`255/60/120/180/240/255` wedges), writes
  `/sys/class/leds/{red,green,blue}/brightness` as root, own stop marker
  `/dev/.cleanroot_rainbow_stop`, pidfile
  `/data/local/tmp/.cleanroot_rainbow.pid`, 0.15 s step.  No upstream text
  or logic copied; hash-audit against upstream: no match.
- `ModernTweaks`: toggle `rainbow_led` restored; `rainbowCommand()` uses the
  trusted root shell (`setsid sh /data/local/tmp/rainbow.sh`; stop writes 0
  to all three LEDs); `Tweaks.HELPER_SCRIPTS` and `TweaksScreen` include it.
- **Device test (488):** starting the script changes RGB values each sample
  (`255 180 0` → `120 255 0` → …); stop marker/pkill leaves no process and
  writes `0 0 0`.  The actual LED is hardware-visible on the headset; the
  sysfs state was verified, UI toggle was not clicked because the display
  was off during automation.

## Verification

- APK audit: 90 entries / 17 assets; no `libtiramisu*`, `tiramisu-root`,
  `assets/rootbeer`, `engine/`, `assets/tiramisu.*`; `assets/scripts/rainbow.sh`
  is our clean-room script (SHA-256 `efbb7a2b…f9e4`, 1 144 B).
- Hash audit vs upstream `ggman9191/tiramisu` @ `dbe7a07`: **0 matching
  blobs** (including the new `libadb.so`, `gradle.properties`, rainbow).
- `assembleRelease`: BUILD SUCCESSFUL; `testReleaseUnitTest`: BUILD
  SUCCESSFUL; `verifyCleanrootAsset` (`3634343c…8ec0`) and
  `verifyReleaseApk` OK.
- Device 488: install code 25 (wait ~10 s before reboot — an immediate
  reboot after streamed install lost the package once; reinstall fixed it),
  root after reboot in 6 s, five caps `000001ffffffffff`, timer/cleanroot
  running; `capfix_488 --selftest` 11/11 PASS.
- **20-boot loop v0.9.1: 20/20 fresh boots PASS, 0 failures** — root 26–32 s,
  all five fields `000001ffffffffff` in shell and rootd, `caps UAR OK`,
  `caps scratch` absent, no legacy; results in
  `analysis/cleanroom-root/caps-determinism-results-v091.txt`.

## Still open

- A true self-built `libadb.so` (byte-reproducible from source in a clean
  environment) remains future work; the current binary is the pinned
  official Apache-2.0 CI artifact.
- The UI toggle for Rainbow and the headset-visible LED were not clicked/
  photographed; sysfs behaviour was verified.
