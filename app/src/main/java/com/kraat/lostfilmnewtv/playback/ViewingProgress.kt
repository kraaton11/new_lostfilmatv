package com.kraat.lostfilmnewtv.playback

import com.kraat.lostfilmnewtv.data.db.ProgressDao
import com.kraat.lostfilmnewtv.data.db.ProgressEntity
import com.kraat.lostfilmnewtv.data.mirror.LostFilmBaseUrl
import com.kraat.lostfilmnewtv.data.model.ReleaseDetails
import com.kraat.lostfilmnewtv.data.model.ReleaseKind
import com.kraat.lostfilmnewtv.platform.torrserve.TorrServeTrace
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

private const val UNDO_WINDOW_MS = 5_000L
private const val REWIND_MS = 5000L

internal fun releasePath(url: String): String =
    (url.toHttpUrlOrNull()?.encodedPath ?: url.substringBefore('?').substringBefore('#'))
        .trim('/').let { "/$it/" }

internal fun playbackTime(milliseconds: Long): String = milliseconds.milliseconds.toComponents {
        hours,
        minutes,
        seconds,
        _,
    ->
    val clock = "%02d:%02d".format(Locale.ROOT, minutes, seconds)
    if (hours == 0L) clock else "%02d:%s".format(Locale.ROOT, hours, clock)
}

internal data class ViewingPosition(
    val detailsUrl: String,
    val title: String,
    val poster: String,
    val season: Int?,
    val episode: Int?,
    val position: Long,
    val duration: Long,
    val series: Boolean,
    val episodeTitle: String? = null,
) {
    val key = releasePath(detailsUrl)
    val group = if (series) key.split('/').take(3).joinToString("/") else key
    val fraction = if (duration > 0) position.toFloat() / duration else null
    val startFrom = (position - REWIND_MS).coerceAtLeast(0).toInt()
}

internal class ViewingList(
    val entries: List<ViewingPosition> = emptyList(),
    val removedKey: String? = null,
) {
    private val positions = entries.associateBy { it.key }
    val latest = entries.distinctBy { it.group }
    operator fun get(url: String): ViewingPosition? = positions[releasePath(url)]
}

@Singleton
internal class ViewingProgress @Inject constructor(
    private val dao: ProgressDao,
    private val preferences: PlaybackPreferencesStore,
    mirror: LostFilmBaseUrl,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val writes = Mutex()
    private val removed = MutableStateFlow<ProgressEntity?>(null)
    val entries = combine(
        dao.observe(),
        preferences.rememberPosition,
        mirror.url,
        removed,
    ) { rows, enabled, base, deleted ->
        if (!enabled) return@combine ViewingList()
        ViewingList(
            rows.map {
                ViewingPosition(
                    base + it.path,
                    it.title,
                    it.poster,
                    it.season,
                    it.episode,
                    it.position,
                    it.duration,
                    it.kind == ReleaseKind.SERIES.name,
                    it.episodeTitle,
                )
            },
            deleted?.path?.takeUnless { path -> rows.any { it.path == path } },
        )
    }.catch { emit(ViewingList()) }

    fun save(
        details: ReleaseDetails,
        position: Long,
        duration: Long,
        trace: TorrServeTrace? = null,
    ) {
        val path = releasePath(details.detailsUrl)
        val poster = details.posterUrl.toHttpUrlOrNull()?.newBuilder()
            ?.username("")?.password("")?.query(null)?.fragment(null)?.build()?.toString()
            ?: details.posterUrl.takeIf { it.startsWith("/") && !it.startsWith("//") }
                ?.substringBefore('?')?.substringBefore('#').orEmpty()
        val row = ProgressEntity(
            path, details.titleRu, details.episodeTitleRu, details.seasonNumber,
            details.episodeNumber, details.kind.name, poster, position, duration,
            System.currentTimeMillis(),
        )
        write(trace) {
            if (preferences.readRememberPosition()) {
                if (removed.value?.path == path) removed.value = null
                if (position == 0L) dao.remove(path) else dao.save(row)
                trace?.event(if (position == 0L) "Position: cleared" else "Position: saved")
            } else {
                trace?.event("Position: disabled")
            }
        }
    }

    private var expiry: Job? = null

    fun remove(key: String) = write {
        val row = dao.find(key) ?: return@write
        dao.remove(key)
        expiry?.cancel()
        removed.value = row
        expiry = scope.launch {
            delay(UNDO_WINDOW_MS)
            removed.value = null
        }
    }

    fun undoRemoval(key: String) = write {
        val row = removed.value?.takeIf { it.path == key } ?: return@write
        if (dao.find(key) == null) dao.save(row)
        removed.value = null
    }

    fun clear() = write {
        removed.value = null
        dao.clear()
    }

    // Final results must outlive the details destination and stay ordered with other edits.
    private fun write(trace: TorrServeTrace? = null, block: suspend () -> Unit) {
        scope.launch {
            try {
                writes.withLock { block() }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (failure: android.database.SQLException) {
                trace?.event("Position: database write failed")
                android.util.Log.w("ViewingProgress", "Cannot update playback progress", failure)
            } catch (failure: IllegalStateException) {
                trace?.event("Position: database write failed")
                android.util.Log.w("ViewingProgress", "Progress database unavailable", failure)
            }
        }
    }
}
