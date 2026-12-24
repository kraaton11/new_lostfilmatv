package com.kraat.lostfilmnewtv.platform.torrserve

import java.io.IOException
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private const val SAMPLE_INTERVAL_MS = 15_000L

internal suspend fun TorrentServerClient.observePlayback(
    endpoint: ServerEndpoint,
    hash: String,
    index: Int,
) {
    val trace = coroutineContext[TorrServeTrace] ?: return
    val stage = "MatriX item ${index + 1}"
    while (true) {
        try {
            // Unlike torrents/get, list does not keep an abandoned stream alive.
            val text = requestText(
                "${endpoint.baseUrl}/torrents",
                """{"action":"list"}""",
                endpoint.authorization,
            )
            val rows = Json.parseToJsonElement(text) as? JsonArray
            val row = rows?.filterIsInstance<JsonObject>()?.firstOrNull {
                (it["hash"] as? JsonPrimitive)?.content == hash
            }
            if (row == null) {
                trace.event("$stage: statistics unavailable")
                return
            }
            val stats = row.streamStats(matrix = true)
            trace.event(
                "$stage: peers=${stats.peers}, seeds=${stats.seeds}, " +
                    "bytesPerSecond=${stats.bytesPerSecond}, cachedBytes=${stats.cachedBytes}, " +
                    "preloadedBytes=${(row["preloaded_bytes"] as? JsonPrimitive)?.content?.toLongOrNull()}",
            )
        } catch (error: IOException) {
            trace.failure(stage, error)
        } catch (_: IllegalArgumentException) {
            trace.event("$stage: invalid statistics")
        }
        delay(SAMPLE_INTERVAL_MS)
    }
}
