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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kraat.lostfilmnewtv.R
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
                stringResource(
                    if (isMirror) {
                        R.string.phone_mirror_input_title
                    } else {
                        R.string.settings_torrserve_input_by_phone
                    },
                ),
                color = TextPrimary,
                style = LostFilmTypography.PanelTitle,
            )
            PhoneAddressStateContent(state = state, isMirror = isMirror)
            SettingsRowButton(
                title = stringResource(
                    if (state is PhoneAddressInput.Error) {
                        R.string.action_close
                    } else {
                        R.string.action_cancel
                    },
                ),
                value = "",
                onClick = onClose,
                tag = "settings-phone-address-close",
                modifier = Modifier.focusRequester(closeRequester),
            )
        }
    }
}

@Composable
private fun PhoneAddressStateContent(state: PhoneAddressInput, isMirror: Boolean) {
    when (state) {
        PhoneAddressInput.Starting -> Text(
            stringResource(R.string.phone_address_opening_form),
            color = TextPrimary,
        )
        is PhoneAddressInput.Error -> Text(state.message, color = TextPrimary)
        is PhoneAddressInput.Waiting -> {
            Text(
                stringResource(R.string.phone_connect_same_network),
                color = TextPrimary,
            )
            val qr =
                remember(state.url) { QrCodeGenerator.generateImageBitmap(state.url, 320) }
            Image(
                bitmap = qr,
                contentDescription = if (isMirror) {
                    stringResource(R.string.phone_mirror_qr_description)
                } else {
                    stringResource(R.string.phone_torrserve_qr_description)
                },
                modifier = Modifier.size(172.dp).testTag("settings-phone-address-qr"),
            )
        }
        else -> Unit
    }
}
