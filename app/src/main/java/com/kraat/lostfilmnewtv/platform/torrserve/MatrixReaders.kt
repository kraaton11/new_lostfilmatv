package com.kraat.lostfilmnewtv.platform.torrserve

import java.io.IOException
import java.net.HttpURLConnection
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

private const val POLL_MS = 10_000L
private const val NEAR_END = 0.97
private const val MAX_IDLE_POLLS = 6

// A single read near EOF may be a metadata probe. Require forward movement.
internal class MatrixReaders {
    private var previous: Int? = null

    fun approachingEnd(cache: JsonObject): Boolean {
        val last = previous
        previous = null
        val total = (cache["PiecesCount"] as? JsonPrimitive)?.intOrNull ?: return false
        val only = (cache["Readers"] as? JsonArray)?.singleOrNull() as? JsonObject
        val piece = (only?.get("Reader") as? JsonPrimitive)?.intOrNull
            ?.takeIf { it in 0 until total }
        previous = piece
        return last != null &&
            piece != null &&
            piece > last &&
            last >= total * NEAR_END
    }
}

internal suspend fun TorrentServerClient.awaitLastPieces(endpoint: ServerEndpoint, hash: String) {
    require(endpoint.client == TorrServeClient.MATRIX)
    val readers = MatrixReaders()
    var idle = 0
    while (idle < MAX_IDLE_POLLS) {
        delay(POLL_MS)
        val cache = cacheSample(endpoint, hash) ?: JsonObject(emptyMap())
        if (readers.approachingEnd(cache)) return
        idle = if ((cache["Readers"] as? JsonArray).isNullOrEmpty()) idle + 1 else 0
    }
    throw java.io.IOException("No active MatriX reader")
}

private suspend fun TorrentServerClient.cacheSample(
    endpoint: ServerEndpoint,
    hash: String,
): JsonObject? = try {
    requestJson(
        "${endpoint.baseUrl}/cache",
        """{"action":"get","hash":"$hash"}""",
        endpoint.authorization,
    )
} catch (error: TorrentHttpException) {
    coroutineContext[TorrServeTrace]?.failure("MatriX cache", error)
    if (error.status < HttpURLConnection.HTTP_INTERNAL_ERROR) throw error
    null
} catch (error: IOException) {
    coroutineContext[TorrServeTrace]?.failure("MatriX cache", error)
    // A transient failure counts as an idle poll.
    null
}

private const val KEEP_POLLS = 18

// MatriX.152 refreshes the disconnect timeout on torrents/get.
internal suspend fun TorrentServerClient.keepPreload(endpoint: ServerEndpoint, hash: String) {
    repeat(KEEP_POLLS) {
        delay(POLL_MS)
        if (torrentStatus(endpoint, hash) == null) return
    }
}

internal suspend fun TorrentServerClient.torrentStatus(
    endpoint: ServerEndpoint,
    hash: String,
): JsonObject? {
    val status = requestJson(
        "${endpoint.baseUrl}/torrents",
        """{"action":"get","hash":"$hash"}""",
        endpoint.authorization,
    )
    return status?.takeIf { (it["hash"] as? JsonPrimitive)?.content == hash }
}

private const val CHECK_TIMEOUT_MS = 1500L

internal suspend fun TorrentServerClient.preloadedStream(
    endpoint: ServerEndpoint,
    hash: String,
    index: Int? = null,
): String? = try {
    withTimeoutOrNull(CHECK_TIMEOUT_MS) {
        val status = torrentStatus(endpoint, hash) ?: return@withTimeoutOrNull null
        val selected = index ?: status.videoIndex()
        val preload = status.streamStats(matrix = true, index = selected).preload
        if (status.working && preload != null && preload.bytes >= preload.target) {
            val save = if (saveTorrents()) "&save" else ""
            "${endpoint.baseUrl}/stream?link=$hash&index=$selected&play$save"
        } else {
            null
        }
    }
} catch (_: IOException) {
    null
}
