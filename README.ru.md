# Cleanroot 2 — clean-room root для Meta Quest 3 / 3S

Новый лицензионно-чистый репозиторий проекта. Старый
`Roboct424/cleanroot` архивирован/приватный; его история, теги и релизы здесь
не используются. Английский README: [README.md](README.md).

## Что нового

- **Clean-room UAR** (CVE-2026-143466, `cleanroom/capfix_clean.c`,
  GPL-3.0-or-later) — детерминированные полные caps на 488.
- **Root apps allowlist** по имени пакета: trusted `uid 0`, `2000`, UID
  Cleanroot — как раньше; allowed apps — только `uid=0`, без `-Z`; остальным
  явный `root access denied` (exit 13).
- Экран **Root apps**: две колонки (контролы слева, список на всю высоту
  справа), поиск, «User apps only», фильтры **All / No access / With access**,
  Switch, **Revoke all** с подтверждением, shared-UID предупреждение.
- **Логотип C2** (Constantia, карамель + мягкий teal).
- Удалены: `engine/`, весь `tiramisu-rs/`, 9 upstream tools, upstream
  `rainbow.sh` (в v0.9.1 заменён нашей clean-room реализацией), `proguard-rules.pro`, Q2/SukiSU/frida ветки
  (`Q2Root.kt`, legacy Runner).

## Поддерживаемые сборки

| Build | Устройство | Ядро | Статус |
|---|---|---|---|
| `52433670048800520` | Quest 3 `eureka` | `5.10.246-gd018cc32fc4f` | **Verified** |
| 15 других profiles (9× `526…`, 3× `531…`, 3× `418…`) | Quest 3 / 3S | 5.10.252 | **Symbol-verified only** — testers; может перезагрузить шлем |

Quest 2 / Pro и старые `tir.am.isu` сборки не поддерживаются. Root
per-boot; сделайте backup/keep spare headset. Обновление 488 → 526
необратимо (anti-rollback).

## Установка

Release:
https://github.com/Roboct424/cleanroot/releases/tag/v0.9.1-cleanroot2-alpha

- APK: `Cleanroot2-v0.9.1-cleanroot2-alpha.apk` — 13 576 040 байт,
  SHA-256 `197845db051775b2bcbd4e7a186d50c4b3a7c3dcd1dc95a6490a239dfc41847e`.
- Package `dev.roboct.cleanroot` (прежний; настройки/ADB-ключ сохраняются при
  обновлении с v0.8.x, ключ подписи тот же).
- `adb install -r Cleanroot2-v0.9.1-cleanroot2-alpha.apk`, открыть Cleanroot,
  нажать **Root**. Root per-boot.

## Root apps

`/data/local/tmp/cleanroom-root/allowed_packages` — `root:root 0644`, по
имени пакета; CLI: `cleanroot policy list|allow <pkg>|deny <pkg>|clear`,
`cleanroot status`. Команды изменения — только euid 0; имена валидируются,
шелл не используется; запись атомарная. Пакеты резолвятся из
`/data/system/packages.list` (user 0, UID 10000–99999); shared UID даёт
весь UID; переустановка со сменой UID сохраняет доступ по имени. Rootd при
старте удаляет non-root/symlink policy и создаёт пустой root-owned файл
(fail closed); каталог sticky `1777`; `[req]` логирует только `cmd_len`.
**Revoke all** очищает allowlist после подтверждения; уже запущенный
root-процесс не убивается. Начальный запуск Cleanroot через ADB/timer всё
ещё нужен.

## Лицензии

Репозиторий — GPL-3.0 (`LICENSE`); свои C-компоненты — GPL-3.0-or-later.
В APK/репо: timers (MIT, Rootbeer/Pisces-Lantern), Lightning Launcher
(GPL-3.0), resetprop (GPL-3.0), `libadb.so` (Apache-2.0 — официальный static
adb из `android-sdk-tools` 34.0.3, pin tag/commit/asset SHA —
`LICENSES/Apache-2.0.txt` + `LICENSES/Apache-2.0-NOTICE.txt`),
AndroidX/Compose/Kotlin/Coil/Gradle (Apache-2.0); `rainbow.sh` v0.9.1 —
наш clean-room скрипт. Подробно: `THIRD-PARTY-NOTICES.md`, `PROVENANCE.md`,
`NOTICE`. Hash-аудит против `ggman9191/tiramisu` @ `dbe7a07`: **0
совпадений**. Unlicensed engine/tiramisu-rs/rootbeer в дереве и APK
отсутствуют.

## Проверка

`./gradlew assembleRelease`, `./gradlew testReleaseUnitTest`;
`verifyCleanrootAsset` (SHA-256 rootd), `verifyReleaseApk` (нет запрещённых
записей); `capfix_488 --selftest` 11/11. Устройство 488: установка, root,
пять caps `000001ffffffffff`, handoff; 20 свежих загрузок — в release note.

Только 488 проверен на устройстве; остальные 15 — symbol-only. Не публикуйте
серийники/аккаунты/неотредактированные скриншоты.
