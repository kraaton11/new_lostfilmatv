package com.kraat.lostfilmnewtv.ui.auth

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.ui.home.LostFilmWordmark
import com.kraat.lostfilmnewtv.ui.home.requestFocusWhenReady
import com.kraat.lostfilmnewtv.ui.settings.SettingsIcon
import com.kraat.lostfilmnewtv.ui.theme.CompactScreenPadding
import com.kraat.lostfilmnewtv.ui.theme.LocalLostFilmColors
import com.kraat.lostfilmnewtv.ui.theme.LostFilmShapes
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTypography
import com.kraat.lostfilmnewtv.ui.theme.RemoteKeySpacing
import com.kraat.lostfilmnewtv.ui.theme.optionSurface

private const val PHONE =
    "M7 2 H17 Q19 2 19 4 V20 Q19 22 17 22 H7 Q5 22 5 20 V4 Q5 2 7 2 Z M10 19 H14"
private const val SHIELD = "M12 2 L21 6 V11 Q21 18 12 22 Q3 18 3 11 V6 Z M12 8 V13 M12 15 V17"
private const val REFRESH =
    "M21 4 V10 H15 M3 20 V14 H9 M21 10 A9 9 0 0 0 4 8 M3 14 A9 9 0 0 0 20 16"
private const val KEYBOARD = "M2 5 H22 V19 H2 Z M5 9 H7 M9 9 H11 M13 9 H15 M17 9 H19 " +
    "M5 12 H7 M9 12 H11 M13 12 H15 M17 12 H19 M8 15 H16"
private const val BACK = "M4 12 H21 M11 5 L4 12 L11 19"

@Composable
internal fun PhoneLoginPanel(
    url: String,
    onRefresh: () -> Unit,
    onCredentials: () -> Unit,
    onCancel: () -> Unit,
) {
    val colors = LocalLostFilmColors.current
    val refreshFocus = remember { FocusRequester() }
    Column(
        modifier = Modifier.fillMaxSize().background(colors.backgroundPrimary)
            .padding(CompactScreenPadding),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            LaunchedEffect(url) { requestFocusWhenReady(refreshFocus) }
            val compact = maxHeight < 440.dp
            val qrWidth = (maxWidth * 0.36f).coerceAtLeast(320.dp).coerceAtMost(maxWidth * 0.43f)
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(if (compact) 16.dp else 26.dp),
            ) {
                Column(Modifier.width(qrWidth)) {
                    LostFilmWordmark()
                    LoginCode(url)
                }
                Column(
                    modifier = Modifier.weight(1f).fillMaxHeight()
                        .padding(top = if (compact) 8.dp else 28.dp, bottom = 6.dp)
                        .background(colors.backgroundSurface, LostFilmShapes.Large)
                        .verticalScroll(rememberScrollState())
                        .padding(if (compact) 14.dp else 20.dp),
                    verticalArrangement = Arrangement.spacedBy(
                        if (compact) 8.dp else 12.dp,
                        Alignment.CenterVertically,
                    ),
                ) {
                    LoginInstructions()
                    LoginAction(
                        stringResource(R.string.auth_refresh_qr),
                        REFRESH,
                        onRefresh,
                        Modifier.focusRequester(refreshFocus),
                    )
                    LoginAction(
                        stringResource(R.string.auth_enter_credentials_on_tv),
                        KEYBOARD,
                        onCredentials,
                    )
                    LoginAction(stringResource(R.string.action_cancel), BACK, onCancel)
                }
            }
        }
        LoginHints()
    }
}

@Composable
private fun LoginCode(url: String) {
    val colors = LocalLostFilmColors.current
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
    ) {
        Image(
            bitmap = remember(url) { QrCodeGenerator.generateImageBitmap(url, 360) },
            contentDescription = "QR code for phone login",
            filterQuality = FilterQuality.None,
            modifier = Modifier.weight(1f, fill = false).aspectRatio(1f)
                .clip(LostFilmShapes.Large),
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(Modifier.size(10.dp).background(colors.accent, LostFilmShapes.Pill))
            Text(
                stringResource(R.string.auth_phone_waiting),
                style = LostFilmTypography.OptionTitle,
            )
        }
        Text(
            stringResource(R.string.auth_link_valid_10_minutes),
            color = colors.textSecondary,
            style = LostFilmTypography.OptionDescription,
        )
    }
}

@Composable
private fun LoginInstructions() {
    val colors = LocalLostFilmColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        SettingsIcon(PHONE, colors.accent, 32.dp)
        Text(stringResource(R.string.auth_phone_title), style = LostFilmTypography.ScreenTitle)
    }
    LoginStep("1", stringResource(R.string.auth_phone_network))
    LoginStep("2", stringResource(R.string.auth_phone_scan))
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        SettingsIcon(SHIELD, colors.accent, 30.dp)
        Text(
            stringResource(R.string.auth_phone_instructions),
            color = colors.textSecondary,
            style = LostFilmTypography.OptionDescription,
        )
    }
}

@Composable
private fun LoginStep(number: String, instruction: String) {
    val colors = LocalLostFilmColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(
            Modifier.size(30.dp).border(2.dp, colors.accent, LostFilmShapes.Pill),
            contentAlignment = Alignment.Center,
        ) {
            Text(number, color = colors.accent, fontWeight = FontWeight.Bold)
        }
        Text(instruction, style = LostFilmTypography.StateMessage)
    }
}

@Composable
private fun LoginAction(
    label: String,
    icon: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLostFilmColors.current
    var focused by remember { mutableStateOf(false) }
    val tint = if (focused) colors.onAccent else colors.textPrimary
    Button(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().heightIn(min = 50.dp)
            .onFocusChanged { focused = it.isFocused },
        shape = LostFilmShapes.Medium,
        contentPadding = PaddingValues(horizontal = 22.dp, vertical = 8.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = colors.optionSurface(focused, colors.focusBackground),
            contentColor = tint,
        ),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SettingsIcon(icon, tint, 26.dp)
            Text(label, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun LoginHints() {
    val colors = LocalLostFilmColors.current
    val hints = listOf(
        "↑ ↓" to stringResource(R.string.settings_hint_move_focus),
        "OK" to stringResource(R.string.settings_hint_select),
        stringResource(R.string.action_back) to stringResource(R.string.settings_hint_exit),
    )
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        hints.forEach { (key, label) ->
            Row(horizontalArrangement = Arrangement.spacedBy(RemoteKeySpacing)) {
                Text(
                    key,
                    style = LostFilmTypography.RemoteHint,
                    modifier = Modifier
                        .background(colors.backgroundSurface, LostFilmShapes.ExtraSmall)
                        .padding(horizontal = 5.dp),
                )
                Text(label, color = colors.textMuted, style = LostFilmTypography.RemoteHint)
            }
        }
    }
}
