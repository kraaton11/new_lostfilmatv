# Руководство для разработчиков

Документация для разработчиков, желающих собрать приложение из исходников, внести изменения или контрибьютить в проект.

## Требования для разработки

| Зависимость | Версия |
|---|---|
| JDK | 17 для сборки и 21 для unit-тестов Robolectric |
| Android SDK | compileSdk 37.1, targetSdk 36, minSdk 28 |
| Gradle | 9.6.0 (через `./gradlew`) |

Для сборки используется JDK 17, а для тестов Robolectric — JDK 21. При отсутствии локального JDK 21 Gradle скачает его через Foojay при запуске тестов. Список обнаруженных JDK показывает `./gradlew -q javaToolchains`, а путь к локальной JDK можно указать в `~/.gradle/gradle.properties` через `org.gradle.java.installations.paths`.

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

Для подписанной release-сборки настройте переменные окружения:

```bash
export ANDROID_KEYSTORE_PATH=/path/to/keystore.jks
export ANDROID_KEYSTORE_PASSWORD=your_keystore_password
export ANDROID_KEY_ALIAS=your_key_alias
export ANDROID_KEY_PASSWORD=your_key_password
```

Или используйте base64-encoded keystore для CI:

```bash
export ANDROID_KEYSTORE_BASE64=$(cat keystore.jks | base64 -w 0)
```

### Версионирование

Версию release APK задаёт CI через параметры Gradle `-PreleaseVersionCode` и `-PreleaseVersionName`. Для локальной проверки можно использовать значения по умолчанию.

### Сборка

```bash
./gradlew assembleRelease
```

С настроенной подписью APK появится по пути ниже. Для проверки компиляции и R8 можно запустить ту же команду без ключей. В этом случае Gradle соберёт `app-release-unsigned.apk`.

```text
app/build/outputs/apk/release/app-release.apk
```

## Авторизация LostFilm

- **С телефона по Wi‑Fi.** При выборе входа с телефона приложение запускает встроенный HTTP-сервер `LanHttpServer` (инфраструктура в `data/network`, обработчики — `PhoneLoginServer`/`PhoneAddressServer`) на телевизоре. QR-код открывает локальную страницу входа в браузере телефона. Телефон и телевизор должны быть в одной локальной сети.
- **На телевизоре.** Логин, пароль и капчу можно ввести прямо в приложении. Запросы входа отправляются с телевизора в LostFilm, а сессия сохраняется локально в зашифрованном хранилище.

## Стек технологий

### Android клиент

- **Язык:** Kotlin 2.x
- **UI:** Jetpack Compose for TV
- **Навигация:** Navigation Compose
- **DI:** Hilt
- **База данных:** Room
- **Сеть:** OkHttp
- **HTML парсинг:** Jsoup
- **Изображения:** Coil
- **Фоновые задачи:** WorkManager
- **Сериализация:** kotlinx.serialization

## Структура проекта

```text
new_lostfilmatv/
├── app/                          Android TV приложение
│   ├── src/main/
│   │   ├── java/com/kraat/lostfilmnewtv/
│   │   │   ├── ui/               Compose UI компоненты
│   │   │   ├── data/             Репозитории, сетевые клиенты, модели, парсеры, зеркало и БД
│   │   │   ├── navigation/       Маршруты приложения
│   │   │   ├── platform/         Интеграция с TorrServe
│   │   │   ├── tvchannel/        Канал на главном экране Android TV
│   │   │   ├── updates/          Проверка обновлений через GitHub Releases
│   │   │   └── di/               Hilt модули
│   │   ├── res/                  Ресурсы (layouts, drawables, strings)
│   │   └── AndroidManifest.xml
│   └── build.gradle.kts
├── docs/                         Документация
│   ├── screenshots/              Скриншоты приложения
│   └── README.project.md         Описание проекта
├── .github/workflows/            CI/CD пайплайны
├── README.md                     Основная документация (для пользователей)
├── DEVELOPMENT.md                Это руководство (для разработчиков)
└── build.gradle.kts              Root build config
```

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

## CI/CD

- Для PR в `main` выполняются unit-тесты с Kover, ktlint, detekt и Android Lint. Новый запуск для того же PR отменяет предыдущий.
- После слияния в `main` эти проверки пропускаются, если последний запуск для коммита PR из этого репозитория успешен и идентификатор дерева Git в имени отчёта Kover совпадает с деревом слияния. При прямом push, squash, rebase, отсутствии отчёта или ошибке API выполняется полный набор. Для принудительной проверки запустите `pull-request-checks` вручную.
- Каждый запуск собирает release APK с R8 и проверяет его запуск на эмуляторе Android TV. Для debug-сборки в PR выполняется проверка навигации на API 28, после push в `main` выполняются все инструментальные тесты на API 36, при ручном запуске — на API 34.
- `release` запускается вручную через **Run workflow**, собирает подписанный APK и публикует его в GitHub Releases.

Baseline-профиль генерируется модулем `:baselineprofile` на подключённом Android TV устройстве: `./gradlew :app:generateBaselineProfile`.
Профиль хранится в `app/src/main/generated/baselineProfiles/`. В него входят правила приложения для запуска, ленты и перехода к деталям. После изменений навигации и зависимостей обновите профиль на отдельном тестовом устройстве с Android 13+ или root. Генератор устанавливает сборку с тем же applicationId, что и релиз. Проверьте, что в файле сохранены исходные имена классов, и включите результат в коммит. Обычная сборка использует сохранённые правила без подключения ТВ.

## Дополнительная документация

- [docs/README.project.md](docs/README.project.md) — подробное описание проекта

## Поддержка

Вопросы по разработке? Создайте [Discussion](../../discussions) или [Issue](../../issues) на GitHub.
