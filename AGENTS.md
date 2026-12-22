# AGENTS.md — LostFilm New TV

Руководство для AI-агентов (Codex CLI, Claude Code и аналогов), работающих с этим репозиторием.

Android TV приложение (`com.kraat.lostfilmnewtv`) на Kotlin и Jetpack Compose for TV. Источник данных — LostFilm с поддержкой зеркал. Видео открывается во внешнем плеере. Настройка окружения, подробности протоколов и генерации профиля — в [DEVELOPMENT.md](DEVELOPMENT.md).

## Работа над изменениями

- Вноси минимальные изменения в рамках задачи. Сохраняй стиль соседнего кода и чужие правки. Не исправляй попутные проблемы.
- Указывай существенные допущения. Уточняй требования, если разные трактовки меняют результат.
- Для многошаговых задач составь короткий план с критериями проверки. Проверь затронутый сценарий и укажи, какие проверки удалось выполнить.
- Воспроизведи дефект и подтверди его причину по коду. Для исправления логики добавь регрессионный тест, покажи его падение до исправления и успех после. Одна компиляция не доказывает исправление. Если воспроизвести сбой не удалось, отдели факты от гипотез и укажи ограничения проверки.
- Перед завершением проверь `git diff --check`, `git diff --stat` и `git status --short`.

### Что требует отдельного согласования

Без явного согласования с владельцем не меняй следующие части проекта.

- Авторизация, управление сессиями, передача учётных данных между хостами, `EncryptedSessionStore` и `KeystoreCipher`.
- Форматы хранения и кеширования, ключи DataStore, схемы и миграции Room. Согласованные миграции основной БД добавляй по шаблону `data/db/Migrations.kt`, проверь регистрацию в `ALL_MIGRATIONS`, экспорт схем и тесты перехода. Не расширяй список версий с удалением данных при миграции.
- Gradle, wrapper, зависимости, `gradle/verification-metadata.xml`, CI в `.github/workflows/` и связанные скрипты. Не отключай проверку зависимостей и не увеличивай baseline ради прохождения проверок.
- Подпись APK, ключи, версионирование и release-конфигурация. Не выводи секреты, cookies, токены и ссылки с данными авторизации в логи или отчёты.

Заранее согласуй публикацию релиза, сброс данных и другие необратимые действия.

### Физический Android TV

- ADB-диагностика, чтение логов и получение сведений об устройстве не дают разрешения менять ТВ. Без явного разрешения на конкретное действие не устанавливай и не удаляй APK, не очищай данные, не меняй настройки или разрешения, не останавливай сторонние приложения или воспроизведение. Не нарушай текущее состояние ТВ.
- Перед установкой или тестами проверь `adb devices -l`. Адресуй команды через `adb -s <serial>`. Для инструментальных тестов и генерации профиля должно быть подключено только целевое устройство. При неоднозначности остановись, не отключай чужие устройства.
- `connectedDebugAndroidTest` устанавливает APK. Генерация baseline-профиля использует пакет релиза и управляет ТВ. Скрипт CI `.github/scripts/release-smoke.sh` меняет глобальные настройки анимации, устанавливает APK и перезапускает приложение. Не запускай его на пользовательском ТВ.
- UI проверяй на физическом Android TV с разрешения владельца, включая фокус и возврат с пульта. Если доступа нет, укажи, что осталось непроверенным.

## Структура и архитектура

Модули из `settings.gradle.kts` — клиент `:app` и генератор профиля `:baselineprofile` (`BaselineProfileGenerator` в `baselineprofile/`). Обычная сборка использует сохранённый профиль из `app/src/main/generated/baselineProfiles/`.

| Путь | Назначение |
|---|---|
| `app/src/main/AndroidManifest.xml`, `app/src/main/res/` | Компоненты, видимость пакетов, разрешения, строки и XML-конфигурация |
| `app/src/debug/`, `app/src/test/`, `app/src/androidTest/` | Debug-компоненты, JVM/Robolectric и тесты на устройстве соответственно |
| `app/config/`, `app/schemas/` | Статический анализ и экспорт схем Room |
| `gradle/`, `.github/workflows/`, `docs/` | Wrapper и версии, GitHub Actions, материалы проекта |

Пути пакетов указаны относительно `app/src/main/java/com/kraat/lostfilmnewtv/`. Точки входа — `LostFilmApplication` и `MainActivity`. Отдельного пакета `domain` нет. Доменные модели находятся в `data/model/`.

### UI, навигация и DI

- Kotlin — Android code style по `.editorconfig`, coroutines и Flow. В `ui/` используй функциональные Composable и state hoisting. Действия передавай ViewModel, бизнес-логику оставляй за пределами UI. Общие компоненты и тема — `ui/components/` и `ui/theme/`.
- `ui/home/` объединяет ленту, каталоги, избранное и локальное продолжение просмотра. `ui/details/` отвечает за карточку и запуск, `ui/guide/` — за серии, `ui/overview/` — за обзоры. Остальные экраны — `ui/search/`, `ui/schedule/`, `ui/history/` (история аккаунта), `ui/auth/`, `ui/settings/`.
- Для нового экрана добавь маршрут в `navigation/AppDestination.kt`, зарегистрируй `composable` в `navigation/AppNavGraphExtensions.kt` и подключи граф в `navigation/AppNavGraph.kt`. Используй фабрики маршрутов с `Uri.encode` для URL. У карточки есть необязательные `seriesTitle` и `seriesPoster`, у настроек — `section`. Вход из ТВ-канала проходит через `AppLaunchTarget`.
- Создай Composable в пакете экрана и ViewModel с `@HiltViewModel`. Зависимости предоставляй через Hilt, вручную собирай их только в тестах. Для модулей уровня приложения используй `@Module @InstallIn(SingletonComponent::class)` по образцу `di/AppModule.kt`. Сеть — `di/NetworkModule.kt`, данные — `di/DataModule.kt`, Room — `di/DatabaseModule.kt`.

### Данные и фоновые задачи

- При необходимости расширяй контракт `data/repository/LostFilmRepository.kt` и его реализацию `LostFilmRepositoryImpl`. Ленту, карточки и раздачи обрабатывают `ReleaseFeedLoader`, `ReleaseDetailsLoader` и `ReleaseTorrentLoader`. Избранное — `FavoritesRepository`, отметки — `EpisodeWatchStore`. Возвращай доменные модели, не выдавай сущности Room в UI.
- `data/network/` содержит OkHttp-клиенты. `LostFilmHttpClient` учитывает зеркала, поиск использует анонимный клиент. `data/mirror/LostFilmBaseUrl.kt` различает выбранный и активный адрес. Парсеры Jsoup в `data/parser/` преобразуют HTML в модели без сети и БД.
- В `data/auth/` метод `AuthRepository.startPhoneLogin()` запускает `PhoneLoginServer` для входа по QR. `data/settings/PhoneAddressServer.kt` принимает адрес TorrServe или зеркала. Оба используют `LanHttpServer` и открытый HTTP в доверенной локальной сети. Вход с ТВ и проверку сессии обслуживают `LostFilmLoginClient` и `LostFilmSessionVerifier`. Сессию хранит `EncryptedSessionStore` с `data/security/KeystoreCipher.kt`.
- `LostFilmDatabase` и `ReleaseDao` хранят кеш релизов, карточек, страниц и избранного. Порог свежести новинок — 30 минут, карточек — 6 часов, релизов избранного — 15 минут. `LostFilmRepositoryImpl` при очистке применяет окно хранения 7 дней. Позиции находятся в отдельной `ProgressDatabase` и переживают очистку кеша через `AppCacheCleaner`.
- `tvchannel/` публикует каналы через `HomeChannelSyncManager` и `AndroidHomeChannelPublisher`. Фоновое обновление выполняет `HomeChannelBackgroundRefreshRunner`. `updates/` проверяет GitHub Releases, `ApkSignatureVerifier` сверяет пакет и сертификаты до передачи APK установщику. Фоновые задачи обоих пакетов используют WorkManager с `HiltWorkerFactory` из `di/WorkManagerModule.kt`.

## Воспроизведение

`platform/torrserve/` отвечает за серверные API, буферизацию и запуск клиентов. В `playback/` находятся интеграция ViMu, сервер плейлиста, учёт прогресса и `PlaybackPreferencesStore` поверх Preferences DataStore. В `ui/settings/PlaybackSettingsSection.kt` качество, автоотметки, автопереход и запоминание позиции настраиваются независимо.

### Выбор способа запуска

1. В карточке анонимному зрителю предлагается вход. Для раздачи LostFilm `DetailsRoute` сначала вызывает `PlaylistViewModel.open` (`useVimuIntegration` включён в графе). При `false` вызывается `TorrServeActionHandler.open`. Ошибка буферизации завершает попытку.
2. Учитывай фактический адрес TorrServe из настроек, по умолчанию `http://127.0.0.1:8090`. `TorrentServerClient.detect` сначала проверяет MatriX через `/echo` и при неудаче через `POST /settings` с действием `get`, затем при необходимости SiLO. `TorrServeLinkBuilder` проверяет источник, `serverMagnet` получает magnet из ссылки или скачанного торрента. В обычном режиме приложение передаёт URL потока от любого из этих серверов внешнему плееру через `TorrServeLauncher.launchVideo` (`ACTION_VIEW`, `video/*`).
3. При недоступности сервера или отказе добавить magnet обработчик может запустить установленные клиенты. Сначала пробует MatriX (`PlayActivity`, файл через `content://` или ссылка), затем SiLO (`MagnetActivity`, magnet). Ошибка запуска плеера с готовым URL не вызывает повторного добавления торрента.

### Плейлист и позиция — только ViMu с сервером MatriX

- Нужен ViMu (`net.gtvbox.videoplayer`) с поддержкой `application/vnd.gtvbox.filelist`. Другой назначенный HTTP-видеоплеер исключает интеграцию. Для одиночного запуска ViMu должен быть назначен по умолчанию. Без назначенного плеера нужно минимум два элемента. SiLO поддерживает обычный запуск.
- Если включён автопереход и известны номера сезона и серии, `playback/EpisodePlaylist.kt` строит список из гида от выбранной серии. Список может охватывать несколько сезонов, дубли удаляются, спецвыпуски идут отдельно. Следующие серии должны иметь корректную дату выхода не позже сегодняшней. Просмотренные серии остаются. Переключает элементы сам ViMu.
- `PlaylistSources` в `ui/details/PlaylistViewModel.kt` готовит первый поток заранее. `PlaylistServer` слушает только `127.0.0.1` на динамическом порту. Для следующих URL с UUID первый GET запускает подготовку с учётом предпочтительного качества, HEAD её не запускает. `MatrixStream` перенаправляет на открытый поток или проксирует защищённый с поддержкой Range, не передавая ViMu заголовок авторизации.
- Через `StartActivityForResult` отправляется `ACTION_VIEW`. В `asusfilelist` идут локальные URL, в `asusnamelist` — названия в том же порядке. Для элементов гида `PlaylistMetadata` ставит код SxxExx в начале названия ViMu и в конце заголовка MatriX. `startfrom` задаёт позицию первого элемента в мс (0 при старте заново), `forceresume=false` не запрашивает принудительное возобновление самим плеером.
- Сеть требует `INTERNET`. Пока открыт плеер, `PlaylistService` работает с уведомлением как foreground service типа `mediaPlayback` (`FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK`). Сервером владеет ViewModel. При возврате или `onCleared` она закрывает сервер и наблюдение, убирает оверлей и останавливает службу. `SYSTEM_ALERT_WINDOW` нужен только для показа загрузки следующих серий поверх плеера.

### События, прогресс и отметки

- Для наблюдения во время просмотра нужен системный доступ к уведомлениям. `VimuNotificationListener` в `playback/PlaylistService.kt` защищён `BIND_NOTIFICATION_LISTENER_SERVICE` и не обрабатывает содержимое уведомлений. `VimuSessions` через `MediaSessionManager` выбирает сессию ViMu и подписывается на `MediaController.Callback`. Из `PlaybackState` берёт свежие PLAYING/PAUSED и позицию, из метаданных — длительность и заголовок. Позиция и длительность должны быть положительными, заголовок должен точно совпасть с названием загруженного элемента.
- Без доступа запуск возможен, но нет событий сессии. При возврате приложение сопоставляет `url` или URI результата с локальными URL. Без URL оно распознаёт только одиночный элемент. Код 0 позволяет учесть валидные `position` и `duration`. Конец последнего элемента подтверждает код 1 либо код 2 при положительных значениях и позиции не раньше чем за 500 мс до конца. Код 4 означает ошибку.
- `PositionTracker` сохраняет позицию с 30 секунд по событиям с интервалом 12 секунд, а также при паузе, смене серии и выходе. При достижении 95% или подтверждённом конце позиция сбрасывается. `ViewingProgress` пишет через `ProgressDao` по пути релиза без хоста и параметров, ноль удаляет запись. Продолжение начинается на 5 секунд раньше, минимум с нуля. Отключение запоминания скрывает позиции и прекращает запись, сохраняя прежние данные.
- Автоотметка на LostFilm требует режима `AUTO`, сессии аккаунта и `playEpisodeId`. Когда ViMu сообщает PLAYING для элемента с большим индексом, `PlaylistProgress` один раз возвращает для отметки индекс предыдущей воспроизводившейся серии. Подтверждённый конец последней позволяет отметить её даже без MediaSession. Достижение 95% само по себе отметку не отправляет.
- При обычном запуске `DetailsViewModel` хранит ожидаемый возврат в `SavedStateHandle`. На `ON_RESUME` отметка возможна, если от успешного запуска прошло не менее 10 минут (для старого состояния без времени проверка пропускается). Оба пути используют `markEpisodeWatched` и `setEpisodeWatched`. Режим `DISABLED` отключает автоотметки.

## Сборка и проверки

Используй только `./gradlew` из корня. Gradle 9.3.1 задан в `gradle/wrapper/gradle-wrapper.properties`, AGP 9.1.1 и Kotlin 2.4.20 (плагины Compose и serialization) — в `gradle/libs.versions.toml`. Сборка на JDK 17, задачи `Test` модуля приложения (включая Robolectric) используют toolchain JDK 21. В `app/build.gradle.kts` заданы compileSdk 37, targetSdk 36, minSdk 28.

### Минимальные локальные проверки

Проверь затронутый сценарий. Для изменений кода запусти unit-тесты и Android Lint, для проверки сборки — `assembleDebug`. Для нового парсера и нетривиальной логики обязательны unit-тесты. HTML-фикстуры находятся в `app/src/test/resources/fixtures/`, их читает `fixture()` из `FixtureLoader.kt`.

```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:lint
./gradlew assembleDebug
```

Debug APK — `app/build/outputs/apk/debug/app-debug.apk`, пакет `com.kraat.lostfilmnewtv.debug` устанавливается отдельно от релиза.

### Полные локальные проверки

Для существенных изменений выполни набор Gradle-команд из задания `verify` и проверь затронутый сценарий.

```bash
./gradlew --no-parallel testDebugUnitTest :app:koverHtmlReportDebug :app:koverXmlReportDebug :app:koverVerify
./gradlew --no-parallel :app:ktlintCheck :app:detekt
./gradlew --no-parallel lint
./gradlew --no-parallel assembleRelease
```

Kover проверяет минимум 72% строк и 71% инструкций с фильтрами из `app/build.gradle.kts`. CI отдельно ограничивает число записей в `app/config/ktlint-baseline.xml` (0) и `app/config/detekt-baseline.xml` (274). Правила detekt дополняет `app/config/detekt.yml`.

### На устройстве и в CI

- Соблюдай правила для ТВ выше. Команда для полного набора на устройстве — `./gradlew :app:connectedDebugAndroidTest`. Тесты нацелены на debug-пакет, используют `HiltTestRunner`, `TestDataModule` и `TestNetworkModule`. Помимо Compose и навигации пультом есть проверки LAN, сессии и подписи APK.
- Для воспроизведения начни с `EpisodePlaylistTest`, `PlaylistServerTest`, `PositionTrackerTest`, `ViewingProgressTest`, `PlaylistMetadataTest`, `DetailsViewModelTest`, `TorrentServerClientTest` и `TorrServeActionHandlerTest`. С разрешения владельца на тестовом ТВ отдельно проверь ViMu с MatriX (переход, возврат, продолжение, наличие и отсутствие доступа к уведомлениям) и обычный запуск с SiLO.

В `pull-request-checks` после `verify` задание `android-tv-tests` сначала проверяет запуск минифицированного release APK с debug-подписью на эмуляторе Android TV. Далее выполняются инструментальные тесты debug-сборки.

| Событие | Образ Android TV | Тесты |
|---|---|---|
| PR в `main` | API 28 | `AnonymousBrowsingSmokeTest` и `ApkSignatureVerifierInstrumentedTest` |
| Push в `main` | API 36 | Полный набор |
| Ручной запуск | API 34 | Полный набор |

`update-verification-metadata` обновляет хеши для PR Renovate из этого репозитория, кроме `renovate/configure`. Для отправки изменений в ветку PR нужен `RENOVATE_METADATA_PUSH_TOKEN` с правом записи Contents. Ручной запуск не отправляет коммит.

## Локальная release-сборка и публикация

- `./gradlew assembleRelease` включает R8 и сокращение ресурсов. Результат — `app/build/outputs/apk/release/app-release.apk`. При неполной конфигурации подписи Gradle выбирает `signingConfigs.debug`. Такой APK предназначен для проверки и не подлежит публикации. У него пакет официального релиза, но другой сертификат. Не удаляй установленный релиз ради проверки.
- Для `signingConfigs.release` нужен непустой `ANDROID_KEYSTORE_PATH` (приоритет) или `ANDROID_KEYSTORE_BASE64`, а также непустые `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`. При неверном пути или пароле сборка может завершиться ошибкой.
- Публикация требует отдельного разрешения. Workflow `release` запускается вручную на `main` и требует успешного `pull-request-checks` именно для push того же SHA. Он проверяет четыре секрета (Base64, оба пароля и alias), передаёт путь к декодированному хранилищу и задаёт `releaseVersionCode` и `releaseVersionName`. Не меняй их вручную.
- Перед созданием GitHub Release workflow проверяет APK через `apksigner verify` и архивирует R8 mapping. В релиз входят APK и файл `.sha256`. Успешная локальная сборка или проверка подписи сама по себе не подтверждает использование ключа публикации.
