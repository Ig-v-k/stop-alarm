# 0002. Плановые поездки, пробуждения и уведомления в ядре

- Дата: 2026-12-09
- Статус: принято

## Контекст

Пользователь забывает нажать «Старт». Чтобы приложение напоминало само, офлайн, нужно знать
плановые поездки, просыпаться в заданное время и показывать уведомление с кнопками.
Это нужно нескольким модулям (`reminder-upcoming`, `reminder-late-start`, позже другие),
а источников расписания может быть несколько (ручное, по привычкам).

## Решение

- `PlannedTrip`, `TripScheduleSource` (точка `TRIP_SCHEDULES`, возможность `trip-schedule`),
  слияние источников `plannedTrips` / `mergePlanned`; `WeeklySlot` + `ScheduleEditor` для UI.
- `WakeupScheduler` (`WAKEUP_SCHEDULER`, `wakeup-scheduler`) и событие `WakeupDue` — пробуждение
  по ключу, отдельно от будильника поездки.
- `NoticePoster`, `Notice`, `NoticeAction` (`NOTICE_POSTER`, `notices`) и событие `NoticeActionChosen`.
- `TripControl.start(profileId, StartOptions)`: старт задним числом (`startedAtMillis`) и время будильника,
  выбранное пользователем (`alarmAtMillis`); `TripControl.previewAlarm` — расчёт без старта, чтобы
  модули не дублировали цепочку оценщиков.
- `Clock.utcOffsetMillis` + `LocalTime`: расписания живут по местному времени, ядро без `java.time`.

## Последствия

- Напоминания и источники расписания включаются по отдельности, связь только через возможности.
- `TripControl` получил два метода: новые реализации (iOS, подделки) обязаны их дать.
- Время задаётся смещением UTC; на iOS понадобится своя реализация `Clock`.
