# cleanroot protocol — M1 draft

Цель: минимальный собственный root-слой без кода rootbeer.

## Компоненты

- `timer` — собранный из MIT `third_party/timer_clean_488.c` (target 488).
  Запуск: `timer caps run '<cmd>'` (или `timer run '<cmd>'`) из ADB-shell;
  primitive даёт uid 0 (+caps) и permissive, затем выполняет `<cmd>`.
- `rootd` — наш демон (C, GPL-3.0), запускается как `<cmd>` через timer:
  `timer caps run '/data/local/tmp/cleanroot/rootd --daemon'`.
  После старта rootd остаётся жить, primitive-процесс паркуется/ждёт.
- `cleanroot` — CLI/клиент:
  - `cleanroot root` — запустить timer → rootd (через ADB/local), ждать сокет;
  - `cleanroot status` — жив ли rootd/сокет, uid;
  - `cleanroot su [-Z ctx] [uid] -c <cmd>` — выполнить команду через rootd;
  - `cleanroot wide -c <cmd>` — команда с расширенными caps (если нужно).

## Сокет

- `/data/local/tmp/cleanroot/rootd.sock`, SOCK_STREAM, владелец root, 0600.
- `SO_PEERCRED`: разрешить uid 2000 (ADB shell), 10054 (Tiramisu app), 0.
  Иначе — закрыть/`EACCES`.
- Кадр запроса (little-endian): `u32 magic=0x54524F4F ("TROO")`, `u16 version=1`,
  `u16 flags`, `u32 uid` (0xFFFFFFFF = не менять), `u16 ctx_len`, `u16 timeout_ms`,
  `u32 cmd_len`, `ctx`, `cmd` (UTF-8, NUL не обязателен).
- Ответ: поток `stdout`, затем `u32 exit_code`, `u32 stderr_len`, `stderr`
  (или проще: один кадр `exit`, `stdout_len`, `stdout`, `stderr_len`, `stderr`;
  для длинных команд — chunked). M1: один кадр до 1 МБ, timeout на стороне
  сервера (kill process group), клиент тоже ограничивает ожидание.
- Сервер: `fork()` → child: `setgroups(0,NULL)`, `setgid/setuid` (если uid
  задан; для `-Z` — `setexeccon`/`setcon` до exec), `execve("/system/bin/sh",
  ["sh","-c",cmd])`; pipe stdout/stderr; parent waitpid с timeout; закрывать
  все fd > 2; не наследовать сокет.
- Демон не должен делать `pivot_root`/менять `/system`; никаких скриптов из
  rootbeer.
- Лог: `/data/local/tmp/cleanroot/rootd.log` (или `auto` rotate).

## Безопасность

- Никаких `chmod 777 /data/local/tmp` без нужды; каталог `cleanroot/` 0700 root.
- `SO_PEERCRED`, whitelist UID; команды не логировать целиком (секреты).
- Запрет произвольного uid/ctx клиентам, кроме разрешённых (app/ADB shell).
- Watchdog: если rootd died — clean-root status=dead; не авто-перезапуск без
  явного действия пользователя (без crash-loop).
- Root-only до reboot; никаких постоянных изменений /system.

## Совместимость с UI (M2)

Нужно заменить в `Tweaks.kt`:
- `rootShell` → `cleanroot su -c`.
- `Tweaks.runAsRootChecked` → `cleanroot su` (exit code).
- `wide`-операции (iptables/mount/asuid) → `cleanroot wide` или rootd-операции.
- `OculusPrefs` `su -Z ... uid -c` → `cleanroot su -Z ... uid -c`.
- `Services` `ctl.restart zygote` → `cleanroot su -c`.
- `Rootbeer488` → `CleanRoot` (запуск timer/rootd; лог).

## M1 acceptance

1. `timer verify` на шлеме → uid=0, permissive (тест только на своём шлеме).
2. `timer caps run 'id'` → uid=0.
3. `rootd --daemon` слушает сокет; `cleanroot status` OK.
4. `cleanroot su -c id` → uid=0; `cleanroot su 10105 -c id` → uid=10105;
   `cleanroot su -Z u:r:priv_app:s0:c512,c768 10063 -c id` работает (или
   задокументированная замена).
5. timeout: `sleep 60` с timeout 2s → exit/timeout, процесс убит.
6. Нет rootbeer-файлов/процессов; reboot → root исчез; без crash-loop.

## Зависимости сборки

- Android NDK (API 34 clang), которого сейчас нет в `analysis/toolchain`.
  Установить: `sdkmanager "ndk;27.0.12077973"` (или r26+), затем:
  ```sh
  aarch64-linux-android34-clang -static -O2 -Wall -pthread \
      -DTARGET_EUREKA -o timer timer_clean_488.c
  ```
- C-компилятор для `rootd` — тот же NDK clang; сборка статическая.
