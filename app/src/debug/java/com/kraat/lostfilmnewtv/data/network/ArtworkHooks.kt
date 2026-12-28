package com.kraat.lostfilmnewtv.data.network

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import coil3.ComponentRegistry
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.getExtra
import coil3.intercept.Interceptor
import coil3.network.NetworkClient
import coil3.network.NetworkRequest
import coil3.network.NetworkResponse
import coil3.network.okhttp.asNetworkClient
import java.util.UUID
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient

private val stats = ArtworkStats()

// Each invocation of proceed below portrait selection is one attempted variant.
private class Attempts(val category: ArtworkKind) : AbstractCoroutineContextElement(Key) {
    companion object Key : CoroutineContext.Key<Attempts>

    var count = 0
}

internal fun ImageLoader.Builder.trackArtwork(metrics: ArtworkStats) = apply {
    eventListenerFactory { metrics.listener(it) }
}

internal fun ComponentRegistry.Builder.artworkPortrait(
    portrait: LostFilmPortraitInterceptor,
    metrics: ArtworkStats = stats,
) {
    add(
        Interceptor { chain ->
            val request = chain.request
            val attempts = Attempts(kind(request.data, request.getExtra(IS_BACKDROP)))
            withContext(attempts) { chain.proceed() }
        },
    )
    add(portrait)
    add(
        Interceptor { chain ->
            val attempts = coroutineContext[Attempts]
            if (attempts != null && attempts.count++ > 0) {
                metrics.add(attempts.category, Metric.FALLBACK)
            }
            chain.proceed()
        },
    )
}

internal fun OkHttpClient.artworkClient(metrics: ArtworkStats = stats): NetworkClient {
    val clients = ArtworkKind.entries.associateWith { category ->
        newBuilder()
            .eventListenerFactory { call ->
                eventListenerFactory.create(call) +
                    metrics.http(category)
            }
            .build()
            .asNetworkClient()
    }
    return object : NetworkClient {
        override suspend fun <T> executeRequest(
            request: NetworkRequest,
            block: suspend (NetworkResponse) -> T,
        ): T {
            val category =
                coroutineContext[Attempts]?.category
                    ?: kind(request.url, request.extras[IS_BACKDROP] == true)
            return clients.getValue(category).executeRequest(request, block)
        }
    }
}

internal fun ImageLoader.Builder.artworkEvents(context: Context) = trackArtwork(stats).apply {
    ContextCompat.registerReceiver(
        context.applicationContext,
        ArtworkReceiver,
        IntentFilter("com.kraat.lostfilmnewtv.debug.ARTWORK"),
        android.Manifest.permission.DUMP,
        null,
        ContextCompat.RECEIVER_EXPORTED,
    )
}

private object ArtworkReceiver : BroadcastReceiver() {
    private val process = UUID.randomUUID()

    override fun onReceive(context: Context, intent: Intent) {
        if (!isOrderedBroadcast) return
        val result = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val disk = SingletonImageLoader.get(context).diskCache ?: return@launch
                result.resultData = "LF1 $process ${disk.size} ${disk.maxSize} ${stats.payload()}"
            } finally {
                result.finish()
            }
        }
    }
}
