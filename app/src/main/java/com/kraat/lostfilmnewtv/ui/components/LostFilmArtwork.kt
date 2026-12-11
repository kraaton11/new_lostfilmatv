package com.kraat.lostfilmnewtv.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import com.kraat.lostfilmnewtv.data.mirror.LostFilmBaseUrl
import com.kraat.lostfilmnewtv.data.parser.lostFilmArtworkUrl

internal val LocalLostFilmBaseUrl = compositionLocalOf { LostFilmBaseUrl.DEFAULT }

@Composable
internal fun resolveArtworkForDisplay(path: String?): String? =
    lostFilmArtworkUrl(path, baseUrl = LocalLostFilmBaseUrl.current)
