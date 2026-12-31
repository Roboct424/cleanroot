# Tiramisu 488 v0.4.1-clean-m3 — release notes

M3 clean-room сборка для **Quest 3 (`eureka`), build `52433670048800520`,
kernel `5.10.246-gd018cc32fc4f`**. Rootbeer-пакет не нужен.
**Поддерживается только эта прошивка**; build `53145330037100520` и другие
5.10.252, Quest 3S, Quest 2/Pro — не поддерживаются.

## Артефакты

- APK: `Tiramisu488-v0.4.1-clean-m3-release.apk` — 9 312 322 байт,
  versionName `0.4.1-clean-m3`, versionCode 6.
- SHA-256 APK: `a78af952450fb94ea7473df50ffeab77bea434c60557a741daf3088bb2f7e127`
- Сертификат: `CN=Tiramisu 488, OU=Release, O=Tiramisu 488`; SHA-256
  `021b4a110d2514c885c5aa3c4d148541c4dd8e2bd69da0fb10ea21b64d88a08e`.
- Тег: `v0.4.1-clean-m3`; предыдущие: `v0.4.0-clean-m2`, `v0.3.0-488-ui`.

## Новое в M3

1. **Gate версии прошивки** до запуска timer:
   `CleanRoot.targetError()` проверяет `Build.DEVICE == "eureka"`,
   `Build.VERSION.INCREMENTAL == "52433670048800520"` и kernel
   `5.10.246-gd018cc32fc4f`; при несовпадении — `ERR unsupported …`, timer
   не запускается. Вторая линия защиты — `target_gate()` внутри timer.
2. **Одна сессия / один plant на boot** (по мотивам Rootbeer
   `RootSession.kt:861–871`):
   - root уже жив → возврат без нового timer;
   - `pidof timer` не пуст (в т.ч. parked) → `REFUSED: a timer process from
     an earlier attempt is still alive … must not be run again in this boot`;
   - `pidof cleanroot` жив, но su не отвечает → REFUSED;
   - маркер `cleanroot-attempt-boot` по `boot_id`: одна попытка на boot;
     повтор → `REFUSED … reboot`;
   - parked timer не убиваем; сброс только reboot.
3. **Офлайн и без окна разрешения**:
   - проверено с Wi-Fi off (`wifi_on=0`): после reboot, **без** `adb tcpip` и
     новых ключей, app → `localhost:5555` → cleanroot → `su -c id` = uid 0;
   - root-on-boot (`root_on_boot=true`, Wi-Fi off): BootRootService поднял
     root без разблокировки/закрытия USB-alert; активность DesktopManager;
   - первичная установка требует авторизованный ключ приложения + TCP 5555
     (ADB-вкладка / `adb tcpip 5555` + pubkey) — как и у Rootbeer (их
     RootSession также требует ADB).
4. **Диагностика**: `Tweaks.appContext` в BootRootService (boot-логи);
   `TirLog` → logcat `I/Tiramisu`; `pm grant …; setprop …` больше не даёт
   ложный FAIL (команда с `|| true`).
5. **M3 проверка guard**: dummy-процесс `timer` (pid 6210) → в логе REFUSED,
   новые timer/cleanroot не запущены; после удаления dummy — успешный root.

## Известные ограничения / M4

- Полный прогон 21 твика через cleanroot (UID 1000/10063, `-Z`, rainbow,
  No Meta, iptables, Navigator, OTA guard, watchdog) — **не завершён**.
- YouTube 15+ мин с root и reboot-циклы — не повторялись в M3.
- `adb tcpip`/перезапуск adbd убивает rootd (root теряется); авто-рестарт
  намеренно не делаем (single-attempt policy). Root-on-boot проверен один раз.
- Wi-Fi и `root_on_boot=false` возвращены после теста; root_on_boot — по
  умолчанию выключен.
- Push не выполнялся (нет `gh`/токена).

## Установка

```bash
adb -s "$SERIAL" install -r Tiramisu488-v0.4.1-clean-m3-release.apk
```

Перед установкой release-APK другого ключа старая сборка удаляется (данные
приложения сбрасываются).
