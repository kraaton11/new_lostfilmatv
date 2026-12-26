package com.kraat.lostfilmnewtv.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import com.kraat.lostfilmnewtv.R

@Composable
internal fun StartupSplashScreen() {
    Image(
        painter = painterResource(R.drawable.launch_wordmark),
        contentDescription = null,
        modifier = Modifier.fillMaxSize()
            .background(colorResource(R.color.launch_background)),
        contentScale = ContentScale.None,
    )
}
