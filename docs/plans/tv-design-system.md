# Общие стили LostFilm New TV — план внедрения

> Для исполнителя с навыками Superpowers — @executing-plans для последовательного выполнения или @subagent-driven-development для разрешённой независимой работы. Учитывай актуальные указания владельца. agy недоступен, его не использовать.

**Цель** — менять отступы, типографику и повторяющиеся элементы управления в одном месте. Первый перенос сохраняет вид текущего редизайна и поведение пульта.

**Архитектура** — расширяем существующую тему. Общие значения живут в `ui/theme`, общие элементы в `ui/components`, особенности раздела в его пакете. Экран владеет порядком элементов, фокусом, прокруткой и действиями.

**Стек** — Kotlin, Compose Material 3 и TV Material 3, JVM/Robolectric. Новые зависимости не нужны.

## Chunk 1: От контрольной пары к остальным экранам

### 1. Зафиксировать исходное состояние

- [ ] Прочитать `AGENTS.md`, проверить `git status --short`, `git diff --stat`, `git diff --cached --stat` и локальные изменения в UI и тестах. В рабочем дереве уже идёт редизайн. Эталон — текущие файлы, включая незакоммиченные изменения. Не переключать ветку, не делать reset, stash, коммит или перенос в чистую копию. Если файлы изменились во время работы, перечитать их.
- [ ] Показать короткий план. Из корня выполнить инвентаризацию. Далее пути Kotlin указаны относительно `$U` и `$T`.

```bash
U=app/src/main/java/com/kraat/lostfilmnewtv/ui
T=app/src/test/java/com/kraat/lostfilmnewtv/ui
rg -n 'ScreenPadding|ScreenHorizontalPadding|PanelPadding|LostFilmTypography|LostFilmShapes' "$U"
rg -n 'fontSize =|lineHeight =|RoundedCornerShape\(|padding\(horizontal|focusedScale|focusedBorder' "$U"
rg -n 'SettingsRowButton\(|SettingsOptionsSection\(|TvStatePanel\(|TvColorKeyLabel\(' "$U"
```

- [ ] Составить короткую таблицу «роль → места использования → значения → общее или локальное». Проверить четыре примера ниже по текущему коду. Учитывать наследование TextStyle, форму, размер фокуса и порядок Modifier.

| Роль | Где | Решение на момент подготовки |
|---|---|---|
| Плотный экран | settings/SettingsScreen.kt, schedule/ScheduleScreen.kt | Общие 32 dp по горизонтали и 16 dp по вертикали |
| Обычный экран | search/SearchScreen.kt, history/HistoryRoute.kt, auth/AuthScreen.kt | Оставить ScreenPadding с полями 48/24/48/20 dp |
| Заголовок пункта | SettingsTvButton и SettingsRowButton | Общие 17/20 sp SemiBold, сохранить разные maxLines |
| Специальная композиция | guide/SeriesGuideScreen.kt | Сохранить 36/23 dp основного содержимого и отдельный ScreenPadding для других состояний |

- [ ] До правок выполнить контрольную команду. Сохранить список исходных ошибок отдельно. Если есть доступные локальные снимки, проверить их актуальность. Не использовать снимки старой версии как доказательство текущего вида.

```bash
./gradlew :app:testDebugUnitTest --tests '*SettingsScreenTest' --tests '*SettingsServerSectionTest' --tests '*ScheduleScreenTest'
```

### 2. Пробный перенос с измеримой проверкой

- [ ] В `$T/settings/SettingsScreenTest.kt` и `$T/schedule/ScheduleScreenTest.kt` проверить покрытие расположения элементов. Добавить недостающие проверки через существующие Compose-фикстуры. Измерять границу первого выровненного контейнера относительно корня при фиксированном размере окна. Выбрать узел без внутренних отступов, анимации и масштабирования либо учесть их. Сохранить settingsScreen_showsSixSectionsAt720p с 853 × 480 dp и hdpi. Дополнительно проверить, что при 960 × 540 dp видны шесть пунктов меню и доступно содержимое. В расписании проверить доступность фильтров и первого элемента. Если тест отсутствует, сначала подтвердить его на исходной версии.
- [ ] В `theme/LostFilmLayout.kt` рядом с ScreenPadding добавить одно значение. В `settings/SettingsScreen.kt` и `schedule/ScheduleScreen.kt` заменить только соответствующий вызов на `.padding(CompactScreenPadding)` в той же позиции цепочки.

```kotlin
internal val CompactScreenPadding = PaddingValues(horizontal = 32.dp, vertical = 16.dp)
```

- [ ] В `theme/LostFilmTypography.kt` расширить существующий объект. В `settings/SettingsTvComponents.kt` передать `style = LostFilmTypography.OptionTitle` в оба заголовка. Проверить фактический базовый стиль Text. Если он задаёт шрифт или межбуквенный интервал, использовать `базовыйСтиль.merge(LostFilmTypography.OptionTitle)` с реальным LocalTextStyle соответствующей библиотеки. Сохранить цвет, переносы и обрезку.

```kotlin
val OptionTitle = TextStyle(
    fontSize = 17.sp,
    lineHeight = 20.sp,
    fontWeight = FontWeight.SemiBold,
)
```

- [ ] Повторить контрольную команду. Для доказательства общей настройки временно поменять только горизонтальное поле 32 → 36 dp. Убедиться, что границы на обоих экранах сдвинулись на 4 dp, а обычный ScreenPadding не менялся. Координаты boundsInRoot даны в пикселях. Ожидаемый сдвиг считать через density как разницу округлённых значений 36.dp и 32.dp. Использовать измерения либо временные проверки с фиксированным ожиданием. Вернуть только свою пробную правку и повторить тесты. Постоянные тесты должны проверять связь с общей ролью и доступность элементов без необходимости менять эталонные числа на каждом экране.
- [ ] Продолжить после зелёной проверки либо устранения выявленной регрессии. Если окружение блокирует тест, указать ограничение и выполнить доступные статические проверки. Не выдавать их за доказательство визуального совпадения.

### 3. Все шесть разделов настроек

- [ ] В `settings/SettingsTvComponents.kt` объединить повторяющееся оформление заголовков, описаний и интервалов. Сохранить разницу между краткой подписью меню 14/17 sp и описанием строки 15/18 sp. Специфичные значения держать рядом с компонентом. Использовать существующие LostFilmShapes при совпадении назначения и радиуса.
- [ ] В `settings/SettingsScreen.kt` проверить SettingsOptionsSection, SettingsGroupLabel, SettingsPanelTitle и SettingsRemoteHints. Если повторяется группа «заголовок + содержимое», оформить её один раз в `settings/SettingsTvComponents.kt`. Сохранить существующие границы focusGroup, порядок детей и пороги высоты меню. Не добавлять ещё один фокусируемый контейнер.
- [ ] Проверить пары и одиночные секции из таблицы. Менять только оставшиеся дубли. Строки, которые уже используют общие компоненты, получают изменения автоматически.

| Раздел | Файлы в settings/ | Проверка |
|---|---|---|
| Воспроизведение | PlaybackSettingsSection.kt, TorrServeSettingsSection.kt | Выбор качества, переключатели, раскрытие и возврат в меню |
| Интерфейс | AppearanceSettingsSection.kt, HomeScreenSettingsSection.kt | Смена палитры сохраняет фокус, подписи помещаются |
| Источник | LostFilmServerSettingsSection.kt, AccountSettingsSection.kt | Поля и кнопки достижимы, выход из редактирования |
| Канал | ChannelSettingsSection.kt | Выбор режима и возврат в меню |
| Обновления | UpdatesSettingsSection.kt | Загрузка, ошибка, недоступная кнопка |
| О приложении | AboutSettingsSection.kt | Длинный текст, прокрутка, закрытие диалога без сброса |

- [ ] Проверить также пользователей SettingsRowButton в диалогах и DiagnosticsExport.kt. Повторить контрольную команду. В результатах проверить `appearanceSection_changesPaletteAndKeepsRemoteFocus`, `panelTitleTracksSectionWhileFocusMovesBetweenMenuAndOptions`, `settingsScreen_contentButtons_haveLeftFocusRoutingToRail`, `scheduleScreen_reloadDoesNotStealFocusFromFocusedItem`.

### 4. Перенос повторяющихся элементов за пределами настроек

- [ ] Проверить `components/TvPanels.kt`, `TvDialog.kt`, `TvColorKeyLabel.kt`, `TvTextFieldColors.kt`, `PosterCard.kt` и всех их потребителей через поиск по имени. Сначала доработать существующие элементы. Выделять новый общий компонент только для подтверждённых повторов с одинаковым поведением. Для общего отступа достаточно PaddingValues.
- [ ] В `search/SearchScreen.kt`, `history/HistoryRoute.kt`, `auth/AuthScreen.kt`, `schedule/ScheduleScreen.kt` перенести совпадающие роли текста, панелей и подсказок. Оставить авторизацию и обработчики без изменений. Проверить загрузку, пустой результат, ошибку и повтор там, где они есть.
- [ ] В `guide/SeriesGuideScreen.kt`, `overview/{MovieOverviewScreen,SeriesOverviewScreen,OverviewReadingLayout}.kt` сохранить геометрию колонок, чтения и списков. В `home/{HomeScreenContent,HomeHero,HomeHeaderControls,HomeCatalogControls}.kt` и `details/{DetailsScreen,DetailsHeroStage,DetailsStageButton,DetailsTvPanels}.kt` сохранить индивидуальные фоны, размеры постеров, компоновку и анимации. Переносить только подтверждённые общие роли. Сверить намерения по главной с `docs/plans/home-redesign.md`, если он доступен.
- [ ] Для фокуса различать выбранное, сфокусированное и отключённое состояния. Сохранить цвет из текущей палитры, FocusRequester, focusProperties, тестовые теги, долгий OK, «Назад» и восстановление прокрутки. Если совпадают лишь параметры рамки, объединить только их. Не связывать масштаб постера с масштабом кнопки.
- [ ] После каждой группы выполнить затронутые тесты. Для изменения логики сначала воспроизвести дефект, показать падение регрессионного теста и успех после исправления. Не менять ожидания ради прохождения тестов.

```bash
./gradlew :app:testDebugUnitTest --tests '*HistoryRouteTest' --tests '*ScheduleScreenTest' --tests '*SeriesGuideRouteTest' --tests '*OverviewReading*Test'
./gradlew :app:testDebugUnitTest --tests '*HomeScreenTest' --tests '*DetailsScreenStateTest' --tests '*DetailsRouteTest'
```

### 5. Приёмка и передача

- [ ] Повторить инвентаризацию. Убедиться, что компактные поля имеют один источник, оба заголовка получают общий стиль, все шесть разделов проверены. Оставить локальными уникальные размеры, геометрию Canvas и адаптивные пороги. Не ставить цель убрать все dp и sp. В `docs/plans/tv-ui-styles.md` кратко записать, где менять каждую общую роль и какие исключения сохранены.
- [ ] По возможности проверить 960 × 540 и 1366 × 768 dp, короткий и длинный текст, CLASSIC, PORCELAIN и одну цветную тему. Проверить переключение всех значений AppTheme.entries. Сравнить одинаковые состояния до и после. Отдельно указать доступность визуальной проверки и результаты JVM-тестов.
- [ ] Из корня выполнить проверки проекта. Ожидаются успешные сборки, отсутствие новых ошибок и прохождение действующих порогов. Сравнить проблемы с исходным состоянием. Не менять Gradle, CI, baseline или проверку зависимостей.

```bash
./gradlew --no-parallel testDebugUnitTest :app:koverHtmlReportDebug :app:koverXmlReportDebug :app:koverVerify
./gradlew --no-parallel :app:ktlintCheck :app:detekt
./gradlew --no-parallel lint
./gradlew assembleDebug
./gradlew --no-parallel assembleRelease
git diff --check
git diff --stat
git status --short
```

- [ ] Физический ТВ и установку APK оставить до отдельного разрешения по AGENTS.md. После разрешения проверить пультом переходы меню ↔ содержимое, возврат из карточки и диалога, быстрый скролл и видимость рамки. Для инструментальных проверок учесть SettingsScreenFocusTest, HomeFilterFocusTest, SeriesGuideScreenTest, DetailsScreenTest и AuthScreenTest из androidTest.
- [ ] В отчёте показать таблицу «что теперь менять → один файл или компонент → какие экраны затрагивает», результаты пробной смены поля, проверки, локальные исключения и непроверенные сценарии. Отделить свои изменения от ранее существовавших.
