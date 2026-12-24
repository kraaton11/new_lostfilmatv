# Руководство для разработчиков

Документация для разработчиков, желающих собрать приложение из исходников, внести изменения или контрибьютить в проект.

## Требования для разработки

| Зависимость | Версия |
|---|---|
| JDK | 17 для сборки и 21 для unit-тестов Robolectric |
| Android SDK | compileSdk 37.1, targetSdk 36, minSdk 28 |
| Android Gradle Plugin | 9.5.3 |
| Kotlin (плагины Compose и serialization) / KSP | 2.4.20 / 2.3.16 |
| Gradle | 9.6.0 (через `./gradlew`) |

Версии плагинов заданы в `gradle/libs.versions.toml`, дистрибутив Gradle — в `gradle/wrapper/gradle-wrapper.properties`. Используйте только wrapper. Для сборки используется JDK 17, а для тестов Robolectric — JDK 21. При отсутствии локального JDK 21 Gradle при наличии сети может скачать его через Foojay при запуске тестов. Список обнаруженных JDK показывает `./gradlew -q javaToolchains`, а путь к локальной JDK можно указать в `~/.gradle/gradle.properties` через `org.gradle.java.installations.paths`.

## Сборка из исходников

### Клонирование репозитория

```bash
git clone https://github.com/kraaton11/new_lostfilmatv.git
cd new_lostfilmatv
```

### Debug сборка

```bash
./gradlew assembleDebug
```

Debug APK будет доступен:

```text
app/build/outputs/apk/debug/app-debug.apk
```

### Установка через ADB

```bash
adb connect 192.168.x.x:5555
adb devices -l
adb -s 192.168.x.x:5555 install app/build/outputs/apk/debug/app-debug.apk
```

Debug APK использует пакет `com.kraat.lostfilmnewtv.debug` и устанавливается отдельно от release. Для инструментальных тестов оставьте подключённым только целевое устройство Android TV.

## Разработка

### Основные команды

Полный набор команд для задания `verify` в `pull-request-checks`

```bash
./gradlew --no-parallel testDebugUnitTest :app:koverHtmlReportDebug :app:koverXmlReportDebug :app:koverVerify
./gradlew --no-parallel :app:ktlintCheck :app:detekt
./gradlew --no-parallel lint
./gradlew --no-parallel assembleRelease
```

Отдельные команды:

```bash
# Unit-тесты
./gradlew :app:testDebugUnitTest

# Линтеры и покрытие
./gradlew :app:lint :app:ktlintCheck :app:detekt
./gradlew :app:koverVerify

# Сборка debug APK
./gradlew assembleDebug

# Instrumented тесты (требуют подключённое устройство Android TV)
./gradlew :app:connectedDebugAndroidTest
```

### Сбой инкрементальной сборки KSP

Если задача `:app:kspDebugUnitTestKotlin` завершается с сообщением `Number of loaded files in snapshots differs`, очистите результаты сборки модуля и повторите тесты.

```bash
./gradlew :app:clean :app:testDebugUnitTest
```

## Release-сборка

### Подготовка

Для подписи ключом публикации настройте переменные окружения:

```bash
export ANDROID_KEYSTORE_PATH=/path/to/keystore.jks
export ANDROID_KEYSTORE_PASSWORD=your_keystore_password
export ANDROID_KEY_ALIAS=your_key_alias
export ANDROID_KEY_PASSWORD=your_key_password
```

Вместо пути можно передать содержимое хранилища в Base64. Пароли и alias по-прежнему нужны. Непустой `ANDROID_KEYSTORE_PATH` имеет приоритет. Вариант для GNU base64:

```bash
unset ANDROID_KEYSTORE_PATH
export ANDROID_KEYSTORE_BASE64=$(base64 -w 0 keystore.jks)
```

### Версионирование

Версию release APK задаёт CI через параметры Gradle `-PreleaseVersionCode` и `-PreleaseVersionName`. Для локальной проверки значения по умолчанию — `1` и `0.1.0`. В workflow публикации это номер запуска и `vYYYY.MM.DD.<номер запуска>` по UTC.

### Сборка

```bash
./gradlew assembleRelease
```

Вариант `release` включает R8 и сокращение ресурсов. При успешной сборке путь в обоих случаях один:

```text
app/build/outputs/apk/release/app-release.apk
```

- В `app/build.gradle.kts` условие `hasReleaseSigning` проверяет наличие объекта файла хранилища и трёх непустых параметров (оба пароля и alias). При выполнении условия применяется `signingConfigs.release`. Неверный путь или пароль могут привести к ошибке сборки.
- При неполной конфигурации Gradle выбирает `signingConfigs.debug`. Такой APK можно установить для проверки, но публиковать его нельзя. У него тот же пакет `com.kraat.lostfilmnewtv`, что у официального релиза. При разных сертификатах установить один поверх другого как обновление не получится.
- При прямом использовании Base64 Gradle создаёт `app/build/generated/signing/release-keystore.jks` только при отсутствии файла. Учитывайте это при смене ключа. Workflow публикации сам декодирует секрет во временный файл и передаёт путь.

## Авторизация LostFilm

- **С телефона по Wi‑Fi.** При выборе входа с телефона приложение запускает встроенный HTTP-сервер `LanHttpServer` (инфраструктура в `data/network`, обработчики — `PhoneLoginServer`/`PhoneAddressServer`) на телевизоре. QR-код открывает локальную страницу входа в браузере телефона. Телефон и телевизор должны быть в одной локальной сети. Данные до ТВ идут открытым HTTP. Используйте доверенную сеть. `PhoneAddressServer` обслуживает отдельный сценарий ввода адреса TorrServe или зеркала.
- **На телевизоре.** Логин, пароль и капчу можно ввести прямо в приложении. Запросы входа отправляются с телевизора в LostFilm, а сессия сохраняется локально в `EncryptedSessionStore` (сериализованное состояние, `KeystoreCipher`). За вход и проверку сессии отвечают `AuthRepository`, `LostFilmLoginClient` и `LostFilmSessionVerifier`.
- `accountOrigins` в `LostFilmHttpClient.kt` включает встроенные зеркала и выбранный пользователем адрес с вариантами хоста с www и без него. Это важно при проверке перенаправлений и передачи сессии.

## Стек технологий

### Android клиент

- **Язык:** Kotlin 2.x
- **UI:** Jetpack Compose for TV
- **Навигация:** Navigation Compose
- **DI:** Hilt
- **Хранение:** Room и Preferences DataStore
- **Сеть:** OkHttp
- **HTML парсинг:** Jsoup
- **Изображения:** Coil
- **Фоновые задачи:** WorkManager
- **Сериализация:** kotlinx.serialization

## Структура проекта

```text
new_lostfilmatv/
├── app/                          Android TV приложение
│   ├── config/                   Конфигурация и baseline статического анализа
│   ├── schemas/                  Экспорт схем Room
│   ├── src/test/                 JVM и Robolectric
│   ├── src/androidTest/          Тесты на устройстве
│   ├── src/main/
│   │   ├── generated/baselineProfiles/
│   │   ├── java/com/kraat/lostfilmnewtv/
│   │   │   ├── ui/               Compose UI компоненты
│   │   │   ├── data/             Репозитории, сетевые клиенты, модели, парсеры, зеркало и БД
│   │   │   ├── navigation/       Маршруты приложения
│   │   │   ├── platform/torrserve/ Серверные API, буферизация и запуск клиентов
│   │   │   ├── playback/         Настройки, ViMu, сервер плейлиста и прогресс
│   │   │   ├── tvchannel/        Канал на главном экране Android TV
│   │   │   ├── updates/          Проверка обновлений через GitHub Releases
│   │   │   └── di/               Hilt модули
│   │   ├── res/                  Строки, графика и XML-конфигурация
│   │   └── AndroidManifest.xml
│   └── build.gradle.kts
├── baselineprofile/              Модуль генерации профиля
├── gradle/                       Wrapper, каталог версий и проверка зависимостей
├── docs/                         Документация
│   ├── screenshots/              Скриншоты приложения
│   └── README.project.md         Описание проекта
├── .github/workflows/            CI/CD пайплайны
├── README.md                     Основная документация (для пользователей)
├── DEVELOPMENT.md                Это руководство (для разработчиков)
└── build.gradle.kts              Root build config
```

## Архитектура и навигация

В `settings.gradle.kts` подключены `:app` и тестовый модуль `:baselineprofile`. Точки входа клиента — `LostFilmApplication` и `MainActivity`. Зависимости предоставляет Hilt из `di/`. Экраны Compose получают состояние от ViewModel через Flow и передают им действия пользователя. Общие компоненты и оформление находятся в `ui/components` и `ui/theme`.

Маршруты описаны в `AppDestination`, подключены в `AppNavGraph` и `AppNavGraphExtensions`. Для URL в маршрутах используется `Uri.encode`. `AppLaunchTarget` передаёт адрес карточки через Intent из канала Android TV.

| Экран | Ответственность |
|---|---|
| `home` | `HomeViewModel` и `HomeScreen` управляют лентой, каталогами, избранным, фильтрами и фокусом пульта. `ContinueWatching.kt` выводит локальные позиции. |
| `search`, `schedule`, `history` | `SearchViewModel` нормализует запрос (от двух символов, задержка при вводе 350 мс). `ScheduleViewModel` управляет календарём, `HistoryViewModel` запрашивает историю с выбранным фильтром. |
| `details` | `DetailsRoute` связывает `DetailsScreen`, `DetailsViewModel` и `PlaylistViewModel`. `DetailsStageModels.kt` выбирает действие входа или воспроизведения с учётом сессии и раздач. |
| `series-overview`, `movie-overview`, `series-guide` | `SeriesOverviewViewModel`, `MovieOverviewViewModel` и `SeriesGuideViewModel` загружают обзоры и гид по сериям. |
| `auth`, `settings` | `AuthViewModel` управляет входом, `SettingsViewModel` — настройками. Маршрут настроек принимает необязательный `section`. |

### Данные и кеш

- `data/repository/LostFilmRepositoryImpl` реализует `LostFilmRepository`. Ленту и карточки загружают `ReleaseFeedLoader` и `ReleaseDetailsLoader`, раздачи уточняет `ReleaseTorrentLoader`. За избранное отвечают `FavoritesRepository` и `FavoriteReleasesLoader`, за изменения отметок — `EpisodeWatchStore`. Поиск, расписание и гид вынесены в `LostFilmSearch`, `ScheduleLoader`, `SeriesGuideLoader`.
- `data/network/LostFilmHttpClient` выполняет запросы через OkHttp. Поиск использует анонимный клиент. `data/mirror/LostFilmBaseUrl` различает выбранное и активное зеркало при автоматическом переключении. Парсеры Jsoup в `data/parser` преобразуют HTML в модели из `data/model`. Для изображений используются Coil и `LostFilmPortraitInterceptor`.
- `data/db/LostFilmDatabase` (Room, версия 24) и `ReleaseDao` хранят релизы, детали, метаданные страниц и кеш избранного. Порог свежести страницы новых релизов — 30 минут, деталей — 6 часов. Окно хранения релизов — 7 дней. При ошибках загрузчики могут вернуть устаревшие данные в пределах этого окна. Миграции находятся в `Migrations.kt`.
- `PlaybackPreferencesStore` поверх `PlaybackPreferencesDataStore` хранит настройки плеера, TorrServe, интерфейса и фильтров. Позиции находятся в отдельной Room-базе `ProgressDatabase` (версия 1). `AppCacheCleaner` очищает кеш репозитория, Coil, каталоги скачанных обновлений и торрентов. Для позиций предусмотрена отдельная операция `ViewingProgress.clear()`.

## Воспроизведение

`AppNavGraphExtensions.kt` включает `useVimuIntegration`. `DetailsRoute` сначала пробует `PlaylistViewModel.open`, при результате `false` вызывает `TorrServeActionHandler.open`. Ошибка буферизации обрабатывается отдельно. `DetailsPlaybackPreferenceResolver.kt` выбирает точное качество, затем ближайший ранг (при равенстве выше), затем первую строку. MP4 соответствует 720p, SD — 480p. Ручной выбор первой раздачи не меняет предпочтение для следующих серий.

### TorrServe

При отсутствии настроек сервера `DetailsRoute` сначала пробует открыть установленный MatriX через `openMatrixForResult`. Клиент возвращает Intent плеера при его запуске. Это подтверждает передачу потока плееру, но не просмотр. Из успешного результата `matrixStreamOrigin` извлекает только схему, хост и порт. После проверки MatriX без авторизации `saveMatrixAddressIfUnset` повторно проверяет настройки под блокировкой, чтобы сохранить приоритет ручного ввода. Отдельного флага первого запуска нет.

`TorrentServerClient.detect` сначала проверяет MatriX через `/echo`. При неудаче проверяет MatriX через `POST /settings` с `{"action":"get"}` по числовым полям `CacheSize`, `ReaderReadAHead` и `PreloadCache`. Содержимое настроек не логируется. Для внешнего HTTP без TLS политика сети запрещает запрос `/settings`. Если MatriX не обнаружен, проверяет SiLO через `/api/system/ping`. Адрес по умолчанию — `http://127.0.0.1:8090`. Для MatriX передаётся настроенная авторизация. `TorrServeLinkBuilder` проверяет источник. При обычном запуске и в плейлисте ViMu `serverLink` передаёт MatriX исходную HTTPS-ссылку целиком в поле `link`. Торрент скачивает сервер. Если MatriX отвечает HTTP 400 на добавление HTTPS-ссылки, приложение само скачивает файл и один раз отправляет его через multipart `POST /torrent/upload`. Перед использованием потока сверяет хеш ответа с info-hash файла. При предзагрузке и при выключенном сохранении поле `save` пропускается, так как MatriX.152 проверяет присутствие поля. Для внешнего HTTP без TLS загрузка файла запрещена сетевой политикой. Используйте доверенный сервер, поскольку параметры ссылки могут попасть в его журнал. Для SiLO приложение скачивает торрент и строит magnet через `TorrentMagnetBuilder`. Готовые magnet-ссылки оба сервера получают без преобразования.

| Сервер | Добавление и поток | Запасной запуск клиента на ТВ |
|---|---|---|
| MatriX | `/torrents` с `action=add`, затем `/stream` | Файл через content URI или исходная ссылка |
| SiLO | `/api/torrents`, затем `/api/stream/{hash}/0` | Magnet из скачанного торрента |

Оба API получают `save_to_db`. `StreamBuffer` подготавливает поток и сообщает о загрузке. В обычном сценарии `TorrServeLauncher.launchVideo` открывает URL через `ACTION_VIEW` с `video/*`. При отсутствии сервера или неудачной подготовке URL обработчик может перебрать установленные клиенты. Ошибка буфера или запуска плеера для готового URL завершает попытку с ошибкой.

Для MatriX числовое поле `stat` имеет приоритет над `stat_string`. Значение 1 означает получение метаданных, 3 — рабочую раздачу. В состоянии 1 без списка файлов клиент ждёт метаданные до четырёх секунд. По `file_stats` выбирается самый большой видеофайл без признаков трейлера или образца в пути. Если подходящих файлов нет, используется ID единственного файла или индекс 1. При запуске, предзагрузке и расчёте размера используется один и тот же индекс.

При запуске с индикатором загрузки `StreamBuffer` запрашивает первые 4 МиБ. Для MatriX минимальный объём непрерывно прочитанных данных с начала файла снижается до 2 МиБ через 5 секунд от начала буферизации и до 1 МиБ через 10 секунд. При достижении порога приложение закрывает запрос, даже если чтение очередной порции заблокировано. Для SiLO цель остаётся 4 МиБ. Короткий файл можно прочитать целиком раньше. Общий тайм-аут составляет 90 секунд. Ошибка основного чтения до достижения действующего порога прерывает запуск.

Параллельно MatriX получает запрос последних 64 КиБ для метаданных. После готовности начала файла приложение ждёт ответ ещё до двух секунд в пределах общего тайм-аута. Данные конца файла и счётчики кеша не влияют на порог запуска.

В диагностике последней попытки `TorrServeTrace` записывает время подготовки гида, добавления раздачи, выбора файла и передачи управления плееру. Первого активного пира и первые данные кеша приложение фиксирует по опросу статистики раз в 500 мс. Первый байт начала файла, досрочное завершение с указанием порога и готовность диапазонов фиксируются по фактическому чтению. Если статистика доступна, в отчёт попадает последний замер скорости, объёма кеша и числа пиров и сидов. Запуск ViMu не определяет момент первого кадра.

При положительном `preload_size` панель MatriX отдельно показывает долю `preloaded_bytes` от цели, максимум 100%. Это оценка заполнения кеша. Готовность потока по-прежнему проверяет `StreamBuffer`. После успешной проверки MatriX в настройках доступен ручной тест скорости. Он измеряет время ответа `/echo` и скорость загрузки 8 МиБ через `/download/8` с учётом времени запроса. Для внешнего сервера используйте HTTPS. Политика публичного HTTP блокирует `/download/8` и `/cache`.

### ViMu и плейлист

1. `playerIntent` проверяет обработчик HTTP-видео и поддержку `ACTION_VIEW` с MIME `application/vnd.gtvbox.filelist` пакетом `net.gtvbox.videoplayer`. Другой назначенный плеер исключает этот путь. Для одного элемента ViMu должен быть предпочтительным обработчиком. При неопределённом выборе нужен список хотя бы из двух элементов. `endpointFor` допускает только сервер MatriX.
2. При включённом автопереходе для сериала с номером сезона и серии `EpisodePlaylist.kt` сортирует гид, убирает дубликаты и начинает с выбранного эпизода. Спецвыпуски образуют отдельную последовательность. Следующие эпизоды включаются при корректной дате `dd.MM.uuuu` не позже текущей даты на ТВ, независимо от отметок. Возможен переход между сезонами. Пустой результат заменяется одиночным релизом.
3. `PlaylistSources` готовит первый поток до запуска. `PlaylistServer` слушает только `127.0.0.1` на динамическом порту и выдаёт уникальные пути с UUID. Следующий поток готовится по GET от ViMu. HEAD не инициирует загрузку, параллельные запросы разделяют подготовку, после HTTP 503 возможен повтор. `MatrixStream` возвращает 302 для открытого потока и при старте с начала, и при продолжении просмотра. Защищённый поток проксирует с Range, оставляя заголовок авторизации внутри приложения.
4. `DetailsRoute` использует `StartActivityForResult`. В Intent передаются `asusfilelist` (список локальных URL), `asusnamelist` (названия в том же порядке), `startfrom` (позиция первого элемента в миллисекундах или 0), `forceresume=false` (принудительное возобновление средствами плеера не запрашивается). `PlaylistMetadata` ставит SxxExx в начале названия ViMu и в конце заголовка MatriX с префиксом `[LF]`. Переключением элементов управляет ViMu.
5. `PlaylistService` работает как foreground service типа `mediaPlayback` с уведомлением и `START_NOT_STICKY`. Сервером владеет ViewModel. При возврате или `onCleared` она закрывает сервер, убирает оверлей и останавливает службу. Код возврата 4 вызывает сообщение об ошибке.

Первый GET серии с продолжением запускает проверку каждые 10 секунд через `POST /cache`. Единственный читатель должен продвигаться между двумя замерами в последних 3% раздачи. Чтение может опережать просмотр. После сетевой ошибки или ответа 5xx опрос продолжается с обычным интервалом. Ошибка прерывает последовательность замеров и учитывается как опрос без читателя. После шести таких опросов подряд наблюдение прекращается. Для запуска предзагрузки после сбоя нужны два новых замера.

Следующая серия добавляется с `save_to_db=false`, затем запрашивается `/stream?link={hash}&index={id}&preload`. До трёх минут запросы `/torrents` с действием `get` продлевают время жизни раздачи в MatriX.152. Переход вперёд или закрытие сервера отменяет наблюдение. При переходе ViMu приложение сверяет хеш, рабочее состояние и заполнение буфера через `/torrents`. Готовый поток открывается по хешу без повторного добавления, с параметром `save` при включённом сохранении. При ошибке или истечении срока предзагрузки выполняется обычная подготовка. Предзагрузка не меняет позицию и отметки просмотра.

### Позиции и отметки при возврате из ViMu

Приложение использует [Activity Result ViMu](https://vimu.tv/player-api/) без доступа к уведомлениям. Во время просмотра контрольных точек нет. Запрос следующего потока не подтверждает, что предыдущая серия просмотрена.

- Элемент определяется по `url` или URI результата. Если URL отсутствует, индекс 0 допустим только для одиночного запуска. Обрабатываются только элементы с загруженными деталями.
- При коде 0 `PositionTracker` сохраняет позицию от 30 секунд. В ответе для плейлиста может отсутствовать длительность. При нулевой длительности не вычисляются доля просмотра, оставшееся время и порог 95%. При известной длительности достижение 95% сбрасывает позицию без отправки отметки.
- `ViewingProgress` сериализует записи через Mutex. Ключ — путь релиза без зеркала, параметров и фрагмента. Нулевая позиция удаляет запись. `ViewingList` группирует серии для главного экрана. При продолжении вычитается 5 секунд с нижней границей 0.
- Для последнего элемента завершением считается код 1 или код 2 с положительными значениями и позицией не раньше чем за 500 мс до конца. Завершение сбрасывает позицию и в режиме AUTO при наличии `playEpisodeId` позволяет отметить серию.
- Для обычного запуска `DetailsViewModel` хранит ожидающий возврат в `SavedStateHandle`. При ON_RESUME проверяется интервал от запуска (минимум 10 минут, при восстановлении без времени проверка пропускается). Оба пути используют `markEpisodeWatched` и `repository.setEpisodeWatched`. Режим DISABLED отключает автоотметки независимо от запоминания позиции.

### Метаданные, скорость и синхронизация ViMu с MatriX

Для каждого открываемого элемента плейлиста, включая одиночный запуск и готовую предзагрузку, `PlaylistMedia` запоминает хеш и индекс выбранного файла. Запросы используют тот же адрес MatriX и действующую сетевую политику. Для публичного HTTP без TLS они недоступны.

**Длительность и битрейт.** В фоне приложение проверяет `GET /ffp/status` и при наличии FFprobe запрашивает `GET /ffp/{hash}/{id}`. Запуск видео не ждёт ответа. Если ViMu вернул позицию без длительности, для отображения прогресса используется доступная к моменту возврата длительность файла из `format.duration` в секундах. Условия сброса позиции и подтверждения досмотра по-прежнему проверяются по результату ViMu. В MatriX.152 поля `duration_seconds` и `bit_rate` в ответе `/torrents` [обнуляются после предзагрузки](https://github.com/YouROK/TorrServer/blob/MatriX.152/server/torr/preload.go#L52-L53).

**Скорость раздачи.** При буферизации приложение усредняет три последних замера `download_speed` из `POST /torrents` с `action=get`, умножает байты/с на 8 и сравнивает результат с `format.bit_rate` в битах/с. Если скорость ниже среднего битрейта файла, панель загрузки предлагает снизить качество. Выбор остаётся за зрителем. Без битрейта или трёх замеров предупреждения нет.

**Позиция на общем сервере.** Переключатель в настройках воспроизведения действует до завершения процесса приложения. По умолчанию синхронизация выключена. Для неё нужны запоминание позиции и [включённый TrackTimecode на сервере](https://github.com/YouROK/TorrServer/blob/MatriX.152/server/settings/viewed.go#L29-L34).

- Если на ТВ нет локальной позиции и пользователь не выбрал запуск сначала, приложение запрашивает `POST /viewed` с действием `list` для первой раздачи. Поиск идёт по паре `hash` и `file_index`. Разные качества могут иметь разные хеши. Приложение трактует `timecode` как секунды, принимает позиции от 30 секунд и отступает на 5 секунд. Тайм-аут запроса — 1,5 секунды.
- При возврате из ViMu приложение отправляет сохранённую позицию действием `set`, включая ноль при сбросе. Ошибка сервера не мешает локальной записи. Ручная очистка локальной истории не удаляет серверные позиции. [MatriX создаёт запись при открытии потока](https://github.com/YouROK/TorrServer/blob/MatriX.152/server/torr/stream.go#L121-L134), поэтому она не подтверждает досмотр.

### Android TV и фоновые задачи

В `AndroidManifest.xml` объявлены видимость пакетов и обработчиков, INTERNET, FOREGROUND_SERVICE и FOREGROUND_SERVICE_MEDIA_PLAYBACK. SYSTEM_ALERT_WINDOW и проверка `Settings.canDrawOverlays` относятся к `PlaylistOverlay` для загрузки следующих серий.

- `HomeChannelSyncManager` и `AndroidHomeChannelPublisher` публикуют канал (WRITE_EPG_DATA). `HomeChannelRefreshBootstrapReceiver` получает BOOT_COMPLETED и MY_PACKAGE_REPLACED. Для загрузки после перезапуска объявлено RECEIVE_BOOT_COMPLETED.
- `HomeChannelRefreshWorker` и `AppUpdateBackgroundWorker` используют WorkManager. `RefreshWork.kt` задаёт сетевое ограничение, разовые задачи и периодические с интервалом 6 часов.
- `GitHubReleaseClient` и `AppUpdateCoordinator` участвуют в проверке обновлений. Перед передачей APK системному установщику `ApkSignatureVerifier` проверяет имя пакета и сертификаты. Для установки используются `ReleaseApkLauncher`, FileProvider и REQUEST_INSTALL_PACKAGES. Система может потребовать разрешить установку из этого источника.

## Контрибуция

### Процесс

1. Форкните репозиторий
2. Создайте feature-ветку (`git checkout -b feature/amazing-feature`)
3. Внесите изменения
4. Убедитесь, что проходят проверки из раздела «Основные команды» (unit-тесты с Kover, ktlint, detekt, lint)
5. Закоммитьте изменения (`git commit -m 'Add amazing feature'`)
6. Запушьте в ветку (`git push origin feature/amazing-feature`)
7. Откройте Pull Request

### Code style

- Следуйте [Kotlin Coding Conventions](https://kotlinlang.org/docs/coding-conventions.html)
- Пишите осмысленные commit messages

### Тестирование

- Добавляйте unit-тесты для новых парсеров и нетривиальной логики
- Проверяйте UI-изменения на устройстве Android TV
- Убедитесь, что все существующие тесты проходят

Для проверки воспроизведения начните с `app/src/test/java/com/kraat/lostfilmnewtv/`. В `playback/` тесты `EpisodePlaylistTest`, `PlaylistServerTest`, `PositionTrackerTest` и `ViewingProgressTest` проверяют границы списка, ленивую подготовку потоков, возврат из плеера и хранение позиций. В `ui/details/` см. `PlaylistMetadataTest`, `DetailsPlaybackPreferenceResolverTest` и `DetailsViewModelTest`. В `platform/torrserve/` см. `TorrentServerClientTest` и `TorrServeActionHandlerTest`.

В `app/src/androidTest/` используются `HiltTestRunner` и тестовые модули. Кроме UI и фокуса пульта проверяются LAN (`MatrixLanTest`), сессия (`KeystoreSessionTest`) и подпись APK. На физическом ТВ отдельно проверьте запуск с ViMu и MatriX, переход между сериями, возврат с сохранением позиции и продолжение просмотра. Для SiLO проверьте обычный запуск потока.

## CI/CD

- `pull-request-checks` выполняет команды из раздела «Основные команды». Пороги Kover для проверяемого набора — 72% строк и 71% инструкций. Job `verify` передаёт минифицированный `app-release.apk` с debug-подписью как `release-smoke-apk`.
- Для PR только с документацией (README.md, DEVELOPMENT.md, AGENTS.md и Markdown в docs/) выполняются проверки скриптов CI и размеров baseline без Gradle. Для остальных PR выполняются unit-тесты с Kover, ktlint, detekt и Android Lint. Если кроме документации изменены только app/src/test/ или app/src/androidTest/, CI собирает тестовый APK и пропускает release-сборку и эмулятор. Новый запуск для того же PR отменяет предыдущий.
- После слияния в `main` unit-тесты, Kover и статический анализ пропускаются, если последний запуск для коммита PR из этого репозитория успешен и идентификатор дерева Git в имени отчёта Kover совпадает с деревом слияния. При прямом push, squash, rebase, отсутствии отчёта или ошибке API выполняется полный набор. Для принудительной проверки запустите `pull-request-checks` вручную.
- `.github/scripts/release-smoke.sh` проверяет запуск release при полном прогоне. На PR с изменениями приложения, сборки, CI или других путей вне перечисленных выше используется образ Android TV API 28 и два инструментальных тестовых класса debug-сборки — `AnonymousBrowsingSmokeTest` и `ApkSignatureVerifierInstrumentedTest`. На push в `main` выполняется полный набор на образе API 36, при ручном запуске — на API 34.
- `release` запускается через **Run workflow** на `main` и требует успешного `pull-request-checks` для push того же SHA. Workflow проверяет четыре секрета (Base64, alias и пароли), собирает APK, запускает `apksigner verify --min-sdk-version 28 --print-certs`, архивирует mapping R8 и публикует APK с файлом SHA-256 в GitHub Releases.
- `update-verification-metadata` обновляет SHA-256 зависимостей в PR Renovate. Для отправки изменений требуется `RENOVATE_METADATA_PUSH_TOKEN` с правом записи Contents.

Baseline-профиль генерируется модулем `:baselineprofile` на подключённом Android TV устройстве: `./gradlew :app:generateBaselineProfile`.
Профиль хранится в `app/src/main/generated/baselineProfiles/`. В него входят правила приложения для запуска, ленты и перехода к деталям. После изменений навигации и зависимостей обновите профиль на отдельном тестовом устройстве с Android 13+ или root. Генератор устанавливает сборку с тем же applicationId, что и релиз. Проверьте, что в файле сохранены исходные имена классов, и включите результат в коммит. Обычная сборка использует сохранённые правила без подключения ТВ.

## Дополнительная документация

- [docs/README.project.md](docs/README.project.md) — подробное описание проекта

## Поддержка

Вопросы по разработке? Создайте [Discussion](../../discussions) или [Issue](../../issues) на GitHub.
