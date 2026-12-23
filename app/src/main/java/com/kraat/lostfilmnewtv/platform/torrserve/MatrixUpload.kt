package com.kraat.lostfilmnewtv.platform.torrserve

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody

internal suspend fun TorrentServerClient.uploadTorrent(
    endpoint: ServerEndpoint,
    link: String,
    title: String,
    poster: String,
    save: Boolean,
): JsonObject? {
    val bytes = downloader?.download(link)
    val magnet = bytes?.let(TorrentMagnetBuilder::buildMagnet)
    if (bytes == null || magnet == null) return null
    val expected = magnet.substringAfter("btih:").substringBefore('&')
    val form = MultipartBody.Builder().setType(MultipartBody.FORM)
        .addFormDataPart("title", title)
        .addFormDataPart("poster", poster)
        .apply {
            // MatriX checks field presence, even "false" enables persistence.
            if (save) addFormDataPart("save", "true")
        }
        .addFormDataPart(
            "file",
            "release.torrent",
            bytes.toRequestBody("application/x-bittorrent".toMediaType()),
        ).build()
    val url = "${endpoint.baseUrl}/torrent/upload"
    val response = requestJson(url, null, endpoint.authorization, form)
    val hash = (response?.get("hash") as? JsonPrimitive)?.content
    return response?.takeIf { hash.equals(expected, ignoreCase = true) }
}
