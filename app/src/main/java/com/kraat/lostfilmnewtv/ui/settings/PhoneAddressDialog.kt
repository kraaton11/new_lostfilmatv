package com.kraat.lostfilmnewtv.ui.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.kraat.lostfilmnewtv.ui.auth.QrCodeGenerator
import com.kraat.lostfilmnewtv.ui.components.TvDialog
import com.kraat.lostfilmnewtv.ui.components.tvPanelSurface
import com.kraat.lostfilmnewtv.ui.home.requestFocusWhenReady
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTypography
import com.kraat.lostfilmnewtv.ui.theme.TextPrimary

@Composable
internal fun PhoneAddressDialog(
    state: PhoneAddressInput,
    section: SettingsSection,
    onClose: () -> Unit,
) {
    val isMirror = section == SettingsSection.SOURCE
    TvDialog(onDismissRequest = onClose) {
        val closeRequester = remember { FocusRequester() }
        LaunchedEffect(closeRequester) { requestFocusWhenReady(closeRequester) }
        Column(
            modifier = Modifier
                .width(400.dp)
                .tvPanelSurface(gradient = true)
                .padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                if (isMirror) "Ввести адрес зеркала с телефона" else "Ввести адрес с телефона",
                color = TextPrimary,
                style = LostFilmTypography.PanelTitle,
            )
            when (state) {
                PhoneAddressInput.Starting -> Text("Открываем форму…", color = TextPrimary)
                is PhoneAddressInput.Error -> Text(state.message, color = TextPrimary)
                is PhoneAddressInput.Waiting -> {
                    Text(
                        "Подключите телефон к той же сети, что и ТВ, и отсканируйте QR-код.",
                        color = TextPrimary,
                    )
                    val qr =
                        remember(state.url) { QrCodeGenerator.generateImageBitmap(state.url, 320) }
                    Image(
                        bitmap = qr,
                        contentDescription = if (isMirror) {
                            "QR-код для ввода адреса зеркала LostFilm"
                        } else {
                            "QR-код для ввода адреса TorrServe"
                        },
                        modifier = Modifier.size(172.dp).testTag("settings-phone-address-qr"),
                    )
                }
                else -> Unit
            }
            SettingsRowButton(
                title = if (state is PhoneAddressInput.Error) "Закрыть" else "Отмена",
                value = "",
                onClick = onClose,
                tag = "settings-phone-address-close",
                modifier = Modifier.focusRequester(closeRequester),
            )
        }
    }
}
