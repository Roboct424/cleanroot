# Cleanroot v0.8.4-cleanroot-alpha — static app allowlist for rootd

- APK: `Cleanroot-v0.8.4-cleanroot-alpha.apk` — **12 135 792 bytes**, code **22**,
  versionName `0.8.4-cleanroot-alpha`.
- SHA-256: `cf7913e37d9d095099ffdcdfb9287498ed5cca69bc69513e1281fe7f0c67c4c4`
- Package `dev.roboct.cleanroot`, **17 assets**.
- rootd asset: `cleanroom/cleanroot` — **2 251 504 bytes**, SHA-256
  `3634343c0972b811db481aa588adf6f156aa808c24e1e3bf3c9e2444069d8ec0`,
  built from `cleanroom/cleanroot.c` (GPL-3.0-or-later).
- `verifyCleanrootAsset` in `app/build.gradle.kts` fails the build if the
  asset differs from this reviewed hash; `tools/build-cleanroot.ps1` rebuilds it.

## Access model

`rootd` authorizes from **`SO_PEERCRED`** only:

- **Trusted:** UID `0`, `2000` (ADB shell), Cleanroot's own UID
  (`dev.roboct.cleanroot`).  Behaviour unchanged: arbitrary target UID and
  `-Z <ctx>` still work for these callers.
- **Allowed app:** peer UID resolves to a package in the allowlist
  (`/data/local/tmp/cleanroom-root/allowed_packages`, `root:root 0644`,
  one name per line).  Allowed apps get **uid=0 only**; `uid != 0` is refused;
  `-Z`/context change is refused; the child uses rootd's fixed empty context.
- **Everyone else:** refused explicitly — `su` prints
  `cleanroot: root access denied: ...` and exits **13** instead of a silent
  close.  Logs: `[deny] peer uid=… reason=…`, `[grant] peer uid=… pkg=…`;
  `[req]` now records `cmd_len` only (full command lines are not logged).

Package names are resolved at check time from `/data/system/packages.list`
for **user 0 only** (`10000..99999`): a changed UID after reinstall keeps
access by name; work-profile/other UID ranges are denied; `sharedUserId`
grants the whole UID (marked in the UI).

## Policy file and CLI

- `/data/local/tmp/cleanroom-root/allowed_packages`, `root:root 0644`;
  blank/`#` lines ignored, invalid/duplicate entries skipped, max 256.
- `cleanroot policy list`; `cleanroot policy allow <pkg>`; `deny <pkg>`;
  `clear`.  Mutations require `geteuid()==0`; names are validated and never
  passed to a shell.  Writes: temp file in same dir → `fsync` → chmod 0644 /
  chown 0:0 → `rename` → dir fsync.
- **Hardening:** the directory is sticky `1777` while rootd runs.  At startup
  rootd removes a non-root-owned, symlinked or non-regular policy file and
  always creates an empty root-owned file if none exists (fail closed).  A
  real app UID cannot append to, unlink or replace the policy file; an
  app-planted file is discarded on the next rootd start.
- `cleanroot status` prints the policy count alongside `id`.

## App UI

- New **Root apps** destination (sidebar + `Dest.primary`), `RootAppsScreen`:
  installed apps with icon, label, package, UID, Switch; search by name or
  package; “User apps only” filter; shared-UID warning; disabled toggles and
  warning when rootd is not running; progress while a toggle is applied;
  error rollback; note that revoking affects only new requests.
- **Font fix:** the new screen is wrapped in `Surface(TiraBackground,
  contentColor=TiraText)` and all text has explicit colours (`TiraText` for
  titles/labels, `TiraTextDim` for descriptions/package/UID, `TiraCaramel`
  for warnings) — previously default `Text` could inherit black
  `LocalContentColor` on the dark background.

## Verification on Quest 3 (488, stock `5.10.246-gd018cc32fc4f`)

1. ADB shell (`uid 2000`) and Cleanroot-manager (peer `10054`, trusted) keep
   root; trusted `su 2000` and `su -Z u:r:su:s0` work.
2. Real app UID `10287` (`run-as`, CapEff=0) before allow: all `su` attempts
   print `root access denied` and return 13.
3. Allow `com.YourCompany.RoboRecall` by name → `su -c id` returns
   `uid=0(root)`; `[grant] peer uid=10287 pkg=…` in rootd log.
4. Deny → new requests return 13; allow persists across reboot (file stays
   `root:root 0644`; rootd logs `policy=1` and grants without re-allow).
5. Probe package UID **10267 → 10276** after uninstall/reinstall: access
   preserved by package name (both UIDs granted with `pkg=com.cleanroot.probe`).
6. Allowed app requesting `uid 2000` → `root access denied: applications may
   request uid 0 only`; requesting `-Z u:r:su:s0` → `context changes are not
   allowed for applications`; trusted manager calls unaffected.
7. Missing/broken policy: invalid lines skipped, external apps denied,
   trusted path works; app-planted policy before reboot is removed.
8. Real app UID cannot append (`Permission denied`) or unlink
   (`Operation not permitted`) the policy; file remains root-owned.
9. After reboot the policy file persists and rootd starts policy=1; rootd
   starts normally via the existing timer→Cleanroot flow.

Known limits: only user 0; static allowlist only (no popup/queue yet);
initial Cleanroot launch via ADB/timer is still required; an already-running
root process is not killed on revoke.  The device display was off during
automated validation, so the new tab's colours are build-reviewed but not
confirmed by a captured screenshot.
