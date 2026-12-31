# Cleanroot v0.8.0-cleanroot-alpha — pre-root shield (Meta isolated before root)

**Goal:** after boot, before/without root, Meta can neither update nor contact
its servers — while non-Meta apps keep internet (no offline mode).

- APK: `Cleanroot-v0.8.0-cleanroot-alpha.apk` — **11 894 123 bytes**,
  versionCode **18**, versionName `0.8.0-cleanroot-alpha`.
- SHA-256: `9002aecc1df46d1838f464fcba4e04fad2172b9f4511f87fdd075cd7cdad9b44`
- Package: `dev.roboct.cleanroot`; old `tir.am.isu` package unchanged/separate.
- 16 assets; no rootbeer scripts/binaries (MIT timer attribution preserved).

## What is new

- **`ShieldVpnService`** — always-on VPN allowlist containing only installed
  Meta apps (`com.oculus*`, `com.meta.*`, `com.facebook.*`, `horizonos.*`,
  UID ≥ 10000; **92 apps** on 488). Their IPv4/IPv6/DNS traffic goes to a
  blackhole tun (`10.88.0.1/32`, `fd00:dead:beef::1/128`, no forwarder); all
  other apps and adb shell bypass VPN → normal internet.
- **Always-on:** `always_on_vpn_app=dev.roboct.cleanroot`,
  `always_on_vpn_lockdown=0`. The system starts the shield at boot, independent
  of root and the app UI. App also requests VPN consent on launch and sets
  always-on when it has WRITE_SECURE_SETTINGS; AppOp `ACTIVATE_VPN allow` can be
  granted via ADB.
- **`tools/preroot-shield.sh`** (PC, ADB, **no root**): grants
  WRITE_SECURE_SETTINGS, sets AppOp ACTIVATE_VPN allow, always-on VPN, OTA URLs
  to `http://127.0.0.1/`, disables `com.oculus.nux.ota`,
  `com.oculus.bugreportuploader`, `com.oculus.bugreportservice`,
  `com.oculus.ovrmonitormetricsservice`; tries `com.oculus.updater` (protected
  on 488 — fails safely, blocked by VPN + localhost URLs).
- BootReceiver also starts the shield if VPN is prepared; RescueService and
  watchdog unchanged.

## Tested on 488 (eureka, build 52433670048800520)

- Root active + shield: Meta VrShell UID 10105 TCP → blocked/timeout; non-Meta
  VRChat UID 10163 → HTTP 401 from LAN server; shell UID 2000 → HTTP 400.
- **Reboot with `root_on_boot=false`:** `timer`/`cleanroot` **empty** (no root),
  yet `tun0` up, always-on set, AppOp allow, notification
  **`ON — 92 Meta apps isolated (no root needed)`**, `ip rule` routes Meta UID
  ranges (10100-10108, 10112-10130, ...) to tun, shell online. Shield survives
  absent/failed root.
- OTA: nux.ota / bugreportuploader / bugreportservice / metricsservice disabled;
  OTA URLs `http://127.0.0.1/`; updater enabled (protected) but blocked by VPN.
- Root flow still works with shield active (timer/cleanroot → uid 0).

## Enable once

```sh
tools/preroot-shield.sh [serial]
```

Then verify (after a reboot, before root):

```sh
adb shell dumpsys notification --noredact | grep "Meta apps isolated"
adb shell ip -br addr | grep tun0          # 10.88.0.1/32 + fd00:dead:beef::1/128
adb shell settings get secure always_on_vpn_app   # dev.roboct.cleanroot
```

## Limits (honest)

- Userspace VPN allowlist, not a kernel firewall: covers installed Meta **apps**
  with UID ≥ 10000; system_server/native traffic and unknown future package
  prefixes are not captured. Full kernel-level guarantee needs root.
- Meta UI/Store/browser will show offline — that is the point; non-Meta apps stay
  online. Lockdown is 0 so non-Meta internet is not cut if VPN restarts.
- Protected `com.oculus.updater` cannot be disabled by shell; VPN + localhost
  URLs block it. Clearing app data or revoking VPN consent/AppOp stops the
  shield; re-run `tools/preroot-shield.sh`.
- Old `tir.am.isu` app and old releases remain separate; no settings migrate.
