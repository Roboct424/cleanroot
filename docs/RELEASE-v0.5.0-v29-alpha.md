# Tiramisu 488 v0.5.0-488+v29-alpha — ALPHA (9 сборок v2.9)

**488 — проверен; 9 сборок v2.9 (526…) — ALPHA / symbol-verified, на
устройстве НЕ проверялись.** Виртуалки/эмулятор не воспроизводят Quest
kernel/BTF/tracefs; для валидации нужен реальный Quest 3 на одной из 526.

- APK: `Tiramisu488-v0.5.0-488+v29-alpha.apk` — 10 493 264 байт,
  `0.5.0-488+v29-alpha`, versionCode 14.
- SHA-256: `76cd4f49dcacccffaf8395a22d4b44f8a991624fcdab9a800b33ede5a8fdb010`
- `timer_v29` SHA-256 `b88bc9a9…f060`; 488 `timer` `95903f33…`.

## ALPHA: 9 сборок v2.9

- g74b2 `5.10.252-g74b2e12baa96`: `52641960013400520`, `182`, `200`, `215`,
  `265`, `280`, `306`, `316` (8 сборок);
- g069 `5.10.252-g069503b55c4a`: `52641960034500520`.

Один ассет `timer_v29`; адреса/структуры — `docs/V29-PORT.md`; plant на 526 не
запускался. Статус — alpha; не заявлять как проверенную поддержку.

## Гейт и тесты

`gradlew testDebugUnitTest` (`CleanRootProfileTest`, 5 тестов, BUILD SUCCESSFUL):
- 488 → `timer`; все 9 v29-сборок → `timer_v29` (g74b2 8 + g069 1);
- несовпадающие пары kernel/build, panther, публичные g6deb/g5f77
  (531…/418…) → отказ;
- bypass по умолчанию OFF; при bypass неизвестный kernel → dev-профиль,
  override `timer`/`timer_v29`/`auto`, известная пара важнее override;
- ассеты обоих профилей существуют.

На шлеме 488: alpha установлена → reboot → force_root → заstage'ился `timer`
(SHA 488), root uid 0 (timer 7094/cleanroot 7095).

## Experimental (dev) — Settings → About

- **Bypass firmware gate** (`allow_unsupported_root`, default false).
- **Dev timer override** (`dev_timer_asset`: auto → timer → timer_v29):
  вручную применяет выбранный скрипт в обход gate для портинга.
- Предупреждение: неверный профиль может упасть в panic; откат — reboot.
  Bypass включать только разработчику на тестовом шлеме.

## Покрытие

488 (stable) + 9×526 (alpha) = **10 целей**. Не покрыты: публичные
g6deb/g5f77 531…, Quest 3S/2/Pro, прочие сборки — это **не** «все прошивки до
Rootbeer». Rootbeer сейчас поддерживает Dec-сборку Quest 3 `53145330037100520`
и Quest 3S `4183210021300610`; наш уникальный вклад — 9 сборок 526…, которых
у Rootbeer нет.

Push не выполнялся (нет `gh`/токена).
