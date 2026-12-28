package com.kraat.lostfilmnewtv.data.repository

import android.util.Log
import android.util.LruCache
import com.kraat.lostfilmnewtv.data.db.ReleaseDao
import com.kraat.lostfilmnewtv.data.mirror.LostFilmBaseUrl
import com.kraat.lostfilmnewtv.data.network.LostFilmHttpClient
import com.kraat.lostfilmnewtv.data.parser.LostFilmDetailsParser
import com.kraat.lostfilmnewtv.data.parser.resolveUrl
import dagger.Lazy
import java.io.IOException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val TAG = "EpisodeWatchStore"

internal class EpisodeWatchStore(
    private val httpClient: LostFilmHttpClient,
    private val releaseDao: ReleaseDao,
    private val detailsParser: LostFilmDetailsParser,
    private val favoritesRepository: Lazy<FavoritesRepository>,
    private val hasAuthenticatedSession: suspend () -> Boolean,
    private val mirror: LostFilmBaseUrl,
) {
    // Кеш (isWatched, ajaxSessionToken) после чтения страницы позволяет
    // setEpisodeWatched не делать повторный fetchDetails ради получения токена.
    private data class PageKey(val detailsUrl: String, val sessionRevision: Long)

    private val mutationMutex = Mutex()
    private val watchedPageCache = LruCache<PageKey, Pair<Boolean?, String>>(256)

    private val watchedChanges = MutableSharedFlow<Pair<Long, EpisodeWatchedChange>>(
        replay = 1,
        extraBufferCapacity = 64,
    )

    fun observeWatchedChanges(): Flow<EpisodeWatchedChange> =
        watchedChanges.mapNotNull { (session, change) ->
            change.takeIf { session == favoritesRepository.get().sessionRevision }
        }

    fun clear() = watchedPageCache.evictAll()

    suspend fun loadWatchedState(detailsUrl: String): Boolean? {
        val session = favoritesRepository.get().sessionRevision
        if (!hasAuthenticatedSession()) {
            return null
        }

        val revision = favoritesRepository.get().readRevision()
        val selection = mirror.selection
        val normalizedDetailsUrl = resolveUrl(detailsUrl, selection.activeUrl)
        if (session != favoritesRepository.get().sessionRevision) return null
        val pageKey = PageKey(normalizedDetailsUrl, session)
        return try {
            val detailsHtml = httpClient.fetchDetails(normalizedDetailsUrl)
            val watchedState = detailsParser.parseWatchedState(detailsHtml)
            val ajaxToken = detailsParser.parseAjaxSessionToken(detailsHtml)
            record(pageKey, revision, watchedState, ajaxToken, selection)
        } catch (e: IOException) {
            Log.w(TAG, "Failed to load watched state", e)
            null
        }
    }

    class Observation(
        val context: ReadContext,
        val url: String,
        val watched: Boolean,
        val token: String?,
    )

    suspend fun accept(observation: Observation?): Boolean? {
        val page = observation ?: return null
        val session = favoritesRepository.get().sessionRevision
        if (currentCoroutineContext()[AccountRead]?.current != true ||
            !hasAuthenticatedSession() ||
            !page.url.startsWith(page.context.selection.activeUrl + "/")
        ) {
            return null
        }
        return record(
            PageKey(page.url, session), page.context.revision, page.watched, page.token, page.context.selection,
        )
    }

    private suspend fun record(
        key: PageKey,
        revision: Long,
        watched: Boolean?,
        token: String?,
        selection: LostFilmBaseUrl.Selection,
    ): Boolean? = mutationMutex.withLock {
        currentCoroutineContext().ensureActive()
        val favorites = favoritesRepository.get()
        if (revision != favorites.readRevision() || selection != mirror.selection) return null
        val current = favorites.writeForSession(key.sessionRevision) {
            // Без токена статус пригоден для показа, но для изменения понадобится свежая страница.
            if (token == null) {
                watchedPageCache.remove(key)
            } else {
                watchedPageCache.put(key, watched to token)
            }
            if (watched != null) {
                releaseDao.updateSummaryWatched(detailsUrl = key.detailsUrl, isWatched = watched)
                watchedChanges.tryEmit(
                    key.sessionRevision to EpisodeWatchedChange(detailsUrl = key.detailsUrl, isWatched = watched),
                )
            }
        }
        watched.takeIf { current && selection == mirror.selection }
    }

    suspend fun setEpisodeWatched(
        detailsUrl: String,
        playEpisodeId: String,
        targetWatched: Boolean,
    ): Boolean? {
        val session = favoritesRepository.get().sessionRevision
        return mutationMutex.withLock {
            if (session != favoritesRepository.get().sessionRevision) return null
            updateWatched(detailsUrl, playEpisodeId, targetWatched, session)
        }
    }

    private suspend fun updateWatched(
        detailsUrl: String,
        playEpisodeId: String,
        targetWatched: Boolean,
        session: Long,
    ): Boolean? {
        if (!hasAuthenticatedSession()) {
            return null
        }

        val revision = favoritesRepository.get().readRevision()
        val normalizedDetailsUrl = resolveUrl(detailsUrl, mirror.get())
        if (session != favoritesRepository.get().sessionRevision) return null
        val pageKey = PageKey(normalizedDetailsUrl, session)
        return try {
            val cached = watchedPageCache.get(pageKey)
            val (currentWatched, ajaxSessionToken) = if (cached != null) {
                cached
            } else {
                val detailsHtml = httpClient.fetchDetails(normalizedDetailsUrl)
                val ws = detailsParser.parseWatchedState(detailsHtml)
                val token = detailsParser.parseAjaxSessionToken(detailsHtml)
                ws to token
            }
            if (ajaxSessionToken == null) {
                Log.w(
                    TAG,
                    "setEpisodeWatched: no ajax token — session likely expired, cannot call API",
                )
                return null
            }
            if (revision != favoritesRepository.get().readRevision()) return null
            val requestSucceeded = currentWatched == targetWatched || httpClient.setEpisodeWatched(
                detailsUrl = normalizedDetailsUrl,
                playEpisodeId = playEpisodeId,
                ajaxSessionToken = ajaxSessionToken,
                targetWatched = targetWatched,
            )
            val effectiveWatched = if (requestSucceeded) {
                targetWatched
            } else {
                val refreshedDetailsHtml = httpClient.fetchDetails(normalizedDetailsUrl)
                val refreshedWatched = detailsParser.parseWatchedState(refreshedDetailsHtml)
                if (revision != favoritesRepository.get().readRevision()) return null
                if (refreshedWatched != targetWatched) {
                    watchedPageCache.remove(pageKey)
                    return refreshedWatched
                }
                refreshedWatched
            }
            val change = EpisodeWatchedChange(normalizedDetailsUrl, playEpisodeId, effectiveWatched)
            if (!favoritesRepository.get().applyWatched(revision, change)) return null
            watchedPageCache.put(pageKey, effectiveWatched to ajaxSessionToken)
            watchedChanges.tryEmit(pageKey.sessionRevision to change)
            effectiveWatched
        } catch (e: IOException) {
            Log.w(TAG, "Failed to set episode watched state", e)
            null
        }
    }
}
