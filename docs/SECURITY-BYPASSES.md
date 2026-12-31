# SECURITY / BYPASS INVENTORY — исследовательские заметки (полный open-source релиз)

> **Актуально для `0.4.0-clean`:** root — собственный cleanroot (GPL) на базе
> MIT `timer_clean_488.c`; rootbeer-пакет/`rb_su`/`asuid`/`guard.sh` не
> используются. Разделы ниже с этими именами — описание legacy-пакета
> `v0.3.0-488-ui`/полного приватного варианта.

> Документ перечисляет найденные обходы и границы прав для Quest 3 / build 488.
> Публикация повышает вероятность их закрытия Meta. Материал предназначен для
> исследования собственного устройства и не является инструкцией для чужих
> устройств или обхода чужих ограничений. Используйте на свой риск.

## 1. Rootbeer-Lantern 488 (первичный root)

- Пакет: `/data/local/tmp/{auto488.sh, session.sh, timer, rb_su, rb_daemon,
  guard.sh, asuid, busybox, rootbeer_policy.sql, rootbeer_guard_policy.sql}`;
  **в публичной hybrid-сборке `0.3.0-488-ui` не входит** — пользователь
  ставит пак в `/data/local/tmp` сам (см. README); full-вариант не
  публикуется до разрешения авторов.
- `auto488.sh` (busybox sh) запускает `setsid timer caps run session.sh`,
  до 5 попыток × 60 c; lock `/data/local/tmp/auto488.lock`.
- `session.sh` повышает права, ставит Magisk `su` mirror, rootbeer daemon,
  guard, политики; root живёт до reboot.
- **Критичный фикс**: `rootbeer_payload_result` нельзя пушить из ассета как
  shell-owned 755 — session от root без CAP_DAC_OVERRIDE не может перезаписать
  (`can't create … Permission denied`). Убран из `Rootbeer488.FILES`; чистится
  stale-файл.
- Rootbeer работает только из shell/ADB-домена; локальный запуск от UID
  приложения (timer/session) паркуется (`session.log` пуст) — не использовать.
- Восстановление: first attempt часто успешен; stale lock/timer/result мешают.
  `guard.sh` 12 ч чинит magiskd/su mirror; запускать wide-root'ом.

## 2. Wi‑Fi-разрешение не нужно: legacy TCP ADB

- `onCreate`/`BootRootService`/`Runner.finish`/`AdbWifi` раньше ставили
  `settings put global adb_wifi_enabled 1` → системный alert
  `WifiDebuggingAlertActivity` («Разрешить бесплатную отладку…»).
- **Удалено**. Root/ADB идут через legacy TCP `localhost:5555`
  (`persist.adb.tcp.port=5555`), ключ `<APP_UID>@localhost` уже в `adb_keys`.
- С `adb_wifi_enabled=0` TCP 5555 всё равно слушает; PC подключается к
  `<IP>:5555`, app ADB-сервер — к localhost. Alert не появляется.
- Boot-root: `BootRootService.awaitSerial` перебирает localhost/mDNS,
  `setWireless` удалён; `adb_keys`/`stop/start adbd` при включении Root on Boot
  не дёргаются (иначе мгновенный reboot).

## 3. oculuspreferences: getuid + ACL

- `/system_ext/bin/oculuspreferences` (ELF arm64 37104 b, stripped, Android 34):
  - `getuid()` проверка на `0x4c18`: `cbz w0, 0x4c30`; в rootbeer-окружении
    `getuid()` возвращает не 0 → `root access is required`.
  - **Обход**: патченная копия `/data/local/tmp/oculuspreferences_patched`:
    `0x4c18: c0 00 00 34` → `18 00 00 14` (`b 0x4c30`); системный файл не
    трогаем. В `OculusPrefs.ensure()` / `tools/patch_oculusprefs.py`.
  - После обхода `--get/--getc` работают; запись:
    - **UID 1000 (system)**: `--set` (calling user) для controller-ключей
      (`multimodal_hands_and_controllers_enabled`, `vrshell_skip_launchcheck_requires_controllers_enabled`);
      `--setc` от UID 1000 → PERMISSION_DENIED.
    - **UID 10105 (VrShell)**: `--setc` (current user) для VrShell prefs
      (`display_evo_override`), `--getc` читает derived-флаги.
    - root (UID 0): разрешён `--set navigator_enabled`, но controller-ключи —
      PERMISSION_DENIED; `--setc` почти всё — PERMISSION_DENIED.
  - `controller_requirement_enabled` в 488 **не существует** (старый ключ из 0.2.1);
    актуальный — `vrshell_skip_launchcheck_requires_controllers_enabled`
    (libpreferencesservice.so). Значение true = не требовать контроллеры.
  - Все ключи — boolean; `multimodal...`/`vrshell_skip...` ставить `true/false`
    (не 2/0).
- PreferencesService (`libpreferencesservice.so`, `libhzos_preferences_internal.meta.so`):
  SQLite `/data/oculus/preferences/db/{system,user0}.db`; `preferences`,
  `preference_values`, `permissions`. DB system-owned 600; обычный root без
  CAP_DAC_OVERRIDE не читает (wide-root имеет DAC_READ_SEARCH — read-only).
- Навигатор:
  - `navigator_enabled` — derived (Shell ставит из Gatekeeper; `--set` не
    переопределяет); `display_evo_override` — только визуальный Display Evo
    (0 off, 1 on), **не** Old Dock.
  - **Old Dock = `oculus_systemshell:oculus_vrshell_is_navigator_enabled=false`**
    в `/data/user/0/com.oculus.vrshell/files/deviceconfig_cache_v2.txt`
    (VrShell GK cache; `settings_config.xml` уже false).
  - Кэш переписывается VrShell в true → app патчит при старте: скрипт
    `/data/local/tmp/quest488_nav_gk.sh` (sed `true→false`) от UID 10105,
    + `display_evo_override=0` (--setc UID 10105), + `am force-stop
    com.oculus.vrshell` от UID 1000. После этого `navigator_enabled=false`,
    Old Dock.
  - `debug.oculus.navigatorUI` и `navigator_enabled` вручную — не работают.
- **Опасность публикации**: это самое «точечное» и легко закрываемое:
  достаточно проверять UID/вызывающий пакет в PreferencesService, убрать
  getuid-гейт или закрыть `--set`, переименовать GK-ключ, запретить
  `ctl.restart` для UID 1000.

## 4. Capabilities / rootbeer

- Обычный root `su`: UID 0, `CapBnd=0xc0` (SETGID/SETUID), `CapEff` —
  `0`/`ffffff80102d7fe4`/…; нет CAP_DAC_OVERRIDE, SYS_ADMIN, NET_ADMIN, KILL.
  `CapBnd` не даёт получить их новым exec.
- `rb_daemon` (pid меняется): `CapEff=ffffff87e63cffe4`, `CapBnd=c0` — caps
  унаследованы от раннего запуска и сохраняются.
- **`rb_su -c` fallback** (когда daemon connection refused) даёт root с
  `CapEff=ffffff87e63cffe4`: `kill`, `iptables`, `asuid`, `mount -o bind`,
  `blockdev` работают (проверено). Запуск: напрямую из root-скрипта/su-контекста;
  app UID напрямую → `rb_daemon: permission denied`; поэтому app → `su -c` →
  `rb_su -c 'sh <script>'`.
- `rb_su`/`rb_daemon` socket: daemon слушает `/data/local/tmp/rootbeer_daemon.sock`;
  `rb_su` сначала `RB_SOCK`, потом `@rootbeer_daemon`, затем файловые пути;
  ошибка показывает последний (`@rootbeer_daemon`). Daemon has single worker —
  фоновый процесс с открытым pipe вешал worker. Все фоновые запуски теперь
  закрывают fd 3–9; широкий runner — `Tweaks.rootShell` wide path с 8 c
  таймаутом.
- `ctl.restart zygote` / `kill` от root часто EPERM; **UID 1000** может
  `setprop ctl.restart zygote` (exit 0; zygote перезапускается). Встроено в
  Old Dock, Soft Reboot, buildtype.sh.
- `system UID 1000` может писать prefs; `system`/`adb shell` могут su 1000.
  `su 10105` нестабилен (иногда падает в shell 2000), guard/rebuild mirror
  помогает; `kill` guard из обычного root — EPERM (namespace).
- DAC: `prefs DB`, VrShell cache, `/data/local/tmp` 777; app UID 10054 читает
  свои файлы; root без DAC_OVERRIDE не читает чужое 600 — отсюда обходы через
  owner UID и `--set`/`--setc`.

## 5. Прочие обходы/фиксы

- `setprop persist.adb.tcp.port 5555`; `adb_wifi_enabled=0`; legacy TCP.
- `iptables` под rootbeer — только wide-root; `nft` отсутствует.
- `nometa.sh` (после инцидента 11:23) **не** монтирует APK
  OSUpdater/Q4BService/CompanionServer (protected-пакеты не отключаются и
  крашились `Resources.getAssets() NPE`); монтируются только telemetry-бинарники/
  rc, `pm disable` telemetry/bugreport/metrics/nux/MDM/devicepairing; OTA —
  через `ota_update_server_url/download_url=http://127.0.0.1/` + force-stop
  updater (без APK-mount). self-guard
  `/dev/.nometa_running`; loop `--loop`; App не должен удалять флаг перед
  стартом (иначе дубли); проверка `grep '[n]ometa.sh --loop'` (bracket —
  иначе grep матчит сам себя).
- `pkill -f guard.sh` матчит собственный shell — использовать `[g]uard.sh`.
- `guard.sh` запускать с wide caps и не вложенным rb_su; прямой
  `su -c "sh quest488_guard_launch.sh"` → `rb_su -c 'sh guard.sh'`.
  `ensureWide()` убивает worker/клиентов, если health-check не проходит.
- Boot-root сбой: `rootbeer_payload_result`; stale lock/timer; first attempt.
- `adb_wifi_enabled=1` в 0.2.1 был источником Wi‑Fi alert; убран.
- `display_evo_override`/`navigator_enabled` — пример «ложного следа»:
  правильный переключатель Old Dock — GK cache.
- `entitlement.db` (OCMS) содержал персональные/лицензионные данные; в
  публичный релиз **не входит**, Official Apps/OCMS-инъекции удалены.
  `local.properties`, keystore — также не коммитятся.
- `oculuspreferences`/VrShell/SystemUX APK — © Meta, в репозиторий не класть;
  в docs — только смещения/ключи.

## 6. Что осталось уязвимым/нестабильным

- guard autostart: старый wide-guard не убивается из root; новый стартует,
  только когда старый умер; `startGuard` использует прямой `su -c`.
- `rb_su`/daemon worker: fd-close фиксит фоновые; новый фоновый код должен
  закрывать fd 3–9.
- `Protect Persist` и reboot-цикл end-to-end не проверены.
- `oculuspreferences` offset 0x4c18 привязан к 488; при обновлении прошивки
  бинарник может измениться — `ensure()` проверяет байты и не патчит вслепую.
- `su 10105` нестабилен; для критичных операций — UID 1000/ADB fallback.
- `iptables` Kill Switch требует wide-root; обычный root — Permission denied.
- `oculuspreferences_patched` падает SIGSEGV не только после `--set/--setc`, но
  и при `--getc` (наблюдалось). Поэтому boot-apply вообще не вызывает patched
  бинарник: New Navigator — no-op, Old Dock — Gatekeeper sed + restart;
  controls пишутся только при ручном toggle; `display_evo_override` — при
  ручном переключении.
- Не блокировать сеть OCMS/Store (iptables/netpolicy): официальная библиотека
  перестаёт загружать каталог (4 системных тайла). `ensureSyncBlocked` удалён.
