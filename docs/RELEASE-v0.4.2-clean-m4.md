# Tiramisu 488 v0.4.2-clean-m4 — release notes (M4 partial)

Только **Quest 3 (`eureka`), build `52433670048800520`, kernel
`5.10.246-gd018cc32fc4f`**. Другие build/kernel/устройства не поддерживаются.

- APK: `Tiramisu488-v0.4.2-clean-m4-release.apk` — 9 312 470 байт,
  `0.4.2-clean-m4`, versionCode 7.
- SHA-256 APK: `9aab08a00a265b7128df30e7a9d3485bec3a270cbfeaf8e2d039b3d4649d3cc9`
- cleanroot SHA-256: `19c6a37043713aab0b0c98d19189b4253335ace279fd9b41fa6dba3cf2083842`
  (2 241 808 байт); timer SHA-256 `95903f33…79a2`.
- Сертификат прежний: `CN=Tiramisu 488, OU=Release, O=Tiramisu 488`.

## M4 (частично)

- **Nested-su deadlock исправлен**: `rootd` теперь fork-ит worker на каждое
  соединение. Раньше `su -c 'sh script'` + вложенный `su 1000 -c …`
  (rainbow chmod, buildtype.sh) вешали accept-loop. После фикса:
  - Rainbow LED: `rainbow.sh --loop` pid 7504, LED chmod 666, off → процесса
    нет, LED 0. `pkill`-шаблоны → `[r]ainbow.sh` / `[n]ometa.sh`.
- **Kill Switch/iptables**: на boot с NET_RAW (`CapEff=ffffff882efdffe4`)
  `iptables -L` OK, `-I OUTPUT 1 -j REJECT` rc=0, `-D` rc=0.
  На boot без NET_RAW (`ffffff88d4ac9fe4`) — `Permission denied`;
  `ip` (NET_ADMIN) работает (`ip link set lo up`,
  `ip route add/del blackhole 203.0.113.0/24` rc=0).
  NET_RAW нельзя добавить при CapBnd=c0 → **Kill Switch зависит от caps boot;
  не закрыто** (нужен rootd-netlink firewall или ip-fallback).
- M3-функции (gate, REFUSED при живом timer, одна попытка на boot, офлайн,
  root-on-boot) воспроизведены; rootd/timer живы, `su -c id` = uid 0.

## Не проверено / блокеры финала

- No Meta, Navigator, Guardian, OTA/watchdog, proximity/captive/panel,
  Protect Persist, USB Interceptor, Wireless ADB, Build Type, Home Installer,
  Cleanup — полный прогон не делался.
- YouTube 15+ мин с root и reboot-циклы — не повторялись.
- `adb tcpip`/adbd restart убивает rootd; авто-рестарт намеренно отсутствует.
- Kill Switch на boot без NET_RAW — главный функциональный блокер.
- Root-on-boot: один успешный офлайн-прогон (M3).

Это **предрелизный M4-снапшот**, не финальный `v0.4.2-clean`. Push не
выполнялся (нет `gh`/токена).
