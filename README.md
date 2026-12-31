# Cleanroot 2 — clean-room root & tweaks for Meta Quest 3 / 3S

Cleanroot 2 is a **new, license-clean repository** for the Cleanroot project.
It is a clean-room root for the verified Quest 3 build 488 (and
symbol-verified test profiles for 15 other builds).  It replaces the old
`Roboct424/cleanroot` repository, which is archived/private; no old history,
tags, releases or unlicensed blobs are used here.

## What is Cleanroot 2

- **Clean-room root chain** — own `cleanroot` rootd/su (GPL-3.0-or-later) and
  clean-room **CVE-2026-143466** UAR cap fix (`cleanroom/capfix_clean.c`),
  giving deterministic full capabilities on 488.
- **Root apps allowlist** — `rootd` authorises by `SO_PEERCRED`; trusted
  `uid 0`, `2000` (ADB shell) and Cleanroot's own UID keep the old path;
  allowlisted apps get **uid=0 only**, no context change; everything else is
  refused with an explicit `root access denied` (exit 13).
  `/data/local/tmp/cleanroom-root/allowed_packages` is a root-owned `0644`
  file managed by `cleanroot policy list|allow <pkg>|deny <pkg>|clear`.
- **Root apps UI** — two columns (controls left, full-height app list right),
  search, “User apps only”, filters **All / No access / With access**,
  Switch, **Revoke all** with confirmation, shared-UID warning.
- **Pre-root VPN shield** — always-on VPN blackholes the 92 Meta apps; non-Meta
  apps stay online; works without root and survives a failed root attempt.
- **Tweaks** — proximity, build-type spoof, captive portal, guardian, No Meta,
  panel scaling/limit, etc.  **Rainbow LED** is back in v0.9.1 as an own
  clean-room 24-step RGB script (`assets/scripts/rainbow.sh`); no upstream
  `rainbow.sh` text is used.

## Supported builds

| Build (`ro.build.version.incremental`) | Device | Kernel (`uname -r`) | Status |
|---|---|---|---|
| `52433670048800520` | Quest 3 `eureka` | `5.10.246-gd018cc32fc4f` | **Verified on device** |
| 9× v2.9 `526…`, 3× Quest 3 `531…`, 3× Quest 3S `418…` | Quest 3 / 3S | 5.10.252 versions | **Symbol-verified only** — testers; never planted; a wrong profile can panic/reboot |

Quest 2 / Pro and old `tir.am.isu` builds are **not supported** by Cleanroot 2.
The old engine/Q2/SukiSU runner was removed.  Root is per-boot; back up first;
keep a spare headset if you cannot afford a bad boot.  Updating 488 → 526 is
irreversible (anti-rollback).

## Download & install

Release: https://github.com/Roboct424/cleanroot/releases/tag/v0.9.1-cleanroot2-alpha

- APK: `Cleanroot2-v0.9.1-cleanroot2-alpha.apk` — 13 576 040 bytes,
  SHA-256 `197845db051775b2bcbd4e7a186d50c4b3a7c3dcd1dc95a6490a239dfc41847e`
  (hash is refreshed on the release page after the final build).
- Package: `dev.roboct.cleanroot` (unchanged; settings/ADB key preserved
  when updating from Cleanroot v0.8.x).  The old `tir.am.isu` app is
  separate.  Key: same release key as v0.8.x.
- `adb install -r Cleanroot2-v0.9.1-cleanroot2-alpha.apk`
- Open Cleanroot, keep USB debugging authorised, tap **Root**.  The app stages
  `cleanroot`, `timer`, `capfix_488`, `resetprop` from assets.  Root is
  per-boot; “Root on boot”/watchdog options are in the app.
- First root needs the new ADB key: the app creates
  `/data/data/dev.roboct.cleanroot/files/adbhome/.android/adbkey.pub`.  If ADB
  is not connected use the ADB tab or `adb shell su -c 'cat ... >> /data/misc/adb/adb_keys'`
  (see the original instructions in the app).

## Root apps — static allowlist

`rootd` decides from **`SO_PEERCRED`**, never from the request's `uid=` field:

- **Trusted** — `uid 0`, `2000` (ADB shell) and Cleanroot's own UID
  (`dev.roboct.cleanroot`): unchanged, including arbitrary target UID and
  `-Z <context>`.
- **Allowed app** — peer UID resolves to a package in the allowlist: only
  `uid=0`; `uid != 0` refused; `-Z`/context change refused; child runs with
  rootd's fixed empty context.
- **Everyone else** — refused with an explicit response: `su` prints
  `cleanroot: root access denied: ...` and exits **13**.  `rootd` logs
  `[deny] peer uid=… reason=…`; an allowed app logs
  `[grant] peer uid=… pkg=…`.  `[req]` logs only `cmd_len`; full command
  lines are not written to the log.

**Policy file:** `/data/local/tmp/cleanroom-root/allowed_packages`,
`root:root 0644`, one package name per line; blank/`#` lines ignored;
invalid/duplicate lines skipped; max 256 entries.  At startup rootd removes a
non-root-owned/symlink/non-regular file and creates an empty root-owned file
if none exists (fail closed); the directory is sticky `1777` while rootd
runs.  Package names are resolved at check time from
`/data/system/packages.list` for **user 0 only** (`10000..99999`):
reinstall with a changed UID keeps access by name; work-profile/other UID
ranges are denied; `sharedUserId` grants the whole UID (marked in the UI).

**Commands** (through the trusted root shell; names validated, never passed
to `system()`/`sh -c`; mutations require euid 0):

```sh
cleanroot policy list
cleanroot policy allow com.example.app
cleanroot policy deny  com.example.app
cleanroot policy clear
cleanroot status
```

Writes are atomic: temp file in the same directory → `fsync` → `chmod 0644` /
`chown 0:0` → `rename` → directory `fsync`.  The **Root apps** tab reads
`policy list` and calls `policy allow|deny|clear`.  **Revoke all** asks for
confirmation first.  Revoking affects **new** requests only; an
already-running root process is not killed.  A popup “allow now?” queue is a
later stage.  The initial Cleanroot launch via ADB/timer is still required.

## License & provenance

- Repository: **GPL-3.0** (`LICENSE`).  Own cleanroom C helpers:
  **GPL-3.0-or-later** with SPDX headers.
- **No unlicensed engine / tiramisu-rs / rootbeer payload.**
  Removed: `engine/`, all of `tiramisu-rs/`, nine upstream tools,
  the upstream `rainbow.sh` (replaced in v0.9.1 by our own clean-room LED
  script), `proguard-rules.pro`; the legacy Q2/SukiSU runner was removed
  from Kotlin.
- **Hash audit** against upstream `ggman9191/tiramisu` @ `dbe7a07`:
  **0 matching blobs** (also checked `gradle.properties`, `rainbow.sh` and the
  new `libadb.so`).
- Third-party components present: MIT timers (Rootbeer/Pisces-Lantern),
  Lightning Launcher (GPL-3.0), resetprop (GPL-3.0), `libadb.so`
  (Apache-2.0, official `android-sdk-tools` 34.0.3 static adb, pinned tag/commit
  and asset SHA — `LICENSES/Apache-2.0.txt` + `LICENSES/Apache-2.0-NOTICE.txt`),
  AndroidX/Compose/Kotlin/Coil/Gradle
  (Apache-2.0).  Details: `THIRD-PARTY-NOTICES.md`, `PROVENANCE.md`, `NOTICE`.
- **New history:** this repository was created from a clean tree with one
  initial commit; no old tags/releases/PR refs.  The old repository is
  archived/private.  Cleanroot 2 does not link to old builds.

## Build / verify

```sh
# from a fresh clone without engine/ or tiramisu-rs/
./gradlew assembleRelease
./gradlew testReleaseUnitTest
```

- `verifyCleanrootAsset` checks `assets/cleanroom/cleanroot` SHA-256
  (`3634343c…8ec0`) before packaging; `verifyReleaseApk` rejects forbidden
  entries.
- `cleanroom/capfix_488` — clean-room helper, `--selftest` 11/11 PASS
  (native/qemu-aarch64/on-device); `cleanroom/timer` rebuilds from
  `third_party/timer_clean_488.c`.
- APK must contain no `libtiramisu*`, `tiramisu-root`, `assets/rootbeer`,
  `engine/`, `assets/tiramisu.*`; only cleanroom/timer/capfix, launcher,
  scripts (including our own `rainbow.sh`) and dexopt assets.
- Device validation for Cleanroot 2: install, root, all five caps
  `000001ffffffffff`, handoff, **20/20 fresh boots PASS** — see
  `docs/RELEASE-v0.9.1-cleanroot2-alpha.md`.

## Credits

Cleanroot contributors.  Rootbeer/Pisces-Lantern group and community
(Jammantech, mlsplays, byteful0xFF, Jamman101213, misavv, ggman9191) for the
MIT timer origins; threethan for Lightning Launcher; topjohnwu/Magisk for
resetprop; The Android Open Source Project for adb; Hyunwoo Kim (@v4bel) for
the public CVE-2026-143466 write-up (facts only — no exploit code copied).

## Disclaimer

Alpha-quality community project; use at your own risk.  Only the 488 build
above was planted on a device in this release.  Never post serial numbers,
account IDs or unredacted screenshots.  Root is per-boot; a wrong profile can
panic/reboot the headset.  Keep a spare headset/backup if you cannot afford a
bad boot.
