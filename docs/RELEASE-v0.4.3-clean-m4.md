# Tiramisu 488 v0.4.3-clean-m4 — release notes (M4 candidate)

**Только Quest 3 (`eureka`), build `52433670048800520`, kernel
`5.10.246-gd018cc32fc4f`.** Другие build/kernel/устройства не поддерживаются.

- APK: `Tiramisu488-v0.4.3-clean-m4-release.apk` — 9 312 842 байт,
  `0.4.3-clean-m4`, versionCode 8.
- SHA-256 APK: `f6afb06284e0638968f8f866334404598c4ef6b3e67a00e2970939031e9a9046`
- cleanroot: 2 241 808 байт, SHA-256 `19c6a370…3842`; timer: `95903f33…79a2`.
- Сертификат: `CN=Tiramisu 488, OU=Release, O=Tiramisu 488`; SHA-256
  `021b4a110d2514c885c5aa3c4d148541c4dd8e2bd69da0fb10ea21b64d88a08e`.

## Что нового

- **Kill Switch fallback (закрыт блокер NET_RAW):**
  - ON: `iptables -I OUTPUT -j REJECT`; если iptables не сработал/NET_RAW
    отсутствует → `ip route add blackhole default metric 1000` (`KS_ROUTE`).
  - OFF: `iptables -D OUTPUT -j REJECT`; `ip route del blackhole default
    metric 1000`; `true`.
  - Проверено на boot с NET_RAW: `KS_IPTABLES`, REJECT add/del rc=0.
    Fallback отдельно: `ip route add blackhole default metric 1000` rc=0,
    route отображается, del rc=0.
- **Простые твики через cleanroot:** captive portal off/on, panel limit
  12→3, forcePanelGeometry 1→0 — OK, значения возвращены.
- **Concurrent rootd** (из 0.4.2): fork-worker на соединение; исправлен
  deadlock вложенного `su 1000`; rainbow LED on/off проверен; `pkill` →
  `[r]ainbow.sh`/`[n]ometa.sh`.
- **M3-функции**: firmware gate (единственная цель), REFUSED при живом
  timer, одна попытка на boot, офлайн Wi-Fi off, root-on-boot без окна
  разрешения.
- **YouTube 15 минут** с активным cleanroot (Wi-Fi on, rootd/timer живы,
  reboot не было) — результат в `CLEANROOM-M4-RESULTS.md`.

## Не проверено / ограничения

- No Meta, Navigator (Old Dock), Guardian, OTA guard/watchdog, proximity,
  Protect Persist, USB Interceptor, Wireless ADB, Build Type, Home Installer,
  Cleanup — полный прогон ещё не делался.
- `adb tcpip`/adbd restart убивает rootd (root теряется); авто-рестарт
  намеренно отсутствует.
- Root-on-boot — один успешный офлайн-прогон.
- Push не выполнялся (нет `gh`/токена).

Это **M4 candidate**, а не финальный `v0.4.3-clean`: после прогона оставшихся
твиков и решения по найденным проблемам — финальный релиз.
