# Tiramisu 488 v0.4.6-clean-m4 — release notes (resetprop)

Только Quest 3 (`eureka`), build `52433670048800520`, kernel
`5.10.246-gd018cc32fc4f`.

- APK: `Tiramisu488-v0.4.6-clean-m4-release.apk` — 9 554 144 байт,
  `0.4.6-clean-m4`, versionCode 11.
- SHA-256 APK: `fb12e2b966ca06cb00131547b96972f715e69268a84f8506ab84d10c1a713861`
- resetprop: 510 040 байт, SHA-256
  `95c55b25c84f8da2f789d7bc40c94c0ea8cec31fa109e486b85b9ada229333b3`.

## Ключевой фикс

`timer` оставляет SELinux permissive в ядре, но userspace property_service
считает enforcing=1 (audit `permissive=0`) и отклоняет persist/USB-свойства;
`setenforce 1→0` невозможен. Как у Rootbeer, подключаем **GPL Magisk
resetprop** (апплет из Singularity-Magisk, без rootbeer-кода) + `prop.sh`:
chmod property-areas 644 → `resetprop -n [-p]` → chmod 444.

Проверено: `persist.sys.usb.config` adb↔mtp,adb (persist записан),
`sys.usb.config` mtp,adb↔adb, `ro.build.type` user↔userdebug↔user.
USB Interceptor, Wireless ADB и Spoof Build Type переведены на resetprop.
Проверено: Protect Persist dd-бэкап 64 МБ + blockdev setro/setrw;
Wireless ADB -1↔5555; Spoof Build Type полностью (userdebug → zygote
restart, rootd жив → user); gamepad/controller_req stored successfully;
Old Dock/New (GK true↔false, display_evo_override 0↔1, VrShell restart,
rootd жив). Текущее состояние — New Navigator, ro=user, adb, port 5555.

## Остаётся

Не проверены: watchdog, soft_reboot; usb/wireless эффект после reboot.
`adb tcpip`/adbd restart убивает rootd.
RescueService, Kill Switch fallback, 15-мин YouTube, M3 gate/guard/офлайн —
в силе. Push не выполнялся.
