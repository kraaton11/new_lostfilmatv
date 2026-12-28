package com.kraat.lostfilmnewtv.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.kraat.lostfilmnewtv.data.db.LostFilmDatabase
import com.kraat.lostfilmnewtv.data.model.PageState
import com.kraat.lostfilmnewtv.data.parser.fixture
import com.kraat.lostfilmnewtv.tvchannel.AndroidTvChannelMode
import com.kraat.lostfilmnewtv.tvchannel.HomeChannelContentRepository
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountCacheTest : LostFilmRepositoryTestBase() {
    private val url = "https://www.lostfilm.today/series/9-1-1/season_9/episode_13/"

    @Test
    fun logoutClearsChannelAndAnonymousFeed() = runTest {
        seedPage(1, NOW)
        releaseDao.updateSummaryWatched(url, true)
        val repo = createRepository({ throw IOException() })
        val channel = HomeChannelContentRepository(releaseDao)
        suspend fun marked() = channel.loadPrograms(AndroidTvChannelMode.ALL_NEW, 30)
            .first { it.detailsUrl == url }.title.endsWith("✓")
        assertTrue(marked())
        favoritesRepository.changeSession {}
        assertTrue(!marked())
        val page = repo.observePage().first() as PageState.Content
        assertTrue(page.isStale && page.items.none { it.isWatched })
    }

    @Test
    fun offlineSwitchRetriesMarksWhenOnline() = runTest {
        seedPage(1, NOW)
        releaseDao.updateSummaryWatched(url, true)
        var online = false
        val repo = createRepository(
            pageHandler = { if (online) fixture("new-page-1.html") else throw IOException() },
            watchedEpisodeMarksHandler = { if (it == "1080") """["1080001001"]""" else "[]" },
            isAuthenticated = true,
        )
        favoritesRepository.changeSession {}
        favoritesRepository.changeSession {}
        val offline = repo.observePage().toList().last() as PageState.Content
        assertTrue(offline.isStale && offline.items.none { it.isWatched })
        online = true
        val page = repo.observePage().toList().last() as PageState.Content
        assertTrue(page.items.single { it.detailsUrl.endsWith("/movies/Irreversible") }.isWatched)
        assertTrue(!page.items.single { it.detailsUrl == url }.isWatched)
    }

    @Test
    fun oldEventIsNotReplayed() = runTest {
        val repo = createRepository(
            pageHandler = { throw IOException() },
            detailsHandler = { fixture("series-details.html") },
            isAuthenticated = true,
        )
        assertEquals(false, repo.loadWatchedState(url))
        assertEquals(false, repo.observeEpisodeWatchedChanges().first().isWatched)
        favoritesRepository.changeSession {}
        favoritesRepository.changeSession {}
        assertEquals(null, withTimeoutOrNull(100) { repo.observeEpisodeWatchedChanges().first() })
    }

    @Test
    fun reopenedCardPreservesOnlyPublicFields() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "account-cache-test.db"
        fun reopen() {
            database.close()
            database = Room.databaseBuilder(context, LostFilmDatabase::class.java, name)
                .allowMainThreadQueries()
                .build()
            releaseDao = database.releaseDao()
        }
        reopen()
        seedPage(1, NOW)
        releaseDao.updateSummaryWatched(url, true)
        seedDetails(url, NOW)
        val row = checkNotNull(releaseDao.getReleaseDetails(url)).copy(
            isFavorite = true,
            episodeOverviewRu = "Public",
            torrentLinksJson = """[{"label":"HD","url":"https://example.invalid/a"}]""",
        )
        releaseDao.upsertDetails(row)
        createRepository({ throw IOException() }, isAuthenticated = true)
        favoritesRepository.changeSession {}
        favoritesRepository.changeSession {}
        reopen()
        assertEquals(false, releaseDao.getSummary(url)?.isWatched)
        var online = false
        val repo = createRepository(
            pageHandler = { throw IOException() },
            detailsHandler = {
                if (!online) throw IOException()
                seriesFavoritePageHtml(isFavorite = false, includeSessionToken = false)
            },
            torrentHandler = {
                if (!online) throw IOException()
                fixture("torrent-redirect.html")
            },
            torrentPageHandler = { fixture("torrent-options-page.html") },
            isAuthenticated = true,
        )
        val result = (repo.loadDetails(url) as DetailsResult.Success).details
        assertEquals(row.posterUrl, result.posterUrl)
        assertEquals("Public", result.episodeOverviewRu)
        assertTrue(result.isFavorite == null && result.torrentLinks.isEmpty())
        online = true
        val restored = (repo.loadDetails(url) as DetailsResult.Success).details
        assertEquals(false, restored.isFavorite)
        assertTrue(restored.torrentLinks.isNotEmpty())
        assertTrue(restored.torrentLinks.none { it.url.contains("example.invalid") })
        database.close()
        context.deleteDatabase(name)
    }

    @Test
    fun retainedCardCannotSupplyOldLinksOrFavoriteState() = runTest {
        seedDetails(url, NOW)
        val row = checkNotNull(releaseDao.getReleaseDetails(url))
        releaseDao.upsertDetails(
            row.copy(
                isFavorite = true,
                torrentLinksJson = """[{"label":"HD","url":"https://example.invalid/a"}]""",
            ),
        )
        val repo = createRepository(
            pageHandler = { throw IOException() },
            detailsHandler = { throw IOException() },
            torrentHandler = { throw IOException() },
            isAuthenticated = true,
        )
        val old = (repo.loadDetails(url) as DetailsResult.Success).details
        assertTrue(old.torrentLinks.isNotEmpty() && old.isFavorite == true)
        favoritesRepository.changeSession {}
        favoritesRepository.changeSession {}
        val refreshed = repo.refreshPlayback(old)
        assertTrue(refreshed.torrentLinks.isEmpty() && refreshed.isFavorite == null)
        assertTrue(repo.refreshDetailsMetadata(old).torrentLinks.isEmpty())
    }

    @Test
    fun lateFavoriteMetadataCannotReplaceNewAccount() = runTest {
        seedDetails(url, NOW)
        val row = checkNotNull(releaseDao.getReleaseDetails(url)).copy(isFavorite = null)
        releaseDao.upsertDetails(row)
        val repo = createRepository(
            pageHandler = { throw IOException() },
            detailsHandler = {
                favoritesRepository.changeSession {}
                favoritesRepository.changeSession {}
                releaseDao.upsertDetails(row.copy(isFavorite = false))
                seriesFavoritePageHtml(isFavorite = true, includeSessionToken = false)
            },
            isAuthenticated = true,
        )
        assertEquals(null, repo.refreshDetailsMetadata(row.toModel()).isFavorite)
        assertEquals(false, releaseDao.getReleaseDetails(url)?.isFavorite)
    }

    @Test
    fun latePlaybackCannotRepopulateCard() = runTest {
        seedDetails(url, NOW)
        val entered = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Unit>()
        val repo = createRepository(
            pageHandler = { throw IOException() },
            torrentHandler = {
                entered.complete(Unit)
                gate.await()
                fixture("torrent-redirect.html")
            },
            torrentPageHandler = { fixture("torrent-options-page.html") },
            isAuthenticated = true,
        )
        val old = checkNotNull(releaseDao.getReleaseDetails(url)).toModel()
        val request = async { repo.refreshPlayback(old) }
        entered.await()
        favoritesRepository.changeSession {}
        favoritesRepository.changeSession {}
        gate.complete(Unit)
        assertTrue(request.await().torrentLinks.isEmpty())
        assertTrue(checkNotNull(releaseDao.getReleaseDetails(url)).toModel().torrentLinks.isEmpty())
    }
}
