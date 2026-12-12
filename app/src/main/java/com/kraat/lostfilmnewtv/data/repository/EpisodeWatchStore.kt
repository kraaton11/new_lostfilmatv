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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

private const val TAG = "EpisodeWatchStore"

internal class EpisodeWatchStore(
    private val httpClient: LostFilmHttpClient,
    private val releaseDao: ReleaseDao,
    private val detailsParser: LostFilmDetailsParser,
    private val favoritesRepository: Lazy<FavoritesRepository>,
    private val hasAuthenticatedSession: suspend () -> Boolean,
    private val mirror: LostFilmBaseUrl,
) {
    // Кеш (isWatched, ajaxSessionToken) после последнего loadWatchedState — позволяет
    // setEpisodeWatched не делать повторный fetchDetails ради получения токена.
    private data class PageKey(val detailsUrl: String, val sessionRevision: Long)

    private val watchedPageCache = LruCache<PageKey, Pair<Boolean?, String?>>(256)

    private val watchedChanges = MutableSharedFlow<EpisodeWatchedChange>(
        replay = 1,
        extraBufferCapacity = 64,
    )

    fun observeWatchedChanges(): Flow<EpisodeWatchedChange> = watchedChanges.asSharedFlow()

    fun clear() = watchedPageCache.evictAll()

    suspend fun loadWatchedState(detailsUrl: String): Boolean? {
        if (!hasAuthenticatedSession()) {
            return null
        }

        val normalizedDetailsUrl = resolveUrl(detailsUrl, mirror.get())
        val pageKey = PageKey(normalizedDetailsUrl, favoritesRepository.get().sessionRevision)
        return try {
            val detailsHtml = httpClient.fetchDetails(normalizedDetailsUrl)
            val watchedState = detailsParser.parseWatchedState(detailsHtml)
            val ajaxToken = detailsParser.parseAjaxSessionToken(detailsHtml)
            watchedPageCache.put(pageKey, watchedState to ajaxToken)
            watchedState?.let { isWatched ->
                releaseDao.updateSummaryWatched(
                    detailsUrl = normalizedDetailsUrl,
                    isWatched = isWatched,
                )
                watchedChanges.tryEmit(
                    EpisodeWatchedChange(
                        detailsUrl = normalizedDetailsUrl,
                        isWatched = isWatched,
                    ),
                )
            }
            watchedState
        } catch (e: IOException) {
            Log.w(TAG, "Failed to load watched state", e)
            null
        }
    }

    suspend fun setEpisodeWatched(
        detailsUrl: String,
        playEpisodeId: String,
        targetWatched: Boolean,
    ): Boolean? {
        if (!hasAuthenticatedSession()) {
            return null
        }

        val normalizedDetailsUrl = resolveUrl(detailsUrl, mirror.get())
        val pageKey = PageKey(normalizedDetailsUrl, favoritesRepository.get().sessionRevision)
        return try {
            val cached = watchedPageCache.get(pageKey)
            val (currentWatched, ajaxSessionToken) = if (cached != null) {
                cached
            } else {
                val detailsHtml = httpClient.fetchDetails(normalizedDetailsUrl)
                val ws = detailsParser.parseWatchedState(detailsHtml)
                val token = detailsParser.parseAjaxSessionToken(detailsHtml)
                val fresh = ws to token
                watchedPageCache.put(pageKey, fresh)
                fresh
            }
            if (ajaxSessionToken == null) {
                Log.w(
                    TAG,
                    "setEpisodeWatched: no ajax token — session likely expired, cannot call API",
                )
                return null
            }
            if (currentWatched == targetWatched) {
                return currentWatched
            }
            val requestSucceeded = httpClient.setEpisodeWatched(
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
                val refreshedToken = detailsParser.parseAjaxSessionToken(refreshedDetailsHtml)
                watchedPageCache.put(pageKey, refreshedWatched to refreshedToken)
                if (refreshedWatched == targetWatched) {
                    refreshedWatched
                } else {
                    refreshedWatched ?: currentWatched
                }
            }
            if (effectiveWatched != null) {
                watchedPageCache.put(pageKey, effectiveWatched to ajaxSessionToken)
                releaseDao.updateSummaryWatched(
                    detailsUrl = normalizedDetailsUrl,
                    isWatched = effectiveWatched,
                )
                watchedChanges.tryEmit(
                    EpisodeWatchedChange(
                        detailsUrl = normalizedDetailsUrl,
                        playEpisodeId = playEpisodeId,
                        isWatched = effectiveWatched,
                    ),
                )
                favoritesRepository.get().invalidateCache()
            }
            effectiveWatched
        } catch (e: IOException) {
            Log.w(TAG, "Failed to set episode watched state", e)
            null
        }
    }
}
