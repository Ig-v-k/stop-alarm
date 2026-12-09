# Таймер поездки

- ModuleId: `timer`
- Статус: stable
- Сигнал: predict
- Слой: modules
- Предоставляет: `trip-control`
- Требует: `alarm-scheduler`, `trip-profiles`
- Точки расширения / события: даёт `TRIP_CONTROL`; читает `TRIP_PROFILES`, `DURATION_ESTIMATORS`, `SCHEDULE_TRANSFORMERS`, `ALARM_SCHEDULER`; `AlarmDue` → `AlarmFired`
- По умолчанию: включён

## Проблема

Человек засыпает или отвлекается в транспорте и проезжает остановку.

## Как работает

Предсказывает момент «пора выходить»: `start + transformers(max(estimators(travelTime) - warningLead, 0))`.
Ставит будильник ОС через `AlarmScheduler`, при `AlarmDue` публикует `AlarmFired`.

## Метрика пользы

Доля поездок, где сигнал прозвучал не позже фактического прибытия. Снимается после
появления `feedback-button` + `storage-history` (этап 2). N = 20 поездок.

## Приёмка

- [x] логика покрыта JVM-тестами (`TimerModuleTest`)
- [x] основа главной цели: выключать не предполагается
- [ ] метрика снята на 20 поездках (ждёт этапа 2)

## Обслуживание

Любое изменение `Ports.kt` (estimators, transformers, scheduler) — прогнать `TimerModuleTest`.
Ручная проверка: модуль «Ускорение времени», маршрут 10 мин / запас 1 мин → сигнал через ~9 с.

## История

- 2026-12-07: stable — этап 1 (MVP)
