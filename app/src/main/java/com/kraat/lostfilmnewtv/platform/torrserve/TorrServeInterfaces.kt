package com.kraat.lostfilmnewtv.platform.torrserve

fun interface TorrServeSourceBuilder {
    fun build(rawUrl: String): String?
}

fun interface TorrServeAvailabilityChecker {
    suspend fun isAvailable(): Boolean
}

fun interface TorrServeClientResolver {
    suspend fun resolveClient(): TorrServeClient?
}

fun interface TorrServeUrlLauncher {
    suspend fun launch(
        context: android.content.Context,
        torrServeUrl: String,
        title: String,
        poster: String,
    ): Boolean

    suspend fun launch(
        context: android.content.Context,
        torrServeUrl: String,
        title: String,
        poster: String,
        client: TorrServeClient,
    ): Boolean = launch(context, torrServeUrl, title, poster)
}
