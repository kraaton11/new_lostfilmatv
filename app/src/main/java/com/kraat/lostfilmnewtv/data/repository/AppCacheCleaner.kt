package com.kraat.lostfilmnewtv.data.repository

import android.content.Context
import coil.annotation.ExperimentalCoilApi
import coil.imageLoader
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

class AppCacheCleaner @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: LostFilmRepository,
) {
    @OptIn(ExperimentalCoilApi::class)
    suspend fun clear() {
        repository.clearCache()
        val imageLoader = context.imageLoader
        imageLoader.diskCache?.clear()
        imageLoader.memoryCache?.clear()
    }
}
