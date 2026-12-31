# Cleanroot v0.7.0-cleanroot-alpha (formerly Tiramisu 488)

**Rebranding release.** Renamed to **Cleanroot** to avoid confusion with other
Tiramisu forks. **No code ownership changed; all credits are preserved**
(Rootbeer/Pisces-Lantern/Jammantech timer attribution, cleanroot, resetprop,
Lightning Launcher).

- APK: `Cleanroot-v0.7.0-cleanroot-alpha.apk` — **11 890 551 bytes**,
  versionCode **17**, versionName `0.7.0-cleanroot-alpha`.
- SHA-256: `99a4e7f2b1f94bea8fe8b25a1160026c0e15e92025073ee38d955149e7e68093`
- Signing cert (unchanged): SHA-256
  `021b4a110d2514c885c5aa3c4d148541c4dd8e2bd69da0fb10ea21b64d88a08e`
  (`CN=Tiramisu 488` — original certificate name kept).
- Application ID / namespace: **`dev.roboct.cleanroot`** (old: `tir.am.isu`).
- Main activity: `dev.roboct.cleanroot.am.MainActivity`; scheme
  `cleanroot://open`; label **Cleanroot**.

## New package = new sandbox (read this)

- Installs **alongside** old Tiramisu (`tir.am.isu`); old app/settings/logs/
  permissions do **not** migrate. Remove the old app if not needed.
- New UID (in our 488 test: **10054**) and **new ADB key**:
  `/data/data/dev.roboct.cleanroot/files/adbhome/.android/adbkey.pub`.
  Authorize it in `/data/misc/adb/adb_keys` (root / uid 1000 or ADB tab); without
  it the app reports `headset adb not connected` and root does not start.
- Logs: `cleanroot.log`; prefs: `cleanroot_settings`, `cleanroot_tweaks`;
  notification channels/tags: `Cleanroot`, `cleanroot-watchdog`;
  ADB key suffix `cleanroot`, mDNS `cleanroot-mdns`.
- Old releases (`v0.4.6-clean` stable, `v0.6.1-public-alpha`) keep the old
  package and old names; they are not updated in place.
- `cleanroot.c` UID detection now reads `/data/data/dev.roboct.cleanroot`
  (and `packages.list`); binary rebuilt:
  2 241 872 bytes, SHA-256
  `95a735d72ddcbda60fe459197cfc9eb874d9fbe629ab5bebdb4bf7ad62145e80`.

## Verified on the 488 headset (clean install)

1. Old `tir.am.isu` uninstalled; new package installed; reboot (no old root).
2. Authorized the new app ADB key; launched Cleanroot in foreground.
3. Cleanroot staged all assets itself and planted the 488 `timer`:
   `timer=7550`, `cleanroot=7551`; rootd.log shows `peer=10054 uid=0`;
   `su -c id` → uid 0; app journal: root verified, tweaks applied.
   (Launching the activity from background during boot can be blocked and left
   zero-byte staged files; foreground launch / normal boot flow is fine.)
4. Old package removed; only `dev.roboct.cleanroot` remains.

## Rebrand scope

- App label, theme `Theme.Cleanroot`, `app_name`, icons/splash (new Cleanroot
  graphics), old `tiramisu.gif`/`tiramisu.svg` removed (APK: 16 assets).
- Kotlin packages `tir.*` → `dev.roboct.cleanroot.*`; `isu` → `MainActivity`.
- Visible strings, notifications, preferences, log file/tag, ADB/mDNS IDs,
  deep-link scheme, README/issue templates/current docs.
- Attribution untouched: `third_party/timer_clean*.c` MIT headers + Jammantech /
  Rootbeer group credit, origin snapshots and diffs remain; rootbeer scripts and
  binaries are **not** in the APK (same audit as v0.6.1; 16 assets, 0 matches).
- Legacy upstream paths (`/data/adb/tiramisu/services`, `.tiramisu`,
  `libtiramisu*.so`, `engine/` research sources) are kept as legacy/upstream and
  marked; they are not user-facing brand and not used by the cleanroot flow.
