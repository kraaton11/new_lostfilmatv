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
        val pageKey = PageKey(normalizedDetailsUrl, session)
        return if (session != favoritesRepository.get().sessionRevision) {
            null
        } else {
            try {
                val detailsHtml = httpClient.fetchDetails(normalizedDetailsUrl)
                val watchedState = detailsParser.parseWatchedState(detailsHtml)
                val ajaxToken = detailsParser.parseAjaxSessionToken(detailsHtml)
                record(pageKey, revision, watchedState, ajaxToken, selection)
            } catch (e: IOException) {
                Log.w(TAG, "Failed to load watched state", e)
                null
            }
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
        val active = currentCoroutineContext()[AccountRead]?.current == true
        return if (!active ||
            !hasAuthenticatedSession() ||
            !page.url.startsWith(page.context.selection.activeUrl + "/")
        ) {
            null
        } else {
            record(
                PageKey(page.url, session),
                page.context.revision,
                page.watched,
                page.token,
                page.context.selection,
            )
        }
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
                    key.sessionRevision to
                        EpisodeWatchedChange(detailsUrl = key.detailsUrl, isWatched = watched),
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
        val pageKey = PageKey(normalizedDetailsUrl, session)
        return if (session != favoritesRepository.get().sessionRevision) {
            null
        } else {
            try {
                sendWatchedUpdate(pageKey, playEpisodeId, targetWatched, revision)
            } catch (e: IOException) {
                Log.w(TAG, "Failed to set episode watched state", e)
                null
            }
        }
    }

    private suspend fun sendWatchedUpdate(
        pageKey: PageKey,
        playEpisodeId: String,
        targetWatched: Boolean,
        revision: Long,
    ): Boolean? {
        val url = pageKey.detailsUrl
        val (currentWatched, token) = watchedPageCache.get(pageKey) ?: run {
            val html = httpClient.fetchDetails(url)
            detailsParser.parseWatchedState(html) to detailsParser.parseAjaxSessionToken(html)
        }
        return when {
            token == null -> {
                Log.w(
                    TAG,
                    "setEpisodeWatched: no ajax token — session likely expired, cannot call API",
                )
                null
            }
            revision != favoritesRepository.get().readRevision() -> null
            currentWatched == targetWatched ||
                httpClient.setEpisodeWatched(
                    detailsUrl = url,
                    playEpisodeId = playEpisodeId,
                    ajaxSessionToken = token,
                    targetWatched = targetWatched,
                ) ->
                publishWatched(pageKey, playEpisodeId, targetWatched, revision, token)
            else -> {
                val refreshed = detailsParser.parseWatchedState(httpClient.fetchDetails(url))
                when {
                    revision != favoritesRepository.get().readRevision() -> null
                    refreshed == targetWatched ->
                        publishWatched(pageKey, playEpisodeId, targetWatched, revision, token)
                    else -> {
                        watchedPageCache.remove(pageKey)
                        refreshed
                    }
                }
            }
        }
    }

    private suspend fun publishWatched(
        key: PageKey,
        playEpisodeId: String,
        watched: Boolean,
        revision: Long,
        token: String,
    ): Boolean? {
        val change = EpisodeWatchedChange(key.detailsUrl, playEpisodeId, watched)
        if (!favoritesRepository.get().applyWatched(revision, change)) return null
        watchedPageCache.put(key, watched to token)
        watchedChanges.tryEmit(key.sessionRevision to change)
        return watched
    }
}
