package com.kraat.lostfilmnewtv.platform.torrserve

import java.io.IOException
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
        val total = (cache["PiecesCount"] as? JsonPrimitive)?.intOrNull ?: return false
        val only = (cache["Readers"] as? JsonArray)?.singleOrNull() as? JsonObject
        val piece = (only?.get("Reader") as? JsonPrimitive)?.intOrNull
            ?.takeIf { it in 0 until total }
        val last = previous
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
        val cache = requestJson(
            "${endpoint.baseUrl}/cache",
            """{"action":"get","hash":"$hash"}""",
            endpoint.authorization,
        ) ?: break
        if (readers.approachingEnd(cache)) return
        idle = if ((cache["Readers"] as? JsonArray).isNullOrEmpty()) idle + 1 else 0
    }
    throw java.io.IOException("No active MatriX reader")
}

private const val KEEP_POLLS = 18

// MatriX.152 refreshes the disconnect timeout on torrents/get.
internal suspend fun TorrentServerClient.keepPreload(endpoint: ServerEndpoint, hash: String) {
    repeat(KEEP_POLLS) {
        delay(POLL_MS)
        if (preloadStatus(endpoint, hash) == null) return
    }
}

private suspend fun TorrentServerClient.preloadStatus(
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
): String? = try {
    withTimeoutOrNull(CHECK_TIMEOUT_MS) {
        if (saveTorrents()) return@withTimeoutOrNull null
        val status = preloadStatus(endpoint, hash) ?: return@withTimeoutOrNull null
        val working = (status["stat_string"] as? JsonPrimitive)?.content == "Torrent working"
        val preload = status.streamStats(matrix = true).preload
        if (working && preload != null && preload.bytes >= preload.target) {
            "${endpoint.baseUrl}/stream?link=$hash&index=1&play"
        } else {
            null
        }
    }
} catch (_: IOException) {
    null
}
