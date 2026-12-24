package com.kraat.lostfilmnewtv.ui.auth

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.ui.theme.LocalLostFilmColors
import com.kraat.lostfilmnewtv.ui.theme.LostFilmShapes
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTypography
import com.kraat.lostfilmnewtv.ui.theme.PanelBorderWidth
import com.kraat.lostfilmnewtv.ui.theme.optionSurface

@Composable
internal fun PhoneLoginPanel(
    url: String,
    onRefresh: () -> Unit,
    onCredentials: () -> Unit,
    onCancel: () -> Unit,
) {
    val colors = LocalLostFilmColors.current
    val refreshFocus = remember { FocusRequester() }
    LaunchedEffect(url) { refreshFocus.requestFocus() }
    Row(
        modifier = Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.ic_lf_logo), null, Modifier.size(56.dp))
                Text(
                    "LostFilm.TV",
                    color = colors.accent,
                    fontSize = 23.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            Text(stringResource(R.string.auth_phone_title), style = LostFilmTypography.ScreenTitle)
            LoginStep("1", stringResource(R.string.auth_phone_network))
            LoginStep("2", stringResource(R.string.auth_phone_scan))
            Text(
                stringResource(R.string.auth_phone_instructions),
                color = colors.textSecondary,
                style = LostFilmTypography.RemoteLabel,
            )
            LoginAction(
                stringResource(R.string.auth_refresh_qr),
                onRefresh,
                Modifier.focusRequester(refreshFocus),
            )
            LoginAction(stringResource(R.string.auth_enter_credentials_on_tv), onCredentials)
            LoginAction(stringResource(R.string.action_cancel), onCancel)
        }
        Column(
            modifier = Modifier.weight(1f),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Image(
                bitmap = remember(url) { QrCodeGenerator.generateImageBitmap(url, 360) },
                contentDescription = "QR code for phone login",
                filterQuality = FilterQuality.None,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(22.dp)),
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(Modifier.size(9.dp).background(colors.accent, CircleShape))
                Text(stringResource(R.string.auth_phone_waiting), fontSize = 17.sp)
            }
            Text(stringResource(R.string.auth_link_valid_10_minutes), color = colors.textSecondary)
        }
    }
}

@Composable
private fun LoginStep(number: String, instruction: String) {
    val colors = LocalLostFilmColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            Modifier.size(34.dp).background(colors.accent, LostFilmShapes.Small),
            contentAlignment = Alignment.Center,
        ) {
            Text(number, color = colors.onAccent, fontWeight = FontWeight.Bold)
        }
        Text(instruction, style = LostFilmTypography.StateMessage)
    }
}

@Composable
private fun LoginAction(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = LocalLostFilmColors.current
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    Button(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().heightIn(min = 50.dp),
        interactionSource = interactions,
        shape = LostFilmShapes.Medium,
        border = BorderStroke(
            PanelBorderWidth,
            if (focused) colors.focusBorder else colors.panelBorderFocus,
        ),
        colors = ButtonDefaults.buttonColors(
            containerColor = colors.optionSurface(focused, colors.backgroundSurface),
            contentColor = if (focused) colors.onAccent else colors.textPrimary,
        ),
    ) {
        Text(label, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
    }
}
