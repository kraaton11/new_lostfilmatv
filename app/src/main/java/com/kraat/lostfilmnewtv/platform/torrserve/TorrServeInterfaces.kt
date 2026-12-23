package com.kraat.lostfilmnewtv.platform.torrserve

fun interface TorrServeSourceBuilder {
    fun build(rawUrl: String): String?
}

fun interface TorrServeAvailabilityChecker {
    suspend fun isAvailable(): Boolean
}

fun interface TorrServeClientResolver {
    suspend fun resolveClient(): TorrServeClient?

    /** Все установленные клиенты в порядке предпочтения: основной первый, запасные следом. */
    suspend fun resolveClients(): List<TorrServeClient> = listOfNotNull(resolveClient())
}

fun interface TorrServeUrlLauncher {
    suspend fun launchMatrixForResult(
        context: android.content.Context,
        torrServeUrl: String,
        title: String,
        poster: String,
        start: (android.content.Intent) -> Unit,
    ): Boolean = false

    suspend fun launchVideo(context: android.content.Context, url: String, title: String): Boolean =
        false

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
