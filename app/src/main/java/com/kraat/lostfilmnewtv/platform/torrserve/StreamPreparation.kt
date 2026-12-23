package com.kraat.lostfilmnewtv.platform.torrserve

import java.io.IOException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import okhttp3.MultipartBody

internal class StreamPreparation(
    val onProgress: ((StreamProgress) -> Unit)?,
    val onFile: (TorrentFile) -> Unit = {},
)

internal suspend fun TorrentServerClient.addTorrentAndGetStreamUrl(
    endpoint: ServerEndpoint,
    link: String,
    title: String,
    poster: String,
    onProgress: ((StreamProgress) -> Unit)? = null,
): String? = prepareStream(endpoint, link, title, poster, StreamPreparation(onProgress))

internal suspend fun TorrentServerClient.requestJson(
    url: String,
    body: String?,
    auth: String?,
    upload: MultipartBody? = null,
): JsonObject? {
    val text = requestText(url, body, auth, upload)
    return try {
        Json.parseToJsonElement(text) as? JsonObject
    } catch (error: IllegalArgumentException) {
        throw IOException("Invalid torrent server response", error)
    }
}
