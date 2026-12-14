package com.kraat.lostfilmnewtv.updates

import com.kraat.lostfilmnewtv.data.network.withDebugTiming
import java.util.concurrent.TimeUnit
import okhttp3.ConnectionSpec
import okhttp3.OkHttpClient

object UpdateHttpClientFactory {
    private const val CONNECT_TIMEOUT_SECONDS = 30L
    private const val READ_TIMEOUT_SECONDS = 60L
    private const val WRITE_TIMEOUT_SECONDS = 60L

    fun create(): OkHttpClient = OkHttpClient.Builder()
        .withDebugTiming()
        .connectionSpecs(listOf(ConnectionSpec.MODERN_TLS))
        .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .writeTimeout(WRITE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()
}
