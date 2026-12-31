# third_party

## timer_clean_488.c

- Назначение: primitive для CVE-2026-98260 (posix CPU timers), используемый
  rootbeer-lantern 488 для получения root на Quest 3 (`eureka`).
- Происхождение: `timer_clean.c` из Rootbeer group / ROOTBEER-Lantern
  (MIT, SPDX в заголовке), адаптированный под build `52433670048800520`,
  kernel `5.10.246-gd018cc32fc4f`.
- **Лицензия:** MIT (см. SPDX в начале файла). Автор исходного PoC:
  woshigenm; порт и изменения — Rootbeer group.
- **Изменения для 488:** target build/kernel и image-адреса (см.
  `TARGET_BUILD`, `TARGET_KERNEL` и комментарии в файле); логика primitive
  сохранена.
- Сборка (API 34):
  ```sh
  aarch64-linux-android34-clang -static -O2 -Wall -pthread \
      -DTARGET_EUREKA -o timer timer_clean_488.c
  ```
- Бинарник в APK: `app/src/main/assets/rootbeer/timer`, SHA-256
  `bffd7cb50fdb6376d09b62b8fb53e869759f0bffc2013e98255aebedd0dc4809`.
- Для сборки нужен NDK с clang; сам бинарник статический.
