package com.kraat.lostfilmnewtv.platform.torrserve

import java.io.IOException
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

private const val SAMPLES = 3
private const val BITS_PER_BYTE = 8
private const val MILLIS = 1000.0
private const val MIN_RESUME = 30000
private const val REWIND = 5000
private const val SYNC_TIMEOUT = 1500L

internal data class MediaInfo(val durationMs: Int? = null, val bitRate: Long? = null)

private fun JsonObject.primitive(key: String) = this[key] as? JsonPrimitive

private fun JsonPrimitive?.milliseconds(): Int? =
    this?.doubleOrNull?.times(MILLIS)?.takeIf { it in 1.0..Int.MAX_VALUE.toDouble() }?.toInt()

internal fun mediaInfo(data: JsonElement): MediaInfo {
    val format = (data as? JsonObject)?.get("format") as? JsonObject ?: return MediaInfo()
    return MediaInfo(
        format.primitive("duration").milliseconds(),
        format.primitive("bit_rate")?.longOrNull?.takeIf { it > 0 },
    )
}

internal class SpeedWindow {
    private val samples = ArrayDeque<Long>()

    fun low(speed: Long?, bitRate: Long?): Boolean {
        if (speed == null) {
            samples.clear()
        } else {
            samples.addLast(speed)
            if (samples.size > SAMPLES) samples.removeFirst()
        }
        return bitRate != null &&
            samples.size == SAMPLES &&
            samples.average() * BITS_PER_BYTE < bitRate
    }
}

internal fun resumeTime(data: JsonElement, file: TorrentFile): Int? {
    val row = (data as? JsonArray)?.filterIsInstance<JsonObject>()?.singleOrNull {
        it.primitive("hash")?.content.equals(file.hash, true) &&
            it.primitive("file_index")?.intOrNull == file.index
    }
    return row?.primitive("timecode").milliseconds()?.takeIf { it >= MIN_RESUME }?.minus(REWIND)
}

internal suspend fun TorrentServerClient.probeMedia(
    endpoint: ServerEndpoint,
    file: TorrentFile,
): MediaInfo = try {
    val base = endpoint.baseUrl
    val auth = endpoint.authorization
    val status = requestJson("$base/ffp/status", null, auth)
    if (status?.primitive("available")?.booleanOrNull == true) {
        val data = requestJson("$base/ffp/${file.hash}/${file.index}", null, auth)
        data?.let(::mediaInfo) ?: MediaInfo()
    } else {
        MediaInfo()
    }
} catch (_: IOException) {
    MediaInfo()
}

internal suspend fun TorrentServerClient.viewed(
    endpoint: ServerEndpoint,
    file: TorrentFile,
    positionMs: Long? = null,
): Int? = withTimeoutOrNull(SYNC_TIMEOUT) {
    val body = buildJsonObject {
        put("action", if (positionMs == null) "list" else "set")
        put("hash", file.hash)
        if (positionMs != null) {
            put("file_index", file.index)
            put("timecode", positionMs / MILLIS)
        }
    }
    try {
        val url = "${endpoint.baseUrl}/viewed"
        val text = requestText(url, body.toString(), endpoint.authorization)
        if (positionMs == null) resumeTime(Json.parseToJsonElement(text), file) else null
    } catch (_: IOException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }
}
