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
`ProfilesChanged`, `ModulesChanged`.

## Точки расширения и модули

| Точка | Что делает | Модули |
|---|---|---|
| `TRIP_PROFILES`, `PROFILE_EDITOR` | маршруты | `profiles-manual` |
| `TRIP_CONTROL` | жизненный цикл поездки | `timer` |
| `DURATION_ESTIMATORS` | цепочка корректоров времени в пути | этап 2: `estimator-history-*` |
| `SCHEDULE_TRANSFORMERS` | техническое изменение задержки | `debug-time-warp` |
| `ALARM_SCHEDULER` | будильник ОС | `scheduler-android` |
| `IN_APP_START` | кнопка «Старт» в приложении | `launcher-manual` |

**Способы разбудить** (`notify-sound`, `notify-vibration`) не нужны никому через точку
расширения: они просто слушают `AlarmFired` / `AlarmStopped` / `TripCancelled`.

### Расчёт времени будильника

```
travel = estimators (по order).fold(profile.travelTime)
delay  = transformers.fold(max(travel - profile.warningLead, 0))
alarm  = start + delay
```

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
  android-modules/         Android
    platform/              будильник ОС, служба, приёмники, SharedPreferences
    notify-sound/
    notify-vibration/
  app-android/             корень композиции (список модулей) + UI на Compose
```

Новый модуль: папка с `build.gradle.kts`, строка в `settings.gradle.kts`, строка в
`StopAlarmApplication.availableModules` и зависимость в `app-android/build.gradle.kts`.

## Тесты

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

1. ✅ **MVP Android:** `core`, `timer`, `profiles-manual`, `launcher-manual`,
   `notify-sound`, `notify-vibration`, `debug-time-warp`, экран модулей, сборка и доставка.
2. **История:** `storage-history`, `feedback-button`, `stats-basic`,
   `estimator-history-median`, `estimator-safe-percentile`, `estimator-time-of-day`.
3. **Надоедливый режим:** `launcher-persistent` (постоянная панель со «Старт»),
   `notify-fullscreen`, усиление сигнала, настройки модулей (например, множитель ускорения).
4. **iOS:** перевод `core` и `modules` в KMP, `app-ios` (нужен Mac).
