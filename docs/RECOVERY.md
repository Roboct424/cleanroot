# Recovery — если Tiramisu не запустился или шлем нестабилен

> **Актуально для `0.4.0-clean`:** rootd запускается только вручную/через
> Root on Boot и исчезает при reboot; rootbeer-пакет не используется. Чтобы
> снять root: перезагрузить шлем (или `pkill -9 -x cleanroot; pkill -9 -x timer`
> под root). Файлы cleanroot — `/data/local/tmp/cleanroom-root` и
> `/data/local/tmp/su`; их можно удалить без последствий. Разделы ниже про
> `auto488`/`rb_su`/`rootbeer` относятся к legacy `v0.3.0-488-ui`/приватному паку.

Всё ниже — для Quest 3 / build 488 (`eureka`). Root и твики могут привести к
крашу/перезагрузке; сначала выключите опасные опции, потом включайте обратно
по одной. **Не перезагружайте шлем сразу после `adb install`** — дайте
установке 1–2 минуты закрепиться.

> Публичный APK `0.3.0-488-ui` **не содержит rootbeer-пакет**. Для root
> положите его файлы в `/data/local/tmp` (README, «Первый запуск и root»).
> Команды ниже, использующие rootbeer-файлы, предполагают, что вы его
> установили; условия использования пака — на усмотрение авторов.

## 1. Tiramisu не запустился, Lightning не открылся

Без ADB и без «Unknown Sources»:

1. **Settings → Apps → Installed apps / See all apps → Cleanroot → Open.**
   Если кнопки Open у Tiramisu нет: **Settings → Apps → Lightning Launcher →
   Open**, затем откройте Tiramisu из списка Lightning (он видит установленные
   приложения).
2. Если Tiramisu успел запуститься: потяните шторку/QAM и нажмите
   **Tiramisu watchdog** (уведомление кликабельное). Deep link:
   `cleanroot://open` — можно открыть из браузера шлема или сохранить в
   закладки.
3. Если приложение вообще отсутствует (`pm path dev.roboct.cleanroot` пуст, в логе
   `Failed to parse …/base.apk`): установка потерялась при перезагрузке.
   Переустановите APK (ADB) и **подождите ≥1–2 минуты** до следующей
   перезагрузки; `pm path dev.roboct.cleanroot` должен быть непустым.
4. Lightning 10.0.1 из комплекта не имеет собственного `BOOT_COMPLETED`,
   поэтому при полном незапуске Tiramisu Lightning сам не стартует — только
   через Settings/Home/закладку.

## 2. Boot-loop или краш после включения Root on Boot

BootReceiver считает быстрые падения: после 3 крашей за <90 c авто-root
отключается (`crash_stalls`), и следующий boot должен быть чистым. Если нет:

1. Выключите шлем; при необходимости — удерживайте Power ~10 c.
2. После включения не запускайте Root. Откройте Tiramisu → Root → выключите
   **Root on Boot**. В крайнем случае очистите флаги (нужен root/ADB):
   ```sh
   su -c 'rm -f /data/data/dev.roboct.cleanroot/files/run-pending /data/data/dev.roboct.cleanroot/files/run-start'
   ```
   (или удалите `root_on_boot`/`crash_stalls` в
   `shared_prefs/cleanroot_settings.xml`, предварительно остановив приложение).
3. Если boot-loop не прекращается, временно отключите auto-launch:
   остановите приложение из ADB (`am force-stop dev.roboct.cleanroot`), удалите
   `auto_launch=true`/`root_on_boot=true` из `cleanroot_settings.xml`.
4. После стабильного boot включите root вручную (Root → Root), затем
   **по одному** твику; при повторе — Last Known Good: последний включённый
   твик виновник.

## 3. Завис/не переключается интерфейс

- New Navigator — режим по умолчанию; apply не должен трогать его на boot.
  Если интерфейс завис после переключения Old/New: подождите 5–10 c;
  перезапустите VrShell из Tiramisu → Tweaks → **Restart Interface**
  (или `su -c 'am force-stop com.oculus.vrshell'`). QAM/DesktopManager могут
  перехватывать фокус — закройте их (кнопка Back/Oculus) или перезагрузитесь.
- В логе `[apply] navigator …` должно быть `no GK patch, no VrShell restart`
  для New. Если видите `restart VrShell` на каждом boot — это старая сборка.
- **Громкость**: hardware-события проверяются `getevent -l /dev/input/event0`
  (VOLUMEUP) и `event2` (VOLUMEDOWN). После аварийного reboot с crash-loop'ами
  может помочь чистый reboot; AudioService отдельно проверяется
  `su -c 'cmd media_session volume --stream 3 --adj raise'`.

## 4. Залип/деградировал rootbeer

- Остановите зависшие rootbeer-процессы и флаги:
  ```sh
  su -c 'pkill -9 -x timer; pkill -9 -x rb_su; pkill -9 -x rb_daemon; \
    rm -f /data/local/tmp/auto488.lock /data/local/tmp/auto488.done /data/local/tmp/rootbeer_result \
          /data/local/tmp/session.log /data/local/tmp/auto488-adb.log'
  ```
  (не удаляйте `/data/local/tmp/guard.sh` без необходимости; guard можно
  перезапустить из Tiramisu → Root).
- Если `rb_su: cannot connect to @rootbeer_daemon: Connection refused` —
  это не всегда фатально: fallback может выполнить команду, но wide-root
  (iptables/mount) может быть недоступен. Перезагрузите шлем и запустите Root
  заново; wide-root восстанавливается через guard.
- После серии сбоев попробуйте boot **без Root on Boot** и без No Meta/guard:
  если краши (`stub_zygote`, перезагрузки, падения YouTube VR) исчезают —
  причина в rootbeer-стеке; используйте root по требованию.

## 5. Официальная библиотека / Store

- Navigator Library — облачный каталог Meta (Store/OCMS), **требует Wi-Fi**;
  без сети показывает только 4 системных тайла. Root/Tiramisu Wi-Fi не нужны.
- **Не блокируйте сеть OCMS/Store** и не отключайте Store: каталог перестаёт
  загружаться. Если после экспериментов библиотека пуста — включите Store,
  Wi-Fi, перезагрузитесь; при необходимости очистите данные OCMS
  (`Settings → Apps → OCMS → Storage → Clear`, или `pm clear com.oculus.ocms`)
  и откройте Store для повторной синхронизации.
- Official Apps / OCMS-инъекции в публичной сборке отсутствуют (вшитая база
  содержала PII). Для офлайн-доступа к установленным приложениям используйте
  Lightning Launcher.

## 6. Полный откат

1. Tiramisu → Tweaks: выключите все твики (особенно No Meta, Guardian,
   Kill Switch, Protect Persist, Wireless ADB, USB Interceptor, OTA guard).
2. Root → выключите Root on Boot; перезагрузитесь (root исчезнет).
3. Если Protect Persist делал `blockdev --setro` — верните persist в RW
   (команда в `docs/OPERATIONS.md`) или восстановите из бэкапа.
4. Удалите приложение: `adb uninstall dev.roboct.cleanroot` (или Settings → Apps →
   Tiramisu → Uninstall). Rootbeer-файлы в `/data/local/tmp` можно удалить
   вручную; после перезагрузки rootbeer-сессия не переживает reboot.
5. Сделайте бэкап важных данных до любых экспериментов; прошивку/OTA не
   трогайте, если не готовы потерять root.

## 7. Диагностика

```sh
adb -s "$SERIAL" shell 'cat /proc/uptime; getprop ro.boot.bootreason; getprop persist.sys.boot.reason.history'
adb -s "$SERIAL" logcat -b crash -d
adb -s "$SERIAL" shell 'su -c "ls -lt /data/system/dropbox | head"'
adb -s "$SERIAL" shell 'su 10054 -c "tail -80 /data/data/dev.roboct.cleanroot/files/cleanroot.log"'
adb -s "$SERIAL" shell 'cat /data/local/tmp/auto488-adb.log'
```

Tombstone с временем внутри **старше** даты файла может быть старым,
скопированным Dropbox при boot — смотрите timestamp внутри, а не только mtime.
