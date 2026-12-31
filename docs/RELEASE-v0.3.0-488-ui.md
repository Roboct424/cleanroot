# Tiramisu 488 v0.3.0-488-ui — release notes (public hybrid)

Первый **публичный гибрид/UI** релиз Tiramisu 488. Только **Quest 3 (`eureka`)**,
build `52433670048800520`, kernel `5.10.246-gd018cc32fc4f`.

> **rootbeer-пакет НЕ входит** в этот APK/репозиторий: у его скриптов и
> бинарников нет явной лицензии. Пользователь ставит пак в `/data/local/tmp`
> сам (см. README) или собирает `timer` из MIT `third_party/timer_clean_488.c`.
> Полный приватный `v0.3.0-488` с паком не публикуется до письменного
> разрешения авторов Rootbeer.

## Артефакты

- `Tiramisu488-v0.3.0-488-ui-release.apk` — подписанный release-APK
  (package `tir.am.isu`, versionName `0.3.0-488-ui`, versionCode 4).
- SHA-256 APK: `f8297e658ce82620c5aa5fa9041a305b08c2d9b215e749bca38611803bb45354`
- Сертификат: `CN=Tiramisu 488, OU=Release, O=Tiramisu 488`;
  SHA-256 `021b4a110d2514c885c5aa3c4d148541c4dd8e2bd69da0fb10ea21b64d88a08e`.
- Исходники: публичный репозиторий, тег `v0.3.0-488-ui`.

## Что внутри

- UI/твики/root-менеджер: 21 твик (18 переключателей + 3 действия),
  Old/New Navigator, автоприменение, Log с вкладками, Lightning Launcher+ 10.0.1,
  rescue-входы (кликабельное уведомление, `tiramisu://open`, Settings → Apps →
  Open, авто-открытие после обновления).
- **Гибридный root**: `Rootbeer488` больше не досыпает `assets/rootbeer`;
  при наличии пользовательского пака в `/data/local/tmp` запускает
  `auto488.sh` как раньше. Без пака выводит
  `rootbeer pack not found in /data/local/tmp` и ничего не делает.
- `assets/rootbeer`, `entitlement.db`, `rootbeer_payload_result` отсутствуют;
  сборка проверяет это (`verifyPublicAssets`, `verifyReleaseApk`).
- Release-подпись через untracked `keystore.properties`; Gradle wrapper 8.7;
  `LICENSE` GPL-3.0; `THIRD-PARTY-NOTICES.md`; `third_party/timer_clean_488.c`
  (MIT); `docs/RECOVERY.md`; подтверждающие диалоги для опасных твиков;
  безопасные дефолты (`root_on_boot`, `ota_enabled`, `watchdog_enabled`,
  `no_meta`, `guardian`, `protect_persist` — выключены).
- PII вычищена; публичная история — новый root-коммит (старые коммиты с
  rootbeer-бинарниками в историю не входят).

## Установка

```bash
adb -s "$SERIAL" install -r Tiramisu488-v0.3.0-488-ui-release.apk
```

Перед root положите rootbeer-пак в `/data/local/tmp` (README, «Первый запуск
и root»). Без пака приложение работает как UI/твик-менеджер; root-кнопка
сообщит об отсутствии пака.

Проверка:

```bash
apksigner verify --print-certs Tiramisu488-v0.3.0-488-ui-release.apk
sha256sum -c Tiramisu488-v0.3.0-488-ui-release.apk.sha256
```

## Известные ограничения

- Root только до перезагрузки; OTA/обновление прошивки его убирает.
  Root-on-boot — экспериментальный (по умолчанию выключен); возможен
  crash-loop (защита: 3 быстрых падения отключают авто-root).
- На тестовом шлеме с авто-рутом наблюдались падения `stub_zygote`/
  system_server и YouTube VR (32-bit ART GC). Контрольный тест: **15 минут
  YouTube VR без авто-рута — стабильно**, закрытие без краша/перезагрузки.
  Rootbeer/guard — вероятный источник части сбоев; для стабильности
  включайте root вручную.
- Официальная Navigator Library требует Wi-Fi (облачный каталог Meta); без
  сети — 4 системных тайла. Не блокируйте сеть OCMS/Store.
- Protect Persist, Guardian, Kill Switch и часть твиков не проверены
  end-to-end — **experimental**.
- rootbeer-пакет пользователь берёт у авторов; условия — на их усмотрение.
  permissive SELinux, `rb_daemon` для ADB-shell, `/data/local/tmp` chmod 777,
  ADB TCP 5555 — только тестовый шлем.

## Кредиты

CVE-2026-98260 / woshigenm и Rootbeer group; ggman9191/tiramisu;
threethan/LightningLauncher (GPL-3.0); AOSP adb (Apache-2.0); участники
сообщества. Полный список и ссылки — в `THIRD-PARTY-NOTICES.md`.
