package com.kraat.lostfilmnewtv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.ui.theme.LocalLostFilmColors
import com.kraat.lostfilmnewtv.ui.theme.LostFilmShapes
import com.kraat.lostfilmnewtv.ui.theme.PanelBorderWidth
import com.kraat.lostfilmnewtv.ui.theme.PanelPadding
import com.kraat.lostfilmnewtv.ui.theme.ScreenSectionSpacing
import kotlinx.coroutines.delay

private const val ERROR_DURATION_MS = 5_000L

// Даже при совпадении текста новая попытка запускает свой таймер.
internal class TvErrorEvent(val text: String)

@Composable
internal fun TvTransientError(event: TvErrorEvent?, onDismiss: () -> Unit) {
    if (event == null) return
    LaunchedEffect(event) {
        delay(ERROR_DURATION_MS)
        onDismiss()
    }
    TvErrorPanel(event.text)
}

@Composable
private fun Modifier.tvErrorSurface(): Modifier {
    val colors = LocalLostFilmColors.current
    val shape = LostFilmShapes.ExtraLarge
    return background(colors.errorSurface, shape)
        .border(PanelBorderWidth, colors.statusError.copy(alpha = 0.42f), shape)
}

@Composable
internal fun TvErrorPanel(
    text: String,
    modifier: Modifier = Modifier,
    onRetry: (() -> Unit)? = null,
    retryRequester: FocusRequester? = null,
) {
    Row(
        modifier = modifier
            .then(if (onRetry == null) Modifier.widthIn(max = 480.dp) else Modifier.fillMaxWidth())
            .semantics { liveRegion = LiveRegionMode.Polite }
            .tvErrorSurface()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(ScreenSectionSpacing),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f, fill = false)) { TvStateMessage(text) }
        if (onRetry != null) {
            val button = retryRequester?.let { Modifier.focusRequester(it) } ?: Modifier
            TvRetryButton(onRetry, button)
        }
    }
}

@Composable
internal fun TvLoadError(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    requester: FocusRequester = remember { FocusRequester() },
    buttonModifier: Modifier = Modifier,
    panelModifier: Modifier = Modifier,
    label: String = stringResource(R.string.action_retry),
    subtitle: String? = null,
) {
    LaunchedEffect(requester) {
        withFrameNanos { }
        requester.requestFocus()
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        Column(
            modifier = panelModifier.widthIn(max = 600.dp).tvErrorSurface().padding(PanelPadding),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(ScreenSectionSpacing),
        ) {
            TvStateMessage(message)
            TvRetryButton(onRetry, buttonModifier.focusRequester(requester), label, subtitle)
        }
    }
}
