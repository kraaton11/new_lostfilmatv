# LostFilm New TV

> **Отказ от ответственности**
>
> Это неофициальный Android TV клиент для LostFilm. Проект не связан с LostFilm.TV или правообладателями контента.

Android TV приложение для просмотра новых релизов, фильмов, расписания и избранного LostFilm в интерфейсе, оптимизированном для управления пультом.

![Android TV](https://img.shields.io/badge/Android%20TV-API%2028%2B-brightgreen?logo=android)
![Kotlin](https://img.shields.io/badge/Kotlin-2.x-7F52FF?logo=kotlin)
![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-TV-4285F4?logo=jetpackcompose)
![Status](https://img.shields.io/badge/status-active-brightgreen)

> 💻 **Для разработчиков:** см. [DEVELOPMENT.md](DEVELOPMENT.md) для информации о сборке, разработке и контрибуции.

## Возможности

- Лента новых релизов и отдельный раздел фильмов LostFilm
- Поддержка зеркал LostFilm. По умолчанию используется `https://www.lostfilm.today`. Чтобы сменить зеркало, откройте «Настройки» → «Источник и аккаунт», введите его в поле «Адрес хоста» и нажмите «Сохранить». Вход в аккаунт доступен на зеркалах lostfilm.today, lostfilm.tv и lostfilm.download.
- Поиск по каталогу
- Расписание релизов
- Персональное избранное после входа в аккаунт LostFilm
- QR-авторизация без ввода логина и пароля на телевизоре
- Карточка релиза с постером, описанием и торрент-раздачами
- Постеры и фоны загружаются напрямую с адреса LostFilm, выбранного в настройках сервера
- Обзор сериала или фильма
- Гид по сезонам и сериям с отметками просмотра
- Запуск воспроизведения через TorrServe
- Канал Android TV Home Channel с фоновым обновлением
- Проверка обновлений приложения через GitHub Releases
- Локальный кеш данных для более стабильной работы

## Скриншоты

| Главный экран | Фильмы |
|---|---|
| ![Главный экран с новыми релизами](docs/screenshots/home.png) | ![Экран фильмов](docs/screenshots/movies-catalog.png) |

| Избранное | Сериалы |
| --- | --- |
| ![Свежие эпизоды из избранного](docs/screenshots/favorites.png) | ![Вкладка «Сериалы»](docs/screenshots/series-catalog.png) |

| Детали релиза | Обзор сериала |
|---|---|
| ![Экран деталей релиза](docs/screenshots/details.png) | ![Экран обзора сериала](docs/screenshots/overview.png) |

| Гид по сериям | Расписание |
|---|---|
| ![Гид по сериям](docs/screenshots/guide.png) | ![Экран расписания релизов](docs/screenshots/schedule.png) |

| Настройки | QR-авторизация |
|---|---|
| ![Экран настроек](docs/screenshots/settings.png) | ![Экран QR-авторизации](docs/screenshots/auth.png) |

## Требования

- **Устройство:** Android TV / Google TV с Android 9.0+ (API 28+)
- **TorrServe:** Обязателен для воспроизведения видео, поддерживаются клиенты MatriX и SiLO ([скачать TorrServe](https://github.com/YouROK/TorrServe/releases))
- **Аккаунт LostFilm:** Не обязателен для просмотра новых релизов и фильмов, но нужен для избранного и персональных функций

## Установка

1. **Скачайте APK**
   - Откройте страницу [Releases](../../releases/latest)
   - Скачайте последнюю версию APK

2. **Установите TorrServe**
   - Скачайте [TorrServe для Android](https://github.com/YouROK/TorrServe/releases)
   - Подойдёт любой клиент: MatriX (`TorrServe_MatriX.*.apk`) или SiLO (`TorrServe_Silo.*.apk`)
   - Установите на ваше Android TV устройство
   - Запустите TorrServe (работает на `http://127.0.0.1:8090`)

3. **Установите LostFilm New TV**
   - Перенесите APK на Android TV через USB или сетевой файловый менеджер
   - Откройте файловый менеджер на телевизоре и установите APK
   - Или используйте ADB: `adb install app-release.apk`

4. **Запустите приложение**
   - Найдите LostFilm New TV в списке приложений
   - При необходимости войдите в аккаунт LostFilm через QR-код
     Входите только в доверенной сети. Телефон отправляет логин и пароль на ТВ по HTTP без шифрования. Тот, кто может перехватывать трафик, увидит их. В общей сети вводите данные на телевизоре.

## Поддержка

Нашли баг или есть предложение? Создайте [Issue](../../issues) на GitHub.

## Лицензия

Этот проект распространяется под лицензией, указанной в файле [LICENSE](LICENSE).
