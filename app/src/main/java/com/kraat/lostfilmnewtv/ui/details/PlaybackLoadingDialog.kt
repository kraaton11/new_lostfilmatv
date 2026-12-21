package com.kraat.lostfilmnewtv.ui.details

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.ui.theme.LocalLostFilmColors

@Composable
internal fun PlaybackLoadingDialog(
    peers: Int?,
    title: String,
    quality: String?,
    percent: Int?,
    onCancel: () -> Unit,
) {
    val colors = LocalLostFilmColors.current
    Dialog(
        onDismissRequest = onCancel,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth(0.92f),
            shape = RoundedCornerShape(24.dp),
            color = colors.backgroundSurface,
            border = BorderStroke(1.dp, colors.panelBorder),
        ) {
            Column(Modifier.padding(horizontal = 28.dp, vertical = 22.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        title,
                        modifier = Modifier.weight(1f).padding(end = 12.dp),
                        color = colors.textPrimary,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!quality.isNullOrBlank()) {
                        Text(
                            quality,
                            modifier = Modifier.widthIn(max = 130.dp)
                                .background(
                                    colors.accent.copy(alpha = 0.12f),
                                    RoundedCornerShape(8.dp),
                                )
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                            color = colors.accent,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                PeerStatus(peers, percent)
                HorizontalDivider(color = colors.panelBorder)
                Row(
                    modifier = Modifier.padding(top = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        stringResource(R.string.playback_cancel),
                        Modifier.background(colors.panelSurface, RoundedCornerShape(6.dp))
                            .padding(horizontal = 9.dp, vertical = 3.dp),
                        color = colors.textPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        stringResource(R.string.playback_cancel_hint),
                        color = colors.textSecondary,
                        fontSize = 15.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun PeerStatus(peers: Int?, percent: Int?) {
    val colors = LocalLostFilmColors.current
    val accent = if (peers != null && peers > 0) colors.statusSuccess else colors.accent
    val stage = when {
        percent == null -> R.string.playback_preparing
        percent > 0 || (peers ?: 0) > 0 -> R.string.playback_buffering
        peers == 0 -> R.string.playback_searching
        else -> R.string.playback_waiting
    }
    Row(
        modifier = Modifier.padding(vertical = 26.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            CircularProgressIndicator(
                modifier = Modifier.size(116.dp),
                color = accent,
                trackColor = accent.copy(alpha = 0.15f),
                strokeWidth = 4.dp,
            )
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    peers?.toString() ?: "—",
                    color = accent,
                    fontSize = 36.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    stringResource(R.string.playback_peers),
                    color = colors.textPrimary,
                    fontSize = 12.sp,
                )
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text(
                stringResource(stage),
                color = colors.textPrimary,
                fontSize = 25.sp,
                fontWeight = FontWeight.Bold,
            )
            if (percent != null) {
                LinearProgressIndicator(
                    progress = { percent / 100f },
                    modifier = Modifier.fillMaxWidth(),
                    color = colors.accent,
                    trackColor = colors.accent.copy(alpha = 0.18f),
                )
            }
            Text(
                if (percent == null) {
                    stringResource(R.string.playback_preparing_hint)
                } else {
                    stringResource(R.string.playback_buffer_progress, percent)
                },
                color = colors.textSecondary,
                fontSize = 16.sp,
                lineHeight = 21.sp,
            )
        }
    }
}
