# cleanroot M1 — результаты (27.12.2026)

Шлем: Quest 3 eureka, build `52433670048800520`, kernel
`5.10.246-gd018cc32fc4f`. Тест — только свой тестовый шлем.

## Сборка

- NDK `27.0.12077973` установлен через sdkmanager.
- `build.ps1` → `out/timer` (2 265 520 байт, из MIT
  `tiramisu-488-public/third_party/timer_clean_488.c`) и `out/cleanroot`
  (2 240 488 байт, `src/cleanroot.c`).
- Шапка `timer`: target eureka/kernel 5.10.246/OS build 52433670048800520
  verified=1.

## Результаты на устройстве

| Проверка | Результат |
|---|---|
| `timer verify` | uid=0(root), euid=0, `selinux enforce now=0` (permissive) |
| `timer caps run start-rootd.sh` | rootd pid uid=0, `CapEff=ffffff8889ae7fe4` |
| сокет rootd | `/data/local/tmp/cleanroom-root/rootd.sock`, 0666, SO_PEERCRED |
| `cleanroot status` | uid=0(root) |
| `cleanroot su -c id` | uid=0(root) |
| `cleanroot su 10105 -c id` | uid=10105, gid=10105 |
| `cleanroot su -Z u:r:priv_app:s0:c512,c768 10063 -c id` | uid=10063, context `u:r:priv_app:s0:c512,c768` |
| `--timeout 2` + `sleep 10` | exit 124 за 2 c (процесс убит) |
| caps у root-ребёнка | `CapEff=ffffff8889ae7fe4`, `CapBnd=c0` |
| `iptables -L OUTPUT -n` через cleanroot | работает (широкие caps) |
| root-запись в `/data/local/tmp/cleanroom-root` | работает |

Rootbeer-файлы/процессы при этом не использовались: запуск только
`timer` (наша сборка MIT) + `cleanroot`/`start-rootd.sh`.

## Замечания

- Каталог `/data/local/tmp/cleanroom-root` нужно `chmod 777` перед первым
  запуском: rootd (uid 0) без CAP_DAC_OVERRIDE не создаст сокет в
  shell-owned 755 каталоге. Сам сокет 0666 + SO_PEERCRED whitelist
  (0/2000/10054). В M2 это надо делать в launcher до запуска timer.
- `timer caps run` принимает **одно слово** как команду (пробелы/аргументы
  теряются) — поэтому используется wrapper `start-rootd.sh`.
- Перезагрузка/отсутствие авто-старта (M1 acceptance п.6) ещё не проверялись
  отдельно; rootd сейчас запущен вручную и исчезнет при reboot.
- Rootd/cleanroot пока не в APK; это отдельные файлы в
  `/data/local/tmp/cleanroom-root`. M2 — интеграция в приложение.
