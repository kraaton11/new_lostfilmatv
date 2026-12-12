package com.kraat.lostfilmnewtv.ui.auth

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.ui.components.tvPanelSurface
import com.kraat.lostfilmnewtv.ui.components.tvTextFieldColors
import com.kraat.lostfilmnewtv.ui.theme.LocalLostFilmColors
import com.kraat.lostfilmnewtv.ui.theme.ScreenPadding

@Composable
fun AuthScreen(
    viewModel: AuthViewModel,
    autoStart: Boolean = false,
    onAuthComplete: () -> Unit,
    onNavigateBack: () -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    DisposableEffect(viewModel) {
        onDispose { viewModel.leaveAuthScreen() }
    }

    LaunchedEffect(autoStart) {
        if (autoStart && uiState is AuthUiState.Idle) {
            viewModel.startPhoneLoginLan()
        }
    }

    LaunchedEffect(uiState) {
        if (uiState is AuthUiState.Authenticated) {
            onAuthComplete()
        }
    }

    val colors = LocalLostFilmColors.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(colors.detailsBackgroundTop, colors.backgroundPrimary),
                ),
            )
            .padding(ScreenPadding),
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(LocalContentColor provides colors.textPrimary) {
            AuthPanel(uiState, viewModel, onNavigateBack)
        }
    }
}

@Composable
private fun AuthPanel(uiState: AuthUiState, viewModel: AuthViewModel, onNavigateBack: () -> Unit) {
    Column(
        modifier = Modifier
            .widthIn(max = 580.dp)
            .tvPanelSurface(gradient = true)
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        when (val state = uiState) {
            AuthUiState.CreatingCode -> {
                Text(
                    text = stringResource(R.string.auth_title),
                    style = MaterialTheme.typography.headlineMedium,
                )
                Spacer(modifier = Modifier.height(24.dp))
                CircularProgressIndicator()
                Text(stringResource(R.string.auth_creating_connection))
            }

            AuthUiState.Authenticated -> {
                Text(
                    stringResource(R.string.auth_signed_in),
                    style = MaterialTheme.typography.headlineMedium,
                )
                Spacer(modifier = Modifier.height(16.dp))
                Button(onClick = {
                    viewModel.logout()
                    onNavigateBack()
                }) {
                    Text(stringResource(R.string.auth_sign_out))
                }
            }

            is AuthUiState.Expired -> {
                Text(
                    text = stringResource(R.string.auth_title),
                    style = MaterialTheme.typography.headlineMedium,
                )
                Spacer(modifier = Modifier.height(24.dp))
                Text(
                    text = stringResource(state.messageRes),
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(24.dp))
                Button(onClick = viewModel::retryAuth) {
                    Text(stringResource(R.string.action_get_new_code))
                }
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedButton(onClick = onNavigateBack) {
                    Text(stringResource(R.string.action_back))
                }
            }

            is AuthUiState.RecoverableError -> {
                Text(
                    text = stringResource(R.string.auth_title),
                    style = MaterialTheme.typography.headlineMedium,
                )
                Spacer(modifier = Modifier.height(24.dp))
                Text(
                    text = stringResource(state.messageRes),
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(24.dp))
                Button(onClick = viewModel::retryAuth) {
                    Text(stringResource(R.string.action_get_new_code))
                }
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedButton(onClick = onNavigateBack) {
                    Text(stringResource(R.string.action_back))
                }
            }

            is AuthUiState.WaitingForPhoneLan -> {
                val qrBitmap =
                    remember(state.url) { QrCodeGenerator.generateImageBitmap(state.url, 360) }

                Text(
                    stringResource(R.string.auth_phone_title),
                    style = MaterialTheme.typography.headlineMedium,
                )
                Spacer(modifier = Modifier.height(12.dp))
                qrBitmap?.let {
                    Image(
                        bitmap = it,
                        contentDescription = "QR code for phone login",
                        modifier = Modifier.size(200.dp),
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                }
                Text(
                    text = stringResource(R.string.auth_phone_instructions),
                    textAlign = TextAlign.Start,
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.auth_link_valid_10_minutes),
                    style = MaterialTheme.typography.bodySmall,
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(onClick = viewModel::startPhoneLoginLan) {
                        Text(stringResource(R.string.auth_refresh_qr))
                    }
                    OutlinedButton(onClick = onNavigateBack) {
                        Text(stringResource(R.string.action_cancel))
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(onClick = viewModel::startCredentialsLogin) {
                    Text(stringResource(R.string.auth_enter_credentials_on_tv))
                }
            }

            is AuthUiState.EnterCredentials -> {
                var email by remember { mutableStateOf("") }
                var password by remember { mutableStateOf("") }
                var captcha by remember { mutableStateOf("") }
                val passwordFocus = remember { FocusRequester() }
                val captchaFocus = remember { FocusRequester() }
                val submit = { viewModel.submitCredentials(email, password, captcha) }
                val captchaBitmap = remember(state.captchaImage) {
                    state.captchaImage?.let { bytes ->
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                    }
                }

                Text(
                    stringResource(R.string.auth_title),
                    style = MaterialTheme.typography.headlineMedium,
                )
                Spacer(modifier = Modifier.height(16.dp))
                OutlinedTextField(
                    colors = tvTextFieldColors(),
                    value = email,
                    onValueChange = { email = it },
                    label = { Text("E-mail") },
                    singleLine = true,
                    enabled = !state.submitting,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Email,
                        imeAction = ImeAction.Next,
                    ),
                    keyboardActions = KeyboardActions(onNext = { passwordFocus.requestFocus() }),
                    modifier = Modifier.width(420.dp),
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    colors = tvTextFieldColors(),
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(stringResource(R.string.auth_password_label)) },
                    singleLine = true,
                    enabled = !state.submitting,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = if (captchaBitmap != null) ImeAction.Next else ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(
                        onNext = { captchaFocus.requestFocus() },
                        onDone = { submit() },
                    ),
                    modifier = Modifier.width(420.dp).focusRequester(passwordFocus),
                )
                if (captchaBitmap != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Image(
                        bitmap = captchaBitmap,
                        contentDescription = "Captcha",
                        modifier = Modifier.height(60.dp),
                    )
                    OutlinedTextField(
                        colors = tvTextFieldColors(),
                        value = captcha,
                        onValueChange = { captcha = it },
                        label = { Text(stringResource(R.string.auth_captcha_label)) },
                        singleLine = true,
                        enabled = !state.submitting,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { submit() }),
                        modifier = Modifier.width(420.dp).focusRequester(captchaFocus),
                    )
                    TextButton(onClick = viewModel::refreshCaptcha) {
                        Text(stringResource(R.string.auth_refresh_captcha))
                    }
                }
                state.messageRes?.let {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        stringResource(it),
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center,
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))
                Button(onClick = { submit() }, enabled = !state.submitting) {
                    Text(
                        stringResource(
                            if (state.submitting) {
                                R.string.auth_signing_in
                            } else {
                                R.string.action_sign_in
                            },
                        ),
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(onClick = {
                    onNavigateBack()
                }) { Text(stringResource(R.string.action_cancel)) }
            }

            AuthUiState.Idle -> {
                Text(
                    text = stringResource(R.string.auth_title),
                    style = MaterialTheme.typography.headlineMedium,
                )
                Spacer(modifier = Modifier.height(32.dp))
                Button(onClick = { viewModel.startPhoneLoginLan() }) {
                    Text(stringResource(R.string.auth_by_phone_wifi))
                }
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedButton(onClick = { viewModel.startCredentialsLogin() }) {
                    Text(stringResource(R.string.auth_enter_credentials_on_tv))
                }
            }
        }
    }
}
