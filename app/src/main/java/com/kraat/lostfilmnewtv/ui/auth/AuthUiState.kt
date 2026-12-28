package com.kraat.lostfilmnewtv.ui.auth

import androidx.annotation.StringRes

sealed interface AuthUiState {
    data object Checking : AuthUiState
    data object Idle : AuthUiState
    data object CreatingCode : AuthUiState
    data class EnterCredentials(
        val captchaImage: ByteArray? = null,
        @StringRes val messageRes: Int? = null,
        val submitting: Boolean = false,
    ) : AuthUiState
    data class WaitingForPhoneLan(val url: String) : AuthUiState
    data object Authenticated : AuthUiState
    sealed interface LoginError : AuthUiState {
        @get:StringRes val messageRes: Int
    }

    data class Expired(@StringRes override val messageRes: Int) : LoginError
    data class RecoverableError(@StringRes override val messageRes: Int) : LoginError
}
