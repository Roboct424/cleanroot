# Cleanroot v0.8.1-cleanroot-alpha — VPN shield toggle in Tweaks

- APK: `Cleanroot-v0.8.1-cleanroot-alpha.apk` — **11 894 847 bytes**, code **19**,
  versionName `0.8.1-cleanroot-alpha`.
- SHA-256: `3e40e1f98603da6cf9e64fe16b502b86fd860be7c5ad770043b76a9c156995e6`
- Package `dev.roboct.cleanroot`, 16 assets, no rootbeer scripts/binaries.

## New: controllable VPN hole

**Tweaks → Network → “VPN Hole at Start (Meta Blackhole)”** (`vpn_shield` in
`cleanroot_tweaks`, default **ON**):

- **ON**: sets `always_on_vpn_app=dev.roboct.cleanroot`, starts/keeps
  `ShieldVpnService`; if VPN consent/AppOp is missing it opens the consent
  flow. Works without root (if `WRITE_SECURE_SETTINGS` is granted, always-on is
  set; otherwise use `tools/preroot-shield.sh` once).
- **OFF**: persists `vpn_shield=false` **first**, clears
  `always_on_vpn_app`/lockdown, stops the service; the boot helper and
  `onStartCommand` both honor the toggle, so the shield does not come back at
  boot. Works without root because the pre-root script grants
  WRITE_SECURE_SETTINGS.
- Sidebar version string fixed: `Cleanroot · 0.8.1` (was `Cleanroot 488 · 0.3.0`).

## Verified on 488 (pre-root, no timer/cleanroot)

- Toggle shown checked=true by default; shield active (`tun0 10.88.0.1/32`,
  `always_on_vpn_app=dev.roboct.cleanroot`, notification
  `ON — 92 Meta apps isolated (no root needed)`).
- Tap OFF → `checked=false`, `always_on_vpn_app=null`, `tun0` removed.
  (Fixed a race: OFF now saves the pref before stop/clear so the service cannot
  restart with the old value.)
- Tap ON → `checked=true`, always-on restored, `tun0` + notification back.
- Root/ADB key/package unchanged; data/settings preserved across update.

## Notes

- Always-on VPN starts with the system at boot, independent of root/UI.
- This is still a userspace allowlist for installed Meta apps (UID ≥ 10000),
  not a kernel firewall; Meta UI/Store/browser show offline by design, non-Meta
  apps keep internet. `always_on_vpn_lockdown=0`.
- Wi-Fi is untouched by this release. For a “headset knows no Wi-Fi” setup,
  see README: Ethernet is supported by framework (`eth\d|usb\d`) so a USB-C
  Ethernet adapter + external travel-router/phone gateway is the realistic
  path; an app cannot own Wi-Fi profiles/AP+STA pre-root. Classic TSPU-bypass
  VPN must run on that external gateway because Android allows only one active
  VpnService on the headset.
