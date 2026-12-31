# Tiramisu 488 v0.4.6-clean — final M4 release notes
**Только Quest 3 (`eureka`), build `52433670048800520`, kernel
`5.10.246-gd018cc32fc4f`.** Rootbeer не нужен.

- APK: `Tiramisu488-v0.4.6-clean-release.apk` — 9 554 236 байт,
  `0.4.6-clean`, versionCode 12.
- SHA-256: `4d86e2ef29f7ca18ae2da983c313aa3c4d8f48a3e2538cb4830349504da8dbfa`
- Сертификат прежний (`CN=Tiramisu 488, OU=Release, O=Tiramisu 488`).
- cleanroot + MIT timer + GPL Magisk resetprop; rootbeer-ассетов нет.

## Итог M4

Проверены на шлеме (Quest 3 488):
- M3: gate прошивки, REFUSED при живом timer, одна попытка на boot, офлайн
  Wi-Fi off, root-on-boot без окна разрешения.
- Root flow: timer → cleanroot (concurrent rootd), su 0/10105/10063 + `-Z`,
  timeout, iptables/ip, rainbow, rescue-уведомление и auto-launch.
- Твики: Kill Switch (iptables + blackhole fallback), captive, panel
  limit/scaling, proximity, guardian, fog, teleport, cleanup, home installer,
  No Meta (ON/OFF + восстановление disabled-набора), OTA guard (ON/OFF,
  исправлен OFF), USB Interceptor (persist+sys mtp,adb, пережил reboot),
  Wireless ADB (port -1↔5555), Spoof Build Type (userdebug→zygote restart→user),
  Protect Persist (dd 64 МБ + blockdev setro/setrw), gamepad/multimodal,
  controller_req, Old Dock/New Navigator (GK + display_evo + VrShell restart).
- Watchdog: root_on_boot=true + watchdog=true → root auto + WatchdogService +
  уведомление «root live · OTA guard ok».
- Soft reboot: ctl.restart отклоняется property_service → kill zygote
  fallback; rootd/timer выживают.
- YouTube 15 мин с root + закрытие — стабильно, без reboot/FATAL.

## Ограничения

- Watchdog при root_on_boot=false не стартует (BootReceiver выходит раньше);
  force-stop перед reboot блокирует BOOT_COMPLETED.
- `adb tcpip`/adbd restart убивает rootd; авто-рестарта нет.
- Поддерживается только одна прошивка/ядро (выше).
- Push не выполнялся (нет `gh`/токена).
