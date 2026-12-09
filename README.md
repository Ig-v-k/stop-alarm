# stop-alarm

[![Build](https://github.com/Ig-v-k/stop-alarm/actions/workflows/build-apk.yml/badge.svg?branch=main)](https://github.com/Ig-v-k/stop-alarm/actions/workflows/build-apk.yml)
[![Latest release](https://img.shields.io/github/v/release/Ig-v-k/stop-alarm?label=release)](https://github.com/Ig-v-k/stop-alarm/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/Ig-v-k/stop-alarm/latest/total?label=latest%20release%20downloads)](https://github.com/Ig-v-k/stop-alarm/releases/latest)
[![Stars](https://img.shields.io/github/stars/Ig-v-k/stop-alarm?style=flat)](https://github.com/Ig-v-k/stop-alarm/stargazers)
[![Commit activity](https://img.shields.io/github/commit-activity/m/Ig-v-k/stop-alarm?label=commits%2Fmonth)](https://github.com/Ig-v-k/stop-alarm/commits/main)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.0.21-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![Android](https://img.shields.io/badge/Android-API%2026%2B-3DDC84?logo=android&logoColor=white)](https://developer.android.com/)

Офлайн-будильник для выхода на нужной остановке. Задайте время поездки и запас до
остановки — приложение разбудит вас звуком и вибрацией. Без GPS и интернета.

Функции приложения собраны в модули, которые можно включать и выключать на вкладке
«Модули». Подробности об устройстве проекта: [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

Цель и принципы улучшений — [docs/VISION.md](docs/VISION.md), план — [docs/PLAN.md](docs/PLAN.md),
изменения — [CHANGELOG.md](CHANGELOG.md), правила для агентов — [AGENTS.md](AGENTS.md).

## Установка

Скачайте APK из [последнего релиза](https://github.com/Ig-v-k/stop-alarm/releases/latest)
и откройте его на Android. При первой установке может потребоваться разрешить установку
приложений из неизвестных источников.

Для автоматических уведомлений о новых версиях можно добавить публичный репозиторий
`https://github.com/Ig-v-k/stop-alarm` в Obtainium.

## Возможности

- Таймер поездки с запасом времени до остановки.
- Будильник Android со звуком и вибрацией; остановить сигнал можно из приложения
  или уведомления.
- Модульная архитектура: функции включаются по необходимости.
- Тестовый модуль ускорения времени для проверки будильника без поездки.
- Расписание поездок (вручную или по привычкам) и тихие напоминания: перед отправлением —
  уведомление с кнопкой «Старт», а если старт забыт — «Вы уже едете?» со стартом задним числом.
  Всё офлайн; каждое включается отдельно на вкладке «Модули».
- Подсказки на основе ваших поездок: добавить привычное время в расписание, изменить запас
  будильника, если вы всё время сдвигаете его вручную. Приложение только предлагает: меняется
  что-то лишь по вашей кнопке.

## Сборка (рабочий ПК)

```powershell
.\build-apk.ps1          # тесты + APK в dist\
.\make-bundle.ps1        # C:\projekty\stop-alarm.bundle, чтобы унести домой
```

Нужны Android Studio (используется её JDK) и Android SDK. Саму Android Studio открывать
не нужно. Для JVM-тестов можно запустить `.\gradlew.bat test`.

При push в `main` GitHub Actions запускает тесты, собирает APK и публикует его в Releases.

## Проверка без поездки

Вкладка «Модули» → включить «Ускорение времени (тест)». Маршрут на 10 минут с запасом
1 минута звонит через 9 секунд. После проверки модуль выключить.
