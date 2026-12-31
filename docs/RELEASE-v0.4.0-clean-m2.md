# Tiramisu 488 v0.4.0-clean (M2) — release notes

Тестовая clean-room сборка для **Quest 3 (`eureka`), build `52433670048800520`,
kernel `5.10.246-gd018cc32fc4f`**. Rootbeer-пакет **не нужен** и не входит.

## Артефакты

- APK: `Tiramisu488-v0.4.0-clean-m2-release.apk` — 9 309 730 байт,
  package `tir.am.isu`, versionName `0.4.0-clean`, versionCode 5.
- SHA-256 APK: `1073ca12f79c54b93b13062bf5ec16a076ae9f86b0e333c5a33439e5575bdf3d`
- Сертификат: `CN=Tiramisu 488, OU=Release, O=Tiramisu 488`;
  SHA-256 `021b4a110d2514c885c5aa3c4d148541c4dd8e2bd69da0fb10ea21b64d88a08e`.
- Исходники: `main`, тег `v0.4.0-clean-m2`; cleanroot-исходник —
  `cleanroom-root/src/cleanroot.c` (копия `cleanroom/cleanroot.c`).

## Что нового в M2

- **Свой root-слой вместо rootbeer**:
  - `timer` — сборка из MIT `third_party/timer_clean_488.c` (NDK 27;
    `assets/cleanroom/timer`, SHA-256 `95903f33…79a2`);
  - `cleanroot` — наш GPL-3.0 rootd/su (`assets/cleanroom/cleanroot`,
    SHA-256 `fd29f773…f321`): Unix-сокет, `SO_PEERCRED` whitelist
    (root, shell, UID приложения — определяется динамически), `su` с uid/`-Z`,
    timeout, лог;
  - `CleanRoot.kt` stage'ит и запускает `timer caps run start-rootd.sh`;
    `/data/local/tmp/su` — копия cleanroot в su-режиме.
- **Удалён `Rootbeer488.kt`**; `Rootbeer488`, `rb_su`, `asuid`, `guard.sh`,
  `ensureWide`/`startGuard` (теперь no-op), `auto488`/`session.sh` больше не
  используются. `Tweaks.rootShell`, `OculusPrefs`, `ModernTweaks`, `Runner`,
  `BootRootService` переведены на cleanroot.
- `assets/rootbeer`, `entitlement*`, `rootbeer_payload_result` отсутствуют.
- Лог приложения: добавлены tail'ы `cleanroom-root/rootd.log` и
  `cleanroom-root/launch.log`.

## Проверено на шлеме

- M1: `timer verify` → uid=0, SELinux permissive; rootd uid 0 с
  `CapEff=ffffff8889ae7fe4`; `su -c id` → uid 0; `su 10105 -c id` → uid
  10105; `su -Z u:r:priv_app:s0:c512,c768 10063 -c id` → uid 10063 +
  контекст; timeout 2 c → exit 124; iptables работает.
- M2: после reboot (root отсутствует) приложение само подняло cleanroot:
  `clean-root 488 selected` → `clean root live (uid=0)`; rootd принял
  peer=10232 (UID приложения), `Tweaks.rootShell` выполнил команду.
  Чистая установка требует авторизованного ADB (`localhost:5555`); см.
  README «Первый запуск и root».

## Известные ограничения / что дальше

- **M3** (root-on-boot, health-check/watchdog, откат) и **M4** (полный прогон
  твиков, стабильность YouTube/reboot) ещё не завершены — это M2-снапшот.
- Первичный root требует локального ADB (`localhost:5555`) + авторизованного
  ключа приложения. Без ADB кнопка Root завершится `headset adb not connected`.
- Root живёт до перезагрузки; OTA/обновление прошивки его убирает.
  Root on Boot по умолчанию выключен.
- `Tweaks`-команды, завязанные на конкретные uid/контексты (`-Z`), проверены
  через cleanroot вручную (uid 10063/10105/1000); полный прогон всех твиков —
  M4.
- В логе после root возможен `FAIL` у составной команды `pm grant …;
  setprop persist.adb.tcp.port 5555` (ненулевой exit из-за setprop); root при
  этом работает. Это не ошибка cleanroot-доступа.
- Rootbeer-пакет не входит; полный приватный `v0.3.0-488` не публикуется.
  Гибрид `v0.3.0-488-ui` остаётся предыдущим публичным тегом.

## Установка

```bash
adb -s "$SERIAL" install -r Tiramisu488-v0.4.0-clean-m2-release.apk
```

Перед применением release-APK другого ключа старую сборку нужно удалить
(это тестовая установка, данные приложения будут сброшены).
