# Tiramisu 488 v0.4.4-clean-m4 — release notes (RescueService)

**Только Quest 3 (`eureka`), build `52433670048800520`, kernel
`5.10.246-gd018cc32fc4f`.** Rootbeer не нужен.

- APK: `Tiramisu488-v0.4.4-clean-m4-release.apk` — 9 314 054 байт,
  `0.4.4-clean-m4`, versionCode 9.
- SHA-256 APK: `7e31b8d84ddda900b9cfd968c8e526907dea50b7ec982258c6957ad4493a5969`
- cleanroot: 2 241 808 байт, SHA-256 `19c6a370…3842`; timer `95903f33…79a2`.

## Исправление «не открыть Tiramisu без Lightning»

- Добавлен **`RescueService`**: foreground-сервис с постоянным
  кликабельным уведомлением **«Tiramisu 488»** (`rescue`, id 43; action
  **Open Tiramisu**; PendingIntent → MainActivity).
- Стартует автоматически: `BOOT_COMPLETED`, `USER_PRESENT`,
  `MY_PACKAGE_REPLACED` (BootReceiver) и при открытии MainActivity; не
  зависит от root_on_boot/watchdog/Lightning.
- В MainActivity добавлен запрос `POST_NOTIFICATIONS` (Android 13+).
- **Проверено:** после установки уведомление id=43 появилось
  (MY_PACKAGE_REPLACED); после reboot **без открытия приложения** —
  уведомление присутствует, RescueService работает, foreground —
  DesktopManager; root_on_boot=false (root не поднимался).
- Без уведомлений остаются Settings → Apps → Tiramisu → Open,
  deep link `tiramisu://open`, Lightning/Lightning Launcher.
- Авто-открытие MainActivity на boot/unlock остаётся best-effort —
  Horizon OS может блокировать launch из фона; уведомление гарантировано.

## M4-статус

- Kill Switch: iptables/REJECT + fallback `ip route add blackhole default
  metric 1000`; проверены iptables-путь и fallback отдельно.
- Rainbow LED on/off, captive portal, panel limit/scaling — проверены.
- YouTube 15 мин с активным cleanroot — стабильно, закрытие без краша,
  reboot нет.
- M3: firmware gate (единственная цель), REFUSED при живом timer, одна
  попытка на boot, офлайн Wi-Fi off, root-on-boot без окна разрешения.
- Не прогонялись: No Meta, Navigator (Old Dock), Guardian, OTA/watchdog,
  proximity, Protect Persist, USB Interceptor, Wireless ADB, Build Type,
  Home Installer, Cleanup; reboot-циклы.
- Push не выполнялся (нет `gh`/токена).
