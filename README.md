# stop-alarm

Будильник, чтобы не проехать свою остановку. Без GPS и без интернета: таймер на время
поездки, разные способы разбудить. Каждая функция — модуль, который включается в приложении
(вкладка «Модули»). Архитектура: [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

## Сборка (рабочий ПК)

```powershell
.\build-apk.ps1          # тесты + APK в dist\
.\make-bundle.ps1        # C:\projekty\stop-alarm.bundle, чтобы унести домой
```

Нужны Android Studio (берётся её JDK) и Android SDK. Саму Android Studio открывать не нужно.

## Дома: первый раз

1. На GitHub создать **пустой приватный** репозиторий `stop-alarm` (без README).
2. ```
   git clone C:\путь\к\stop-alarm.bundle stop-alarm
   cd stop-alarm
   git remote set-url origin https://github.com/<логин>/stop-alarm.git
   git push -u origin main
   ```
3. Во вкладке **Actions** дождаться зелёной сборки: APK появится в **Releases**.

## Дома: следующие разы

```
git pull C:\путь\к\stop-alarm.bundle main
git push
```

## Телефон

- **Без Obtainium:** скачать APK из Releases (или получить файл любым способом) и открыть.
  Один раз разрешить «установку из неизвестных источников».
- **С Obtainium:** репозиторий приватный, поэтому сначала в Obtainium → Настройки → GitHub
  вставить токен (GitHub → Settings → Developer settings → Fine-grained token, доступ
  только к `stop-alarm`, Contents: Read). Потом «Добавить приложение» →
  `https://github.com/<логин>/stop-alarm`. Новые версии Obtainium покажет сам.

## Проверка без поездки

Вкладка «Модули» → включить «Ускорение времени (тест)». Маршрут на 10 минут с запасом
1 минута звонит через 9 секунд. После проверки модуль выключить.
