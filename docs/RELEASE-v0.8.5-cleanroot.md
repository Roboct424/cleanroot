# Cleanroot v0.8.5-cleanroot — stable Root apps allowlist

- APK: `Cleanroot-v0.8.5-cleanroot.apk` — **12 156 916 bytes**, code **23**,
  versionName `0.8.5-cleanroot` (no `-alpha` suffix).
- SHA-256: `c338a9e5eb8d08bb9d12b484b8df31bf97001cc037387fc48f9c6abfb9028e35`
- Package `dev.roboct.cleanroot`, **17 assets**.
- rootd asset unchanged from 0.8.4: `cleanroom/cleanroot` — 2 251 504 bytes,
  SHA-256 `3634343c0972b811db481aa588adf6f156aa808c24e1e3bf3c9e2444069d8ec0`
  (`cleanroom/cleanroot.c`, GPL-3.0-or-later); `verifyCleanrootAsset` checks it.
- **Stable channel:** promoted to the current stable release for **Quest 3
  `eureka`, build `52433670048800520`, kernel `5.10.246-gd018cc32fc4f`** (488,
  device-verified).  The same APK still carries the 15 other builds as
  **symbol-verified testers only** (9× v2.9 `526…`, 3× Quest 3 `531…`,
  3× Quest 3S `418…`) — never planted on a device; a wrong profile can
  panic/reboot.  `v0.4.6-clean` remains **legacy stable** for the old
  `tir.am.isu` package/ADB key (no cleanroom/allowlist features).  The split
  was never about stability of one codebase: `v0.4.6-clean` is the old
  Tiramisu package, while `v0.8.x` is the new Cleanroot package
  (`dev.roboct.cleanroot`) with clean-room UAR + allowlist; it coexists with
  the old app.

## Fixes / changes since v0.8.4-cleanroot-alpha

- **Toggle fix (reported by user):** `policy allow` was applied correctly
  (rootd log grant + policy file entry, the app could get root), but the UI
  rendered rows from the raw installed-app list, where `allowed` was always
  false.  `RootAppsScreen` now builds rows from
  `RootPolicy.withPolicy(apps, allowed)`; switches reflect the allowlist and
  turn on/off immediately after reload.
- **Revoke all:** new button in the left controls column with an
  `AlertDialog` confirmation (“Revoke all root access?”); calls
  `cleanroot policy clear` via `RootPolicy.clearAll()`, reloads the list,
  disables controls while busy and shows an error if the command fails.
  Trusted ADB shell/Cleanroot keep root; running root processes are not killed.
- **Access filters:** `All` / `No access` / `With access` `FilterChip`s,
  combined with search and “User apps only”; empty-state text; counts on the
  app-list header.
- **Two-column layout:** controls (title, search, filters, User apps only,
  warnings, note, Revoke all) are in the **left** column; the app list is in
  the **right** column at full height (`LazyColumn` weight 1) — no more short
  wide list.
- Version bumped to **0.8.5-cleanroot**, code 23; sidebar/settings strings
  updated.  All v0.8.4 allowlist/rootd logic and tests remain in force.

## Verification

- 0.8.5 APK installed over 0.8.4: code 23, `versionName=0.8.5-cleanroot`; the
  existing policy file (`com.gate4.installer`) survived the update.
- Rootd/CLI/security tests from v0.8.4 remain valid (rootd asset is byte-identical
  `3634343c…`): trusted ADB/manager; app UID deny/allow/deny; `uid 2000`/`-Z`
  denied for allowed apps; different UID denied; reinstall UID 10267→10276
  keeps by-name access; policy survives reboot; real app UID cannot
  append/unlink policy; app-planted policy is discarded at rootd start;
  broken/missing policy fails closed; `policy clear` works; logs contain
  `cmd_len` only.  See `analysis/cleanroom-root/policy-tests/` and
  `PCVRChat_on_quest/state/cleanroot-rootapps/SUMMARY.md`.
- The switch-state bug was diagnosed from the policy file (`com.gate4.installer`,
  `com.cloudflare.onedotedotonedotone`) + rootd grants while the UI showed off;
  fixed by the `withPolicy` change.  **Limitation:** the headset display was
  OFF during automated validation, so the new UI (toggle visual, Revoke all
  dialog, filters, two-column layout, colours) was build-reviewed and the
  underlying policy commands were tested, but the final visual state was not
  confirmed by a screenshot.  Please open **Root apps** on the headset to
  confirm; report any remaining layout/colour issue.
