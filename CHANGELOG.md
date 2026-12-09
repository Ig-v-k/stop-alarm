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
- Ядро: плановые поездки (`TRIP_SCHEDULES`), пробуждения (`WAKEUP_SCHEDULER`), уведомления
  с кнопками (`NOTICE_POSTER`), старт задним числом и выбранное время будильника (`StartOptions`),
  `TripControl.previewAlarm`, местное время (`Clock.utcOffsetMillis`, `LocalTime`). Решение 0002.
- Экран «Поездка»: карточка «По расписанию» с временем будильника (−1 / +1 мин) и «Старт».
- Экран «Маршруты»: дни недели и время отправления у маршрута и сразу в форме нового маршрута.
- Подсказки на вкладке «Поездка» (`SUGGESTIONS`, решение 0003): приложение предлагает,
  пользователь решает; выбранный, но не работающий модуль показан с причиной.
- Во время поездки будильник можно сдвинуть на −1 / +1 мин (`TripControl.moveAlarm`, `AlarmMoved`).
- `core/Habits`: общее правило привычки; `schedule-learned` переведён на него.

### Исправлено
- Удаление маршрута удаляет и его расписание; плановые поездки несуществующих маршрутов
  не учитываются (раньше напоминания просыпались бы для удалённого маршрута).

### Модули
- `schedule-weekly`, `schedule-learned`, `reminder-upcoming`, `reminder-late-start`,
  `notify-reminder` (`reminder-android`): → experimental.
- `schedule-suggest`, `alarm-tuning`: → experimental.

## [2] — 2026-12-08

### Изменено
- README: оформление, значки.

## [1] — 2026-12-07

### Добавлено
- Этап 1, Android MVP: ядро модулей, `timer`, `profiles-manual`, `launcher-manual`,
  `debug-time-warp`, `scheduler-android`, `notify-sound`, `notify-vibration`,
  UI на Compose, сборка APK и релизы для Obtainium.
