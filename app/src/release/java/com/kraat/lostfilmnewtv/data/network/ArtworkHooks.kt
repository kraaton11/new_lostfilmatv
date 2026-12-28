@file:Suppress("NOTHING_TO_INLINE", "UNUSED_PARAMETER")

package com.kraat.lostfilmnewtv.data.network

import android.content.Context
import coil3.ComponentRegistry
import coil3.ImageLoader
import coil3.network.okhttp.asNetworkClient
import okhttp3.OkHttpClient

internal inline fun ImageLoader.Builder.artworkEvents(context: Context) = this

internal inline fun ComponentRegistry.Builder.artworkPortrait(
    portrait: LostFilmPortraitInterceptor,
) {
    add(portrait)
}

internal inline fun OkHttpClient.artworkClient() = asNetworkClient()
