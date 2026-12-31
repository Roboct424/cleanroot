# cleanroot M4 — результаты (27.12.2026, частично)

APK: `0.4.2-clean-m4`, versionCode 7, 9 312 470 байт, SHA-256
`9aab08a00a265b7128df30e7a9d3485bec3a270cbfeaf8e2d039b3d4649d3cc9`.
cleanroot: 2 241 808 байт, SHA-256
`19c6a37043713aab0b0c98d19189b4253335ace279fd9b41fa6dba3cf2083842`.
timer: 2 265 520 байт, SHA-256 `95903f339aff68d605e5b041833370dddbbf07922b0be8cbc9d5da0cd11e79a2`.

## Поддерживаемая прошивка

**Только Quest 3 (`eureka`), build `52433670048800520`, kernel
`5.10.246-gd018cc32fc4f`.** Других целей нет; gate в `CleanRoot.targetError()`
и в `timer.target_gate()`.

## Найдено и исправлено

### 1. Nested-su deadlock (критично)

Rootd был однопоточным: внешний запрос `su -c 'sh <script>'` занимал
accept-loop; скрипт вызывал `/data/local/tmp/su 1000 -c …` (rainbow chmod,
`buildtype.sh` `su 1000 -c setprop ctl.restart zygote`) → вложенный su ждал
rootd, rootd ждал скрипт → **deadlock**. Это ломало Rainbow LED и Build Type.

**Исправлено:** `run_daemon()` делает `fork()` на каждое соединение; родитель
продолжает `accept`, worker обслуживает запрос, zombie-workers reaped
(`waitpid(-1, WNOHANG)`).

### 2. Rainbow LED

После фикса (helper-скрипт, как в app через `Tweaks.rootShell`):
- `rainbow.sh --loop` запущен (pid 7504);
- `/sys/class/leds/red/brightness` → `-rw-rw-rw-` (uid 1000 chmod сработал);
- off: процесс убит (`pkill -f '[r]ainbow.sh'`), LED = 0.
- В `ModernTweaks` `pkill`-шаблоны заменены на `[r]ainbow.sh` / `[n]ometa.sh`,
  чтобы не убивать собственный shell, если путь встречается в его cmdline.

### 3. iptables / Kill Switch — зависит от caps boot (не закрыто)

- Caps из `timer caps` — это low-bits указателя ядра; набор меняется от boot:
  - M1/manual и текущий boot: `CapEff/CapAmb=ffffff882efdffe4` (есть
    **NET_RAW**) → `iptables -L` OK; `iptables -I OUTPUT 1 -j REJECT` rc=0,
    `-D` rc=0.
  - предыдущий boot: `ffffff88d4ac9fe4` (**нет NET_RAW**) → `iptables`:
    `can't initialize iptables table 'filter': Permission denied`;
    `ip link set lo up` rc=0, `ip route add/del blackhole 203.0.113.0/24` rc=0
    (NET_ADMIN есть).
- `CapBnd=c0`; NET_RAW нельзя добавить в ambient/permitted, если его нет;
  `iptables` legacy требует NET_RAW. Значит **Kill Switch работает не на
  каждом boot** — это M4-блокер для финального релиза.
- Варианты фикса: (a) внутренний firewall rootd через netlink (нужен только
  NET_ADMIN, который есть), (b) fallback `ip route add blackhole default
  metric 1000` (менее точен, чем REJECT), (c) отдельный caps-хелпер. Не сделано.
- `ip`-тест: `ip link set lo up` rc=0; blackhole 203.0.113.0/24 add/del rc=0.

## Прочие M4-проверки

- Root-on-boot/offline/no-prompt, guard (REFUSED при живом timer), one-attempt
  per boot, strict firmware gate — см. `M3-RESULTS.md`; воспроизведено.
- Простая проверка: rootd и timer живы, `su -c id` → uid 0, uptime без
  самопроизвольного reboot в этом прогоне.
- **Не проверено в clean-room:** No Meta, Navigator Old Dock, Guardian,
  OTA guard/watchdog, proximity/captive/panel, Protect Persist, USB
  Interceptor, Wireless ADB, spoof build type, Home Installer, Cleanup;
  YouTube 15+ мин с root; reboot-циклы. Требуется осторожный прогон по одному
  с откатом.
- `adb tcpip`/adbd restart по-прежнему убивает rootd; auto-restart намеренно
  отсутствует.

## Вывод

M4 **не закрыт**. Главный функциональный блокер — Kill Switch/iptables на
boot без NET_RAW; остальные твики требуют прогона. M3-функции (gate, guard,
офлайн, root-on-boot) работают.

## 0.4.3-clean-m4 (Kill Switch fallback, настройки, YouTube)

- APK 9 312 842 байт, code 8, SHA-256
  `f6afb06284e0638968f8f866334404598c4ef6b3e67a00e2970939031e9a9046`.
- **Kill Switch fallback** в `ModernTweaks`:
  - ON: `iptables -I OUTPUT -j REJECT` → `iptables -C` → `KS_IPTABLES`;
    иначе `ip route add blackhole default metric 1000` → `KS_ROUTE`.
  - OFF: `iptables -D …`; `ip route del blackhole default metric 1000`.
  - Тест app-команды на boot с NET_RAW: `KS_IPTABLES`, REJECT добавлен и
    удалён. Fallback-маршрут отдельно: `ip route add blackhole default
    metric 1000` rc=0, `ip route show` → `blackhole default metric 1000`,
    del rc=0.
- **Простые твики через cleanroot**: captive portal detection 0→0/reset
  (восстановлено в исходное 0/0), `debug.oculus.panels_limit` 12→3,
  `debug.oculus.forcePanelGeometry` 1→0 — все команды rc=0, значения
  устанавливаются/возвращаются.
- **YouTube 15 минут (с активным cleanroot, Wi-Fi on)**: 15/15 отметок
  монитора (16:15–16:30): `yt=5439` (YouTubeVrActivity в фокусе),
  `timer=7158`, `cleanroot=7160`, `wifi=1`, `boot=1`; uptime вырос
  ~895→1405 c, **reboot не было**. После `am force-stop` YouTube:
  uptime 1415 c, `yt` отсутствует, timer/cleanroot живы, `su -c id` →
  uid 0; в logcat нет FATAL/SYSTEM_RESTART/SIGABRT/SIGSEGV (только
  штатные MessageExecutionMonitor warnings). Закрытие без краша.

## 0.4.4-clean-m4 — RescueService (вход без Lightning)

- APK 9 314 054 байт, code 9, SHA-256
  `7e31b8d84ddda900b9cfd968c8e526907dea50b7ec982258c6957ad4493a5969`.
- `RescueService` (foreground, `dataSync`): ongoing-уведомление id=43
  «Tiramisu 488», channel `rescue` (importance 3), action «Open Tiramisu»,
  `contentIntent` → `tir.am.isu startActivity`. Стартует из BootReceiver
  (BOOT_COMPLETED / USER_PRESENT / MY_PACKAGE_REPLACED) и MainActivity;
  `POST_NOTIFICATIONS` запрашивается в MainActivity (на шлеме granted=true).
- **Проверено:** сразу после `adb install -r` (MY_PACKAGE_REPLACED)
  уведомление id=43 и `RescueService` присутствуют; после `adb reboot`
  **без открытия приложения** — уведомление снова есть, сервис работает,
  foreground — DesktopManager, root не поднимался (root_on_boot=false).
  PendingIntent указывает на `tir.am.isu`.
- Ограничение: авто-открытие MainActivity на boot/unlock — best-effort
  (Horizon может блокировать launch из фона); уведомление — гарантированный
  вход. Без уведомлений — Settings → Apps → Tiramisu → Open и
  `tiramisu://open`.

## 0.4.5-clean-m4 — прогон оставшихся твиков (27.12.2026)

APK 9 314 062 байт, code 10, SHA-256
`28b5fdee3ef2515527e50e1e7caf0a158a1c05253eccf026104ba084e8e10ee1`.

### Прошло (команды через cleanroot; состояние возвращено)

| Твик | Результат |
|---|---|
| proximity | `am broadcast prox_close` / `automation_disable`: result=0 |
| guardian | `debug.oculus.guardian_pause` 1→0 |
| navigator_fog | prop 1→0 |
| teleport | prop 1→0 |
| cleanup | `rm -rf /data/adb/tiramisu/services` rc=0 |
| home_installer | команда rc=0 (подходящих disabled-пакетов нет) |
| no_meta | `nometa.sh --loop` запущен (pid 11485), маркер создан; OFF — процесс убит, mounts чистые, маркер удалён; **OFF re-enabled 7 пакетов**, исходный disabled-набор (9) восстановлен вручную |
| ota_guard | ON → URL localhost; **найден баг OFF**: `pm enable com.oculus.updater` (protected) бросает SecurityException и обрывал очистку URL; **исправлено** — URL очищаются ДО `pm enable … || true`; новый OFF: up/dn пустые; исходный localhost восстановлен |
| usb_interceptor | **FAIL**: `setprop persist.sys.usb.config mtp,adb` → Failed to set property (rootd в shell-домене); значение осталось `adb` |

### Не прогнано сознательно (риск/нужен UI-рестарт)

- `ui_switching` (Old Dock): GK/VrShell prefs + рестарт VrShell/zygote; не
  запускал, чтобы не рвать сессию/rootd.
- `spoof_build`: `buildtype.sh` пишет `chmod/dd` в `/dev/__properties__` —
  cleanroot без CAP_DAC_OVERRIDE (как и rootbeer) → вероятно откажет;
  плюс рестарт zygote. Не запускал.
- `gamepad`, `multimodal`, `controller_req`: `OculusPrefs` меняет
  controller-настройки VrShell; не читал/не восстанавливал исходные значения.
- `wifi_adb`: `persist.adb.tcp.port` setprop уже показал отказ; выключение
  TCP 5555 ломает bootstrap root. Не трогал.
- `protect_persist`: `blockdev --setro persist` — риск для системы; не трогал.
- `soft_reboot`: рестарт zygote/VrShell; не трогал.
- watchdog: сервис/настройка; отдельно не включал.

**Итог:** из 21 твига реально проверены почти все «безопасные»;
USB Interceptor не работает (persist setprop), Wireless ADB вероятно тоже;
No Meta OFF требует ручного восстановления disabled-пакетов; Old Dock/
Build Type/controllers/Protect Persist/Restart/watchdog остаются
непроверенными. M4 не закрыт полностью.

## 0.4.6-clean-m4 — resetprop (ключевой фикс)

APK 9 554 144 байт, code 11, SHA-256
`fb12e2b966ca06cb00131547b96972f715e69268a84f8506ab84d10c1a713861`.

- **Причина отказов persist/USB/Wireless/Build Type:** kernel permissive
  (от timer), но userspace property_service считает `enforcing=1`
  (`audit … permissive=0`) и не разрешает `shell` писать
  `system_prop`/`usb_control_prop`; `setenforce 1→0` невозможен (под
  enforcing запись enforce запрещена). Property-areas `0444`.
- **Решение:** GPL Magisk `resetprop` (апплет из Singularity-Magisk.apk,
  `assets/cleanroom/resetprop`, 510 040 байт, SHA-256 `95c55b25…33b3`) +
  `cleanroom/prop.sh`: chmod 644 areas → `resetprop -n [-p]` → chmod 444.
  Проверено через root:
  - `persist.sys.usb.config`: adb → mtp,adb → adb (protobuf
    `/data/property/persistent_properties` записан);
  - `sys.usb.config`: mtp,adb → adb;
  - `ro.build.type`: user → userdebug → user.
- В приложении: USB Interceptor → `prop.sh … mtp,adb persist` + sys;
  Wireless ADB → `prop.sh persist.adb.tcp.port 5555/-1 persist`;
  Spoof Build Type → `buildtype.sh` через resetprop + restart zygote
  (UI-прогон этих трёх после пересборки ещё нужен; helper проверен).
- **Protect Persist:** `blockdev --setro persist` rc=0 (getro=1),
  `--setrw` rc=0 (getro=0); dd-бэкап на /sdcard не проверялся.
- `setenforce 1` в тестах ломал доступ к rootd (SELinux socket connect);
  recovery — reboot. Не повторять.
- GPL-3.0: resetprop/Magisk — см. THIRD-PARTY-NOTICES.
- Остаётся не проверено: Old Dock, gamepad/multimodal/controller_req,
  watchdog, soft_reboot, полный Protect Persist с dd.

### Догонка 0.4.6 (после resetprop)

- **Protect Persist полностью:** dd persist → `/sdcard/persist-backup.img`
  67 108 864 байт rc=0; blockdev setro→ro=1, setrw→ro=0.
- **Wireless ADB:** persist.adb.tcp.port -1↔5555 через prop.sh; возвращено 5555.
- **Spoof Build Type (полный):** `buildtype.sh userdebug` → resetprop
  `ro.build.type=userdebug`; zygote перезапущен; rootd/timer живы, uid 0.
  Обратно `buildtype.sh user` → `ro=user`.
- **gamepad/multimodal/controller_req:** `--set … true/false` → stored
  successfully (nested su 1000).
- **Old Dock / New:** GK `is_navigator_enabled` true→false→true (uid 10105);
  `display_evo_override` 0↔1 stored; `am force-stop com.oculus.vrshell`;
  rootd/timer живы; сейчас New Navigator, GK=true.
- **Не проверены:** watchdog, soft_reboot; usb/wireless эффект после reboot.
  `adb tcpip`/adbd restart убивает rootd.

### Финал 0.4.6-clean (watchdog, soft reboot, reboot USB/Wireless)

- **USB/Wireless после reboot:** перед reboot заданы `persist.sys.usb.config=mtp,adb`,
  `sys.usb.config=mtp,adb`, `persist.adb.tcp.port=5555`; после boot:
  `usb=mtp,adb`, `sys=mtp,adb`, `port=5555` — persist применился. Возвращено `adb`.
- **Watchdog:** с `root_on_boot=true` + `watchdog_enabled=true`, reboot без
  force-stop → BootRootService поднял root (timer 6491/cleanroot 6493),
  WatchdogService FGS запущен, уведомление id 77 «Tiramisu watchdog» —
  **`root live · OTA guard ok`**. Замечание: при `root_on_boot=false`
  BootReceiver выходит до `WatchdogService.start`, а force-stop перед reboot
  вообще не даёт BOOT_COMPLETED — watchdog тогда не стартует (by design/ограничение).
- **Soft reboot:** `su 1000 -c 'setprop ctl.restart zygote'` → Failed to set
  property (property_service). Добавлен fallback `kill -9 zygote64/zygote`
  в `OculusPrefs.restartInterface`; проверено: zygote respawn, rootd/timer
  живы, uid 0, adb на связи, `ro=user`. (buildtype.sh уже использовал kill-fallback.)
- **Финальный APK:** `0.4.6-clean`, code 12, 9 554 236 байт, SHA-256
  `4d86e2ef29f7ca18ae2da983c313aa3c4d8f48a3e2538cb4830349504da8dbfa`.
- Safe-состояние: `root_on_boot=false`, watchdog off, USB `adb`, port 5555,
  ro=user, New Navigator, root активен; прежние твики (`proximity=true`,
  `rainbow_led=true`, `ui_switching=false`) сохранены.
