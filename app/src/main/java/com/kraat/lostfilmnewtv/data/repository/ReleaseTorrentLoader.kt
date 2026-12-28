package com.kraat.lostfilmnewtv.data.repository

import android.util.Log
import com.kraat.lostfilmnewtv.data.db.ReleaseDao
import com.kraat.lostfilmnewtv.data.mirror.LostFilmBaseUrl
import com.kraat.lostfilmnewtv.data.model.ReleaseDetails
import com.kraat.lostfilmnewtv.data.model.TorrentLink
import com.kraat.lostfilmnewtv.data.network.LostFilmHttpClient
import com.kraat.lostfilmnewtv.data.parser.LostFilmDetailsParser
import com.kraat.lostfilmnewtv.data.parser.resolveUrl
import com.kraat.lostfilmnewtv.data.parser.toEntity
import java.io.IOException

private const val TAG = "LostFilmRepository"

internal class ReleaseTorrentLoader(
    private val httpClient: LostFilmHttpClient,
    private val releaseDao: ReleaseDao,
    private val parser: LostFilmDetailsParser,
    private val mirror: LostFilmBaseUrl,
    private val hasAuthenticatedSession: suspend () -> Boolean,
) {
    suspend fun refreshCached(details: ReleaseDetails): ReleaseDetails {
        val candidate = when {
            details.playEpisodeId == null -> recoverEpisodeId(details)
            details.torrentLinks.isEmpty() -> details
            details.torrentLinks.singleOrNull()?.let { it.label == null } == true -> details
            else -> null
        } ?: return details

        val enriched = enrich(candidate)
        if (enriched.torrentLinks.isNotEmpty()) {
            writeAccountData {
                releaseDao.updatePlayback(enriched.toEntity())
            }
        }
        return enriched
    }

    private suspend fun recoverEpisodeId(details: ReleaseDetails): ReleaseDetails? {
        if (!hasAuthenticatedSession()) return null
        val id = loadOptionalDetail("Failed to re-fetch playEpisodeId") {
            val html = httpClient.fetchDetails(resolveUrl(details.detailsUrl, mirror.get()))
            parser.parsePlayEpisodeId(html)
        }
        return id?.let {
            val recovered = details.copy(playEpisodeId = it)
            writeAccountData {
                releaseDao.updatePlayback(recovered.toEntity())
            }
            recovered
        }
    }

    suspend fun enrich(details: ReleaseDetails): ReleaseDetails {
        val cached = details.torrentLinks.singleOrNull()
            ?.takeIf { it.label == null && it.url.contains("/V/?") }
        val links = when {
            cached != null -> expand(cached)
            details.playEpisodeId != null -> loadRedirect(details.playEpisodeId)
            else -> emptyList()
        }
        return if (links.isEmpty()) details else details.copy(torrentLinks = links)
    }

    private suspend fun loadRedirect(episodeId: String): List<TorrentLink> = try {
        val links = parser.parseTorrentLinks(httpClient.fetchTorrentRedirect(episodeId))
        val generic = links.singleOrNull()?.takeIf { it.label == null }
        if (generic == null) links else expand(generic).ifEmpty { links }
    } catch (e: IOException) {
        Log.w(TAG, "Failed to fetch torrent redirect", e)
        emptyList()
    }

    private suspend fun expand(link: TorrentLink): List<TorrentLink> = try {
        parser.parseTorrentLinks(httpClient.fetchTorrentPage(link.url))
    } catch (e: IOException) {
        Log.w(TAG, "Failed to expand generic torrent link", e)
        emptyList()
    }
}
