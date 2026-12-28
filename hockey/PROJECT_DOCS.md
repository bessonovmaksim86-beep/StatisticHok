# Hockey Statistics — Desktop + Android

Аналитическая система для хоккейных ставок: бэкенд на Spring Boot + React (desktop) и автономное Android-приложение на Kotlin + Jetpack Compose.

## Архитектура

### Desktop (веб-интерфейс)
- **Backend**: Spring Boot 3.4.1, JPA/Hibernate, MySQL
- **Frontend**: React 18 + Vite, Recharts для графиков
- **Порт**: 8080 (API), 3000 (dev-сервер)
- **База**: MySQL 8.0, таблица `hockey_stats`

### Android (мобильное приложение)
- **Язык**: Kotlin 2.0.20
- **UI**: Jetpack Compose (Material 3)
- **База**: Room 2.6.1 (SQLite)
- **Минимальная версия**: Android 8.0 (API 26)
- **Целевая версия**: Android 14 (API 34)
- **Автономность**: все расчёты на устройстве, без сервера

## Структура проекта

```
hockey/
├── backend/                 # Spring Boot API
│   ├── src/main/java/ru/hockey/stats/
│   │   ├── calc/           # Расчёты: ROI, серии, алерты
│   │   ├── feed/           # Фиды букмекеров: Marathon, BetCity, line4bet
│   │   ├── repo/           # Репозитории JPA
│   │   ├── service/        # Бизнес-логика
│   │   └── web/            # REST-контроллеры
│   └── src/main/resources/
│       └── application.properties
├── frontend/               # React UI
│   ├── src/
│   │   ├── tabs/          # Вкладки: Dashboard, Games, Stats, Predictions
│   │   └── api.js         # API-клиент
├── android/               # Android-приложение
│   ├── app/src/main/java/ru/hockey/stats/
│   │   ├── alert/         # Логика алертов по просадке
│   │   ├── calc/          # Маркировка рынков
│   │   ├── data/db/       # Room: сущности, DAO, база
│   │   ├── data/importdump/ # Импорт дампа из MySQL
│   │   ├── feed/          # Фиды: MarathonFeed, BetCityFeed
│   │   ├── notify/        # Уведомления (WorkManager)
│   │   └── ui/            # Compose UI: MainActivity, AlertsViewModel
│   └── app/src/main/assets/
│       └── dump.json.gz   # Стартовый дамп из MySQL
└── tools/                 # Утилиты
    ├── export_dump.js     # Экспорт дампа из MySQL
    └── verify_*.js        # Проверка парсеров и логики
```

## Ключевые компоненты

### Расчёты (calc/)
- **RoiCalculator**: расчёт ROI, серий непопаданий (currentStreak, maxStreak)
- **StreakTracker**: отслеживание серий для алертов
- **MarketLabels**: человекочитаемые названия рынков

### Алерты (alert/)
- **DrawdownAlerts**: поиск рынков, у которых текущая просадка достигла максимума или отстала на 1
- **Условие**: `currentStreak >= maxStreak - 1` при `maxStreak >= 2`
- **Уведомление**: push при просадке «3 из 3 макс» или «2 из 3 (ещё одна — новый рекорд)»

### Фиды (feed/)
- **MarathonFeed**: Marathonbet API (турниры → рынки батчем)
- **BetCityFeed**: BetCity API (события → рынки)
- **line4bet**: архив котировок (не реализован в Android)

### Импорт дампа (importdump/)
- **DumpImporter**: загрузка `dump.json.gz` из assets в Room
- **Содержимое**: лиги, команды, матчи, периоды, прогоны, статистика рынков, котировки
- **Размер**: ~1 МБ сжатый, ~11 МБ в базе

## База данных

### Схема Room (Android)
```kotlin
@Entity GameEntity          // Матчи
@Entity GamePeriodEntity    // Периоды матча
@Entity LeagueEntity        // Лиги
@Entity TeamEntity          // Команды
@Entity CalcRunEntity       // Прогоны расчётов
@Entity MarketStatEntity    // Статистика рынков
@Entity OddsLineEntity      // Котировки
@Entity PredictionEntity    // Прогнозы
@Entity PickSelectionEntity // Отметки «в подбор»
```

### Таблицы MySQL (backend)
- `league`, `team`, `game`, `game_period`
- `calc_run`, `market_stat`, `prediction`
- `odds_line`, `pick_selection`

## Сборка

### Backend
```bash
cd hockey/backend
./mvnw clean package
java -jar target/hockey-stats-0.1.0.jar
```

### Frontend
```bash
cd hockey/frontend
npm install
npm run dev      # http://localhost:3000
npm run build    # production build
```

### Android
```bash
cd hockey/android
./gradlew assembleDebug
# APK: app/build/outputs/apk/debug/app-debug.apk
```

Или используйте скрипт (обходит проблему со скобками в пути):
```bash
./build-apk.bat assembleDebug
```

## Эмулятор

### Установка (уже выполнено)
- Android SDK: `C:\Android\Sdk`
- System image: `system-images;android-34;google_apis;x86_64`
- AVD: `test_phone` (Pixel 5, Android 14)

### Запуск
```bash
C:\Android\Sdk\emulator\emulator.exe -avd test_phone
```

### Установка APK
```bash
C:\Android\Sdk\platform-tools\adb.exe install hockey/android/app/build/outputs/apk/debug/app-debug.apk
```

## Логика алертов

### Условие срабатывания
```kotlin
currentStreak >= maxStreak - NEAR_MAX_GAP  // NEAR_MAX_GAP = 1
maxStreak >= MIN_HISTORY                    // MIN_HISTORY = 2
```

### Что считается
- **Серия непопаданий** (`currentStreak`): сколько ставок подряд не зашло
- **Максимальная серия** (`maxStreak`): худшая such серия в истории метода
- **Пример**: «Просадка 3 из 3 макс» или «Просадка 2 из 3 (ещё одна — новый рекорд)»

### Проверка
Логика сверена с бэкендом: 308 комбинаций, 0 расхождений (`tools/verify_alerts.js`).

## Фиды букмекеров

### Marathon
- **API**: `https://marathonbet.ru/eag/event-line/api/v1`
- **Заголовки**: `X-PAN-SOURCE`, `X-PAN-TARGET`, `X-PAN-VERSION`
- **Двухшаговая загрузка**: список турниров → рынки батчем `POST /events`
- **Коэффициент**: хранится дробью `price={n,d}`, десятичное = `n/d + 1`

### BetCity
- **API**: `https://ad.betcity.ru/d/off/events?ids_sp=7`
- **Проверка**: 102 события, 86 с рынком исхода

### line4bet
- **Архив котировок**: не реализован в Android (только backend)

## Проверка парсеров

### Marathon
```bash
node tools/verify_marathon.js
```
Результат: 40/40 ставок распарсено (фора).

### BetCity
```bash
node tools/verify_betcity.js
```

### Алерты
```bash
node tools/verify_alerts.js
```
Результат: 308/308 совпадений с бэкендом.

## Статистика по матчам

### Desktop (Stats.jsx)
Таблица «Рынки метода»:
- Метод, Рынок, Команда, Сторона, Линия
- Прошло, Не прошло, Возврат, Выход (hitRate), ROI
- Выборка, Просадка (currentStreak), Макс. просадка, Ср. просадка

### Android (вкладка «Статистика»)
Карточки рынков с теми же данными:
- Название ставки: «тотал хозяев меньше (3,5)»
- Выход: 83.0%, ROI: +75.0%
- Прошло 406, Не прошло 83, Выборка 489
- Просадка 0, Макс 6, Ср. 1.25

## Вкладки Android-приложения

1. **Алерты**: рынки, у которых просадка достигла максимума
2. **Статистика**: все рынки метода с ROI и сериями
3. **Матчи**: список матчей с фильтрами (Все / Сыгранные / Будущие) и поиском

## Импорт дампа

### Экспорт из MySQL
```bash
node tools/export_dump.js
```
Создаёт `hockey/android/app/src/main/assets/dump.json.gz` (~1 МБ).

### Импорт в Android
При первом запуске приложение автоматически импортирует дамп в Room.
Проверить:adb shell "run-as ru.hockey.stats sqlite3 databases/hockey_stats.db 'SELECT COUNT(*) FROM game;'"

## Особенности

### Автономность Android
- Все расчёты на устройстве
- Нет зависимости от сервера
- Данные обновляются через фиды букмекеров

### Серия непопаданий
Считается **по всей хронологии метода**, не режется сезоном. Строки разных сезонов одного рынка несут одинаковые `currentStreak`/`maxStreak` — дубли убираются по ключу рынка.

### ROI и выборка
- **ROI**: показывается только у рынков с реальной линией букмекера (`priced > 0`)
- **Выборка**: `wins + losses` (без возвратов)

## Известные ограничения

1. **line4bet** не реализован в Android (только backend)
2. **Winline/Mostbet/Pari** недоступны (SPA-заглушки, DNS не резолвится)
3. **Пересчёт серий** на телефоне не возможен: в БД нет по-матчевой истории исходов, только агрегаты

## Дальнейшая работа

### Возможные улучшения
1. Реализовать фид line4bet в Android
2. Добавить графики (как на desktop): сравнение методов, динамика по сезонам
3. Реализовать пересчёт серий на телефоне (требует экспорта по-матчевой истории)
4. Добавить экспорт статистики из Android
5. Синхронизация с сервером (опционально)

### Тестирование
- Эмулятор запущен: AVD `test_phone` (Pixel 5, Android 14)
- Проверка UI: `adb shell uiautomator dump`
- Скриншоты: `adb shell screencap -p /sdcard/screen.png && adb pull /sdcard/screen.png`

## Репозитории

- **origin**: `git@github.com:bessonovmaksim86-beep/statistic.git`
- **statistichok**: `git@github.com:bessonovmaksim86-beep/StatisticHok.git`

## Контакты

Проект создан для анализа хоккейных ставок и алертов по просадке.