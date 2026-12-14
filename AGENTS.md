# AGENTS.md — LostFilm New TV

Руководство для AI-агентов (Codex CLI, Claude Code и аналогов), работающих с этим репозиторием.

---

## Что это за проект

Android TV приложение (`com.kraat.lostfilmnewtv`) для просмотра новых релизов и избранного с lostfilm.today. Для входа с телефона приложение запускает локальный HTTP-сервер на телевизоре.

---

## Структура репозитория

```
app/                        Android TV клиент (Kotlin, Jetpack Compose for TV)
  src/main/java/com/kraat/lostfilmnewtv/
    data/
      auth/                 QR-авторизация, хранение сессии
      db/                   Room: ReleaseDao, сущности, миграции
      model/                доменные модели (ReleaseSummary, ReleaseDetails, …)
      network/              OkHttp-клиенты: LostFilmHttpClient, LostFilmLoginClient
      parser/               Jsoup-парсеры HTML-страниц lostfilm.today
      repository/           LostFilmRepository / LostFilmRepositoryImpl
    di/                     Hilt-модули (AppModule, DataModule, NetworkModule, …)
    navigation/             AppNavGraph, AppDestination
    platform/torrserve/     Интеграция с TorrServe
    playback/               Настройки качества воспроизведения
    tvchannel/              Публикация канала на главном экране Android TV
    updates/                Проверка обновлений через GitHub Releases
    ui/                     Compose-экраны: home, details, guide, overview, search, schedule, history, settings, auth
  src/test/                 JVM unit-тесты (парсеры, DAO, poster resolver)
  src/androidTest/          Instrumented UI-тесты (Hilt + Compose Test)

docs/                       Дополнительная документация
```

---

## Окружение разработчика

| Зависимость | Версия |
|---|---|
| JDK | 17 (Temurin) для сборки, 21 для unit-тестов Robolectric |
| Android SDK | compileSdk 37, targetSdk 36, minSdk 28 |
| Gradle | через wrapper `./gradlew` |

Не вызывай `gradle` напрямую — только `./gradlew`.

---

## Команды сборки и проверок

### Android / Kotlin

```bash
# Все проверки, которые прогоняет CI на каждый PR:
./gradlew testDebugUnitTest lint

# Только unit-тесты:
./gradlew :app:testDebugUnitTest

# Только lint:
./gradlew :app:lint

# Debug APK:
./gradlew assembleDebug
# → app/build/outputs/apk/debug/app-debug.apk

# Release APK (нужны переменные окружения с ключами — см. ниже):
./gradlew assembleRelease

# Instrumented UI-тесты (требует подключённого устройства Android TV):
./gradlew :app:connectedDebugAndroidTest
```

Debug-сборка использует пакет `com.kraat.lostfilmnewtv.debug` и устанавливается отдельно от релиза. Инструментальные тесты нацелены на debug-пакет.

Проверяй UI на физическом устройстве Android TV. Перед установкой APK или запуском инструментальных тестов проверь список устройств через `adb devices -l`. Если устройств несколько, выбери целевое по серийному номеру через `adb -s <serial>` для команд ADB и оставь подключённым только целевое устройство перед запуском инструментальных тестов.

---

## CI (GitHub Actions)

**`pull-request-checks`** — срабатывает на push/PR в `main` и при ручном запуске (`workflow_dispatch`), устанавливает JDK 17 и 21 для `verify` (unit-тесты, Kover, ktlint, detekt, lint и сборка release). Android TV smoke-тест PR идёт на API 28, полный набор при push в `main` — на API 28, 34 и 36, а при ручном запуске — на API 34.

**`release`** — запускается вручную через Run workflow, требует успешный `pull-request-checks` для того же push-коммита в `main`, затем создаёт подписанный release APK и GitHub Release.

**`update-verification-metadata`** — для отправки коммита в ветку Renovate использует секрет `RENOVATE_METADATA_PUSH_TOKEN`. Укажите fine-grained PAT с доступом `Contents: Read and write` для этого репозитория. Отправка коммита запускает проверки PR.

Переменные окружения для release-сборки:
- `ANDROID_KEYSTORE_PATH` или `ANDROID_KEYSTORE_BASE64`
- `ANDROID_KEYSTORE_PASSWORD`
- `ANDROID_KEY_ALIAS`
- `ANDROID_KEY_PASSWORD`

---

## Архитектура приложения

### Слои

```
UI (Jetpack Compose for TV)
  └─ ViewModel (Hilt, coroutines)
       └─ Repository (LostFilmRepositoryImpl)
            ├─ LostFilmHttpClient  →  lostfilm.today (OkHttp + Jsoup)
            └─ ReleaseDao          →  Room (SQLite)
```

### Навигация

Управляется `AppNavGraph` (Navigation Compose). Экраны:

| Маршрут | Описание |
|---|---|
| `home` | Лента новых релизов + избранное; переключение одной кнопкой |
| `details/{detailsUrl}` | Карточка релиза: постер, описание, торрент-ссылки, избранное |
| `series-overview/{detailsUrl}` | Обзор сериала |
| `series-guide/{detailsUrl}` | Сезоны и эпизоды с отметками просмотра |
| `movie-overview/{detailsUrl}` | Обзор фильма |
| `search` | Поиск по названию |
| `history` | История просмотра по сериалам (требуется вход) |
| `schedule` | Расписание выхода серий |
| `settings` | Качество, TV-канал, обновления, аккаунт |
| `auth` | QR-авторизация |

### Авторизация

`AuthRepository.startPhoneLogin()` запускает `PhoneLoginServer` на телевизоре. QR-код открывает страницу входа в браузере телефона в той же локальной сети. Приложение также поддерживает ввод логина и пароля на телевизоре через `LostFilmLoginClient`. Сессия хранится локально в `EncryptedSessionStore`.

### Кеш данных

Room хранит `ReleaseSummaryEntity` и `ReleaseDetailsEntity`. Страница считается свежей 6 часов, удаляется через 7 дней (`FRESH_WINDOW_MS`, `RETENTION_WINDOW_MS` в `LostFilmRepositoryImpl`).

### Воспроизведение

Приложение использует адрес TorrServe из настроек. По умолчанию это `http://127.0.0.1:8090`. При проверке воспроизведения учитывай настроенный сервер. Основные классы — `TorrServeAvailabilityProbe`, `TorrServeLinkBuilder` и `TorrServeActionHandler`.

### Android TV Home Channel

`HomeChannelSyncManager` публикует программы в канал лаунчера. Фоновое обновление — `HomeChannelBackgroundRefreshRunner` через WorkManager.

---

## Добавление нового экрана

1. Добавь маршрут в `AppDestination.kt`.
2. Зарегистрируй `composable(...)` в `AppNavGraph.kt`.
3. Создай ViewModel с `@HiltViewModel`.
4. Создай Composable в `ui/<feature>/`.
5. Если нужны новые данные — расширь `LostFilmRepository` и `LostFilmRepositoryImpl`.

---

## Добавление нового Hilt-модуля

Используй `@Module @InstallIn(SingletonComponent::class)` (см. `AppModule.kt`). Для сетевых зависимостей — `NetworkModule.kt`, для базы данных — `DatabaseModule.kt`.

---

## Тесты

### Unit-тесты (`src/test`)

Тестируют парсеры (`LostFilmListParserTest`, `LostFilmDetailsParserTest`, …), DAO-запросы (`ReleaseDaoChannelQueryTest`). Фикстуры HTML хранятся рядом с тестами, загружаются через `FixtureLoader`.

Правило: новый парсер или нетривиальная логика — обязательно с unit-тестами.

### UI/Instrumented тесты (`src/androidTest`)

Покрывают основные пользовательские сценарии:
- `HomeScreenTest` — лента, переключение режимов
- `DetailsScreenTest` — карточка релиза
- `AuthScreenTest` — QR-авторизация
- `AnonymousBrowsingSmokeTest` — работа без аккаунта
- `SettingsScreenFocusTest` — фокус-навигация пультом

Используют `TestDataModule` и `TestNetworkModule` для подмены зависимостей.

---

## Стиль кода

- Kotlin: стандартный Android code style, coroutines + Flow для асинхронщины.
- Compose: функциональные composables, state hoisting, никакого бизнес-логики в UI.
- DI: Hilt везде, вручную конструировать зависимости только в тестах.
- Репозиторий возвращает доменные модели, а не сущности Room напрямую.
- Парсеры (`data/parser/`) не должны знать ни про сеть, ни про БД — только HTML → модели.

---

## Что не трогать без явной задачи

- `EncryptedSessionStore` — работает с ключами KeyStore, легко сломать.
- `Migrations.kt` — миграции Room необратимы; новую миграцию добавлять строго по шаблону уже существующих.
- `build.gradle.kts` — версионирование APK управляется CI через `releaseVersionCode` / `releaseVersionName`; не меняй их вручную.
- `.github/workflows/` — без согласования с владельцем проекта.

---

## Согласование действий

Заранее согласуй публикацию релиза, сброс данных приложения на ТВ и другие необратимые действия.

---

## Работа над изменениями

- Вноси минимальные изменения в рамках задачи. Сохраняй стиль соседнего кода и чужие правки.
- Указывай существенные допущения. Уточняй требования, если разные трактовки меняют результат.
- Для многошаговых задач составь короткий план с критериями проверки. Проверь затронутый сценарий и укажи, какие проверки удалось выполнить.
