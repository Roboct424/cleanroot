# cleanroot M3 — результаты (27.12.2026)

APK: `0.4.1-clean-m3`, versionCode 6, 9 312 322 байт, SHA-256
`a78af952450fb94ea7473df50ffeab77bea434c60557a741daf3088bb2f7e127`.

## Поддерживаемая прошивка (единственная)

- Устройство: **Quest 3 (`eureka`)**.
- OS build: **`52433670048800520`** (488).
- Kernel: **`5.10.246-gd018cc32fc4f`**.
- Всё остальное — **не поддерживается**: Quest 3S (`panther`, 4183210021300610),
  Quest 2/Pro, build `53145330037100520`/5.10.252 и любые другие build/kernel.
- Gate в `CleanRoot.targetError()` (device/build/kernel) до `timer`; плюс
  собственный `target_gate()` в timer (eureka + build 524… + kernel 5.10.246).
  При несовпадении `Runner.start` пишет `ERR unsupported OS build/kernel …`
  и **не запускает** timer.

## Правило сессий (перенесено из Rootbeer RootSession.kt:861–871)

Перед запуском `timer` `CleanRoot.run`:
1. `su -c id` → uid 0: root уже жив → возврат `true`, новый timer не стартует.
2. `pidof timer` не пуст → **REFUSED**: старый timer (возможно parked после
   неудачного plant) жив; новый plant в этом boot запрещён; сообщение:
   `a timer process from an earlier attempt is still alive (pid …). It is
   parked deliberately after a failed plant and must not be run again in this
   boot. Reboot the headset, reconnect ADB, then tap Retry.`
3. `pidof cleanroot` не пуст, но su не отвечает → REFUSED, reboot.
4. Маркер `files/cleanroot-attempt-boot` сравнивается с
   `/proc/sys/kernel/random/boot_id`: **одна попытка на boot**. Повторный
   запуск в том же boot → REFUSED до reboot. Маркер пишется только после
   успешного staging/push и непосредственно перед единственным запуском timer.
5. Parked timer не убивается; сброс — только reboot.

`auto488`-цикл (до 5 попыток) в наш код не переносился; у нас один запуск
timer за boot. M3-сборка проверена: при dummy timer pid 6210 → в логе
`REFUSED …`, новый timer/cleanroot не появились.

## Офлайн / без окна разрешения

- **Wi-Fi выключен** (`settings get global wifi_on` = 0, `dumpsys wifi` →
  «Wi-Fi is disabled») на всём протяжении теста.
- После reboot **не выполнялись** `adb tcpip 5555` и добавление ключей:
  `adbd` уже слушал `[::]:5555` (persist 5555), ключ приложения был в
  `adb_keys`; приложение подключилось к `localhost:5555` и подняло cleanroot:
  `su -c id` → uid=0. (Wi-Fi не нужен; ADB loopback + уже авторизованный ключ.)
- **M3 root-on-boot**: с `root_on_boot=true` и Wi-Fi off → reboot → **без
  разблокировки/закрытия USB-alert** BootRootService поднял root
  (FGS `tir.am.root.BootRootService` в logcat; timer 6248/cleanroot 6262;
  `su -c id` → uid=0; активность DesktopManager, не USB-alert/keyguard).
  Это подтверждает: сам root-flow не показывает окно разрешения удалённой
  отладки и не требует Wi-Fi.
- **Первичная установка** всё ещё требует авторизованный key приложения в
  `/data/misc/adb/adb_keys` + TCP 5555 (ADB-вкладка или
  `adb tcpip 5555` + pubkey). Rootbeer устроен так же: их RootSession требует
  ADB (`Wireless ADB is not connected`). После этой настройки — офлайн.
- `USBDebuggingAlertActivity` в тестах появлялся из-за подключённого к шлему
  ПК с host `adb` (USB debugging), а не из-за cleanroot; при root-on-boot
  он не помешал. В штатном использовании без ПК этого окна нет.
- Wi-Fi и `root_on_boot=false` возвращены после теста.

## M3 fixes

- `BootRootService.onCreate`: `Tweaks.appContext = applicationContext`
  (раньше boot-логи терялись — TirLog возвращался без context).
- `pm grant …; setprop persist.adb.tcp.port 5555` → `|| true; true`, чтобы
  ненулевой exit setprop не помечал команду FAIL (root при этом работал).
- `TirLog.write` дополнительно пишет в logcat (`I/Tiramisu`) для диагностики.
- `CleanRoot`: kernel читается через `System.getProperty("os.version")`
  (чтение `/proc/version` из app-процесса давало пустую строку).

## Не закрыто (M4)

- Полный прогон 21 твика через cleanroot (UID/-Z, rainbow, No Meta, iptables,
  Navigator, OTA guard, watchdog).
- YouTube 15+ мин с root и без; reboot-циклы; стабильность root-on-boot
  (сейчас один успешный прогон).
- Watchdog/health-check: rootd умирает при `adb tcpip`/adbd restart; при
  потере rootd root теряется; авто-перезапуск не делался намеренно
  (single-attempt policy).
- Финальный `v0.4.1-clean` без M3-суффикса и push.
