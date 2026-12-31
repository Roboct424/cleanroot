# Tiramisu 488 v0.4.5-clean-m4 — release notes (M4 test pass)

**Только Quest 3 (`eureka`), build `52433670048800520`, kernel
`5.10.246-gd018cc32fc4f`.** Rootbeer не нужен.

- APK: `Tiramisu488-v0.4.5-clean-m4-release.apk` — 9 314 062 байт,
  `0.4.5-clean-m4`, code 10.
- SHA-256 APK: `28b5fdee3ef2515527e50e1e7caf0a158a1c05253eccf026104ba084e8e10ee1`
- cleanroot SHA-256 `19c6a370…3842`; timer `95903f33…79a2`.

## Пройдено

- proximity (`am broadcast` prox_close/automation_disable) result=0.
- guardian `debug.oculus.guardian_pause` 1→0.
- navigator_fog 1→0, teleport 1→0.
- cleanup rc=0; home_installer rc=0.
- No Meta: ON `nometa.sh --loop` pid 11485; OFF процесс убит, mounts чистые,
  маркер удалён; OFF re-enabled 7 пакетов — исходный disabled-набор (9)
  восстановлен вручную.
- OTA guard: ON → URL localhost. **Исправлен баг OFF**: `pm enable
  com.oculus.updater` (protected) бросает SecurityException и обрывал
  очистку URL; теперь URL очищаются ДО `pm enable … || true`; проверено
  up/dn пустые; исходный localhost восстановлен.
- Ранее: Kill Switch iptables+blackhole fallback, rainbow LED, captive,
  panel limit/scaling, YouTube 15 мин, RescueService (уведомление), M3
  gate/guard/офлайн/root-on-boot.

## Не прошло / не прогнано

- **USB Interceptor — FAIL**: `setprop persist.sys.usb.config` → Failed to
  set property (rootd shell-домен). Wireless ADB, вероятно, тоже.
- No Meta OFF требует ручного восстановления disabled-пакетов.
- Сознательно не запускал: Old Dock (рестарт VrShell/zygote), spoof_build
  (нужен CAP_DAC_OVERRIDE + рестарт), gamepad/multimodal/controller_req
  (контроллерные prefs), wifi_adb (bootstrap root), protect_persist
  (`blockdev --setro`), soft_reboot, watchdog.
- `adb tcpip`/adbd restart убивает rootd; авто-рестарта нет.

Это **M4 test pass**, не финальный релиз: M4 не закрыт (см. таблицу в
`CLEANROOM-M4-RESULTS.md`). Push не выполнялся (нет `gh`/токена).
