package com.kraat.lostfilmnewtv.data.network

import java.net.Socket
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Response

// Callers run on an IO dispatcher. Keep cancellation active until the body is consumed.
internal suspend fun <T> Call.readCancellable(read: (Response) -> T): T =
    suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation { cancel() }
        continuation.resumeWith(runCatching { execute().use(read) })
    }

internal suspend fun <T> Socket.useCancellable(block: (Socket) -> T): T =
    suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation { runCatching { close() } }
        continuation.resumeWith(runCatching { use(block) })
    }
