# Clean-room root для Tiramisu 488 — план и старт

> **Контекст 27.12.2026:** Rootbeer admin запретил обсуждение Tiramisu/Byte
> в публичном Discord и обвиняет Tiramisu в копировании (часть обвинений
> непроверена). Разрешение на rootbeer-бинарники маловероятно. Поэтому
> **не вступаем в спор**, не публикуем полный `FULL-PRIVATE-*`, а
> **clean-room — приоритет**: только собственный код + MIT timer. Публичный
> гибрид `v0.3.0-488-ui` (без rootbeer-файлов) уже готов и может выходить
> независимо.

Цель: заменить **rootbeer-пакет** (неподлицензированные `auto488.sh`,
`session.sh`, `guard.sh`, `rb_su`, `rb_daemon`, `asuid`, `busybox`,
`singularity-Magisk.apk`, `timer` и т.д.) собственной реализацией на базе
**MIT `timer_clean_488.c`** (CVE-2026-98260) и своего кода под GPL-3.0.
Quest 3 / `eureka` / build `52433670048800520` / kernel
`5.10.246-gd018cc32fc4f`. Пока публичный гибрид `v0.3.0-488-ui` работает с
пользовательским rootbeer-паком; clean-room — следующий релиз (условно
`v0.4.0-clean`).

## Правила clean-room

- **Не копировать** код rootbeer (`auto488.sh`, `session.sh`, `guard.sh`,
  `rb_su`, `rb_daemon`, `asuid`, `submount`, `fixdir`, `dc`, `filterprobe2`,
  `singularity_magisk.sh`, `rootbeer_policy.sql` и т.д.) и не декомпилировать
  их для переноса кода. Разрешено изучать **поведение/интерфейсы** (какие
  команды ожидает UI, какой протокол/лог), чтобы обеспечить совместимость.
- **Разрешённые источники:** MIT `third_party/timer_clean_488.c` (с сохранением
  SPDX/авторов), GPLv2 busybox / GPLv3 Magisk (`singularity-Magisk.apk`) как
  отдельные неизменённые GPL-компоненты с notices — либо полностью свой
  минимальный su/демон; Apache `libadb.so`; AOSP-идеи/интерфейсы.
- Каждый новый файл — с SPDX/GPL-3.0 заголовком, если это наш код.
- Тестировать только на своём тестовом шлеме; после каждого этапа — откат
  (выключить auto-root, reboot).
- **Безопасные дефолты:** root_on_boot выключен, никаких авто-твиков до
  явного включения; при сбое — понятная ошибка и отсутствие краш-лупа.

## Что именно нужно заменить (интерфейсы, которые использует Tiramisu)

| rootbeer-компонент | Кто использует | Clean-room замена |
|---|---|---|
| `timer` (MIT) | `auto488.sh` | Свой билд из `third_party/timer_clean_488.c`; можно встроить primitive в `rootd` (MIT позволяет) с сохранением notice |
| `auto488.sh` / `session.sh` | `Rootbeer488.run` | `cleanroot` launcher: ADB/local dispatch, лог в `/data/local/tmp/tiramisu-root.log`, state-файлы, 5 попыток/таймауты |
| `rb_su` / `rb_daemon` / `librootbeer_su.so` | `Tweaks.rootShell`, `OculusPrefs`, `Services` | `rootd` + `su` front-end: uid 0 (и uid-switch/`-Z` там, где реально нужно), Unix-сокет, таймауты; **wide-caps** через отдельный режим демона (не через chmod su) |
| `guard.sh` | boot/apply | свой `guard`: восстановление `su`-шима и прав, health-check; без бесконечного rootbeer-цикла |
| `asuid` / `submount` / `fixdir` | `Tweaks`, guard, scripts | заменить на rootd-операции (setuid-exec/caps/mount) либо убрать, упростив логику |
| `busybox` (GPLv2) | скрипты rootbeer | можно оставить отдельным GPL-компонентом или обойтись toybox/`/system/bin` |
| `singularity-Magisk.apk` (GPL-3.0) | rootbeer | опционально: стандартный Magisk su; либо свой минимальный su-механизм (без Magisk) |
| `auto488` ADB-триггер | `Runner`/`BootRootService` | свой ADB-канал `localhost:5555` + авторизация ключа приложения (как сейчас) |

## Архитектура (предложение)

```
CleanRoot.kt (app)
  ├─ ensureRoot(): проверить /data/local/tmp/bin/cleanroot, иначе сообщить
  ├─ run(): ADB shell → cleanroot start → ждёт root/health → лог
  └─ rootShell(cmd, uid?, ctx?): cleanroot su -c … → rootd socket

cleanroot (C, GPL-3.0; MIT timer внутри или вызывает timer)
  ├─ стартует из ADB-shell (uid 2000)
  ├─ выполняет timer primitive → uid 0 + permissive, паркует primitive
  ├─ создаёт /data/local/tmp/tiramisu_rootd.sock (0600, owner root) 
  ├─ daemon: принимает команды (length-prefixed: uid, ctx, timeout, argv),
  │   форкает child, применяет setuid/caps, dup2 stdout/stderr, отдаёт exit/поток
  ├─ su-режим: su [-Z ctx] [uid] -c 'cmd' → socket; + простой su <uid>
  └─ guard: следит за демоном/симлинком su, перезапускает только по явной команде

app Tweaks.kt/root flow: rootShell → cleanroot su; убрать rb_su/ensureWide
```

### Протокол rootd (минимальный)

- Unix domain socket `/data/local/tmp/tiramisu_rootd.sock`, SOCK_STREAM.
- Клиент: `cleanroot su [-Z <ctx>] [uid] -c <cmd>` (или `--json`).
- Сервер проверяет `SO_PEERCRED`: разрешены только uid 2000 (ADB shell) и
  10054 (Tiramisu) (и root); иначе `EACCES`.
- Запрос: длина + JSON/бинарный заголовок `{cmd, uid, ctx, timeout_ms}`;
  ответ: поток stdout/stderr + exit code (или один JSON + base64 для
  коротких команд; лучше — поток, как у su).
- Демон не наследует лишние fd (закрывать 3..); fork+exec child, не держать
  zombie; timeout → kill process group; logging в `/data/local/tmp/tiramisu-root.log`.
- Root-процесс **не должен** делать `pivot_root`/трогать `/system` без нужды.

### Root / caps

- `timer_clean_488.c` после primitive даёт uid 0; проверить `CapEff/CapBnd`
  на 488 (у rootbeer обычный su был `CapBnd=0xc0`; wide — только fallback).
- В clean-room можно сразу запускать rootd с полученными caps (без
  rootbeer-фолбэка): проверить, какие операции нужны (iptables, mount,
  chmod LED) и выдать их демону явным набором; в приложении заменить
  `rb_su`-фолбэк на `cleanroot wide -c` либо на обычный rootd-вызов, если
  caps хватает.
- Если primitive не даёт нужных caps — изучить, как их получает rootbeer
  (поведенчески), и реализовать легально (setcap/capset в своём демоне).

## Milestones

- **M0. Spec/протокол (начато)** — этот документ, threat model, интерфейсы
  (см. таблицу), критерии приёмки.
- **M1. PoC rootd на шлеме**: `timer_clean_488.c` собирается и даёт root;
  `cleanroot verify`; демон на Unix-сокете; `su -c id` возвращает uid=0;
  uid-switch `su 10105 -c id`; timeout/peercred. Без rootbeer.
- **M2. Интеграция в app**: `CleanRoot.kt`; заменить `Rootbeer488` на
  `CleanRoot`; `Tweaks.rootShell` → `cleanroot su`/`wide`; убрать `rb_su`,
  `asuid`, `ensureWide`; логи; кнопка Root; BootRootService.
- **M3. Boot/guard**: auto-root по явному включению; health-check; откат;
  никаких crash-loop (3 быстрых падения → off); лог.
- **M4. Тесты/стабильность**: 15+ мин YouTube без авто-рута и с ручным
  root; проверка твиков; reboot; отсутствие `stub_zygote`/reboot-циклов;
  проверить, что именно root-стек был причиной сбоев.
- **M5. Релиз `v0.4.0-clean`**: GPL-3.0, notices (MIT timer, Apache adb,
  GPL Lightning; без rootbeer), wrapper, подпись, SHA, чистая история.

## Первые практические шаги (M1)

1. Скопировать MIT `timer_clean_488.c` в `cleanroom/timer/` (с SPDX/credit)
   и собрать NDK clang'ом: `aarch64-linux-android34-clang -static -O2 -Wall
   -pthread -DTARGET_EUREKA -o timer timer_clean_488.c`; проверить `verify`
   на шлеме (root только на тестовом).
2. Написать `cleanroot` C-скелет: запуск timer в `shell`-режиме / встроенный
   primitive; после uid=0 — Unix-сокет; команда `id`, `echo`, exit; peercred.
3. Проверить caps (`grep Cap /proc/self/status`), `su`-совместимый вызов.
4. Только после PoC — менять Kotlin-интеграцию.

## Почему это лучше/хуже rootbeer

- **Лучше:** своя лицензия (GPL-3.0) + MIT primitive; можно публиковать
  полностью; контроль над протоколом/безопасностью; проще, чем rootbeer
  (без Magisk-политик/широкого fallback, если хватит caps).
- **Хуже:** нужно заново отладить стабильность (rootbeer уже обкатан под
  488; но и он давал `stub_zygote`/reboot); неизвестно, даст ли primitive
  нужные caps без `rb_su`; время — дни, не часы.

## Статус

- Гибрид `v0.3.0-488-ui` готов (без rootbeer-пакета, root — только с
  пользовательским паком).
- Запрос разрешения Rootbeer — только приватный DM (не public Discord);
  текст/предупреждения — в `ROOTBEER-PERMISSION-REQUEST.md`; не блокирует
  публикацию гибрида.
- **M1 — ПРОЙДЕН (27.12.2026)**:
  - NDK 27.0.12077973 установлен; `timer` собран из MIT
    `timer_clean_488.c` (2 265 520 байт); `timer verify` на шлеме:
    `uid=0(root)`, SELinux `enforce now=0` (permissive).
  - `cleanroot.c` (2 240 488 байт) собран; `timer caps run
    start-rootd.sh` поднимает `rootd` (uid 0, `CapEff=ffffff8889ae7fe4`).
  - `cleanroot status` → uid 0; `su -c id` → root; `su 10105 -c id` → uid
    10105; `su -Z u:r:priv_app:s0:c512,c768 10063 -c id` → uid 10063,
    context `u:r:priv_app:s0:c512,c768`.
  - timeout: `--timeout 2` при `sleep 10` → exit 124 за 2 c; iptables
    (list) работает; root-запись в tmp работает. Rootbeer-файлы/процессы не
    использовались.
  - Каталог `/data/local/tmp/cleanroom-root` должен быть 0777 (root без
    DAC-override иначе не создаст сокет); сокет 0666 + `SO_PEERCRED`
    whitelist (0/2000/10054).
- **M2 — ПРОЙДЕН (27.12.2026)**: `CleanRoot.kt`; `Rootbeer488.kt` удалён;
  `Tweaks`/`OculusPrefs`/`ModernTweaks`/`Runner`/`BootRootService` переведены
  на cleanroot; `timer`/`cleanroot` в `assets/cleanroom`; `su`-шим
  `/data/local/tmp/su`; rootd динамически определяет UID приложения
  (`app=10232` после переустановки) для `SO_PEERCRED`.
  End-to-end проверено после reboot без root: приложение само подняло
  cleanroot; `su -c id` → uid 0; `Tweaks.rootShell` выполнил команду.
  APK `0.4.0-clean` (code 5), SHA-256 `1073ca12…bdf3d`; детали —
  `cleanroom-root/M2-RESULTS.md`.
- **M3 — ПРОЙДЕН (27.12.2026)**: строгий gate прошивки (eureka + build
  `52433670048800520` + kernel `5.10.246-gd018cc32fc4f`); правило Rootbeer —
  REFUSED при живом `timer`/`cleanroot`, одна попытка на boot (boot_id
  marker), parked timer не убиваем; офлайн-проверка (Wi-Fi off) и
  root-on-boot (BootRootService, Wi-Fi off, без закрытия USB-alert).
  APK `0.4.1-clean-m3` (code 6), SHA-256 `a78af952…e127`; детали —
  `cleanroom-root/M3-RESULTS.md`.
- **M4 — ЧАСТИЧНО (27.12.2026)**: исправлен deadlock вложенного `su 1000`
  (rootd теперь fork-worker на соединение); rainbow LED проверен (on/off);
  iptables/Kill Switch работает на boot с NET_RAW, но **не работает на boot
  без NET_RAW** (caps timer меняются от boot; `ip`/NET_ADMIN работает).
  Осталось: rootd-netlink firewall/ip-fallback; No Meta/Navigator/Guardian/
  OTA/watchdog; YouTube 15+ мин; reboot-циклы; финальный `v0.4.2-clean`.
  Детали — `cleanroom-root/M4-RESULTS.md`; APK `0.4.2-clean-m4`
  (code 7), SHA-256 `9aab08a0…3cc9`.
