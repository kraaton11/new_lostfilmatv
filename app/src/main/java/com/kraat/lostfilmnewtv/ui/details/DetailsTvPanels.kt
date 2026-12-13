package com.kraat.lostfilmnewtv.ui.details

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.ui.components.TvStatePanel
import com.kraat.lostfilmnewtv.ui.components.tvPanelSurface
import com.kraat.lostfilmnewtv.ui.theme.DetailsAccentBlue
import com.kraat.lostfilmnewtv.ui.theme.DetailsStatusError
import com.kraat.lostfilmnewtv.ui.theme.DetailsSurfaceReadable
import com.kraat.lostfilmnewtv.ui.theme.DetailsTextSecondary
import com.kraat.lostfilmnewtv.ui.theme.LocalLostFilmColors
import com.kraat.lostfilmnewtv.ui.theme.LostFilmShapes
import com.kraat.lostfilmnewtv.ui.theme.TextPrimary

@Composable
internal fun DetailsStatusPanel(
    text: String,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
) {
    val shape = LostFilmShapes.ExtraLarge
    val background = if (isError) {
        LocalLostFilmColors.current.errorSurface
    } else {
        DetailsSurfaceReadable
    }
    val borderColor = if (isError) {
        DetailsStatusError.copy(
            alpha = 0.42f,
        )
    } else {
        DetailsAccentBlue.copy(alpha = 0.35f)
    }

    Text(
        text = text,
        color = if (isError) TextPrimary else DetailsTextSecondary,
        fontSize = DetailsTypography.status,
        lineHeight = DetailsTypography.statusLine,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .widthIn(max = 480.dp)
            .semantics { liveRegion = LiveRegionMode.Polite }
            .background(background, shape)
            .border(1.dp, borderColor, shape)
            .padding(horizontal = 12.dp, vertical = 4.dp),
    )
}

@Composable
internal fun DetailsCenteredStatePanel(content: @Composable ColumnScope.() -> Unit) {
    TvStatePanel(content = content)
}

@Composable
internal fun DetailsOverflowActionsPanel(
    actions: List<DetailsStageActionUiModel>,
    onDismiss: () -> Unit,
    onActionClick: (DetailsStageActionUiModel) -> Unit,
) {
    val firstActionRequester = remember { FocusRequester() }
    Dialog(onDismissRequest = onDismiss) {
        LaunchedEffect(firstActionRequester) {
            withFrameNanos { }
            firstActionRequester.requestFocus()
        }
        Column(
            modifier = Modifier
                .widthIn(min = 220.dp, max = 320.dp)
                .heightIn(max = 360.dp)
                .tvPanelSurface(gradient = true)
                .verticalScroll(rememberScrollState())
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = stringResource(R.string.details_more_label),
                color = TextPrimary,
                fontSize = DetailsTypography.panelTitle,
                fontWeight = FontWeight.SemiBold,
            )
            actions.forEachIndexed { index, action ->
                StageButton(
                    label = action.label.resolve(),
                    subtitle = action.subtitle.resolve(),
                    onClick = { onActionClick(action) },
                    modifier = Modifier.fillMaxWidth().then(
                        if (index == 0) Modifier.focusRequester(firstActionRequester) else Modifier,
                    ),
                    enabled = action.enabled,
                    isSecondary = true,
                    actionType = action.actionType,
                )
            }
        }
    }
}
