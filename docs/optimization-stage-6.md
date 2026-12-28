# LostFilm New TV • итоговый аудит 6.1

Рабочая копия от 27 декабря 2026. Исходно 61 изменённый отслеживаемый файл и 15 новых, включая 6 новых файлов приложения и 9 тестовых. Отдельно проверены определения классов и состав XML JUnit. Проверка выполнялась локально на тестовых данных. Телевизор, рабочие аккаунты и реальные серверы в сценариях нагрузки не использовались.

## Итог

**6.1 завершена. Можно переходить к согласованному тестированию на ТВ. Готовность к выпуску пока не подтверждена.** После исправлений прошли 392 уникальных теста из 37 классов, провалов 0, ошибок 0, пропусков 0. Оба регрессионных теста сначала упали по одному разу до своих исправлений и затем прошли. Счёт по парам класса и метода из XML JUnit. Пробные 7 тестов, повторные 8 и 27 тестов, промежуточные 389 и 391 включены в итоговый набор.

В итоговом прогоне 153 теста главного экрана, 8 общих тестов фокуса, 3 теста компонентов, 25 карточки, 9 поиска, 103 репозиториев, 59 парсеров, 24 сети и 8 ТВ-каналов. Проверены синтаксис блоков Bash без вызова ADB, фильтр на семи искусственных строках, расчёт кадров на пяти синтетических примерах. Отдельно проверен git diff --check. До решения о выпуске остаются полная локальная проверка и CI, проверка на ТВ и подтверждение подписи.

## Результат по этапам

| Этап | Что проверено автоматически | Что установлено по коду |
|---|---|---|
| 1. Навигация | Путь при удержании вправо и влево, разворот после 61 и 100 шагов, выбор по OK, вертикальное удержание, меню, восстановление, фильтры, обновление и сортировка, медленная пагинация, ошибка и ручной повтор, отсутствие фокуса на заглушках | HomeRail передаёт индекс через HomeScreenContent и HomeScreen. HomeInteractionCoordinator сверяет URL по индексу и ищет по ключу при перестановке. HomeFocusTracker отделяет частые события от основного состояния. HomePagingCoordinator блокирует автоматический повтор при ошибке. Порог — четыре оставшиеся карточки |
| 2. HTML | Разметка с несколькими списками, пагинация, валидная пустая страница, повреждённые данные, отметки, спецвыпуски, гид, карточки | ReleaseFeedLoader вызывает parsePage один раз для страницы. LostFilmListParser извлекает элементы, маркеры и пагинацию из одного документа. LostFilmSeasonEpisodesParser применяет отметки к разобранным данным. SeriesGuideLoader передаёт Document в парсер, поиск serialId использует регулярное выражение. Тяжёлый разбор вынесен на Default или внедрённый диспетчер |
| 3. Избранное | 60 сериалов, частичные результаты, таймаут, сбой отметок, предыдущие данные, параллельные обновления, смена сессии, инвалидирование, удаление и пагинация | FavoriteReleaseBatch объединяет сигналы, отдельно хранит элементы по URL, публикует первый результат и пакеты с интервалом 350 мс. FavoriteReleasesLoader завершает накопление в finally. FavoritesRepository проверяет поколение и версию, перечитывает при конфликте. HomeFavoritesLoader сверяет запрос, сессию, фильтр и режим |
| 4. Сеть | Совместные чтения, приоритет под нагрузкой, отмена первого и всех, немедленный повтор, позднее завершение старого запроса, сетевые ошибки, раздельные ключи контекста и возврат слотов | LostFilmHttpClient и ArtworkNetworkClient используют общий допуск для чтений. Лимиты 8 общих, 6 задач избранного, 4 загрузки отметок сохранены. Ограничение отметок относится к соответствующей группе загрузки. Установка обновлений и произвольные HTTP-операции не охватываются единым лимитом приложения |
| 5. Изображения | 20 быстрых выборов, позднее превью, отмена прошлой загрузки, темы и зеркало, преобразование изображений, размер постера и завершение пагинации | LostFilmApplication подключает Coil через ArtworkNetworkClient. HomeHero стабилизирует выбор 180 мс и задаёт crossfade 200 мс. HomeCarouselCard и PosterCard переиспользуют градиенты. PosterImage строит миниатюру шириной 12 px из уже полученного изображения на Default. HomeRail создаёт общую анимацию ShimmerSkeleton только при видимой догрузке |
| 6. Совместная проверка | Единый набор из 37 классов, два исправления с отрицательной и положительной проверкой | 6.2 остаётся за владельцем. [Протокол и команды для ТВ](android-tv-measurements.md) |

## Дефекты с воспроизведением

**Высокий приоритет. Потеря описания полной карточки.** В data/repository/ReleaseDetailsLoader.kt, loadDetailsPreview, отдельная ветка для устаревшего источника описания обходила проверку savePreview. В data/db/ReleaseDao.kt, updateDetailsOverview, UPDATE ограничивался URL. Тест ConcurrentReadsTest.lateOverviewCannotReplaceNewerFullDetails сохраняет свежую полную карточку во время запроса превью. До правки 1/1 упал, вместо New description получен null. Теперь UPDATE сверяет fetchedAt и пропускает уже обновлённый источник описания. При нуле изменённых строк загрузчик читает актуальную запись. Дополнительное чтение только при конфликте. Схема Room прежняя.

**Высокий приоритет. Пользовательский запрос ждал постеры при свободном слоте.** В data/network/RequestPriority.kt, RequestAdmission.execute, после 16 запросов Preview следующий общий запрос застревал перед очередью. SingleFlight повышал его приоритет, но reconsider ещё не видел запрос. До исправления SingleFlightTest.userCanPromotePrefetchBehindFullPreviewQueue упал 1/1 с сообщением «User must use the reserved slot before posters finish». Теперь изменяемый приоритет попадает непосредственно в общую очередь с резервированием. Семафоры фиксированных приоритетов и локального ограничителя избранного сохранены. Число активных запросов ограничено по-прежнему. Для изменяемых приоритетов предварительного ограничения длины ожидания больше нет, поэтому полезен длительный прогон.

Критических, средних и низких дефектов с отдельным воспроизведением в этом аудите не установлено. Проверенные случаи не исчерпывают возможные чередования операций.

## Совместимость и пределы доказательств

- ArtworkNetworkClientTest.mixedTrafficLeavesRoomForOpeningAndRecoversAllSlots моделирует 60 задач через ограничитель избранного, 20 запросов изображений с фоном, присоединение пользователя к превью, отмену постеров и повторное одновременное занятие восьми слотов. Использован тестовый сетевой клиент. Отдельно проверены очередь с 12 пользовательскими запросами и продвижение фона после восьми обходов. Бесконечный поток и реальный OkHttp под нагрузкой не измерены.
- В SingleFlight список потребителей определяет минимальный ранг. Последний уход отменяет источник, завершение удаляет запись по ключу и экземпляру. RequestAdmission освобождает слот или удаляет ожидание в finally. Проверены повтор после ошибки и отмены, старое завершение, отмена во время чтения тела. Зависаний в итоговом прогоне нет. Размер реестра в длительном процессе не измерялся.
- ReadContext учитывает выбор зеркала, ревизию и признак входа. Разные операции используют отдельные реестры, readPage не объединяет произвольные URL с параметрами. SeriesEntryCache ограничен 32 элементами и пятью минутами. SeriesEntryPrefetch ждёт 700 мс, при открытии оставляет уже начатое чтение в области главного экрана. Тесты разделяют перекрывающиеся запросы при смене аккаунта, зеркала и инвалидировании. Связка изменения отметки с инвалидированием и отбрасывание запоздалого результата проверены отдельными сценариями.
- HomeViewModel инициирует пересмотр очереди при переключении, HomeRequestDemand читает текущий раздел. HomeLifecycleCoordinator запускает предварительные загрузки. HomeFeedLoader защищает запись поколением, HomeCatalogLoader отменяет предыдущую загрузку. Проверены отмена коллектора при пагинации и чтение данных каналом. Полный одновременный запуск WorkManager, проверки обновлений приложения и публикации каналов не воспроизводился.
- Hero использует отдельное ожидание превью 300 мс. Предыдущий Painter удерживается намеренно при смене фона, состояние миниатюры привязано к изображению. Видимые элементы и кеши Coil сохраняют изображения. По исходникам нельзя подтвердить освобождение каждого Bitmap, Context и экрана после длительной работы. Реальные попадания в память и на диск Coil, скорость декодирования, число рекомпозиций и работа физического пульта остаются для устройства.

## Сравнение

| Контролируемая операция | До, по данным предыдущих этапов | После | Основание |
|---|---:|---:|---|
| Полное чтение кеша избранного, 60 сериалов, пустой кеш | 61 | 0 | fastFavoriteBatch, счётчик DAO |
| Полная запись того же кеша | 61 | 2 | Тот же тест, дополнительно проверяет 60 строк, одну частичную и одну итоговую выдачу |
| Сортировки | 61 | 2 | Данные этапа 3, отдельного счётчика сортировок в текущем тесте нет |
| Загрузки динамического фона за 20 выборов | 20 | 2 | HomeBackdropTest до поступления уточнённого URL |
| 10 одновременных запросов одинакового превью | н/д | 1 обращение к тестовому клиенту | simultaneousPreviewsShareParsedDetails |
| DOM для новинок | н/д | 1 документ | LostFilmPageParsingTest |

Достоверная исходная сборка до этапа 1 не предоставлена. HEAD не использовался как эталон. Результаты тестов отдельных этапов не складывались. Для будущей базы нужны P50/P95/P99, jank и зависания, частота презентации, процессор, память, GC, доступные аппаратные метрики, сетевые события и задержки интерфейса по [методике 6.2](android-tv-measurements.md).

## Команды владельцу

Из корня, JDK 17 для Gradle, JDK 21 для тестов. Полный набор ниже в 6.1 не запускался. Первые две строки можно объединить одним вызовом Gradle, как в verify.

```bash
./gradlew -q --console=plain --no-parallel testDebugUnitTest
./gradlew -q --console=plain --no-parallel :app:koverHtmlReportDebug :app:koverXmlReportDebug :app:koverVerify
./gradlew -q --console=plain --no-parallel :app:ktlintCheck :app:detekt
./gradlew -q --console=plain --no-parallel lint
./gradlew -q --console=plain --no-parallel assembleDebug
./gradlew -q --console=plain --no-parallel assembleRelease
```

В CI также проверяется количество записей baseline. На момент аудита ktlint 0 из 0, detekt 274 из 274. Уже имевшиеся правки baseline сохранены. Покрытие Kover и статический анализ требуют запуска владельцем.

- Debug — app/build/outputs/apk/debug/app-debug.apk, com.kraat.lostfilmnewtv.debug.
- Release — app/build/outputs/apk/release/app-release.apk, com.kraat.lostfilmnewtv. При неполных настройках подписи применяется debug-ключ. Такой APK нельзя публиковать, он может быть несовместим с установленным официальным релизом. Не удалять релиз ради проверки. Факт успешной сборки не подтверждает сертификат публикации.

## Воспроизведение только связанного набора

```bash
./gradlew -q --console=plain :app:testDebugUnitTest \
  --tests com.kraat.lostfilmnewtv.data.network.ArtworkNetworkClientTest \
  --tests com.kraat.lostfilmnewtv.data.network.AuthenticatedLostFilmHttpClientTest \
  --tests com.kraat.lostfilmnewtv.data.network.HttpTimingTest \
  --tests com.kraat.lostfilmnewtv.data.network.PortraitFallbackTest \
  --tests com.kraat.lostfilmnewtv.data.network.RequestAdmissionTest \
  --tests com.kraat.lostfilmnewtv.data.parser.LostFilmArtworkTest \
  --tests com.kraat.lostfilmnewtv.data.parser.LostFilmDetailsParserTest \
  --tests com.kraat.lostfilmnewtv.data.parser.LostFilmListParserTest \
  --tests com.kraat.lostfilmnewtv.data.parser.LostFilmPageParsingTest \
  --tests com.kraat.lostfilmnewtv.data.parser.LostFilmParserHardeningTest \
  --tests com.kraat.lostfilmnewtv.data.parser.LostFilmPortraitTest \
  --tests com.kraat.lostfilmnewtv.data.parser.LostFilmSeasonEpisodesParserTest \
  --tests com.kraat.lostfilmnewtv.data.repository.ConcurrentReadsTest \
  --tests com.kraat.lostfilmnewtv.data.repository.LostFilmRepositoryDetailsTest \
  --tests com.kraat.lostfilmnewtv.data.repository.LostFilmRepositoryFavoritesFeedTest \
  --tests com.kraat.lostfilmnewtv.data.repository.LostFilmRepositoryFeedTest \
  --tests com.kraat.lostfilmnewtv.data.repository.LostFilmRepositoryGuideSearchTest \
  --tests com.kraat.lostfilmnewtv.data.repository.LostFilmRepositoryWatchedFavoriteTest \
  --tests com.kraat.lostfilmnewtv.data.repository.SingleFlightTest \
  --tests com.kraat.lostfilmnewtv.tvchannel.HomeChannelContentRepositoryTest \
  --tests com.kraat.lostfilmnewtv.ui.RemoteFocusRaceTest \
  --tests com.kraat.lostfilmnewtv.ui.components.LostFilmArtworkDisplayTest \
  --tests com.kraat.lostfilmnewtv.ui.components.PosterImageTest \
  --tests com.kraat.lostfilmnewtv.ui.details.DetailsViewModelTest \
  --tests com.kraat.lostfilmnewtv.ui.home.HomeBackdropTest \
  --tests com.kraat.lostfilmnewtv.ui.home.HomeInteractionCoordinatorTest \
  --tests com.kraat.lostfilmnewtv.ui.home.HomePagingArtworkTest \
  --tests com.kraat.lostfilmnewtv.ui.home.HomeScreenTest \
  --tests com.kraat.lostfilmnewtv.ui.home.HomeViewModelFavoritesTest \
  --tests com.kraat.lostfilmnewtv.ui.home.HomeViewModelLifecycleTest \
  --tests com.kraat.lostfilmnewtv.ui.home.HomeViewModelModesFocusTest \
  --tests com.kraat.lostfilmnewtv.ui.home.HomeViewModelPagingTest \
  --tests com.kraat.lostfilmnewtv.ui.home.RemoteCatalogTest \
  --tests com.kraat.lostfilmnewtv.ui.home.RemoteFavoritesAuditTest \
  --tests com.kraat.lostfilmnewtv.ui.home.RemoteHomeStressTest \
  --tests com.kraat.lostfilmnewtv.ui.home.SeriesEntryPrefetchTest \
  --tests com.kraat.lostfilmnewtv.ui.search.SearchViewModelTest
```
