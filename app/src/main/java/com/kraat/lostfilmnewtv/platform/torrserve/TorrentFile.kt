package com.kraat.lostfilmnewtv.platform.torrserve

import java.io.IOException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

internal data class TorrentFile(val hash: String, val index: Int)

private const val GETTING_INFO = 1
private const val WORKING = 3
private const val METADATA_WAIT_MS = 4000L
private const val METADATA_POLL_MS = 250L
private val video =
    Regex("""\.(mkv|mp4|avi|m4v|mov|ts|m2ts|webm|mpg|mpeg|wmv)$""", RegexOption.IGNORE_CASE)
private val preview = Regex(
    """(?:^|[\W_])(sample|trailer|teaser|preview|трейлер|сэмпл)(?:[\W_]|$)""",
    RegexOption.IGNORE_CASE,
)

internal val JsonObject.gettingInfo: Boolean
    get() = hasStatus(GETTING_INFO, "Torrent getting info")

internal val JsonObject.working: Boolean
    get() = hasStatus(WORKING, "Torrent working")

private fun JsonObject.hasStatus(code: Int, legacy: String): Boolean =
    (this["stat"] as? JsonPrimitive)?.intOrNull?.let { it == code }
        ?: ((this["stat_string"] as? JsonPrimitive)?.content == legacy)

private val JsonObject.fileId: Int?
    get() = (this["id"] as? JsonPrimitive)?.intOrNull?.takeIf { it > 0 }

internal fun JsonObject.videoIndex(): Int {
    val files = (this["file_stats"] as? JsonArray)?.filterIsInstance<JsonObject>().orEmpty()
    val main = files.filter { file ->
        val path = (file["path"] as? JsonPrimitive)?.content.orEmpty()
        file.fileId != null && video.containsMatchIn(path) && !preview.containsMatchIn(path)
    }.maxByOrNull { (it["length"] as? JsonPrimitive)?.longOrNull ?: 0L }
    return main?.fileId ?: files.singleOrNull()?.fileId ?: 1
}

// Magnet metadata may arrive after the add response. Keep older hash-only servers usable.
internal suspend fun TorrentServerClient.resolveVideoIndex(
    endpoint: ServerEndpoint,
    hash: String,
    added: JsonObject,
): Int {
    val initial = added.videoIndex()
    if (!added.gettingInfo || added.hasFiles()) return initial
    return try {
        withTimeoutOrNull(METADATA_WAIT_MS) {
            var status = added
            while (status.gettingInfo && !status.hasFiles()) {
                delay(METADATA_POLL_MS)
                status = torrentStatus(endpoint, hash) ?: break
            }
            status.videoIndex()
        } ?: initial
    } catch (_: IOException) {
        initial
    }
}

private fun JsonObject.hasFiles() = !(this["file_stats"] as? JsonArray).isNullOrEmpty()
