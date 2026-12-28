package com.kraat.lostfilmnewtv.data.repository

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.kraat.lostfilmnewtv.AppStrings
import com.kraat.lostfilmnewtv.data.db.FavoriteReleaseCacheEntity
import com.kraat.lostfilmnewtv.data.db.FavoriteReleaseCacheMetadataEntity
import com.kraat.lostfilmnewtv.data.db.LostFilmDatabase
import com.kraat.lostfilmnewtv.data.db.PageCacheMetadataEntity
import com.kraat.lostfilmnewtv.data.db.ReleaseDao
import com.kraat.lostfilmnewtv.data.db.ReleaseDetailsEntity
import com.kraat.lostfilmnewtv.data.db.ReleaseSummaryEntity
import com.kraat.lostfilmnewtv.data.mirror.LostFilmBaseUrl
import com.kraat.lostfilmnewtv.data.model.CatalogSort
import com.kraat.lostfilmnewtv.data.model.FavoriteToggleNetworkResult
import com.kraat.lostfilmnewtv.data.model.LostFilmSearchItem
import com.kraat.lostfilmnewtv.data.model.ReleaseKind
import com.kraat.lostfilmnewtv.data.model.SeriesGuide
import com.kraat.lostfilmnewtv.data.model.SeriesStatus
import com.kraat.lostfilmnewtv.data.network.LostFilmHttpClient
import com.kraat.lostfilmnewtv.data.parser.BASE_URL
import com.kraat.lostfilmnewtv.data.parser.LostFilmDetailsParser
import com.kraat.lostfilmnewtv.data.parser.LostFilmListParser
import com.kraat.lostfilmnewtv.data.parser.LostFilmSeasonEpisodesParser
import com.kraat.lostfilmnewtv.data.parser.fixture
import com.kraat.lostfilmnewtv.data.repository.FavoritesRepository
import com.kraat.lostfilmnewtv.data.repository.FavoritesRepositoryImpl
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Before
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

internal const val NOW = 1_773_576_000_000L
internal const val SIX_HOURS_MS = 6 * 60 * 60 * 1000L
internal const val SEVEN_DAYS_MS = 7 * 24 * 60 * 60 * 1000L

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
abstract class LostFilmRepositoryTestBase {
    protected val mirror = LostFilmBaseUrl()

    protected lateinit var database: LostFilmDatabase
    protected lateinit var releaseDao: ReleaseDao
    protected lateinit var favoritesRepository: FavoritesRepository

    protected var currentNow: Long = NOW
        private set

    @Before
    fun setUp() {
        currentNow = NOW
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            LostFilmDatabase::class.java,
        )
            .allowMainThreadQueries()
            .build()
        releaseDao = database.releaseDao()
    }

    @After
    fun tearDown() {
        if (this::database.isInitialized) {
            database.close()
        }
    }

    protected fun createRepository(
        pageHandler: suspend (Int) -> String,
        detailsHandler: suspend (String) -> String = { error("Unexpected details request: $it") },
        torrentHandler: suspend (String) -> String = { error("Unexpected torrent request: $it") },
        torrentPageHandler: suspend (
            String,
        ) -> String = { error("Unexpected torrent page request: $it") },
        markEpisodeHandler: suspend (String, String, String, Boolean) -> Boolean = { _, _, _, _ ->
            error("Unexpected mark episode request")
        },
        watchedEpisodeMarksHandler: suspend (String) -> String = { "[]" },
        favoriteToggleHandler: suspend (
            String,
            Int,
            String,
        ) -> FavoriteToggleNetworkResult = { _, _, _ ->
            error("Unexpected favorite toggle request")
        },
        accountPageHandler: suspend (
            String,
        ) -> String = { error("Unexpected account page request: $it") },
        moviesPageHandler: suspend (Int, CatalogSort) -> String =
            { pageNumber, sort -> error("Unexpected movies request: page=$pageNumber sort=$sort") },
        seriesCatalogPageHandler: suspend (Int, CatalogSort, SeriesStatus) -> String =
            { pageNumber, sort, status ->
                error(
                    "Unexpected series catalog request: page=$pageNumber sort=$sort status=$status",
                )
            },
        schedulePageHandler: suspend () -> String = { error("Unexpected schedule request") },
        isAuthenticated: Boolean = false,
        cachePreferences: android.content.SharedPreferences? = null,
        now: Long = NOW,
        refreshTimeoutMillis: Long = 60_000L,
        favoriteDispatcher: CoroutineDispatcher? = null,
    ): LostFilmRepository {
        val fakeHttpClient = FakeLostFilmHttpClient(
            pageHandler = pageHandler,
            detailsHandler = detailsHandler,
            torrentHandler = torrentHandler,
            torrentPageHandler = torrentPageHandler,
            markEpisodeHandler = markEpisodeHandler,
            watchedEpisodeMarksHandler = watchedEpisodeMarksHandler,
            favoriteToggleHandler = favoriteToggleHandler,
            accountPageHandler = accountPageHandler,
            moviesPageHandler = moviesPageHandler,
            seriesCatalogPageHandler = seriesCatalogPageHandler,
            schedulePageHandler = schedulePageHandler,
        )
        favoritesRepository = FavoritesRepositoryImpl(
            strings = AppStrings(ApplicationProvider.getApplicationContext()),
            refreshTimeoutMillis = refreshTimeoutMillis,
            ioDispatcher = favoriteDispatcher ?: Dispatchers.IO,
            parserDispatcher = favoriteDispatcher ?: Dispatchers.Default,
            httpClient = fakeHttpClient,
            mirror = mirror,
            releaseDao = releaseDao,
            cachePreferences = cachePreferences,
            hasAuthenticatedSession = { isAuthenticated },
            clock = { currentNow },
        )
        return LostFilmRepositoryImpl(
            strings = AppStrings(ApplicationProvider.getApplicationContext()),
            httpClient = fakeHttpClient,
            mirror = mirror,
            releaseDao = releaseDao,
            listParser = LostFilmListParser(mirror::get),
            detailsParser = LostFilmDetailsParser(mirror::get),
            seasonEpisodesParser = LostFilmSeasonEpisodesParser(mirror::get),
            hasAuthenticatedSession = { isAuthenticated },
            favoritesRepository = dagger.internal.DoubleCheck.lazy { favoritesRepository },
            clock = { now },
        )
    }

    protected fun advanceClockBy(deltaMillis: Long) {
        currentNow += deltaMillis
    }

    protected suspend fun seedStaleFavorite(existingUrl: String) {
        releaseDao.replaceFavoriteReleasesCache(
            items = listOf(
                FavoriteReleaseCacheEntity(
                    detailsUrl = existingUrl,
                    kind = ReleaseKind.SERIES.name,
                    titleRu = "Previous",
                    episodeTitleRu = "Previous episode",
                    seasonNumber = 1,
                    episodeNumber = 1,
                    releaseDateRu = "12.03.2026",
                    posterUrl = "",
                    positionInList = 0,
                    fetchedAt = NOW - 20 * 60 * 1000L,
                    isWatched = false,
                ),
            ),
            metadata = FavoriteReleaseCacheMetadataEntity(
                fetchedAt = NOW - 20 * 60 * 1000L,
                favoriteSeriesCount = 1,
                itemCount = 1,
            ),
        )
    }

    protected suspend fun seedPage(pageNumber: Int, fetchedAt: Long) {
        val parsed = LostFilmListParser { BASE_URL }.parse(
            html = fixture("new-page-1.html"),
            pageNumber = pageNumber,
            fetchedAt = fetchedAt,
        )

        releaseDao.replacePage(
            pageNumber = pageNumber,
            summaries = parsed.map(ReleaseSummaryEntity::fromModel),
            metadata = PageCacheMetadataEntity(
                pageNumber = pageNumber,
                fetchedAt = fetchedAt,
                itemCount = parsed.size,
            ),
        )
    }

    protected suspend fun seedDetails(detailsUrl: String, fetchedAt: Long) {
        val parsed = LostFilmDetailsParser { BASE_URL }.parseSeries(
            html = fixture("series-details.html"),
            detailsUrl = detailsUrl,
            fetchedAt = fetchedAt,
        )

        releaseDao.upsertDetails(ReleaseDetailsEntity.fromModel(parsed))
    }
}

internal class FakeLostFilmHttpClient(
    private val pageHandler: suspend (Int) -> String,
    private val detailsHandler: suspend (String) -> String,
    private val torrentHandler: suspend (String) -> String,
    private val torrentPageHandler: suspend (String) -> String,
    private val markEpisodeHandler: suspend (String, String, String, Boolean) -> Boolean,
    private val watchedEpisodeMarksHandler: suspend (String) -> String,
    private val favoriteToggleHandler: suspend (String, Int, String) -> FavoriteToggleNetworkResult,
    private val accountPageHandler: suspend (String) -> String,
    private val moviesPageHandler: suspend (Int, CatalogSort) -> String =
        { pageNumber, sort -> error("Unexpected movies request: page=$pageNumber sort=$sort") },
    private val seriesCatalogPageHandler:
    suspend (Int, CatalogSort, SeriesStatus) -> String =
        { pageNumber, sort, status ->
            error("Unexpected series catalog request: page=$pageNumber sort=$sort status=$status")
        },
    private val schedulePageHandler: suspend () -> String =
        { error("Unexpected schedule request") },
) : LostFilmHttpClient {
    override suspend fun fetchNewPage(pageNumber: Int): String = pageHandler(pageNumber)

    override suspend fun fetchMoviesPage(pageNumber: Int, sort: CatalogSort): String =
        moviesPageHandler(pageNumber, sort)

    override suspend fun fetchSeriesCatalogPage(
        pageNumber: Int,
        sort: CatalogSort,
        status: SeriesStatus,
    ): String = seriesCatalogPageHandler(pageNumber, sort, status)

    override suspend fun fetchSchedulePage(): String = schedulePageHandler()

    override suspend fun fetchDetails(detailsUrl: String): String = detailsHandler(detailsUrl)

    override suspend fun fetchSeasonWatchedEpisodeMarks(
        refererUrl: String,
        serialId: String,
    ): String = watchedEpisodeMarksHandler(serialId)

    override suspend fun fetchTorrentRedirect(playEpisodeId: String): String =
        torrentHandler(playEpisodeId)

    override suspend fun fetchTorrentPage(url: String): String = torrentPageHandler(url)

    override suspend fun setEpisodeWatched(
        detailsUrl: String,
        playEpisodeId: String,
        ajaxSessionToken: String,
        targetWatched: Boolean,
    ): Boolean = markEpisodeHandler(detailsUrl, playEpisodeId, ajaxSessionToken, targetWatched)

    override suspend fun toggleFavorite(
        refererUrl: String,
        favoriteTargetId: Int,
        ajaxSessionToken: String,
    ): FavoriteToggleNetworkResult =
        favoriteToggleHandler(refererUrl, favoriteTargetId, ajaxSessionToken)

    override suspend fun fetchAccountPage(path: String): String = accountPageHandler(path)
}

internal fun seriesDetailsWithFavoriteState(
    isFavorite: Boolean,
    includeSessionToken: Boolean,
): String {
    val favoriteBlock = if (isFavorite) {
        """
        <div class="favorites-btn" title="Сериал в избранном" onClick="FollowSerial(915, false)">
            <div class="icon"></div>убрать из избранного
        </div>
        """.trimIndent()
    } else {
        """
        <div class="favorites-btn2" title="Добавить сериал в избранное" onClick="FollowSerial(915, false)">
            <div class="icon"></div>добавить в избранное
        </div>
        """.trimIndent()
    }
    val withFavoriteButton = fixture("series-details.html").replace(
        oldValue = """<div class="breadcrumbs-pane">""",
        newValue = "$favoriteBlock\n\t\t<div class=\"breadcrumbs-pane\">",
    )

    if (!includeSessionToken) {
        return withFavoriteButton
    }

    return withFavoriteButton.replace(
        oldValue = "let UserData = {};",
        newValue = """
            let UserData = {};
            UserData.id = 42;
            UserData.session = 'ajax-session-token';
        """.trimIndent(),
    )
}

internal fun seriesEpisodeDetailsHtml(playEpisodeId: String?): String {
    val playButton = playEpisodeId?.let {
        """<div title="" class="external-btn" onClick="PlayEpisode('$it')"></div>"""
    }.orEmpty()
    return fixture("series-details.html").replace(
        oldValue = """<div title="" class="external-btn" """ +
            """onClick="PlayEpisode('362009013')"></div>""",
        newValue = playButton,
    )
}

internal fun seriesFavoritePageHtml(isFavorite: Boolean, includeSessionToken: Boolean): String {
    val favoriteBlock = if (isFavorite) {
        """
        <div class="favorites-btn" title="Сериал в избранном" onClick="FollowSerial(915, false)">
            <div class="icon"></div>убрать из избранного
        </div>
        """.trimIndent()
    } else {
        """
        <div class="favorites-btn2" title="Добавить сериал в избранное" onClick="FollowSerial(915, false)">
            <div class="icon"></div>добавить в избранное
        </div>
        """.trimIndent()
    }

    val userData = if (includeSessionToken) {
        """
        <script>
            let UserData = {};
            UserData.id = 42;
            UserData.session = 'ajax-session-token';
        </script>
        """.trimIndent()
    } else {
        "<script>let UserData = {};</script>"
    }

    return """
        <html>
            <body>
                $favoriteBlock
                $userData
            </body>
        </html>
    """.trimIndent()
}

internal fun seriesRootPageWithStatusHtml(): String = """
    <html>
        <body>
            <div class="title-block">
                <div class="status">
                    Статус:
                    Идет 9 сезон. Следующая серия: 21 марта 2026 года
                </div>
            </div>
        </body>
    </html>
""".trimIndent()

internal fun expectedTedGuide(): SeriesGuide = SeriesGuide(
    seriesTitleRu = "Третий лишний",
    posterUrl = "/Static/Images/810/Posters/image.jpg",
    selectedEpisodeDetailsUrl = "https://www.lostfilm.today/series/Ted/season_2/episode_8/",
    seasons = listOf(
        com.kraat.lostfilmnewtv.data.model.SeriesGuideSeason(
            seasonNumber = 2,
            episodes = listOf(
                com.kraat.lostfilmnewtv.data.model.SeriesGuideEpisode(
                    detailsUrl = "https://www.lostfilm.today/series/Ted/season_2/episode_8/",
                    episodeId = "810002008",
                    seasonNumber = 2,
                    episodeNumber = 8,
                    episodeTitleRu = "Левые новости",
                    releaseDateRu = "24.03.2026",
                    isWatched = false,
                ),
                com.kraat.lostfilmnewtv.data.model.SeriesGuideEpisode(
                    detailsUrl = "https://www.lostfilm.today/series/Ted/season_2/episode_7/",
                    episodeId = "810002007",
                    seasonNumber = 2,
                    episodeNumber = 7,
                    episodeTitleRu = "Сьюзен мотает срок",
                    releaseDateRu = "21.03.2026",
                    isWatched = true,
                ),
            ),
        ),
        com.kraat.lostfilmnewtv.data.model.SeriesGuideSeason(
            seasonNumber = 1,
            episodes = listOf(
                com.kraat.lostfilmnewtv.data.model.SeriesGuideEpisode(
                    detailsUrl = "https://www.lostfilm.today/series/Ted/season_1/episode_3/",
                    episodeId = "810001003",
                    seasonNumber = 1,
                    episodeNumber = 3,
                    episodeTitleRu = "Эяктильная дисфункция",
                    releaseDateRu = "27.01.2024",
                    isWatched = true,
                ),
                com.kraat.lostfilmnewtv.data.model.SeriesGuideEpisode(
                    detailsUrl = "https://www.lostfilm.today/series/Ted/season_1/episode_1/",
                    episodeId = "810001001",
                    seasonNumber = 1,
                    episodeNumber = 1,
                    episodeTitleRu = "Просто скажи «да»",
                    releaseDateRu = "15.01.2024",
                    isWatched = false,
                ),
            ),
        ),
    ),
)

internal fun redirectWrapperHtml(): String = """
    <html>
        <head>
            <script type="text/javascript">
                top.location.replace("/");
            </script>
        </head>
        <body></body>
    </html>
""".trimIndent()

internal fun partialFavoriteFeedHtml(): String = """
    <html>
        <body>
            <a class="new-movie" href="/series/example_show/season_4/episode_7/" title="Пример шоу">
                <div class="title">4 сезон 7 серия</div>
            </a>
        </body>
    </html>
""".trimIndent()

internal fun favoriteSeriesAccountPageHtml(): String = """
    <html>
        <body>
            <div class="serials-list-box">
                <div class="serial-box">
                    <img src="/Static/Images/1/Posters/icon.jpg" class="avatar" />
                    <div class="subscribe-box active" title="Сериал добавлен в избранное. Удалить из избранного?" id="fav_1"></div>
                    <a class="body" href="/series/alpha">
                        <div class="title-ru">Alpha</div>
                    </a>
                </div>
                <div class="serial-box">
                    <img src="/Static/Images/2/Posters/icon.jpg" class="avatar" />
                    <div class="subscribe-box active" title="Сериал добавлен в избранное. Удалить из избранного?" id="fav_2"></div>
                    <a class="body" href="/series/beta">
                        <div class="title-ru">Beta</div>
                    </a>
                </div>
                <div class="serial-box">
                    <img src="/Static/Images/3/Posters/icon.jpg" class="avatar" />
                    <div class="subscribe-box" title="Добавить сериал в избранное" id="fav_3"></div>
                    <a class="body" href="/series/outsider">
                        <div class="title-ru">Outsider</div>
                    </a>
                </div>
            </div>
            <div class="new_episodes">
                <a class="new-movie" href="/series/outsider/season_9/episode_9/" title="Outsider">
                    <div class="date">17.03.2026</div>
                    <img src="/Static/Images/3/Posters/image_s9.jpg" />
                </a>
            </div>
        </body>
    </html>
""".trimIndent()

internal fun favoriteSeriesSeasonsPageHtml(
    seriesSlug: String,
    serialId: String,
    episodes: List<SeasonEpisodeRow>,
): String {
    val rows = episodes.joinToString(separator = "\n") { episode ->
        val seasonPath = episode.seasonNumber?.let { "season_$it" } ?: "additional"
        val episodeLabel = episode.seasonNumber?.let { "$it сезон ${episode.episodeNumber} серия" }
            ?: "Спецэпизод ${episode.episodeNumber}"
        """
        <tr>
            <td class="alpha">
                <div class="haveseen-btn" data-episode="${episode.episodeId}"></div>
            </td>
            <td class="beta" onClick="goTo('/series/$seriesSlug/$seasonPath/episode_${episode.episodeNumber}/',false)">
                $episodeLabel
            </td>
            <td class="gamma" onClick="goTo('/series/$seriesSlug/$seasonPath/episode_${episode.episodeNumber}/',false)">
                ${episode.episodeTitle}
            </td>
            <td class="delta">
                Ru: ${episode.releaseDateRu}<br />
            </td>
        </tr>
        """.trimIndent()
    }

    return """
        <html>
            <head>
                <script>
                    var serial_id = '$serialId';
                </script>
            </head>
            <body>
                <table class="movie-details-block">
                    $rows
                </table>
            </body>
        </html>
    """.trimIndent()
}

internal fun favoriteSeriesRootPageHtml(
    seriesSlug: String,
    watchedEpisodeIds: Set<String>,
): String {
    val rows = listOf(
        Triple("1072001004", "1 сезон 4 серия", false),
        Triple("1072001003", "1 сезон 3 серия", true),
        Triple("1072001002", "1 сезон 2 серия", true),
        Triple("1072001001", "1 сезон 1 серия", true),
    ).joinToString(separator = "\n") { (episodeId, label, available) ->
        val checkedClass = if (watchedEpisodeIds.contains(episodeId)) " checked" else ""
        val title = when {
            !available -> "Пометить серию как просмотренную можно только после выхода серии"
            watchedEpisodeIds.contains(episodeId) -> "Серия просмотрена"
            else -> "Пометить серию как просмотренную"
        }
        val rowClass = if (available) "" else """ class="not-available""""
        """
        <tr$rowClass>
            <td class="alpha">
                <div class="haveseen-btn$checkedClass" title="$title" data-episode="$episodeId"></div>
            </td>
            <td class="beta" onClick="goTo('/series/$seriesSlug/season_1/episode_${episodeId.takeLast(
            1,
        )}/',false)">$label</td>
        </tr>
        """.trimIndent()
    }

    return """
        <html>
            <body>
                <table class="movie-parts-list">
                    $rows
                </table>
            </body>
        </html>
    """.trimIndent()
}

internal fun expectedSearchItems(): List<LostFilmSearchItem> = listOf(
    LostFilmSearchItem(
        titleRu = "Дом дракона",
        titleEn = "House of the Dragon",
        subtitle = "Статус: Идет • Год выхода: 2022 • Канал: HBO",
        posterUrl = "/Static/Images/676/Posters/image.jpg",
        targetUrl = "https://www.lostfilm.today/series/House_of_the_Dragon",
        kind = ReleaseKind.SERIES,
    ),
    LostFilmSearchItem(
        titleRu = "Путь дракона",
        titleEn = "The Way of the Dragon",
        subtitle = "Год выхода: 1972 • Жанр: Боевик",
        posterUrl = "/Static/Images/1112/Posters/image.jpg",
        targetUrl = "https://www.lostfilm.today/movies/The_Way_of_the_Dragon",
        kind = ReleaseKind.MOVIE,
    ),
)

internal data class SeasonEpisodeRow(
    val seasonNumber: Int?,
    val episodeNumber: Int,
    val episodeTitle: String,
    val releaseDateRu: String,
    val episodeId: String,
)
