# Архитектура Cleanroot

## Компоненты

| Компонент | Файл | Назначение |
|---|---|---|
| Activity/Compose shell | `app/src/main/java/tir/isu.kt` | Sidebar, ContentHeader, быстрый переход, запуск root-check/apply, окно-трамплин для Lightning |
| Root state | `tir/root/Runner.kt` | `Runner.instance`: фазы, лог, запуск rootbeer, ADB/local fallback, проверка root, `finish()` |
| Boot root | `tir/root/BootRootService.kt` | по `BOOT_COMPLETED` поднимает rootbeer, применяет твики, фиксирует результат |
| CleanRoot драйвер | `tir/root/CleanRoot.kt` | `0.4.0-clean`: stage'ит свои `assets/cleanroom/{timer,cleanroot,start-rootd.sh}` в `/data/local/tmp/cleanroom-root`, создаёт `/data/local/tmp/su`, запускает `timer caps run start-rootd.sh` через локальный ADB; ждёт uid=0 |
| Clean-root пакет | `assets/cleanroom/` + `/data/local/tmp/cleanroom-root` | наш `cleanroot` (GPL-3.0), `timer` (сборка MIT), `start-rootd.sh`; **rootbeer-пакет не нужен и не входит**. Старые `Rootbeer488`/`auto488`/`rb_su`/`asuid` удалены из кода |
| Root executor | `tir/Tweaks.kt` | `rootShell`: `/data/local/tmp/su -c` (su-шим cleanroot) → ADB fallback; `ensureWide()`/`startGuard()` — no-op (rootd уже с wide caps); `ensureScripts()` |
| Твики | `tir/ModernTweaks.kt` (`Quest488`) | 18 toggles, 3 actions, `set`, `execute`, `applyEnabled`, guard/nav markers |
| Prefs/ACL bypass | `tir/OculusPrefs.kt` | патченная копия `oculuspreferences`, `--set` UID 1000, `--setc` UID 10105, VrShell/GK, restart, `ctl.restart` |
| Navigator | `tir/Services.kt` | `setNavigator`: GK-флаг + display_evo + restart VrShell; Meta/OTA/Watchdog/Launcher helpers |
| Журнал | `tir/am/TirLog.kt` | единый `filesDir/cleanroot.log`; `LogScreen` + tail'ы rootbeer/guard |
| Экран лога | `tir/ui/LogScreen.kt` | автообновление 1.5 c, Refresh/Clear, моноширинный вывод |
| Sidebar/навигация | `tir/ui/Dest.kt`, `isu.kt` | Dest: ROOT, SCRIPTS (legacy), TWEAKS, TERMINAL, LOG, SETTINGS, ADB |
| `oculuspreferences` патч | `tir/OculusPrefs.kt`, `tools/patch_oculusprefs.py` | обход `getuid` в копии `/data/local/tmp/oculuspreferences_patched` |
| Launcher | `tir/Launcher.kt`, `assets/launcher/` | Lightning Launcher+ GPL-3.0, `pm install -r`, boot-open |
| Watchdog | `tir/WatchdogService.kt` | периодическое поддержание root/OTA-защиты (по настройкам) |
| Rescue-входы | `AndroidManifest.xml`, `WatchdogService.kt`, `BootReceiver.kt` | кликабельное уведомление, deep link `cleanroot://open`, авто-открытие после обновления |

## Потоки

### Root вручную
`RootScreen.onRoot` → `Runner.start(context)` → `CleanRoot.run`:
1. `CleanRoot` копирует `assets/cleanroom/{timer,cleanroot,start-rootd.sh}` в
   `/data/local/tmp/cleanroom-root` (`chmod 777` каталога — rootd без
   DAC-override иначе не создаст сокет), делает копии `cleanroot` в
   `/data/local/tmp/su` и `.../su`;
2. через ADB shell (legacy `localhost:5555`) запускает
   `timer caps run start-rootd.sh`; rootd слушает Unix-сокет, `SO_PEERCRED`
   whitelist: 0, 2000, UID приложения (динамически);
3. ждёт `/data/local/tmp/su -c id` → uid=0; успех → `Runner.finish()` →
   `Quest488.applyEnabled()`; `Tweaks.rootShell` ходит через `/data/local/tmp/su`;
4. логи: `Runner.log` → `TirLog`, `cleanroom-root/launch.log` и `rootd.log`.

> Всё ниже про `auto488.sh`/`rb_su`/`asuid`/`guard.sh` относится к старой
> гибридной ветке `v0.3.0-488-ui` и полному приватному пакету; в
> `0.4.0-clean` эти компоненты не используются.

### Boot root
`BOOT_COMPLETED` → `BootReceiver` → `BootRootService`:
- если `root_on_boot` и root ещё нет: `adb start-server`, `awaitSerial(180 s)` по
  `localhost:5555`/mDNS (без `adb_wifi_enabled`, без Wi‑Fi alert), rootbeer;
- после успеха: `applyEnabled` (guard, Old Dock, твики) → фаза DONE → note.
- `prepareBootRoot`/`adb_keys`/`stop-adbd` удалены: включение переключателя не
  перезагружает шлем.

### applyEnabled (один раз на boot + каждый старт)
`Tweaks.ensureWide()` → guard (если маркер boot новый) → `ui_switching` первым →
остальные toggles → `spoof_build` последним (перезапускает zygote) → Old Dock
restart VrShell (один раз на boot) → маркер.
Маркеры в `filesDir`: `quest488-guard-applied-v6`, `quest488-nav-applied`.
Замечание: `Runner.launchRootCheck()` асинхронный — `applyEnabled` вызывается
после `while(!runner.rooted)`, не сразу после launchRootCheck.

### Old Dock
`Services.setNavigator("dock")` → `OculusPrefs.applyNavigatorMode(dock=true)`:
1. `sed` в `/data/user/0/com.oculus.vrshell/files/deviceconfig_cache_v2.txt`
   (строка `oculus_systemshell:oculus_vrshell_is_navigator_enabled` → false)
   от UID VrShell (10105), скрипт `/data/local/tmp/quest488_nav_gk.sh`;
2. `display_evo_override=0` через `oculuspreferences_patched --setc` (UID 10105);
3. `navigator_enabled=false` (derived; читается для проверки);
4. `am force-stop com.oculus.vrshell` от UID 1000 → VrShell перечитывает GK.
   `settings_config.xml` уже содержит false; кэш VrShell периодически
   переписывает true — поэтому app патчит кэш на каждом старте.

### Wide-root и watchdog
- Обычный `su` rootbeer: UID 0, но `CapBnd=0xc0` (SETGID/SETUID), часто
  `CapEff=0`/урезанный. `kill zygote`, `iptables`, `asuid chmod`, `mount` — отказ.
- `rb_su -c` fallback (запускается через `su -c` или напрямую из root-скрипта)
  даёт `CapEff=ffffff87e63cffe4` (KILL, NET_ADMIN, SYS_ADMIN, DAC_READ_SEARCH,
  SETUID/GID), UID 0; `rb_daemon` держит те же caps.
- `rootShell` → wide-runner: base64-команда → временный `.quest_wide_*.sh` →
  `su -c "/data/local/tmp/rb_su -c 'sh <script>'"` → при таймауте 8 c убивает
  `su`, считает фоновую команду запущенной; фоновые команды закрывают fd 3–9.
- `ensureWide()`: `timeout 5 rb_su -c 'echo WIDEOK'`; если пусто — убивает
  worker `rb_daemon` (ppid≠1) и все `rb_su`, ждёт 0.8 c.

### Журнал
`TirLog.write(tag,msg)` (из `Runner.log`, `Quest488`, `OculusPrefs`, `Tweaks`,
`Services`) → `filesDir/cleanroot.log` (обрезка >512 КБ).
`TirLog.readAll`: app-журнал (500 строк) + tail'ы
`/data/local/tmp/auto488-adb.log`, `auto488-local.log`, `rootbeer_guard.log`,
`auto488.log` (120 строк). `LogScreen` обновляет раз в 1.5 c, кнопки Refresh/Clear,
автоскролл; строки с ERR/failed — красные, OK/stored — зелёные.

## Настройки

- `cleanroot_settings.xml`: root_on_boot, launcher_on_boot, auto_launch, keep_screen_on,
  theme, ui_scale, …
- `cleanroot_tweaks.xml`: булевы по id твиков (`proximity`, `rainbow_led`,
  `no_meta`, `ui_switching`, `multimodal`, `controller_req`, `infinite_panels`,
  `panel_scaling`, `panic`...) + режимы.
- `navigator_mode` в `cleanroot_tweaks`: "dock"/"new".
- VrShell prefs: `display_evo_override` (0/1), `navigator_enabled`.
