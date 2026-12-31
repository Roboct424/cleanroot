# cleanroom-root — M1 (started)

Собственный root-слой для Tiramisu 488 **без кода rootbeer**. Использует
только MIT `../tiramisu-488-public/third_party/timer_clean_488.c` и новый
GPL-3.0 код. План и milestones — `../CLEANROOM-PLAN.md`; протокол —
`PROTOCOL.md`.

## Текущий статус

- M0: план, границы clean-room, интерфейсы — готовы (`../CLEANROOM-PLAN.md`).
- **M1 — ПРОЙДЕН** (27.12.2026): NDK установлен; собраны `out/timer` и
  `out/cleanroot`; на шлеме подтверждены `timer verify` (uid 0, permissive),
  rootd на сокете, `su` для uid 0/10105/10063 с `-Z`, timeout (exit 124),
  полные caps у root-детей, iptables. Детали — `../CLEANROOM-PLAN.md`
  (раздел «Статус») и `../deliverables/CLEANROOM-M1-RESULTS.md`.
- Следующий шаг — **M2**: `CleanRoot.kt`, замена `Rootbeer488`/`rb_su`/
  `ensureWide`/`asuid` в приложении; затем M3 boot/guard.

## Почему не rootbeer

Rootbeer admin публично запретил обсуждение Tiramisu/Byte и обвиняет
Tiramisu в копировании (часть обвинений не проверена). Разрешение
маловероятно; кроме того, их glue/бинарники без лицензии. Clean-room — наш
путь к полностью GPL-совместимому публичному релизу `v0.4.0-clean`.
**Не копировать** rootbeer-код; поведение/интерфейсы — можно изучать.

## M1 acceptance (кратко)

См. `PROTOCOL.md`: `timer verify` → uid 0/permissive; `timer caps run id` →
uid 0; `rootd` на сокете; `cleanroot su -c id` → root; uid-switch/`-Z`;
timeout; без rootbeer-файлов; reboot снимает root; без crash-loop.
