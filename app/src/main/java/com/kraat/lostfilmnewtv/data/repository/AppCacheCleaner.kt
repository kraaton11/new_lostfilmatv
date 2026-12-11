package com.kraat.lostfilmnewtv.data.repository

import android.content.Context
import coil3.annotation.ExperimentalCoilApi
import coil3.imageLoader
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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
        withContext(Dispatchers.IO) {
            context.cacheDir.resolve("updates").deleteRecursively()
            context.cacheDir.resolve("torrents").deleteRecursively()
        }
    }
}
