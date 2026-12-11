package com.kraat.lostfilmnewtv.ui.details

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Button
import androidx.tv.material3.Text
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.ui.components.TvDialog
import com.kraat.lostfilmnewtv.ui.components.tvPanelSurface
import com.kraat.lostfilmnewtv.ui.home.requestFocusWhenReady
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTypography
import com.kraat.lostfilmnewtv.ui.theme.TextPrimary

@Composable
internal fun WatchedPromptDialog(onDismiss: () -> Unit, onConfirm: () -> Unit) {
    TvDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        val skipRequester = remember { FocusRequester() }
        LaunchedEffect(skipRequester) { requestFocusWhenReady(skipRequester) }

        Column(
            modifier = Modifier
                .width(420.dp)
                .tvPanelSurface(gradient = true)
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Text(
                stringResource(R.string.watched_prompt_title),
                color = TextPrimary,
                style = LostFilmTypography.PanelTitle,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = onDismiss, modifier = Modifier.focusRequester(skipRequester)) {
                    Text(stringResource(R.string.action_skip))
                }
                Button(onClick = onConfirm) {
                    Text(stringResource(R.string.action_mark))
                }
            }
        }
    }
}
