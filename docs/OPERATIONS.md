# Эксплуатация и восстановление

Все команды — для Quest 3 (serial `<SERIAL>` или свой). ADB с ПК работает
по USB; TCP `<IP>:5555`/`localhost:5555` — legacy ADB, **не требует**
`adb_wifi_enabled=1` и Wi‑Fi alert.

> **`0.4.0-clean` (M2): rootbeer-пакет не нужен.** APK содержит наш `cleanroot`
> + MIT `timer` (`assets/cleanroom`). Root запускается через локальный ADB:
> `CleanRoot.run` → `timer caps run` → `rootd`; `su`-шим — `/data/local/tmp/su`.
> После чистой установки нужен авторизованный ключ приложения и TCP 5555
> (README, «Первый запуск и root»). Логи: `cleanroom-root/launch.log`,
> `cleanroom-root/rootd.log`. Разделы ниже про `auto488`/`rb_su`/`asuid` —
> legacy для `v0.3.0-488-ui`/приватного пака.

## Сборка/установка/логи

```bash
# сборка (JDK17/SDK 34; release требует свой keystore.properties — см. README)
./gradlew --no-daemon assembleRelease
adb -s "$SERIAL" install -r app/build/outputs/apk/release/app-release.apk
```
```powershell
adb -s <SERIAL> install -r app\build\outputs\apk\release\app-release.apk
adb -s <SERIAL> shell 'am force-stop dev.roboct.cleanroot; am start -n dev.roboct.cleanroot/.am.MainActivity'
```

Журнал из CLI:
```powershell
adb -s <SERIAL> shell 'su 10054 -c "tail -40 /data/data/dev.roboct.cleanroot/files/cleanroot.log"'
adb -s <SERIAL> shell 'cat /data/local/tmp/auto488-adb.log'
adb -s <SERIAL> shell 'cat /data/local/tmp/rootbeer_guard.log'
```
В UI — вкладка **Log**.

## Диагностика root/прав

```powershell
adb shell 'su -c "id | head -1; grep ^CapEff /proc/self/status; grep ^CapBnd /proc/self/status"'
adb shell 'ps -A -o PID,PPID,USER,ARGS'   # искать rb_daemon, rb_su, guard.sh, rainbow, nometa
adb shell 'cat /proc/net/unix'             # сокет /data/local/tmp/rootbeer_daemon.sock
adb shell 'cat /data/local/tmp/rootbeer_daemon.log'
```
- Обычный `su`: `CapBnd=c0` (SETGID/SETUID), caps часто урезаны/0.
- `rb_su -c "..."`: wide fallback (CapEff `ffffff87e63cffe4`): kill/iptables/
  asuid/mount работают. `rb_su` падает в fallback с `cannot connect to
  @rootbeer_daemon` — это нормально; главное — вывод команды.
- `rb_daemon` (pid меняется после reboot) с wide CapEff; слушает
  `/data/local/tmp/rootbeer_daemon.sock`.

### Проверка ключевых функций

```powershell
# Navigator
adb shell 'su 10105 -c "/data/local/tmp/oculuspreferences_patched --getc navigator_enabled"'
adb shell 'getprop debug.oculus.panels_limit; getprop debug.oculus.forcePanelGeometry'
# Controllers (UID 1000, --set!)
adb shell 'su 1000 -c "/data/local/tmp/oculuspreferences_patched --get multimodal_hands_and_controllers_enabled"'
adb shell 'su 10105 -c "/data/local/tmp/oculuspreferences_patched --getc display_evo_override"'
# LED
adb shell 'cat /sys/class/leds/red/brightness'
# No Meta
adb shell 'cat /proc/mounts'
```

## Частые проблемы

### Root не поднимается / boot-root упал
1. `cat /data/local/tmp/auto488-adb.log` — ищи `attempt N: timer caps run session.sh`,
   `no root after 60 s`.
2. Убедиться, что в `Rootbeer488.FILES` нет `rootbeer_payload_result` (он должен
   создаваться самой session; иначе shell-owned 755 → `can't create … Permission
   denied`).
3. Убить/пересоздать stale lock/result:
```sh
su -c 'pkill -9 -x timer; rm -rf /data/local/tmp/auto488.lock /data/local/tmp/auto488.done; rm -f /data/local/tmp/rootbeer_result /data/local/tmp/session.log /data/local/tmp/auto488-adb.log'
```
   затем запустить Root в UI (или `am start -n dev.roboct.cleanroot/.am.MainActivity --ez force_root true`).
4. Rootbeer любит **первую попытку**; при таймауте — retry. Guard чинит
   magiskd/su-mirror.

### `su`/`su 10105` внезапно даёт shell UID или Permission denied
- Rootbeer su mirror/magiskd деградировал. Guard запускается wide-root:
```sh
su -c "sh /data/local/tmp/quest488_guard_launch.sh"
```
  (или `su -c "/data/local/tmp/rb_su -c 'sh /data/local/tmp/guard.sh 43200 45'" &`).
  Лог: `/data/local/tmp/rootbeer_guard.log`.
- После смерти/подвисания worker: `ps -A -o PID,PPID,NAME`; убить worker
  `rb_daemon` (ppid≠1) и зависшие `rb_su`; listener 10488/новый остаётся.
  Приложение делает это в `ensureWide()`.
- Старый wide-guard может быть не убиваем из обычного root (`Operation not
  permitted`) — он в своём namespace; пока он жив, это нормально.

### `rb_su` зависает / тянет за собой все вызовы
Причина: фоновый процесс унаследовал pipe ответа демона (worker single).
Все фоновые запуски в коде закрывают `3>&- 4>&- 5>&- 6>&- 7>&- 8>&- 9>&-`.
Если добавили новую фоновую команду — делайте так же и/или запускайте её через
прямой `setsid` с закрытием fd. Watchdog: `ensureWide()`.

### `old dock` не применяется
1. Проверить `display_evo_override=0` и `navigator_enabled=false` (UID 10105).
2. GK-строка в `/data/user/0/com.oculus.vrshell/files/deviceconfig_cache_v2.txt`:
   `oculus_systemshell:oculus_vrshell_is_navigator_enabled,…,false`.
   Кэш VrShell после старта снова пишет true — приложение патчит его при каждом
   старте; после ручной правки сделать `su 1000 -c 'am force-stop com.oculus.vrshell'`.
3. `services.setNavigator` (кнопка) делает всё сам + restart VrShell.
4. Старый `debug.oculus.navigatorUI`/`navigator_enabled` — не переключатель.

### Controllers / No Controller Requirement
- Ключи: `multimodal_hands_and_controllers_enabled`, `vrshell_skip_launchcheck_requires_controllers_enabled` (современный; `controller_requirement_enabled` в 488 не существует).
- Только UID 1000 и только `--set` (не `--setc`); `oculuspreferences_patched`
  обходит `getuid`. Если `PERMISSION_DENIED` — проверьте UID/`--set`.
- Настройки читаются через UID 1000; UI-переключатель пишет через `OculusPrefs.set`.
  Автопуть: ADB-сервер приложения должен подключиться к localhost:5555 (ретраи в
  `OculusPrefs`).

### Wi‑Fi alert / «не рутится без разрешения»
Не включать `adb_wifi_enabled` (удалён из onCreate/BootRootService/Runner).
ADB-ключ уже авторизован; порт `persist.adb.tcp.port=5555`. Root идёт по
legacy TCP localhost без Wi‑Fi alert. `settings put global adb_wifi_enabled 0` —
норма.

### No Meta
`nometa.sh` запускает loop (self-guard через `/dev/.nometa_running`), bind-mounts
telemetry-бинарников/rc и pm disable для telemetry/bugreport/metrics/nux/MDM/
devicepairing. **Updater/Q4BService/CompanionServer APK больше не монтируются**
(protected-пакеты не отключаются и крашились NPE). OTA блокируется отдельно:
`ota_update_server_url`/`ota_download_url` = localhost + force-stop updater.
Проверить `/proc/mounts` (только telemetry), `ps -A -o ARGS`.
Если loop умер при живом флаге — команда ON теперь проверяет
`grep '[n]ometa.sh --loop'` и перезапускает. Дубли не плодятся.

### Неожиданный reboot / системные краши
Признаки: `/data/system/dropbox/system_app_crash*` для `com.oculus.updater`/
`com.oculus.companion.server` (No Meta APK-mount → Resources NPE),
`SYSTEM_TOMBSTONE*` с cmdline `oculuspreferences_patched` (SIGSEGV после
успешной записи). RescueParty `disabled` флагом HzOS; `ro.boot.bootreason=reboot`.
Mitigation: OTA guard без APK-mount; No Meta не трогает updater/companion APK;
boot-apply не вызывает patched oculusprefs для controllers/navigator. Если
reboot повторяется — отключить No Meta/OTA guard и проверить pstore/dropbox.

### Кнопки громкости не работают
Проверка:
1. `dumpsys audio` → STREAM_MUSIC; `su -c "cmd media_session volume --stream 3 --adj raise"`
   — если громкость меняется, AudioService жив.
2. `getevent -pl`: event0 `gpio-keys` (KEY_VOLUMEUP=115), event2
   `pmic_resin` (KEY_VOLUMEDOWN=114); keylayout `/odm/usr/keylayout/gpio-keys.kl`
   (115 VOLUME_UP, 114 VOLUME_DOWN).
3. `su -c "sh /data/local/tmp/volsend_up.sh"` / `volsend_down.sh` (sendevent) —
   проверить `dumpsys audio` до/после. Если event доходит (`getevent -l`), но
   volume не меняется — policy/VR volume-handler в плохом состоянии.
4. После crash-loop’ов (updater/companion/patched oculusprefs) и аварийного
   reboot — сделать **чистый reboot** после устранения крашей; это восстановило
   hardware volume (проверено 3→4→3). Если не помогает — временно отключить
   No Meta/OTA guard и проверить снова.

### Если Tiramisu не запустился: открыть без ADB и Unknown Sources
- **Settings → Apps → Installed apps / See all apps → Cleanroot → Open**
  (Android Settings видит все установленные пакеты, включая sideloaded). Если
  в Quest-настройках нет Open у самого Tiramisu: Settings → Apps →
  **Lightning Launcher → Open**, затем открыть Tiramisu из списка Lightning
  (Lightning видит установленные приложения; не требует включать Unknown
  Sources).
- **Recent apps / taskbar**: если Tiramisu стартовал на boot (BootReceiver/
  BootRootService), он есть в недавних/активных приложениях; выбрать его.
- **Уведомление watchdog**: теперь кликабельно (`setContentIntent` → isu),
  открывает Tiramisu из QAM/шторки уведомлений (пока сервис жив).
- **Deep link `cleanroot://open`**: добавлен intent-filter VIEW/BROWSABLE.
  Открывается из браузера шлема/закладки (`am start -a
  android.intent.action.VIEW -d "cleanroot://open"` проверено). Работает даже
  если Tiramisu не был запущен (браузер — отдельный всегда доступный вход).
- **После обновления APK** BootReceiver получает `MY_PACKAGE_REPLACED` и
  автоматически открывает Tiramisu (`autoLaunch`).
- Внимание: Lightning 10.0.1 из assets **не имеет своего BOOT_COMPLETED** —
  если Tiramisu вообще не стартовал, Lightning сам не откроется; его нужно
  открыть через Settings → Apps → Lightning → Open (или Home, если задан).

### После reboot пропал Tiramisu / не открылся Lightning / опустела библиотека
- Если `pm path dev.roboct.cleanroot` пуст или в logcat `Failed to parse
  /data/app/.../dev.roboct.cleanroot.../base.apk`: APK потерялся при reboot (вероятно,
  reboot сразу после install). `adb install -r` заново; `pm path`; запустить
  app с `--ez force_root true`; дождаться root. Не перезагружать сразу после
  install.
- Библиотека: проверить `pm list packages -d` — `com.oculus.store`,
  `com.oculus.browser`, `com.oculus.facebook`, `com.facebook.orca`,
  `com.facebook.horizon`, `com.meta.credentialsmanager`. Включить:
  `su -c "pm enable com.oculus.store; pm enable com.oculus.browser; ..."`.
  Приложения не удалены: `pm list packages -3 | wc -l`, `/data/app`.
- Lightning на boot: событие `wm_create_activity …
  com.threethan.launcher/com.threethan.LightningLauncher` в `logcat -b events`;
  BootReceiver → Tiramisu `open_launcher=true` → Lightning.

### Официальная библиотека / Official Apps
Официальная Navigator Library — **облачный каталог Meta** (Store/OCMS),
требует Wi-Fi; без сети показывает 4 встроенных тайла. Блокировка сети
OCMS/Store ломает каталог (`OVRLibrary: null cursor`) — не делайте этого.
**Official Apps / OCMS-инъекции удалены из публичной сборки**: вшитая
`entitlement.db` содержала PII (серийник, покупки, приложения). Для оффлайна
используйте Lightning Launcher. Подробнее — `docs/RECOVERY.md`.

### После boot интерфейс подвисает на пару секунд
- В актуальной сборке для New Navigator (режим по умолчанию) apply **не**
  трогает Gatekeeper и **не** перезапускает VrShell: в логе
  `navigator desired New (default) — no GK patch, no VrShell restart, no
  patched-prefs read`. Для Old Dock — Gatekeeper sed + один restart за boot.
- Patched `oculuspreferences` не вызывается на boot вообще: даже `--getc`
  мог падать SIGSEGV. Если видите такой вызов/падение — старая сборка.

### Internet Kill Switch / iptables
Работает только через wide-root (`rb_su` fallback), не через обычный su.
Проверка: `rb_su -c 'iptables -I OUTPUT -j REJECT; iptables -D OUTPUT -j REJECT'`
(не оставлять правило включённым без нужды).

### Protect Persist
`dd` бэкап в `/sdcard/persist-backup.img` + `blockdev --setro/.setrw`. Требует
SYS_ADMIN (wide-root). Не тестировалось вживую; включать осознанно.

### Spoof Build Type
`buildtype.sh userdebug|user` патчит `ro.build.type` in-place в
`/dev/__properties__/…` и перезапускает zygote через UID 1000 (`ctl.restart`)
или kill. После смены интерфейс перезапускается.

### Watchdog/OTA
`WatchdogService`/`Services` — отдельные настройки; boot-root `auto488.sh`
может дополнительно включать watchdog/OTA.

## Восстановление после reboot

`BootReceiver` → `BootRootService` → rootbeer → `applyEnabled` (guard, Old Dock,
tweaks). Если root_on_boot выключен — открыть app → Root. После reboot
проверить: `navigator_enabled=false` (при Old Dock), `panels_limit=12` (если
включено), `rb_su` health, rainbow/no_meta. Если VrShell получил новый GK-кэш —
app перепатчит при следующем старте/root apply.
