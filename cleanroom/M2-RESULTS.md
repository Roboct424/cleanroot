# cleanroot M2 — результаты (27.12.2026)

APK: `0.4.0-clean` (versionCode 5), 9 309 730 байт, SHA-256
`1073ca12f79c54b93b13062bf5ec16a076ae9f86b0e333c5a33439e5575bdf3d`.
Внутри: `assets/cleanroom/{timer,cleanroot,start-rootd.sh}`; `assets/rootbeer`,
`entitlement*`, PII — отсутствуют. Сертификат прежний release-ключ
`021b4a11…8a08e`.

## Что сделано

- `CleanRoot.kt`: stage/push `timer`+`cleanroot`+`start-rootd.sh` в
  `/data/local/tmp/cleanroom-root` (каталог 0777), копии cleanroot в
  `/data/local/tmp/su` и `.../su`, запуск
  `timer caps run /data/local/tmp/cleanroom-root/start-rootd.sh`, ожидание
  `/data/local/tmp/su -c id` → uid=0.
- Удалён `Rootbeer488.kt`; `Runner`/`BootRootService` используют `CleanRoot`.
- `Tweaks.rootShell`: `/data/local/tmp/su -c 'sh <cache script>'` → ADB fallback;
  `ensureWide()`/`startGuard()` — no-op (rootd уже wide).
- `OculusPrefs`: `su` → `/data/local/tmp/su`; `ModernTweaks`: убраны
  `asuid`-вызовы (pkill от root; chmod LED через `su 1000 -c`).
- `cleanroot.c`: su-режим по argv[0]; PATH в rootd-детях; динамический UID
  приложения (`stat("/data/data/tir.am.isu")`, fallback packages.list) в
  whitelist `SO_PEERCRED`.
- `TirLog`: tail'ы `cleanroom-root/rootd.log` и `launch.log`.

## Проверка на шлеме

1. M1 (повторно): `timer verify` → uid=0, permissive; `timer caps run` →
   rootd `CapEff=ffffff8889ae7fe4`; `su -c id` → uid 0; `su 10105 -c id` →
   uid 10105; `su -Z u:r:priv_app:s0:c512,c768 10063 -c id` → uid 10063 +
   context; timeout 2 c → exit 124; iptables OK.
2. Установка: старая сборка 0.2.0-488 (другой ключ) удалена после сохранения
   APK; новый 0.4.0-clean установлен.
3. **Чистый старт после reboot** (root отсутствует, `/data/local/tmp/su`
   удалён): после разблокировки шлема и запуска `--ez force_root true`
   приложение само:
   - заstage'ило `/data/local/tmp/su` (2 241 288 байт, 15:41) и
     `cleanroom-root/*`;
   - запустило `timer caps run start-rootd.sh`;
   - rootd: `allowed peer uids: 0, 2000, app=10232`;
     `peer=10232 ... cmd=sh /data/user/0/tir.am.isu/cache/cr_cmd_….sh` — принят;
   - `su -c id` → `uid=0(root)`;
   - лог app: `clean-root 488 selected` → `clean root live (uid=0)` →
     `ROOT VERIFIED` → apply done.
4. Наблюдение: `adb tcpip 5555` перезапускает adbd и может убить rootd
   (root теряется); для пользователя — не переключать ADB-режим при активном
   root. После чистой установки нужен авторизованный ключ приложения
   (`files/adbhome/.android/adbkey.pub` → `/data/misc/adb/adb_keys`) и TCP 5555.
5. В логе app `FAIL` у составной команды
   `pm grant …; setprop persist.adb.tcp.port 5555` — ненулевой exit (setprop);
   `rootShell` при этом выполнялся (rootd принял peer 10232). Разобрать в M3/M4.

## Не закрыто (M3/M4)

- Root-on-boot/guard/health-check и откат; авто-старт cleanroot не тестировался.
- Полный прогон 21 твика (особенно `-Z`/uid 1000/10063, rainbow, No Meta,
  iptables, Navigator) через cleanroot.
- Стабильность: YouTube 15+ мин с root/без root, reboot-циклы; в процессе
  тестов был один reboot (после серии запусков timer/adb tcpip) — причина не
  отделена от rootbeer-подобного primitive; watch.
- Убрать legacy-хвосты в docs/логах, финальный `v0.4.0-clean`.
