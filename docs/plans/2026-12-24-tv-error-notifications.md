# Единое оформление ошибок Android TV — план реализации

> Для исполнителя в новой сессии. Прочитай AGENTS.md и используй навык executing-plans. Отмечай выполненные пункты. Текущая рабочая копия содержит незакоммиченные изменения, включая новые компоненты и тесты.

**Цель** — зритель узнаёт ошибку по оформлению на любом экране и видит одно сообщение на один сбой.

**Архитектура** — общие компоненты Compose в `ui/components/` задают поверхность, типографику и кнопку повтора. Экран определяет положение, время показа и действие. Логика запросов, состояния загрузки и навигация остаются у существующих владельцев.

**Стек** — Kotlin, Compose для Android TV, Material 3, LostFilmTheme, Robolectric, Compose UI Test, Gradle wrapper.

---

## Предлагаемое поведение

| Ситуация | Отображение и управление |
|---|---|
| Не удалось изменить избранное или отметку вручную, запустить обновление | Компактное сообщение справа сверху в безопасных полях экрана. Предлагаемая длительность — 5 секунд с момента последнего события. Фокус остаётся на текущем элементе. |
| Не удалось запустить видео или автоматически отметить просмотр | Та же панель в карточке. Сохранить существующие условия снятия ошибки. Для автоотметки исключить одновременный системный Toast. |
| Ошибка обновления ленты или догрузки, контент доступен | Панель рядом с лентой с действующей кнопкой «Повторить». Не закрывать карточки и не уводить фокус с них. |
| Не удалось сохранить настройку или принять адрес с телефона | Та же поверхность в текущем разделе или внутри открытого диалога. Сохранить время показа и действия диалога. |
| Экран не загрузился | Панель в центре доступной области с кнопкой повтора, различимым фокусом и существующей подсказкой, если она есть. При появлении ошибки перевести фокус на «Повторить». При повторном сбое вернуть его туда же. При успехе восстановить обычный фокус загруженного экрана. Сохранить шапку и доступ к навигации. |

В основе — оформление панели ошибок карточки. Использовать `errorSurface`, `statusError` и `textPrimary` текущей палитры. Для Porcelain сохранить светлую поверхность. Общие рамка, скругление и стиль сообщения, компактные отступы для коротких уведомлений и увеличенные для состояний экрана. Длинный текст должен переноситься и оставаться читаемым.

Центрированная панель заменяет недоступное содержимое. При наличии доступных карточек показывать встроенное сообщение.

Успех, устаревшие данные, пустые списки, запрос входа, загрузка, показатели соединения и подсказки у полей сохраняют свои стили. Не менять авторизацию, сессии, хранение, сетевые запросы, обработку APK, Gradle и CI. Вопросы оформления внутри экрана авторизации вынести отдельно для согласования. Не добавлять системные уведомления, разрешения или глобальную очередь событий.

## Chunk 1: Общий компонент, переход экранов и проверка

Пути к исходникам ниже относительно `app/src/main/java/com/kraat/lostfilmnewtv/`, тесты — относительно `app/src/test/java/com/kraat/lostfilmnewtv/`. Все команды выполняются из корня проекта.

### 1. Зафиксировать исходное поведение

- [ ] Проверить `git status --short`, `git diff --stat` и текущие файлы, включая неотслеживаемые. Сохранить чужие изменения. Свериться с `docs/plans/tv-ui-styles.md`, если файл доступен.
- [ ] Найти точки показа через `rg -n 'Toast.makeText|StatusPanel|StatePanel|TvListState|TvCenteredState|settingsSaveErrorText|PhoneAddressInput.Error' app/src/main/java`. Проверить назначение каждого сообщения по месту формирования. Не классифицировать ошибки по словам в переведённой строке.
- [ ] Повторить контрольный прогон. При подготовке плана все четыре теста прошли. Они проверяют наличие сообщения и работу повтора, визуальное совпадение и отсутствие Toast ими не доказаны.

```bash
./gradlew :app:testDebugUnitTest \
  --tests '*DetailsRouteTest.route_showsWatchedMarkFailedMessage_whenServerRejectsMark' \
  --tests '*HomeScreenTest.homeScreen_errorMode_focusesRetryAction' \
  --tests '*ScheduleScreenTest.scheduleScreen_retryFocusesFirstItemAfterRecovery' \
  --tests '*SearchScreenTest'
```

### 2. Пробное внедрение в карточке

- [ ] В `ui/details/DetailsRouteTest.kt` дополнить сценарий отказа сервера. В `DetailsViewModel.markEpisodeWatched` одновременно выставляются ресурс сообщения и флаг ошибки. В `DetailsScreen.ContentState` проверить оба пути вывода. После ожидания сообщения добавить проверку одной панели и отсутствия системного дубля. Перед действием вызвать `ShadowToast.reset()`. Импорты для проверки — `androidx.compose.ui.test.assertIsDisplayed`, `androidx.compose.ui.test.onAllNodesWithText`, `androidx.compose.ui.test.assertCountEquals`, `org.junit.Assert.assertFalse` и `org.robolectric.shadows.ShadowToast`. Пример после ожидания сообщения:

```kotlin
val message = "Не удалось отметить как просмотренное. Проверьте соединение и попробуйте ещё раз"
composeRule.onNodeWithTag("details-watched-mark-failed").assertIsDisplayed()
composeRule.onAllNodesWithText(message).assertCountEquals(1)
assertFalse(org.robolectric.shadows.ShadowToast.showedToast(message))
```

- [ ] Запустить первый тест из шага 1 отдельно. Ожидается падение проверки Toast при видимой панели. Если дубль не воспроизводится, проверить поддержку ShadowToast контрольным Toast и описать ограничение. Ошибка компиляции не считается воспроизведением.
- [ ] В `ui/components/TvPanels.kt` или новом `ui/components/TvErrorPanel.kt` выделить общий модификатор поверхности и компонент сообщения. Использовать `ui/theme/Color.kt`, `AppTheme.kt`, `LostFilmShapes.kt`, `LostFilmLayout.kt`, `LostFilmTypography.kt`. Пример основы:

```kotlin
@Composable
internal fun Modifier.tvErrorSurface(): Modifier {
    val colors = LocalLostFilmColors.current
    val shape = LostFilmShapes.ExtraLarge
    return background(colors.errorSurface, shape)
        .border(PanelBorderWidth, colors.statusError.copy(alpha = 0.42f), shape)
}
```

- [ ] В `ui/details/DetailsScreen.kt` и `DetailsTvPanels.kt` перевести ошибки на общую панель. Передавать существующие Modifier и testTag. У коротких сообщений оставить `liveRegion = LiveRegionMode.Polite`. Для автоотметки выводить только постоянную панель. Успешные сообщения и просьбу войти оставить без изменений.
- [ ] Для `details_watched_update_failed` и `details_favorite_update_failed` показывать временную панель вместо Toast. Привязать исчезновение к событию на текущем экране. При повторе той же ошибки после новой попытки отсчёт начинается заново. Рекомпозиция его не продлевает. Для событий обновления можно увеличивать локальный счётчик попыток и привязать LaunchedEffect к нему. Для карточки проверить, что переход через null между попытками наблюдаем, иначе использовать идентификатор события. Не использовать один текст как идентификатор. Не скрывать постоянную ошибку таймером временной.
- [ ] В `ui/details/DetailsScreenStateTest.kt` проверить фокус, повтор одинаковой ошибки, отсутствие дублей и успешный результат после сбоя. Прогнать `./gradlew :app:testDebugUnitTest --tests '*DetailsRouteTest' --tests '*DetailsScreenStateTest'`. Убедиться, что регрессионный тест стал зелёным.

### 3. Короткие сообщения на остальных экранах

- [ ] В `ui/home/HomeScreenContent.kt` и `HomeStatePanels.kt` подключить общую поверхность к `home-error-status` и `home-paging-status`. Проверить в `ui/home/HomeScreenTest.kt`, что кнопка вызывает только нужный обработчик обновления или догрузки.
- [ ] В `navigation/AppNavGraphExtensions.kt` в `homeGraph` заменить три ошибочных Toast обновления на временное сообщение главного экрана. Покрыть `FailedKeptPrevious`, `FailedEmpty` и результат запуска, отличный от `OPENED`. Сохранить ранние выходы и очистку прогресса. Проверить повтор ошибки, уход со страницы и отсутствие сообщения после успеха без реального скачивания или установки.
- [ ] В `ui/settings/SettingsScreen.kt` заменить фон ошибки сохранения. В `ui/settings/PhoneAddressDialog.kt` оформить ветку `PhoneAddressInput.Error` внутри окна без второй внешней панели. В `ui/settings/SettingsScreenTest.kt` проверить видимость сообщения, действие диалога и сохранение фокуса.
- [ ] Запустить `./gradlew :app:testDebugUnitTest --tests '*HomeScreenTest' --tests '*SettingsScreenTest'` и добавленные тесты временных сообщений. Для каждого изменения логики показать падение до исправления и успех после.

### 4. Ошибки загрузки и повтор

- [ ] В `ui/components/TvPanels.kt` и `TvRetryButton.kt` переиспользовать центрирование и общую кнопку с опциональной подписью. Сохранить Modifier, обработчики, фокус и метки. Применять поверхность ошибки только к веткам сбоя, избегать двух вложенных рамок. Запрашивать фокус при входе в состояние ошибки, сохраняя существующий FocusRequester. Тестом Compose проверить, что после ручного перевода фокуса в шапку обычная рекомпозиция не возвращает его на кнопку.
- [ ] Перевести ветки ошибок `ui/search/SearchScreen.kt` и `ui/schedule/ScheduleScreen.kt`. Проверить переход «ошибка → повтор → загрузка → результат» в `ui/search/SearchScreenTest.kt` и `ui/schedule/ScheduleScreenTest.kt`.
- [ ] Перевести `ui/details/DetailsStatePanels.kt`, `ui/guide/SeriesGuideScreen.kt`, `ui/history/HistoryRoute.kt` и `ui/overview/OverviewStates.kt`. Сохранить подписи кнопок. Проверить `DetailsScreenStateTest`, `SeriesGuideRouteTest`, `HistoryRouteTest` и `MovieOverviewReadingTest`. Добавить недостающие проверки повтора и нейтральных состояний.
- [ ] В `HomeActionPanel` отдельно обработать ошибки пустой ленты и каталога. Сохранить `home-centered-panel`, `home-mode-retry-action` и выбор между повтором загрузки и догрузки. Проверить через assertIsFocused() в movieRetryFocusesButtonAfterAnotherError и movieRetryFocusesPosterAfterSuccess, что при повторном сбое фокус возвращается на кнопку, при успехе — на карточку.
- [ ] Запустить `./gradlew :app:testDebugUnitTest --tests '*SearchScreenTest' --tests '*ScheduleScreenTest' --tests '*DetailsScreenStateTest' --tests '*SeriesGuideRouteTest' --tests '*HistoryRouteTest' --tests '*MovieOverviewReadingTest' --tests '*HomeScreenTest'`. Ожидается успешный прогон без потери фокуса.

### 5. Приёмка

- [ ] Проверить светлую Porcelain и тёмную Classic, длинную ошибку, два разных сбоя подряд, повтор одинакового текста, возврат с экрана и нейтральные состояния. Длительность временного сообщения задать одной константой. Через управляемые часы Compose проверить, что сообщение видно до истечения срока и скрывается после него. Повторить событие на середине срока и убедиться, что первый таймер не убрал новое сообщение. При уходе с экрана остановить таймер и исключить повтор старого события при возврате. Проверить, что уведомление не перекрывает активные кнопки и не обрезает способ исправления.
- [ ] Физический ТВ использовать только с отдельным разрешением владельца на конкретные действия по AGENTS.md. Без него описать непроверенные сценарии пульта и внешний вид на устройстве.
- [ ] Запустить проверки ниже. При сбоях отделить исходные проблемы рабочей копии от регрессий. Не отключать проверку зависимостей и не менять baseline.

```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:lint
./gradlew assembleDebug
./gradlew --no-parallel testDebugUnitTest :app:koverHtmlReportDebug :app:koverXmlReportDebug :app:koverVerify
./gradlew --no-parallel :app:ktlintCheck :app:detekt
./gradlew --no-parallel lint
./gradlew --no-parallel assembleRelease
git diff --check
git diff --stat
git status --short
```

- [ ] Сверить новые файлы с git status, проверить только свои правки. Описать итог по экранам, результаты тестов до и после, делегирование и оставшиеся ограничения. Не публиковать сборки.
