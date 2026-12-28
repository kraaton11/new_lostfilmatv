package com.kraat.lostfilmnewtv.di

import com.kraat.lostfilmnewtv.data.auth.AuthRepositoryContract
import com.kraat.lostfilmnewtv.data.model.AuthState
import com.kraat.lostfilmnewtv.data.model.CatalogSort
import com.kraat.lostfilmnewtv.data.model.FavoriteMutationResult
import com.kraat.lostfilmnewtv.data.model.FavoriteReleasesResult
import com.kraat.lostfilmnewtv.data.model.PageState
import com.kraat.lostfilmnewtv.data.model.ReleaseWatchFilter
import com.kraat.lostfilmnewtv.data.model.SeriesStatus
import com.kraat.lostfilmnewtv.data.model.WatchHistoryEntry
import com.kraat.lostfilmnewtv.data.model.WatchHistoryFilter
import com.kraat.lostfilmnewtv.data.repository.DetailsResult
import com.kraat.lostfilmnewtv.data.repository.FavoritesRepository
import com.kraat.lostfilmnewtv.data.repository.LostFilmRepository
import com.kraat.lostfilmnewtv.data.repository.RepositoryFake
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import okhttp3.OkHttpClient

/**
 * Заменяет [DataModule] в Robolectric unit-тестах.
 * Конкретные тесты настраивают фейк через @Inject + cast к [UnitTestFakeRepository].
 */
@Module
@TestInstallIn(
    components = [SingletonComponent::class],
    replaces = [DataModule::class],
)
object UnitTestDataModule {

    @Provides
    @Singleton
    fun provideRepository(): LostFilmRepository = UnitTestFakeRepository()

    @Provides
    @Singleton
    fun provideFavoritesRepository(repository: LostFilmRepository): FavoritesRepository =
        repository as FavoritesRepository

    @Provides
    @Singleton
    fun provideAuthRepository(): AuthRepositoryContract = UnitTestFakeAuthRepository()
}

/**
 * Заменяет [NetworkModule] в Robolectric unit-тестах.
 * Никакого сетевого трафика — только no-op заглушки.
 */
@Module
@TestInstallIn(
    components = [SingletonComponent::class],
    replaces = [NetworkModule::class],
)
object UnitTestNetworkModule {

    @Provides
    @Singleton
    fun provideOkHttpClient(): OkHttpClient = OkHttpClient()
}

internal class UnitTestFakeRepository : RepositoryFake() {
    override val sessionChanges = MutableStateFlow(0L)
    override val sessionRevision: Long get() = sessionChanges.value

    var pageState: PageState = PageState.Content(
        pageNumber = 1,
        items = emptyList(),
        hasNextPage = false,
        isStale = false,
    )
    var detailsResult: DetailsResult = DetailsResult.Error("", "Not configured")
    var seriesGuideResult: SeriesGuideResult = SeriesGuideResult.Error("Not configured")
    var watchedStateResult: Boolean? = null
    var markWatchedResult: Boolean? = false
    var favoriteResult: FavoriteMutationResult = FavoriteMutationResult.RequiresLogin
    var favoriteReleasesResult: FavoriteReleasesResult = FavoriteReleasesResult.Unavailable()

    override suspend fun loadMovies(pageNumber: Int, sort: CatalogSort): PageState =
        PageState.Content(pageNumber, emptyList(), hasNextPage = false, isStale = false)

    override suspend fun loadSeriesCatalog(
        pageNumber: Int,
        sort: CatalogSort,
        status: SeriesStatus,
    ): PageState = PageState.Content(pageNumber, emptyList(), hasNextPage = false, isStale = false)

    var searchResult: SearchResultsResult? = null

    override suspend fun search(query: String) = searchResult ?: super.search(query)

    override suspend fun loadSchedule(favoritesOnly: Boolean) =
        scheduleResult ?: super.loadSchedule(favoritesOnly)

    override suspend fun loadWatchHistory(filter: WatchHistoryFilter) =
        history ?: super.loadWatchHistory(filter)

    var scheduleResult: ScheduleResult? = null
    var history: List<WatchHistoryEntry>? = null
    var overviewResult: SeriesOverviewResult =
        SeriesOverviewResult.Error("No series overview configured")

    override suspend fun loadSeriesOverview(detailsUrl: String) = overviewResult

    override suspend fun loadPage(pageNumber: Int) = pageState
    override suspend fun loadDetails(detailsUrl: String) = detailsResult
    override suspend fun loadSeriesGuide(detailsUrl: String) = seriesGuideResult
    override suspend fun loadWatchedState(detailsUrl: String) = watchedStateResult
    override suspend fun setEpisodeWatched(
        detailsUrl: String,
        playEpisodeId: String,
        targetWatched: Boolean,
    ) = markWatchedResult
    override suspend fun setFavorite(detailsUrl: String, targetFavorite: Boolean) = favoriteResult
    override fun observeFavoriteReleases(
        pageNumber: Int,
        filter: ReleaseWatchFilter,
        latestOnly: Boolean,
    ): Flow<FavoriteReleasesResult> = flowOf(favoriteReleasesResult)
    override suspend fun invalidateCache() {}
}

class UnitTestFakeAuthRepository : AuthRepositoryContract {
    private val authStateFlow = MutableStateFlow(AuthState(isAuthenticated = false, session = null))
    var authState: AuthState
        get() = authStateFlow.value
        set(value) {
            authStateFlow.value = value
        }

    override suspend fun getAuthState() = authState
    override fun observeAuthState(): Flow<AuthState> = authStateFlow
    override suspend fun logout() {
        authState = AuthState(isAuthenticated = false, session = null)
    }
}
