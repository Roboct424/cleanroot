# Changelog — Tiramisu 488

Публичная история версий. Внутренние расследования и device-specific детали
сюда не переносятся; технические подробности — в `docs/ARCHITECTURE.md`,
`docs/OPERATIONS.md`, `docs/SECURITY-BYPASSES.md`.

## 0.9.1-cleanroot2-alpha — 2026-12-31 (licensed adb + clean-room Rainbow)

- **libadb.so заменён** на официальный Apache-2.0 static aarch64 `adb` из
  `lzhiyong/android-sdk-tools` tag **34.0.3** (commit `a850415c…`, AOSP adb
  gitlink `3a50c1db…`, asset zip SHA `de81621c…`): 7 994 344 Б,
  SHA-256 `e568988a…93c4`, `Version 34.0.3-52433670048800520`.  Это pinned
  upstream CI-бинарник, **не self-build**; source/recipe/asset SHA
  закреплены, честно указано в NOTICE/release note.
- **Rainbow LED возвращён clean-room:** `assets/scripts/rainbow.sh` — свой
  24-шаговый RGB-цикл, свой stop-маркер, без upstream-текста; тумблер
  `rainbow_led` восстановлен.  На 488 проверено: значения brightness
  меняются, stop → `0 0 0`, процессов не остаётся.
- APK 13 576 040 Б, SHA-256
  `197845db051775b2bcbd4e7a186d50c4b3a7c3dcd1dc95a6490a239dfc41847e`,
  code 25, 90 entries/17 assets.  Hash-аудит vs upstream: **0 совпадений**.
- Проверено: сборка/JUnit/verify OK; установка code25, reboot, root 6 с,
  пять caps full, `capfix --selftest` 11/11; **20/20 свежих загрузок PASS**
  (root 26–32 с, все пять caps, `scratch=0`).

## 0.9.0-cleanroot2-alpha — 2026-12-31 (Cleanroot 2: licensing cleanup)

- **Новый чистый repo** `Roboct424/cleanroot`, один initial commit, без
  старой истории/тегов/релизов. Старый `cleanroot` архивируется/приватный.
- **Удалено:** `tiramisu-rs/` (10 upstream-файлов), 9 upstream tools,
  `rainbow.sh` + фича Rainbow LED, `proguard-rules.pro`, `Q2Root.kt`;
  Runner/BootRootService переписаны без engine/Q2/SukiSU/frida; удалён
  `engine/` (ещё в 0.8.3). `gradle.properties` переписан (не совпадает с
  upstream). Hash-аудит: совпадает только `libadb.so` (Apache-2.0).
- **Лицензии:** `LICENSES/Apache-2.0.txt`, `LICENSES/Apache-2.0-NOTICE.txt`,
  `NOTICE`, `PROVENANCE.md`; `THIRD-PARTY-NOTICES.md` переписан — только
  реально входящие: MIT timers, Lightning GPL-3.0, resetprop GPL-3.0,
  libadb Apache-2.0, AndroidX/Compose/Kotlin/Coil/Gradle.
- **Логотип C2** (Constantia, карамель+teal): все mipmap + splash.
- Root apps (allowlist, Revoke all, фильтры, две колонки) и clean-room UAR
  сохранены; `versionCode=24`, `versionName=0.9.0-cleanroot2-alpha`.
- APK `Cleanroot2-v0.9.0-cleanroot2-alpha.apk` — 12 189 785 Б, SHA-256
  `b09125d026804afc283212a0b41151bd9ef981649713ae2c233b9ee7c4d8fc8a`;
  rootd `3634343c…8ec0`, capfix `9801d4ea…`, timer `a96527de…`.
- Проверено: `assembleRelease` без engine/tiramisu-rs; `testReleaseUnitTest`
  OK; APK 89 entries/16 assets без запрещённых; 488 root/caps full;
  **20/20 свежих загрузок PASS** на build `8b389884…` (root 26–44 с, все
  пять полей, `scratch=0`); финальный `b09125d0…` (минус мёртвый
  Frida/SukiSU) установлен, root/caps и `capfix --selftest` 11/11 — OK.

## 0.8.5-cleanroot — 2026-12-31 (stable; Root apps UI fixes)

- **Стабильный релиз для 488** (новый package `dev.roboct.cleanroot`):
  clean-room UAR + allowlist + Root apps. `v0.4.6-clean` остаётся legacy
  stable для старого `tir.am.isu`; 15 других profiles — symbol-verified
  testers only (тот же APK).
- **Исправлен переключатель:** `policy allow` уже работал (rootd grant +
  запись в файле), но `RootAppsScreen` рисовал строки из исходного списка с
  `allowed=false`. Теперь строки строятся через
  `RootPolicy.withPolicy(apps, allowed)`; Switch отражает allowlist.
- **Новое:** кнопка **Revoke all** с подтверждением (`policy clear`);
  фильтры **All / No access / With access**; двухколоночный layout —
  контролы слева, высокий список приложений справа; пустое состояние.
- Версия `0.8.5-cleanroot` (code 23), APK 12 156 916 Б, SHA-256
  `c338a9e5eb8d08bb9d12b484b8df31bf97001cc037387fc48f9c6abfb9028e35`;
  rootd asset без изменений (`3634343c…8ec0`).
- Проверено: установка поверх 0.8.4 сохраняет policy; CLI/rootd-тесты 0.8.4
  в силе. UI-клики/скриншот не проверены — дисплей шлема был OFF; см.
  release note.

## 0.8.4-cleanroot-alpha — 2026-12-31 (static app allowlist for rootd)

- **Allowlist по пакетам:** `rootd` классифицирует peer по `SO_PEERCRED`:
  trusted — `0`, `2000`, UID Cleanroot (поведение, `uid != 0` и `-Z`
  сохранены); разрешённые приложения — только `uid=0` и фиксированный
  контекст; остальные — явный отказ (`root access denied`, exit 13).
  Пакет резолвится по `/data/system/packages.list` (user 0,
  `10000..99999`); shared UID даёт доступ всему UID; переустановка со сменой
  UID сохраняет доступ по имени.
- **Policy:** `/data/local/tmp/cleanroom-root/allowed_packages`
  (`root:root 0644`), CLI `cleanroot policy list|allow <pkg>|deny <pkg>|clear`
  (изменения только euid 0), атомарная запись; sticky-каталог и sanitize
  при старте (non-root/symlink → удалить, создать пустой root-owned).
  `cleanroot status` показывает число записей; `[req]` логирует только
  `cmd_len`, без полных команд.
- **UI:** новая вкладка **Root apps** (`RootAppsScreen`): поиск, фильтр
  «только пользовательские», Switch, shared-UID предупреждение, ошибка с
  откатом. Исправлены шрифты/цвета: `Surface(TiraBackground, TiraText)` +
  явные цвета (`TiraText`/`TiraTextDim`/`TiraCaramel`).
- **Сборка:** `cleanroom/cleanroot` 2 251 504 Б, SHA-256
  `3634343c…8ec0`; новый `verifyCleanrootAsset` в Gradle сверяет hash перед
  сборкой; `tools/build-cleanroot.ps1`; code 22, versionName
  `0.8.4-cleanroot-alpha`, APK 12 135 792 Б, SHA-256
  `cf7913e37d9d095099ffdcdfb9287498ed5cca69bc69513e1281fe7f0c67c4c4`.
- **Проверено на 488:** trusted ADB/manager; app UID deny/allow/deny;
  `uid 2000`/`-Z` из allowed app → отказ; другой UID deny; probe
  10267→10276 после переустановки; policy persist после reboot; битый/пустой
  policy → fail closed; app не может изменить/удалить файл; app-planted
  policy сбрасывается при старте rootd. Подробности — release note.

## 0.8.3-cleanroot-alpha — 2026-12-31 (clean-room deterministic cap fix)

- **Clean-room замена UAR helper'а.** Нормальный `timer caps` больше не
  использует 256-slab-scratch: после Lantern-root timer снимает SELinux
  enforcing и запускает `capfix_488 --capfix <cred> <pid> <slide>` —
  независимую реализацию примитива **CVE-2026-143466** (stale `pinet6` →
  `inet6_cleanup_sock` → fake skb → `sock_rmem_free` → 32-битный decrement),
  которая пишет все пять cap-полей в `0x1ffffffffff` и проверяет их через
  `/proc/<pid>/status`.
- **Лицензии:** helper — наш код **GPL-3.0-or-later**
  (`cleanroom/capfix_clean.c`); unlicensed
  `engine/`-исходники upstream ggman9191/tiramisu и engine-based prototype
  **удалены из дерева v0.8.3 и APK**; Bingsu/Rootbeer/V4bel-код не входит.
  Таймер остаётся MIT-производным (diff 227 строк).
- **Проверено:** helper selftest 11/11 PASS; `--decrement` на 488
  (-1 → -2); end-to-end boot: 5 verified UAR-прогонов, `all five capability
  fields full`, root shell + rootd `000001ffffffffff`, `caps scratch`
  отсутствует; **20/20 свежих загрузок PASS, 0 сбоев** (root 26–38 с);
  `caps-determinism-results.txt`. Исправлен редкий miss-path: keeper теперь
  закрывает все fd до реального soft-limit (раньше pipe fd >8192 удерживались
  и истощали capacity для ретраев).
- **Legacy:** старая rb-tree caps — только `CLEANROOT_LEGACY_CAPS=1` /
  `legacycaps`, с логом `LEGACY`; при сбое UAR — `caps UAR FAILED` и limited
  caps, без скрытых ретраев.
- APK `Cleanroot-v0.8.3-cleanroot-alpha.apk`, code 21, 12 112 264 байт,
  SHA-256 `64718440aa1eb9e959d2f1a9cc425800f973950f75a55756c375b835d8efbc18`.
  17 assets (`cleanroom/capfix_488` 477 592 Б, `cleanroom/timer` 2 267 528 Б);
  исправлена маска 16|22 → `0x410000`; 15 alpha-профилей без изменений.

## 0.8.2-cleanroot-alpha — 2026-12-31 (deterministic CAP_SYS_MODULE + CAP_SYS_BOOT)

- **Причина:** `timer_clean_488.c` выбирал маску `CapEff` из slab-адреса по
  битам 18/19/21 (CHROOT/PTRACE/ADMIN), но не проверял биты 16
  (`CAP_SYS_MODULE`, нужен для `insmod quest_el1_kexec.ko`) и 22
  (`CAP_SYS_BOOT`, нужен `quest-el1`/`kexec_drv.c:142`). Они были случайны
  от boot к boot → приходилось перезагружаться до удачной маски.
- **Фикс:** условие выбора теперь требует биты **16, 18, 19, 21, 22**;
  в caps scratch log добавлены `b16`/`b22`; лимит scratch попыток **48 → 256**;
  пересобран `timer` для 488.
- **Защита:** Cleanroot после root проверяет `CapEff` (16/22); при нехватке
  показывает в сайдбаре **“Rooted · limited caps”** (янтарный), пишет
  `LIMITED CAPS (no CAP_SYS_MODULE/CAP_SYS_BOOT)` в BootRootService и `WARN`
  в лог. `reboot-until-caps.py` остаётся только как fallback для старых сборок.
- **Проверено на 488 (стоковое ядро `5.10.246-gd018cc32fc4f`):** новый timer
  нашёл подходящую маску за 13 попыток из 256:
  `mask=0xffffff88e9ffdfe7 b16=1 b18=1 b19=1 b21=1 b22=1`; rootd
  `CapEff=ffffff88e9ffdfe4`, `CapBnd=0xc0` → биты 16 и 22 присутствуют.
- APK `Cleanroot-v0.8.2-cleanroot-alpha.apk`, code 20, 11 896 203 байт,
  SHA-256 `8851ad9a1159e0ed96a8992e7e0cd334ef717b3e8c3857cee2b56125d31d4bdd`.
  Изменён только 488 timer; 15 symbol-verified alpha-профилей не затронуты.
  Пакет, 16 assets, MIT-атрибуция, rootbeer нет.

## 0.8.1-cleanroot-alpha — 2026-12-28 (VPN shield toggle in Tweaks)

- **Tweaks → Network → “VPN Hole at Start (Meta Blackhole)”** (`vpn_shield`,
  default **ON**). ON: always-on + `ShieldVpnService` (+ consent/AppOp flow);
  OFF: persists false first, clears `always_on_vpn_app`/lockdown, stops the
  service; BootReceiver/`onStartCommand` honor the toggle. Works pre-root
  (WRITE_SECURE_SETTINGS granted by `tools/preroot-shield.sh`).
- Исправлена гонка OFF (pref=false сохраняется до stop/clear); проверено на
  488 без root: OFF → checked=false, always_on=null, tun0 исчез; ON →
  checked=true, always-on/tun0/уведомление «92 Meta apps isolated» вернулись.
- Сайдбар: `Cleanroot · 0.8.1` вместо `Cleanroot 488 · 0.3.0`.
- APK `Cleanroot-v0.8.1-cleanroot-alpha.apk`, code 19, 11 894 847 байт,
  SHA-256 `3e40e1f98603da6cf9e64fe16b502b86fd860be7c5ad770043b76a9c156995e6`.
  Остальное без изменений: пакет, 16 assets, MIT-атрибуция, rootbeer нет.

## 0.8.0-cleanroot-alpha — 2026-12-28 (pre-root shield: Meta isolated before root)

- **`ShieldVpnService`** — always-on allowlist-only VPN: 92 Meta apps
  (`com.oculus*`, `com.meta.*`, `com.facebook.*`, `horizonos.*`, UID ≥10000)
  routed into blackhole tun (`10.88.0.1/32`, `fd00:dead:beef::1/128`, no
  forwarder); non-Meta apps и adb shell идут напрямую в интернет.
  `always_on_vpn_app=dev.roboct.cleanroot`, `always_on_vpn_lockdown=0`; щит
  стартует системой на boot, без root и без UI.
- **`tools/preroot-shield.sh`** (ADB, без root): grant WRITE_SECURE_SETTINGS,
  `appops set … ACTIVATE_VPN allow`, always-on VPN, OTA URL → 127.0.0.1,
  disable `nux.ota`/bugreport/metrics; `updater` protected (fails safely),
  blocked by VPN + localhost.
- **Проверено на 488:** root active: Meta UID 10105 TCP заблокирован, VRChat
  UID 10163 HTTP 401, shell HTTP 400. **Reboot с root_on_boot=false:** timer/
  cleanroot пусты (root нет), но tun0/always-on/AppOp/уведомление
  `ON — 92 Meta apps isolated (no root needed)`, Meta UID правила → tun,
  shell онлайн. Root-flow работает и при включённом щите.
- Ограничения: userspace VPN, не kernel firewall; system_server/native и
  неизвестные package-префиксы не покрыты; Meta UI/Store показывают offline
  (это цель); lockdown=0; сброс данных/отзыв VPN-согласия выключает щит.
- APK `Cleanroot-v0.8.0-cleanroot-alpha.apk`, code 18, 11 894 123 байт,
  SHA-256 `9002aecc1df46d1838f464fcba4e04fad2172b9f4511f87fdd075cd7cdad9b44`.
  Пакет/атрибуция без изменений; 16 assets; rootbeer-скриптов/бинарников нет.

## 0.7.0-cleanroot-alpha — 2026-12-27 (ренейм Tiramisu 488 → Cleanroot)

- **Ребрендинг:** проект/приложение — **Cleanroot** (ранее Tiramisu 488).
  Кредиты/атрибуция не менялись; `third_party/timer_clean*.c` MIT +
  Jammantech / Rootbeer group остаются; rootbeer-скриптов/бинарников в APK нет.
- **applicationId/namespace:** `tir.am.isu` / `tir.am` →
  **`dev.roboct.cleanroot`**; Kotlin-пакеты `tir.*` → `dev.roboct.cleanroot.*`;
  `isu` → `MainActivity`; схема `cleanroot://open`; label **Cleanroot**;
  тема `Theme.Cleanroot`; новые иконки/сплэш; `tiramisu.gif/svg` удалены
  (APK: 16 assets).
- **Новый пакет = новая песочница:** новый UID (на 488 — 10054), новый
  ADB-ключ `files/adbhome/.android/adbkey.pub`; старый `tir.am.isu` и
  настройки не мигрируют. `cleanroot.c` обновлён на новый package (UID
  detection) и пересобран: 2 241 872 B, SHA
  `95a735d72ddcbda60fe459197cfc9eb874d9fbe629ab5bebdb4bf7ad62145e80`.
- **Тексты/IDs:** `cleanroot.log`, `cleanroot_settings`, `cleanroot_tweaks`,
  канал/тег `Cleanroot`, `cleanroot-watchdog`, `cleanroot-mdns`, ключ ADB
  `cleanroot`, уведомления/Rescue/Watchdog, README/README.ru, TESTERS-WANTED,
  issue-форма, OPERATIONS/RECOVERY/ARCHITECTURE. Legacy-пути upstream
  (`/data/adb/tiramisu/services`, `.tiramisu`, `libtiramisu*`, `engine/`)
  оставлены как legacy и не используются cleanroot-flow.
- **Проверено на 488 (clean install):** старый пакет удалён, reboot, новый
  ключ авторизован, Cleanroot в foreground → сам поднял timer/cleanroot
  (`timer=7550`, `cleanroot=7551`), `peer=10054 uid=0`, `su -c id` → uid 0;
  журнал: root verified. Старый `v0.4.6-clean`/`v0.6.1-public-alpha` и их
  package `tir.am.isu` остаются отдельными; старые релизы не переименованы.
- APK: **`Cleanroot-v0.7.0-cleanroot-alpha.apk`**, 11 890 551 байт, code 17,
  SHA-256 `99a4e7f2b1f94bea8fe8b25a1160026c0e15e92025073ee38d955149e7e68093`;
  сертификат прежний (`021b4a11…8a08e`, DN `CN=Tiramisu 488`).

## 0.6.1-488+v29+public-alpha — 2026-12-27 (ALPHA: +g3da 2250 / CVE-2026-52910)

- **Quest 3S 2250 `4183210024500610` / kernel `5.10.252-g3da587732ff5`**:
  `timer_public_3s` теперь собран из MIT `Pisces-Lantern/timer_clean.c`
  (Rootbeer, 104 КБ) с цепочкой CVE-2026-52910 reuseport; g3da добавлен в
  Q3S-профиль (kernels + build). `timer_public_3s` 2 293 376 байт, SHA
  `14e70058e258be936c17f3f889e17e54ba54551b357b6abda15d0eefd10f311b`;
  eureka `timer_public` пересобран из того же исходника — 2 265 856 байт,
  SHA `bba04a13769489f77eb623e7190a7a4788b057448bd56c3981a73fad6aceb77c`.
- **Покрытие: 16 целей:** 488 stable + 9×526 alpha + 3×Q3 public + 3×Q3S public.
  Все три публичных kernel Rootbeer (g6deb/g5f77/g3da) покрыты.
  Патченные `53145330034700520`/`4183210022500610` не поддерживаются (как и
  Rootbeer); Quest 2/Pro — отдельные движки, не покрыты.
- **Тесты:** 6 JUnit (`CleanRootProfileTest`) — 488, 9×v29, public Q3 (3),
  Q3S (2130/1220 + g3da 2450), patched/g3da-eureka/panther-488 негативы,
  bypass/override, ассеты. BUILD SUCCESSFUL.
- APK `0.6.1-488+v29+public-alpha`, code 16, 12 372 873 байт, SHA-256
  `071370b694426950fd03a5b98d69a55d7c69024a280c0fcf4cd1fcfb398d769b`.

## 0.6.0-488+v29+public-alpha — 2026-12-27 (ALPHA: +public g6deb/g5f77 Q3/Q3S)

- **Публичные Lantern-профили (ALPHA, symbol-verified):**
  - Quest 3 (eureka) g6deb/g5f77: builds `53145330026600520`,
    `53145330033300520`, `53145330037100520` → `timer_public`
    (SHA `00cc36cf…1d9a`, `LINK_TIMER_SITE=0xffffffc0082bc860`,
    `LINK_SELINUX_STATE=0xffffffc00a9531d8`,
    `LINK_PERF_PARANOID=0xffffffc00a6fa208`);
  - Quest 3S (panther) g6deb/g5f77: builds `4183210021300610`,
    `4183210012200610` → `timer_public_3s` (SHA `c6da4444…9c76`,
    `0xffffffc0082bc730` / `0xffffffc00a9431d8` / `0xffffffc00a6ea208`).
  - Исключены: патченные `53145330034700520` / `4183210022500610` и
    g3da `4183210024500610` (CVE-2026-52910, не timer).
- **Гейт:** `PROFILES` += Q3/Q3S public; `profileFor` учитывает device;
  `resolveProfile` auto для g6deb/g5f77 выбирает `timer_public` (eureka) или
  `timer_public_3s` (panther); dev-цикл расширен: auto→timer→timer_v29→
  timer_public→timer_public_3s. Settings Experimental (dev) — Bypass
  firmware gate (off) + Dev timer override.
- **Тесты:** 6 JUnit (`CleanRootProfileTest`) — 488; 9×v29; public Q3/Q3S;
  негативные пары, patched/g3da/panther-488; bypass/override; ассеты.
  `testDebugUnitTest` BUILD SUCCESSFUL.
- **488-регрессия:** alpha установлен → reboot → force_root → 488 `timer`
  (SHA `95903f33…`), root uid 0 (timer 7045/cleanroot 7046).
- APK `0.6.0-488+v29+public-alpha`, code 15, 12 362 765 байт, SHA-256
  `1f06b3b31b67e8c87566d748cd0ba7aafa8a0080a0536399fe316fb5046b4be7`.
- Покрытие: 488 stable + 9×526 alpha + public Q3 (3) + Q3S (2) alpha =
  **15 целей**. g3da/2250, Quest 2/Pro и прочие — нет. Все alpha-цели требуют
  проверки на реальном устройстве (VM/эмулятор не подходят).

## 0.5.0-488+v29-alpha — 2026-12-27 (ALPHA: 9 сборок v2.9 + dev-обход gate)

- **v29 — ALPHA (symbol-verified, на устройстве не проверялся):**
  9 сборок `526419600134..31600520` (g74b2) + `52641960034500520` (g069);
  asset `timer_v29` (2 265 712 байт, SHA-256 `b88bc9a9…f060`). 488 — стабилен.
- **Гейт проверен тестами** (`app/src/test/java/tir/root/CleanRootProfileTest.kt`,
  `gradlew testDebugUnitTest` — 5 тестов, BUILD SUCCESSFUL):
  488 → timer; все 9 v29 → timer_v29; несовпадающие пары build/kernel,
  panther и публичные g6deb/g5f77 (531…/418…) → отказ; bypass по умолчанию
  off; dev override auto/timer/timer_v29; известная пара важнее override.
  На шлеме 488: после reboot force_root заstage'ился `timer` (SHA 488),
  root uid 0 (timer 7094/cleanroot 7095).
- **Experimental (dev) в Settings → About:** «Bypass firmware gate»
  (`allow_unsupported_root`, default false) и «Dev timer override»
  (`dev_timer_asset`: auto → timer → timer_v29). При bypass:
  известная пара — строгий профиль; иначе dev-профиль с выбранным ассетом
  (auto: 5.10.246→timer, 5.10.252→timer_v29, иначе timer_v29).
  Предупреждение: неверный профиль может уронить ядро; reboot для отката.
- APK `0.5.0-488+v29-alpha`, code 14, 10 493 264 байт, SHA-256
  `76cd4f49dcacccffaf8395a22d4b44f8a991624fcdab9a800b33ede5a8fdb010`.
- Покрытие: 488 (stable)+9×526 (alpha)=10 целей. НЕ покрыты публичные
  g6deb/g5f77 531…, Quest 3S/2/Pro и прочие сборки; это не «все прошивки
  до Rootbeer». Проверка 526 возможна только на реальном Quest 3 526 —
  виртуалки/эмулятор не воспроизводят Quest kernel/BTF/tracefs.

## 0.5.0-488+v29 — 2026-12-27 (кандидат: +9 сборок v2.9)

- **Профиль v29 (symbol-verified, НЕ проверен на устройстве):** один
  `timer_clean_v29.c` / ассет `timer_v29` (2 265 712 байт, SHA-256
  `b88bc9a94cf532be784044268b854cd8236869889fc59a1f5de2b4c20d4ef060`)
  покрывает 9 сборок:
  - g74b2 `5.10.252-g74b2e12baa96`: `52641960013400520`,
    `182`, `200`, `215`, `265`, `280`, `306`, `316` (8 сборок);
  - g069 `5.10.252-g069503b55c4a`: `52641960034500520`.
  Адреса: `LINK_TIMER_SITE=0xffffffc0082bad20`,
  `LINK_SELINUX_STATE=0xffffffc00a953198`,
  `LINK_PERF_PARANOID=0xffffffc00a6fa208`; build-gate в timer пропускает
  любой build при совпадении kernel; адреса/структуры — из `OCT-V29-PORT.md`.
- **CleanRoot:** реестр `PROFILES` (488 + v29), `profileFor(kernel, device,
  build)`, выбор ассета `timer`/`timer_v29` по kernel; gate — eureka + точная
  пара kernel/build. Runner/BootRootService логируют профиль.
- **488-регрессия пройдена:** candidate установлен, reboot → force_root →
  заstage'ился `timer` (SHA 488 `95903f33…`), root uid 0 (timer 7293/7294);
  `timer_v29` не тронут.
- **Статус v29: candidate.** Нужен реальный Quest 3 на одной из 9 сборок для
  `timer ids`/`caps run`; наш 488-шлем не подходит; OTA 526 необратим
  (anti-rollback). До проверки не заявлять покрытие в релиз-нотах.
- APK `0.5.0-488+v29`, code 13, 10 490 488 байт, SHA-256
  `7b7230a3d849964d3a140061cd5221e284cbad6c534170be588075d23c89696a`.

## 0.4.6-clean — 2026-12-27 (финальный M4)

- **USB/Wireless после reboot:** `persist.sys.usb.config=mtp,adb` +
  `sys.usb.config=mtp,adb` + `persist.adb.tcp.port=5555` пережили reboot и
  применились (`usb=mtp,adb`, `sys=mtp,adb`, `port=5555`); возвращено `adb`.
- **Watchdog:** проверен при `root_on_boot=true` + `watchdog_enabled=true`:
  BootRootService поднял root, WatchdogService FGS запущен, уведомление
  «Tiramisu watchdog» — `root live · OTA guard ok`. При root_on_boot=false
  BootReceiver выходит до старта watchdog; force-stop перед reboot блокирует
  BOOT_COMPLETED.
- **Soft reboot:** `ctl.restart zygote` через uid 1000 отклоняется
  property_service; добавлен kill-fallback (`kill -9 zygote64/zygote`) в
  `OculusPrefs.restartInterface`; проверено — zygote respawn, rootd/timer
  живы, uid 0.
- **Финальный APK:** `0.4.6-clean`, code 12, 9 554 236 байт, SHA-256
  `4d86e2ef29f7ca18ae2da983c313aa3c4d8f48a3e2538cb4830349504da8dbfa`.
- Не проверены: watchdog при root_on_boot=false; usb/wireless отдельным
  UI-тогглом (команды/свойства проверены); `adb tcpip`/adbd restart убивает
  rootd.

## 0.4.6-clean-m4 — 2026-12-27 (resetprop: USB/Wireless/Build Type; Protect Persist)

- **Root cause найден:** `timer` делает SELinux permissive в ядре, но
  userspace property_service считает `enforcing=1` и отклоняет
  `persist.*`/`usb_control_prop` (в audit `permissive=0`); `setenforce 1→0`
  не помогает (под enforcing запись enforce уже запрещена). Плюс
  property-areas `0444` — прямая запись молча не проходит.
- **Решение (как Rootbeer, но без его glue):** GPL-апплет Magisk `resetprop`
  (`assets/cleanroom/resetprop`, 510 040 байт, SHA-256 `95c55b25…33b3`) +
  `cleanroom/prop.sh`: `chmod 644` property-areas → `resetprop -n [-p]` →
  `chmod 444`. Проверено: `persist.sys.usb.config` adb↔mtp,adb (persist
  protobuf записан), `sys.usb.config` mtp,adb↔adb, `ro.build.type`
  user↔userdebug↔user.
- **USB Interceptor** переведён на `prop.sh` (persist + sys, `mtp,adb`↔`adb`);
  **Wireless ADB** — `prop.sh persist.adb.tcp.port 5555/-1 persist`;
  **Spoof Build Type** — `buildtype.sh` теперь через resetprop + рестарт
  zygote. (Полный UI-прогон этих трёх ещё нужно повторить.)
- **Protect Persist**: `blockdev --setro persist` rc=0 (ro=1),
  `--setrw` rc=0 (ro=0) — blockdev-часть работает; dd-бэкап на /sdcard
  отдельно не проверялся.
- APK `0.4.6-clean-m4`, code 11, 9 554 144 байт, SHA-256
  `fb12e2b966ca06cb00131547b96972f715e69268a84f8506ab84d10c1a713861`.
- Не проверены: Old Dock (рестарт VrShell), gamepad/multimodal/controller_req,
  watchdog, soft_reboot, полный сценарий Protect Persist с dd-бэкапом;
  `adb tcpip`/adbd restart по-прежнему убивает rootd.

- **Догонка 0.4.6:** Protect Persist dd-бэкап 64 МБ rc=0 + blockdev
  setro/setrw; Wireless ADB -1↔5555; Spoof Build Type полностью
  (userdebug → zygote restart → user, rootd жив); gamepad/controller_req
  stored successfully; Old Dock/New (GK true↔false, display_evo_override
  0↔1, VrShell restart, rootd жив). Не проверены: watchdog, soft_reboot;
  usb/wireless эффект после reboot.

## 0.4.5-clean-m4 — 2026-12-27 (прогон оставшихся твиков, OTA OFF fix)

- Пройдены через cleanroot: proximity (broadcast result=0), guardian 1→0,
  navigator_fog 1→0, teleport 1→0, cleanup rc=0, home_installer rc=0.
- **No Meta**: ON (`nometa.sh --loop`) / OFF — процесс убит, mounts чистые,
  маркер удалён; но OFF re-enabled 7 пакетов; исходный disabled-набор (9)
  восстановлен вручную.
- **OTA guard**: ON → URL localhost. Найден баг OFF: `pm enable
  com.oculus.updater` (protected) бросает SecurityException и обрывал
  очистку URL. Исправлено: URL очищаются ДО `pm enable … || true`; новый
  OFF — up/dn пустые; исходный localhost восстановлен.
- **USB Interceptor — FAIL**: `setprop persist.sys.usb.config` отклонён
  (rootd shell-домен); Wireless ADB, вероятно, тоже (persist.adb.tcp.port).
- **Не прогнаны сознательно:** Old Dock (рестарт VrShell/zygote), spoof_build
  (нужен CAP_DAC_OVERRIDE + рестарт), gamepad/multimodal/controller_req
  (контроллерные prefs), wifi_adb, protect_persist, soft_reboot, watchdog.
- APK `0.4.5-clean-m4`, code 10, 9 314 062 байт, SHA-256
  `28b5fdee3ef2515527e50e1e7caf0a158a1c05253eccf026104ba084e8e10ee1`.
- M4 не закрыт: остались непроверенные/непроходящие пункты выше.

## 0.4.4-clean-m4 — 2026-12-27 (RescueService: всегда доступный вход)

- **Постоянное уведомление «Tiramisu 488»** (`RescueService`, id 43, channel
  `rescue`, ongoing, action «Open Tiramisu», PendingIntent → `tir.am.isu`).
  Стартует из `BootReceiver` (BOOT_COMPLETED, USER_PRESENT,
  MY_PACKAGE_REPLACED) и из MainActivity; не зависит от root_on_boot,
  watchdog и Lightning Launcher.
- В MainActivity добавлен runtime-запрос `POST_NOTIFICATIONS` (Android 13+;
  на тестовом шлеме разрешение уже granted).
- Проверено: после установки уведомление id=43 появилось от
  MY_PACKAGE_REPLACED; после reboot **без открытия приложения** — снова
  присутствует, `RescueService` работает, foreground — DesktopManager; root
  не поднимался (root_on_boot=false). `contentIntent` указывает на
  `tir.am.isu startActivity`, action «Open Tiramisu».
- Это исправляет ситуацию «надел шлем — Tiramisu не открыт и уведомления
  нет»; без Lightning вход теперь через уведомление (плюс Settings → Apps →
  Tiramisu → Open и `tiramisu://open`).
- APK `0.4.4-clean-m4`, code 9, 9 314 054 байт, SHA-256
  `7e31b8d84ddda900b9cfd968c8e526907dea50b7ec982258c6957ad4493a5969`.
- Авто-открытие MainActivity на boot/unlock остаётся best-effort (Horizon
  может блокировать launch из фона); уведомление — гарантированный вход.

## 0.4.3-clean-m4 — 2026-12-27 (M4 candidate: Kill Switch fallback, settings, YouTube)

- **Kill Switch fallback**: ON — `iptables -I OUTPUT -j REJECT` if available
  (`KS_IPTABLES`), иначе `ip route add blackhole default metric 1000`
  (`KS_ROUTE`); OFF — `iptables -D …` и `ip route del blackhole default
  metric 1000`. Проверено: iptables-путь `KS_IPTABLES` + REJECT add/del;
  fallback-маршрут `add_rc=0`, `blackhole default metric 1000`, `del_rc=0`.
  Toggle-описание обновлено.
- Проверены простые твики через cleanroot: captive portal detection off/on
  (0→0/reset), `debug.oculus.panels_limit` 12→3, `forcePanelGeometry` 1→0.
- APK `0.4.3-clean-m4`, code 8, 9 312 842 байт, SHA-256
  `f6afb06284e0638968f8f866334404598c4ef6b3e67a00e2970939031e9a9046`.
- **YouTube 15 мин с активным cleanroot + Wi-Fi on — стабильно**: 15/15
  отметок `yt=5439`, `timer=7158`, `cleanroot=7160`, `boot=1`; reboot не
  было; после закрытия YouTube — uptime 1415 c, rootd/timer живы, uid 0,
  FATAL/SYSTEM_RESTART/tombstone нет.
- Всё ещё не прогонялись: No Meta, Navigator, Guardian, OTA/watchdog,
  proximity, Protect Persist, USB Interceptor, Wireless ADB, Build Type,
  Home Installer, Cleanup; M4 не закрыт.

## 0.4.2-clean-m4 — 2026-12-27 (M4 частично: nested-su fix, rainbow, iptables)

- **Исправлен deadlock вложенного su**: rootd теперь `fork()`-ит worker на
  каждое соединение; раньше `su -c 'sh script'` + вложенный `su 1000 -c`
  (rainbow, buildtype.sh) вешали единственный accept-loop.
  После фикса rainbow: `rainbow.sh --loop` запускается, LED chmod 666,
  off убивает процесс и LED=0. `pkill`-шаблоны → `[r]ainbow.sh` / `[n]ometa.sh`.
- **iptables/Kill Switch**: на boot с NET_RAW (`CapEff=ffffff882efdffe4`)
  `iptables -I/-D OUTPUT -j REJECT` rc=0, `-L` OK. На boot без NET_RAW
  (`ffffff88d4ac9fe4`) — `Permission denied`; `ip` (NET_ADMIN) работает.
  NET_RAW нельзя добавить (CapBnd=c0); **Kill Switch зависит от caps boot —
  не закрыто**, нужен rootd-netlink firewall или ip-fallback.
- M4 **не закрыт**: No Meta/Navigator/Guardian/OTA/watchdog/YouTube и др.
  не прогонялись; M3-функции (gate/guard/офлайн/root-on-boot) — работают.
- APK `0.4.2-clean-m4`, code 7, 9 312 470 байт, SHA-256
  `9aab08a00a265b7128df30e7a9d3485bec3a270cbfeaf8e2d039b3d4649d3cc9`.
  cleanroot SHA-256 `19c6a370…3842`.
- Поддерживается только Quest 3 eureka / build `52433670048800520` / kernel
  `5.10.246-gd018cc32fc4f`.

## 0.4.1-clean-m3 — 2026-12-27 (M3: gate, одна сессия, офлайн/root-on-boot)

- **Строгий gate прошивки**: только Quest 3 `eureka`, build
  `52433670048800520`, kernel `5.10.246-gd018cc32fc4f`; иначе `Runner.start`
  пишет `unsupported OS build/kernel …` и timer не запускается. Kernel
  читается через `System.getProperty("os.version")`.
- **Правило Rootbeer (RootSession.kt:861–871)**: при живом `timer` (в т.ч.
  parked) новый timer **не запускается** — `REFUSED: a timer process … is
  still alive`; при живом `cleanroot` без ответа `su` — тоже REFUSED; **одна
  попытка на boot** (маркер `cleanroot-attempt-boot` по boot_id) → повтор в
  том же boot только после reboot. Parked timer не убиваем. Проверено dummy
  timer pid 6210 → REFUSED, новых timer/cleanroot нет.
- **Офлайн проверено**: Wi-Fi disabled (`wifi_on=0`), без `adb tcpip`/новых
  ключей после reboot: app → `localhost:5555` → cleanroot → `su -c id` = 0.
  **Root-on-boot** с `root_on_boot=true` и Wi-Fi off: BootRootService сам
  поднял root (timer 6248/cleanroot 6262) без разблокировки/закрытия
  USB-alert; активность DesktopManager, не alert/keyguard. Wi-Fi и
  `root_on_boot=false` возвращены.
- `BootRootService.onCreate`: `Tweaks.appContext` (boot-логи теперь пишутся);
  `TirLog` дублирует в logcat (`I/Tiramisu`); `pm grant; setprop …` дополнена
  `|| true` (не помечается FAIL зря).
- APK: `0.4.1-clean-m3`, versionCode 6, 9 312 322 байт, SHA-256
  `a78af952450fb94ea7473df50ffeab77bea434c60557a741daf3088bb2f7e127`.
- M4 (полный прогон 21 твика, YouTube/reboot-стабильность) — впереди.

## 0.4.0-clean — 2026-12-27 (M2 clean-room, тестовая сборка)

Rootbeer-пакет **не нужен**: root через собственный clean-room слой.

- **`cleanroot`** (наш GPL-3.0 rootd/su, `cleanroom-root/src/cleanroot.c`,
  в репо `cleanroom/cleanroot.c`): Unix-сокет `/data/local/tmp/cleanroom-root/`,
  `SO_PEERCRED` whitelist (0/2000/динамический UID приложения), `su [-Z ctx]
  [uid] -c`, timeout, лог; запускается как root через MIT `timer`.
- **`timer`** собран из MIT `third_party/timer_clean_488.c` (NDK 27) и входит
  в APK (`assets/cleanroom/timer`). rootbeer-скрипты/бинарники в APK
  отсутствуют; `Rootbeer488.kt` удалён; `Tweaks`/`OculusPrefs`/`ModernTweaks`/
  `Runner`/`BootRootService` переведены на cleanroot; `rb_su`/`asuid`/guard
  больше не используются.
- M1 проверено на шлеме: `timer verify` → uid 0/permissive; rootd;
  uid 0/10105/10063 + `-Z`; timeout exit 124; полные caps; iptables.
- M2 проверено end-to-end: чистый старт после reboot → app сам stage'ит
  `timer`/`cleanroot`, rootd принимает peer=UID приложения, `su -c id` → uid 0,
  `Tweaks.rootShell` выполняет команду из app cache.
- **Требование:** для первичного root нужен локальный ADB (`localhost:5555`)
  и авторизованный ключ приложения (ADB-вкладка или `adb tcpip 5555` +
  `/data/misc/adb/adb_keys`); без ADB — `headset adb not connected`.
- Версия `0.4.0-clean` (versionCode 5); APK 9 309 730 байт; SHA-256
  `1073ca12f79c54b93b13062bf5ec16a076ae9f86b0e333c5a33439e5575bdf3d`.
- **M3 (root-on-boot/guard) и M4 (полный прогон твиков/стабильность) — впереди**;
  это тестовая M2-сборка. `v0.3.0-488-ui` (гибрид с пользовательским
  rootbeer-паком) остаётся предыдущим тегом.

## 0.3.0-488-ui — 2026-12-27 (публичный гибрид)

Первый публичный релиз (GPL-3.0): **гибрид/UI без rootbeer-пакета**. Только
Quest 3 (`eureka`), build `52433670048800520`, kernel
`5.10.246-gd018cc32fc4f`. Полный приватный `0.3.0-488` (с rootbeer-паком) не
публикуется до письменного разрешения авторов rootbeer.

### Релизная гигиена

- Удалён вшитый `entitlement.db` (содержал PII: серийник, покупки, список
  приложений). **Official Apps / OCMS-инъекции удалены** из публичной сборки;
  экран и snapshot не поставляются. Приложение не падает без базы.
- Удалён `rootbeer_payload_result` и другие runtime-следы.
- **Удалён весь `assets/rootbeer`** (неподлицензированные rootbeer-скрипты и
  бинарники, а также busybox/singularity-Magisk): публичный APK не содержит
  rootbeer-пакета. Приложение стало гибридным: `Rootbeer488.run()` использует
  файлы, которые пользователь сам положит в `/data/local/tmp`; если пака нет,
  выводит понятное сообщение и ничего не запускает. `timer` можно собрать из
  MIT `third_party/timer_clean_488.c`.
- Добавлены `LICENSE` (GPL-3.0), `THIRD-PARTY-NOTICES.md`, исходник
  `third_party/timer_clean_488.c` (MIT) и сборка без NDK для 488.
- Новый release-keystore (не в git), `keystore.properties.example`,
  `signingConfigs.release`; release-сборка без ключа падает с понятной ошибкой.
- Gradle wrapper 8.7; versionName `0.3.0-488-ui`, versionCode 4.
- Build-time проверки: `verifyPublicAssets` и `verifyReleaseApk` падают, если в
  дереве/APK есть `entitlement*`, `rootbeer_payload_result` или
  `assets/rootbeer/**`.
- PII вычищена из README/docs: серийник, IP, Windows-пути, uid; внутренние
  `PUBLICATION.md`, `docs/archive/`, `sandbox/` и dev-скрипты с чужими путями
  не включены. Публичный репозиторий — чистая история без старых коммитов.

### Стабильность и исправления

- **Boot UI freeze**: New Navigator (режим по умолчанию) больше не вызывает
  `Gatekeeper`/`restart VrShell` на boot; Old Dock применяется sed + один
  restart за boot. Убран опасный вызов patched `oculuspreferences` на boot
  (даже `--getc` мог падать SIGSEGV).
- `applyEnabled` защищён от параллельных запусков (AtomicBoolean);
  `vrshellUid()` берётся из `pm list packages -U` (раньше мог ловить
  `userId=10` из permission-строки).
- **No Meta / OTA**: убраны bind-mount'ы protected APK updater/companion
  (краш-лупы `Resources.getAssets() NPE`); OTA — localhost URL + force-stop;
  No Meta не трогает updater/companion, работает по telemetry/bugreport/
  metrics/nux/devicepairing. `ota_enabled=false` по умолчанию.
- **Библиотека**: официальная Navigator Library облачная (Store/OCMS) и требует
  Wi-Fi; без сети показывает 4 системных тайла. Блокировка OCMS/Store ломает
  каталог — не используется. Инъекции Official Apps удалены.
- **Rescue-входы**: кликабельное уведомление watchdog (PendingIntent);
  deep link `tiramisu://open`; `MY_PACKAGE_REPLACED` → авто-открытие после
  обновления APK.
- **Громкость**: диагностика hardware-событий через `getevent`/`sendevent`;
  после чистого reboot кнопки снова работают.
- **Log**: вкладки All/Root/Tweaks/Prefs/Errors, Auto/Refresh/Clear/Root logs.
- Безопасные дефолты: `root_on_boot`, `no_meta`, `ota_enabled`,
  `watchdog_enabled`, `guardian`, `protect_persist`, Kill Switch, Wireless ADB,
  USB Interceptor — выключены по умолчанию.

### Известные ограничения

- Root живёт до перезагрузки; OTA/обновление прошивки его удаляет. Root-on-boot
  может приводить к crash-loop (защита: 3 быстрых падения отключают авто-root).
- На тестовом шлеме наблюдались нестабильность: падение `stub_zygote`/
  system_server после root и падение YouTube VR (32-bit ART GC, `SIGABRT`) в
  том числе без нашего кода. Rootbeer/guard — вероятный источник части сбоев;
  для диагностики оставляйте Root on Boot выключенным.
- Контрольный тест: с выключенными `root_on_boot`/`watchdog` **15 минут
  YouTube VR — стабильно, закрытие без краша/перезагрузки**. Это указывает на
  rootbeer/guard/zygote-стек как вероятную причину части сбоев, а не на
  YouTube/VR-рантайм.
- rootbeer-бинарники без явной лицензии (см. THIRD-PARTY-NOTICES), permissive
  SELinux, `rb_daemon` доступен ADB-shell — только тестовый шлем.
- Экспериментальные твики (Protect Persist, Guardian, Kill Switch и др.) не
  проверены end-to-end.
- `Wireless ADB`/USB Interceptor могут оставлять отладку/порт включёнными —
  отключайте после работы.

## 0.2.0-488 — 2026-12-26

Внутренняя сборка форка (не публиковалась): современные 488-твики, Old/New
Navigator, wide-root, единый журнал Log, Lightning Launcher, автоприменение
твиков, root-on-boot через rootbeer-Lantern.
