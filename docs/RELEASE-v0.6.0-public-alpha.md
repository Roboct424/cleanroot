# Tiramisu 488 v0.6.0-488+v29+public-alpha — ALPHA (15 целей)
**488 — проверен; 9×v2.9 (526…) и public g6deb/g5f77 (531…/418…) — ALPHA /
symbol-verified, на устройстве не проверялись.**

- APK: `Tiramisu488-v0.6.0-488+v29+public-alpha.apk` — 12 362 765 байт,
  `0.6.0-488+v29+public-alpha`, versionCode 15.
- SHA-256: `1f06b3b31b67e8c87566d748cd0ba7aafa8a0080a0536399fe316fb5046b4be7`
- 6 JUnit-тестов гейта (`CleanRootProfileTest`) — BUILD SUCCESSFUL.
- 488-регрессия на шлеме: alpha установлена → reboot → force_root → 488
  `timer` (SHA `95903f33…`), root uid 0 (timer 7045/cleanroot 7046).

## Профили (всего 15 целей)

| Профиль | Устройство | Builds | Kernel | Asset |
|---|---|---|---|---|
| 488 (stable) | Quest 3 eureka | `52433670048800520` | `5.10.246-gd018cc32fc4f` | `timer` |
| v29 (alpha) | Quest 3 eureka | 8× g74b2: `526419600134/182/200/215/265/280/306/31600520`; g069: `52641960034500520` | `5.10.252-g74b2e12baa96` / `g069503b55c4a` | `timer_v29` |
| public Q3 (alpha) | Quest 3 eureka | `53145330026600520`, `53145330033300520`, `53145330037100520` | `5.10.252-g6deb404545b9` / `g5f77d6a0d7d3` | `timer_public` |
| public Q3S (alpha) | Quest 3S panther | `4183210021300610`, `4183210012200610` | те же g6deb/g5f77 | `timer_public_3s` |

Исключены: патченные `53145330034700520`, `4183210022500610`; g3da
`4183210024500610` (CVE-2026-52910, не timer). Quest 2/Pro не покрыты.

## Гейт и dev-настройки

- `CleanRoot.profileFor(kernel, device, build)` — точная тройка; `resolveProfile`
  — strict + bypass. Негативные пары/patched/g3da/panther-488 → отказ.
- Settings → About → **Experimental (dev)**:
  **Bypass firmware gate** (default off) + **Dev timer override**
  (auto → timer → timer_v29 → timer_public → timer_public_3s). Неверный
  профиль может уронить ядро; только для портинга; откат — reboot.
- Для 526/531/418 нужен реальный шлем (VM/эмулятор не воспроизводят Quest
  kernel/BTF/tracefs); 488→526 необратим (anti-rollback). Статус alpha.
