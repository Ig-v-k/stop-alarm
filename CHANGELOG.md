# История изменений

Формат: [Keep a Changelog](https://keepachangelog.com/ru/1.1.0/). Версия = `versionCode`
(число коммитов), тег релиза `vN`. Записи группируются: «Добавлено», «Изменено»,
«Исправлено», «Удалено», «Модули» (смена статуса по жизненному циклу).

## [Не выпущено]

### Добавлено
- Документация для работы с агентами: `AGENTS.md`, `docs/VISION.md`, `docs/PLAN.md`,
  журнал `docs/log/`, решения `docs/decisions/`, паспорта модулей `docs/modules/`,
  процесс приёмки `docs/process/MODULE_LIFECYCLE.md`.
- Задача Gradle `checkDocs`: проверяет паспорт у каждого модуля; запускается
  в `build-apk.ps1` и CI.

## [2] — 2026-12-08

### Изменено
- README: оформление, значки.

## [1] — 2026-12-07

### Добавлено
- Этап 1, Android MVP: ядро модулей, `timer`, `profiles-manual`, `launcher-manual`,
  `debug-time-warp`, `scheduler-android`, `notify-sound`, `notify-vibration`,
  UI на Compose, сборка APK и релизы для Obtainium.
