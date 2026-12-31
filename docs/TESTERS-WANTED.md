# Testers wanted — 15 alpha builds (Cleanroot v0.8.5-cleanroot)

We need **real-device validation** for the 15 **symbol-verified** alpha builds
below. The stable 488 build (`52433670048800520` / `5.10.246-gd018cc32fc4f`) is
already verified — this call is only for the other builds.

**Download:** [v0.8.5-cleanroot](https://github.com/Roboct424/cleanroot/releases/tag/v0.8.5-cleanroot)
(APK `Cleanroot-v0.8.5-cleanroot.apk`, 12 156 916 B, SHA-256
`c338a9e5eb8d08bb9d12b484b8df31bf97001cc037387fc48f9c6abfb9028e35`).
**Report:** [Tester report form](https://github.com/Roboct424/cleanroot/issues/new?template=tester-report.yml) —
or reply here with the same fields.

**Cleanroot 0.8.0 is a new package** (`dev.roboct.cleanroot`): it installs
alongside old Tiramisu (`tir.am.isu`), with a new UID and **new ADB key**;
settings do not migrate. Authorize the new key before the first root:
`/data/data/dev.roboct.cleanroot/files/adbhome/.android/adbkey.pub` →
`/data/misc/adb/adb_keys` (root/uid 1000 helper or ADB tab). Without it the app
reports `headset adb not connected`.

**Pre-root shield (0.8.0):** an always-on VPN puts all Meta apps into a
blackhole while non-Meta apps stay online; it works **without root** and
survives a failed root attempt. Enable once with `tools/preroot-shield.sh`
(ADB, no root). After reboot, before any root, check:
`adb shell dumpsys notification --noredact | grep "Meta apps isolated"`.

## ⚠️ Read before testing

- All 15 profiles are **symbol-verified only**: symbols, BTF, addresses and the
  kernel/build gate were checked statically, but the plant has **never run on
  these builds**.
- A wrong profile can **panic/reboot** the headset. Root is **per-boot** and is
  cleared by a reboot.
- **Back up first; keep a spare headset** if a bad boot would be a problem.
  Do **not** update your only 488 headset to 526/531 — 488 → 526 is irreversible
  (anti-rollback). The 488 stable release is separate:
  [v0.4.6-clean](https://github.com/Roboct424/cleanroot/releases/tag/v0.4.6-clean).
- **Never post serial numbers, account IDs, activation/pairing data or
  unredacted screenshots.** Replace ADB serials with `<serial>`.
- Patched builds `53145330034700520` (Quest 3) and `4183210022500610` (Quest 3S)
  are **not supported**; the gate refuses them. Quest 2/Pro are not covered.

## The 15 alpha builds

First run these three commands over ADB:

```sh
adb shell getprop ro.product.device          # eureka = Quest 3, panther = Quest 3S
adb shell getprop ro.build.version.incremental
adb shell uname -r
```

Then find your exact build + kernel:

### Quest 3 (eureka) — 12 builds

| Build | Kernel | Status |
|---|---|---|
| `52641960013400520` | `5.10.252-g74b2e12baa96` | symbol-verified |
| `52641960018200520` | `5.10.252-g74b2e12baa96` | symbol-verified |
| `52641960020000520` | `5.10.252-g74b2e12baa96` | symbol-verified |
| `52641960021500520` | `5.10.252-g74b2e12baa96` | symbol-verified |
| `52641960026500520` | `5.10.252-g74b2e12baa96` | symbol-verified |
| `52641960028000520` | `5.10.252-g74b2e12baa96` | symbol-verified |
| `52641960030600520` | `5.10.252-g74b2e12baa96` | symbol-verified |
| `52641960031600520` | `5.10.252-g74b2e12baa96` | symbol-verified |
| `52641960034500520` | `5.10.252-g069503b55c4a` | symbol-verified |
| `53145330026600520` | `5.10.252-g6deb404545b9` | symbol-verified |
| `53145330033300520` | `5.10.252-g5f77d6a0d7d3` | symbol-verified |
| `53145330037100520` | `g6deb404545b9` or `g5f77d6a0d7d3` (kernel-gated) | symbol-verified |

### Quest 3S (panther) — 3 builds

| Build | Kernel | Status |
|---|---|---|
| `4183210021300610` | `5.10.252-g5f77d6a0d7d3` (`g6deb` also accepted) | symbol-verified |
| `4183210012200610` | `g6deb404545b9` or `g5f77d6a0d7d3` (kernel-gated) | symbol-verified |
| `4183210024500610` | `5.10.252-g3da587732ff5` | symbol-verified |

15 alpha builds total (12 Quest 3 + 3 Quest 3S). The 16th target, stable 488
`52433670048800520`, is already verified and is **not** part of this alpha list.

## What to do

1. Install the alpha APK: `adb install -r Cleanroot-v0.8.5-cleanroot.apk`
   (verify SHA-256 first).
2. Open **Tiramisu**, keep USB debugging authorised, tap **Root** (normal gate;
   no experimental bypass).
3. Record build, kernel, APK version, battery %, time, and the result.
4. Optional v0.8.4 check: open **Root apps**, find a non-critical app, toggle
   it on, run `su -c id` from that app (or its own shell) and confirm uid 0;
   toggle it off and confirm new requests are refused. Trusted ADB shell and
   the Cleanroot manager must keep root without toggles. Do not test on apps
   whose data you cannot lose; note that a running root process is not killed.
5. Report with the [Tester report form](https://github.com/Roboct424/cleanroot/issues/new?template=tester-report.yml)
   or reply here.

## Report form (same fields as the issue form)

- **Device:** Quest 3 / Quest 3S
- **`ro.build.version.incremental`** (exact 17-digit build)
- **`uname -r`** (kernel)
- **APK version + SHA-256** (from the release page)
- **Result:** `root works (uid=0)` / `no root / timed out` /
  `panic-reboot` / `gate refused (unsupported build/kernel)` / other
- **Mode:** normal gate, or experimental bypass/dev override (say which)
- **What you tried:** steps, battery %, cable, any earlier attempt this boot
- **Log:** redacted `launch.log` tail, relevant logcat, or a report issue link
- **Battery before/after**
- **Redacted screenshot** (mask all serials and account data)
- **Confirmations:** no serial numbers/personal data; alpha = symbol-verified,
  may reboot, root is per-boot; backup + spare headset accepted; build is not
  one of the patched builds.

A successful report moves your build from **symbol-verified** to **verified** in
the README and closes this issue. Negative results are just as valuable: a
“no root”, gate refusal or panic report helps us fix the profile. Thank you!
