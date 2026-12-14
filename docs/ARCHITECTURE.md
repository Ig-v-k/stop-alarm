# Архитектура stop-alarm

Будильник «не проспать остановку». Работает без GPS и без интернета: таймер на время
поездки, коррекция по истории, разные способы разбудить. Платформы: Android (сейчас), iOS (позже).

## Принципы

1. **Ядро ничего не умеет само.** `core` знает только контракты, реестр модулей
   (`Kernel`), шину событий и настройки. Любая функция — отдельный модуль.
2. **Модуль = отдельный Gradle-модуль.** Он зависит только от `core`, никогда от другого
   модуля (в тестах можно). Модули общаются через события и точки расширения.
3. **Зависимости — через возможности (`Capability`), не через имена модулей.**
   Таймеру нужен «alarm-scheduler», а кто его даёт (Android, iOS, подделка в тестах), ему всё равно.
4. **Что включено, решает пользователь.** Выбор хранится в настройках
   (`core.selectedModules`). Модуль с невыполненными требованиями не стартует, а экран
   «Модули» пишет, что нужно включить.
5. **Логика на чистом Kotlin.** `core` и `modules/*` не используют Android и `java.*`.
   Для iOS их можно перевести в Kotlin Multiplatform сменой плагина, без переписывания.

## Ядро (`core`)

| Элемент | Назначение |
|---|---|
| `Module` | `id`, `title`, `description`, `provides`, `requires`, `enabledByDefault`, `alwaysOn`, `onEnable(context)`, `onDisable()` |
| `Kernel` | включает выбранные модули в порядке зависимостей (поставщики первыми), выключает остальные, статусы `Enabled / Off / Blocked / Failed` |
| `ModuleContext` | что видит модуль: события, расширения, часы, свои настройки; всё зарегистрированное снимается при выключении |
| `EventBus` | синхронные события; упавший обработчик не мешает остальным |
| `ExtensionPoint<T>` / `Points` | слоты для реализаций |
| `SettingsStore`, `Clock` | порты к хранилищу и времени (в тестах — подделки) |

## События

`TripStarted`, `TripCancelled`, `AlarmDue` (от ОС), `AlarmFired`, `AlarmStopped`,
`ProfilesChanged`, `ModulesChanged`, `SchedulesChanged`, `WakeupDue` (от ОС), `NoticeActionChosen`
(кнопка уведомления), `AlarmMoved` (пользователь сдвинул будильник), `SuggestionsChanged`.

## Точки расширения и модули

| Точка | Что делает | Модули |
|---|---|---|
| `TRIP_PROFILES`, `PROFILE_EDITOR` | маршруты | `profiles-manual` |
| `TRIP_CONTROL` | жизненный цикл поездки | `timer` |
| `DURATION_ESTIMATORS` | цепочка корректоров времени в пути | этап 2: `estimator-history-*` |
| `SCHEDULE_TRANSFORMERS` | техническое изменение задержки | `debug-time-warp` |
| `ALARM_SCHEDULER` | будильник ОС | `scheduler-android` |
| `IN_APP_START` | кнопка «Старт» в приложении | `launcher-manual` |
| `TRIP_SCHEDULES`, `SCHEDULE_EDITOR` | плановые поездки | `schedule-weekly`, `schedule-learned` |
| `WAKEUP_SCHEDULER` | пробуждение по ключу и времени | `reminder-android` |
| `NOTICE_POSTER` | тихие уведомления с кнопками | `reminder-android` |
| `SUGGESTIONS` | подсказки на вкладке «Поездка»: предлагают, меняют только по кнопке | `schedule-suggest`, `alarm-tuning`, `departure-actual`, `schedule-weekly`, `reminder-android` |

**Способы разбудить** (`notify-sound`, `notify-vibration`) не нужны никому через точку
расширения: они просто слушают `AlarmFired` / `AlarmStopped` / `TripCancelled`.

### Расчёт времени будильника

```
travel = estimators (по order).fold(profile.travelTime)
delay  = transformers.fold(max(travel - profile.warningLead, 0))
alarm  = start + delay
```

`TripControl.start(profileId, StartOptions)`: `startedAtMillis` — старт задним числом
(сел вовремя, нажал позже), `alarmAtMillis` — время будильника, выбранное пользователем.
`TripControl.previewAlarm` считает будильник без старта. Решение: `decisions/0002`.

### Расписание и напоминания

```
schedule-weekly / schedule-learned → TRIP_SCHEDULES → plannedTrips (слияние дублей)
reminder-upcoming:   отправление − 5 мин → WakeupDue → Notice «Старт / Не сегодня»
reminder-late-start: отправление + 3 мин, поездки нет → Notice «Старт с 08:15»
кнопка → NoticeActionChosen → TripControl.start(startedAt = отправление)
departure-actual:    отправление → Notice «Старт сейчас» → TripControl.start() (от нажатия);
                     TripStarted рядом с отправлением → корректировка → медиана → Suggestion
```

Время местное: `Clock.utcOffsetMillis` + `LocalTime` (без `java.time`).

### Подсказки

Модуль даёт `SuggestionSource`; UI показывает `Suggestion` карточкой с кнопками и вызывает
`choose`. Модуль меняет данные только в `choose`. Правило привычки — `core/Habits`
(общее для `schedule-learned` и `schedule-suggest`). Решение: `decisions/0003`.

### Как срабатывает будильник на Android

`timer` → `AlarmScheduler.schedule` → `AlarmManager.setAlarmClock` → `AlarmReceiver` →
`AlarmService` (foreground, уведомление со «Стоп») → `AlarmDue` → `timer` → `AlarmFired` →
звук и вибрация. «Стоп» (в приложении или в уведомлении) → `AlarmStopped` → всё замолкает.
Работает и при выгруженном приложении; после перезагрузки `BootReceiver` будит ядро,
и таймер ставит будильник заново.

### Откуда история без GPS (этап 2)

Фактическое прибытие сообщает пользователь кнопкой после будильника (`feedback-button`).
Из этих записей `estimator-history-*` вычисляют сдвиг. Без `feedback-button`
коррекция по истории не включится (проверка `requires`).

## Структура проекта

```
stop-alarm/
  core/                    контракты, Kernel, шина, настройки; testFixtures: подделки для тестов модулей
  modules/                 чистый Kotlin
    timer/
    profiles-manual/
    launcher-manual/
    debug-time-warp/
    schedule-weekly/       расписание, которое вводит пользователь
    schedule-learned/      расписание по привычкам
    reminder-upcoming/     напоминание перед отправлением
    reminder-late-start/   «забыли нажать Старт»
    schedule-suggest/      подсказка «добавить привычку в расписание»
    alarm-tuning/          подсказка «изменить запас будильника»
    departure-actual/      «Старт сейчас» в минуту отправления, сглаживание времени отправления
  android-modules/         Android
    platform/              будильник ОС, служба, приёмники, SharedPreferences
    notify-sound/
    notify-vibration/
    notify-reminder/       пробуждения и уведомления для напоминаний
  app-android/             корень композиции (список модулей) + UI на Compose;
                           тема (светлая/тёмная) — настройка оболочки, не модуль
```

Новый модуль: паспорт `docs/modules/<папка>.md` (по [процессу](process/MODULE_LIFECYCLE.md)),
папка с `build.gradle.kts`, строка в `settings.gradle.kts`, строка в
`StopAlarmApplication.availableModules` и зависимость в `app-android/build.gradle.kts`.

## Тесты

- `./gradlew checkDocs`: у каждого модуля есть паспорт с обязательными разделами.
- `./gradlew test` (или `build-apk.ps1`): ядро и модули на JVM, с `FakeClock`,
  `FakeSchedulerModule`, `StaticProfilesModule` из `core/testFixtures`.
- Android-часть: вручную на телефоне или эмуляторе, с модулем «Ускорение времени».

## Сборка и доставка на телефон

```
рабочий ПК                        дом                       телефон
build-apk.ps1 (тесты + APK)    →
make-bundle.ps1                →  git pull из bundle
  C:\projekty\stop-alarm.bundle   git push → GitHub
                                  GitHub Actions: тесты + APK → Release
                                                             Obtainium: «Обновить»
```

- **Подпись:** ключ проекта `signing/stop-alarm.jks` лежит в репозитории, поэтому APK
  с ПК и из GitHub ставятся поверх друг друга. Это не ключ Google Play.
- **Версия:** `versionCode` = число коммитов, каждый коммит даёт более новую версию.

## Этапы

Этапы, бэклог модулей и текущая задача — в [PLAN.md](PLAN.md).
