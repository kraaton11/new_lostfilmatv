package com.kraat.lostfilmnewtv.di

import com.kraat.lostfilmnewtv.data.auth.AuthRepositoryContract
import com.kraat.lostfilmnewtv.data.model.AuthState
import com.kraat.lostfilmnewtv.data.model.CatalogSort
import com.kraat.lostfilmnewtv.data.model.FavoriteMutationResult
import com.kraat.lostfilmnewtv.data.model.FavoriteReleasesResult
import com.kraat.lostfilmnewtv.data.model.PageState
import com.kraat.lostfilmnewtv.data.model.ReleaseDetails
import com.kraat.lostfilmnewtv.data.model.ReleaseWatchFilter
import com.kraat.lostfilmnewtv.data.model.SeriesStatus
import com.kraat.lostfilmnewtv.data.model.WatchHistoryEntry
import com.kraat.lostfilmnewtv.data.model.WatchHistoryFilter
import com.kraat.lostfilmnewtv.data.repository.DetailsResult
import com.kraat.lostfilmnewtv.data.repository.EpisodeWatchedChange
import com.kraat.lostfilmnewtv.data.repository.FavoritesRepository
import com.kraat.lostfilmnewtv.data.repository.LostFilmRepository
import com.kraat.lostfilmnewtv.data.repository.ScheduleResult
import com.kraat.lostfilmnewtv.data.repository.SearchResultsResult
import com.kraat.lostfilmnewtv.data.repository.SeriesGuideResult
import com.kraat.lostfilmnewtv.data.repository.SeriesOverviewResult
import dagger.Module
import dagger.Provides
import dagger.hilt.components.SingletonComponent
import dagger.hilt.testing.TestInstallIn
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf

/**
 * Заменяет [DataModule] в инструментальных тестах.
 *
 * По умолчанию предоставляет пустые реализации — конкретные тесты
 * могут использовать [TestFakeRepository] и подменять поведение через его свойства.
 */
@Module
@TestInstallIn(
    components = [SingletonComponent::class],
    replaces = [DataModule::class],
)
object TestDataModule {

    @Provides
    @Singleton
    fun provideFakeRepository(): TestFakeRepository = TestFakeRepository()

    @Provides
    fun provideLostFilmRepository(repository: TestFakeRepository): LostFilmRepository = repository

    @Provides
    fun provideFavoritesRepository(repository: TestFakeRepository): FavoritesRepository = repository

    @Provides
    @Singleton
    fun provideFakeAuthRepository(): AuthRepositoryContract = TestFakeAuthRepository()
}

/**
 * Изменяемый фейк репозитория для тестов.
 * Свойства можно переопределять прямо в тесте через [TestFakeRepository.pageState] и т.д.
 */
class TestFakeRepository :
    LostFilmRepository,
    FavoritesRepository {
    override suspend fun clearCache() = Unit

    override fun observePage(pageNumber: Int): Flow<PageState> = flow { emit(loadPage(pageNumber)) }

    override suspend fun loadMovies(pageNumber: Int, sort: CatalogSort): PageState =
        PageState.Content(pageNumber, emptyList(), hasNextPage = false, isStale = false)

    override suspend fun loadSeriesCatalog(
        pageNumber: Int,
        sort: CatalogSort,
        status: SeriesStatus,
    ): PageState = PageState.Content(pageNumber, emptyList(), hasNextPage = false, isStale = false)

    override suspend fun loadDetailsPreview(detailsUrl: String): DetailsResult =
        loadDetails(detailsUrl)

    override suspend fun loadMovieDetailsPreview(detailsUrl: String): DetailsResult =
        loadDetailsPreview(detailsUrl)

    override suspend fun loadFeedPreview(detailsUrl: String): ReleaseDetails? = null

    override suspend fun refreshPlayback(details: ReleaseDetails): ReleaseDetails = details

    override suspend fun refreshDetailsMetadata(details: ReleaseDetails): ReleaseDetails = details

    var scheduleResult: ScheduleResult? = null
    var history: List<WatchHistoryEntry>? = null
    var overviewResult: SeriesOverviewResult =
        SeriesOverviewResult.Error("No series overview configured")

    override suspend fun loadSeriesOverview(detailsUrl: String) = overviewResult

    override suspend fun loadSchedule(favoritesOnly: Boolean): ScheduleResult =
        scheduleResult ?: error("Unexpected loadSchedule call")

    override suspend fun loadWatchHistory(filter: WatchHistoryFilter): List<WatchHistoryEntry> =
        history ?: error("Unexpected loadWatchHistory call")

    override val sessionRevision: Long = 0L

    override suspend fun changeSession(change: suspend () -> Unit) = change()

    var pageState: PageState = PageState.Content(
        pageNumber = 1,
        items = emptyList(),
        hasNextPage = false,
        isStale = false,
    )
    var detailsResult: DetailsResult = DetailsResult.Error("detailsUrl", "Not configured")
    var seriesGuideResult: SeriesGuideResult = SeriesGuideResult.Error("Not configured")
    var searchResult: SearchResultsResult = SearchResultsResult.Success(
        query = "",
        items = emptyList(),
    )
    var setEpisodeWatchedResult: Boolean? = false
    var setFavoriteResult: FavoriteMutationResult = FavoriteMutationResult.RequiresLogin
    var favoriteReleasesResult: FavoriteReleasesResult = FavoriteReleasesResult.Unavailable()

    override suspend fun loadPage(pageNumber: Int): PageState = pageState
    override suspend fun loadDetails(detailsUrl: String): DetailsResult = detailsResult
    override suspend fun loadSeriesGuide(detailsUrl: String): SeriesGuideResult = seriesGuideResult
    override suspend fun resolveSeriesEntryUrl(seriesUrl: String): String? = null
    override suspend fun search(query: String): SearchResultsResult =
        when (val result = searchResult) {
            is SearchResultsResult.Success -> result.copy(query = query)
            is SearchResultsResult.Error -> result.copy(query = query)
        }
    val watchedChangesFlow = MutableSharedFlow<EpisodeWatchedChange>(
        replay = 1,
        extraBufferCapacity = 64,
    )

    override fun observeEpisodeWatchedChanges(): Flow<EpisodeWatchedChange> =
        watchedChangesFlow.asSharedFlow()

    override suspend fun loadWatchedState(detailsUrl: String): Boolean? = null
    override suspend fun setEpisodeWatched(
        detailsUrl: String,
        playEpisodeId: String,
        targetWatched: Boolean,
    ): Boolean? {
        val result = setEpisodeWatchedResult
        result?.let { isWatched ->
            watchedChangesFlow.tryEmit(
                EpisodeWatchedChange(
                    detailsUrl = detailsUrl,
                    playEpisodeId = playEpisodeId,
                    isWatched = isWatched,
                ),
            )
        }
        return result
    }
    override suspend fun setFavorite(
        detailsUrl: String,
        targetFavorite: Boolean,
    ): FavoriteMutationResult = setFavoriteResult
    override fun observeFavoriteReleases(
        pageNumber: Int,
        filter: ReleaseWatchFilter,
        latestOnly: Boolean,
    ): Flow<FavoriteReleasesResult> = flowOf(favoriteReleasesResult)

    override suspend fun invalidateCache() = Unit
}

class TestFakeAuthRepository : AuthRepositoryContract {
    private val authStateFlow = MutableStateFlow(AuthState(isAuthenticated = false, session = null))
    var authState: AuthState
        get() = authStateFlow.value
        set(value) {
            authStateFlow.value = value
        }

    override suspend fun getAuthState(): AuthState = authState
    override fun observeAuthState(): Flow<AuthState> = authStateFlow
    override suspend fun logout() {
        authState = AuthState(isAuthenticated = false, session = null)
    }
}
