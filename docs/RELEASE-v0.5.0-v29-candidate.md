# Tiramisu 488 v0.5.0-488+v29 — CANDIDATE (9 сборок v2.9)

**Статус: 488 — проверен; v2.9/526 — symbol-verified candidate, на устройстве
НЕ проверялся.** Не заявлять покрытие 526 до реального plant.

- APK: `Tiramisu488-v0.5.0-488+v29-candidate.apk` — 10 490 488 байт,
  `0.5.0-488+v29`, versionCode 13.
- SHA-256 APK: `7b7230a3d849964d3a140061cd5221e284cbad6c534170be588075d23c89696a`
- `timer_v29` (asset): 2 265 712 байт, SHA-256
  `b88bc9a94cf532be784044268b854cd8236869889fc59a1f5de2b4c20d4ef060`.
- `timer` (488, без изменений): SHA-256 `95903f33…79a2`.

## Профиль v29

Один `timer_v29` (из `third_party/timer_clean_v29.c`) покрывает:
- **g74b2** `5.10.252-g74b2e12baa96`: 8 сборок — `52641960013400520`,
  `52641960018200520`, `52641960020000520`, `52641960021500520`,
  `52641960026500520`, `52641960028000520`, `52641960030600520`,
  `52641960031600520`;
- **g069** `5.10.252-g069503b55c4a`: `52641960034500520`.

Адреса: `LINK_TIMER_SITE=0xffffffc0082bad20`,
`LINK_SELINUX_STATE=0xffffffc00a953198`,
`LINK_PERF_PARANOID=0xffffffc00a6fa208`. Структуры/BTF и адреса — по
публичным OTA (`docs/V29-PORT.md`); логика эксплойта не менялась; build-gate
в timer принимает любой build при совпадении kernel.

## Приложение

- `CleanRoot.PROFILES`: 488 + v29; `profileFor(kernel, device, build)` —
  eureka + точная пара kernel/build; выбор asset `timer`/`timer_v29`.
- Runner/BootRootService логируют профиль; ошибка gate перечисляет
  поддерживаемые цели.
- 488-регрессия: candidate установлен → reboot → force_root → stage'ится
  `timer` (SHA 488), root uid 0 (timer 7293/7294); v29 asset не тронут.

## Что нужно для статуса «поддерживается»

1. Реальный Quest 3 на одной из 9 сборок 526… (не 488-шлем; OTA на 526
   необратим — anti-rollback).
2. `timer ids` (tracefs/event-id/base), затем полный
   `timer caps run /data/local/tmp/cleanroom-root/start-rootd.sh`; проверить
   KASLR/слайд, plant, rootd, su; затем остальные твики.
3. Только после успеха — убрать «candidate» и добавить сборки в README как
   проверенные.

## Ограничения

- 488-шлем на 526 не проверить; второго шлема нет.
- Неподдерживаемые: Quest 3S/2/Pro, публичные g6deb/g5f77 5.10.252,
  любые иные build/kernel.
- Push не выполнялся (нет `gh`/токена).
