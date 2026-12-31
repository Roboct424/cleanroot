# Tiramisu 488 v0.6.1-488+v29+public-alpha — ALPHA (16 целей, +g3da 2250)

**488 — проверен; все остальные 15 целей — ALPHA / symbol-verified, на
устройстве не проверялись.**

- APK: `Tiramisu488-v0.6.1-488+v29+public-alpha.apk` — 12 372 873 байт,
  `0.6.1-488+v29+public-alpha`, versionCode 16.
- SHA-256: `071370b694426950fd03a5b98d69a55d7c69024a280c0fcf4cd1fcfb398d769b`
- 6 JUnit-тестов гейта (`CleanRootProfileTest`) — BUILD SUCCESSFUL.

## Что нового: Quest 3S 2250

- **`4183210024500610` / `5.10.252-g3da587732ff5`** → `timer_public_3s`.
- `timer_public_3s` пересобран из MIT `Pisces-Lantern/timer_clean.c` (Rootbeer):
  timer-цепочка для g6deb/g5f77 **+ reuseport-цепочка CVE-2026-52910** для
  g3da (2250 патчит CVE-2026-98260). Размер 2 293 376 байт, SHA-256
  `14e70058e258be936c17f3f889e17e54ba54551b357b6abda15d0eefd10f311b`.
- eureka `timer_public` пересобран из того же исходника: 2 265 856 байт,
  SHA `bba04a13769489f77eb623e7190a7a4788b057448bd56c3981a73fad6aceb77c`.

## Покрытие: 16 целей

| Профиль | Устройство | Builds | Kernel | Asset |
|---|---|---|---|---|
| 488 (stable) | Quest 3 | `52433670048800520` | `5.10.246-gd018cc32fc4f` | `timer` |
| v29 alpha | Quest 3 | 9× `526419600134..31600520` + `52641960034500520` | `g74b2e12baa96` / `g069503b55c4a` | `timer_v29` |
| public Q3 alpha | Quest 3 | `53145330026600520`, `53145330033300520`, `53145330037100520` | `g6deb404545b9` / `g5f77d6a0d7d3` | `timer_public` |
| public Q3S alpha | Quest 3S | `4183210021300610`, `4183210012200610` | `g6deb` / `g5f77` | `timer_public_3s` |
| public Q3S 2250 alpha | Quest 3S | `4183210024500610` | `g3da587732ff5` | `timer_public_3s` |

Все три публичных kernel Rootbeer теперь покрыты (g6deb/g5f77/g3da).
Патченные `53145330034700520` / `4183210022500610` не поддерживаются (как и
Rootbeer); Quest 2/Pro — отдельные движки (Kugel/Mochi/DirtyFrag), не покрыты.

Tests: 488; 9×v29; Q3 3 builds; Q3S 2130/1220; g3da 2450; patched 347/2250 →
отказ; g3da/eureka → отказ; panther-488 → отказ; bypass/override; assets.

## Прозрачность и атрибуция

- В APK v0.6.1 **нет Rootbeer-скриптов/бинарников**: 18 assets, из Rootbeer-
  производного — только MIT-таймеры, собранные из `third_party/timer_clean*.c`.
  Таймер — **не clean-room**: MIT-код Jammantech / Rootbeer group с
  задокументированными изменениями; origin-снимки и diff'ы —
  `third_party/{origin,diffs}`, разбор — `THIRD-PARTY-NOTICES.md`.
  Clean-room — это наш `cleanroot` (GPL).
- История: `v0.3.0-488-ui` содержал только раннер `Rootbeer488.kt` (без
  rootbeer-файлов в теге/публичных объектах); с `v0.4.0-clean-m2` удалён;
  старые приватные full-сборки с pack — не часть v0.6.1. Претензии — с точным
  файлом/коммитом; исправим/удалим.
- Проверка сборки: SHA-256 APK `071370b6…769b`, сертификат
  `021b4a110d2514c885c5aa3c4d148541c4dd8e2bd69da0fb10ea21b64d88a08e`;
  permissions и network/telemetry факты — в README, раздел «Verify the build».
