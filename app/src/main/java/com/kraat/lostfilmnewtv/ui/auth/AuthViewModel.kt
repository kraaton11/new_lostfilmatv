package com.kraat.lostfilmnewtv.ui.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.data.auth.AuthRepositoryContract
import com.kraat.lostfilmnewtv.data.auth.PasswordLoginResult
import com.kraat.lostfilmnewtv.data.auth.PhoneLoginServer
import com.kraat.lostfilmnewtv.di.IoDispatcher
import com.kraat.lostfilmnewtv.tvchannel.AndroidChannelLogger
import com.kraat.lostfilmnewtv.tvchannel.ChannelLogger
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

@HiltViewModel
class AuthViewModel @Inject constructor(
    private val authRepository: AuthRepositoryContract,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val logger: ChannelLogger = AndroidChannelLogger(),
) : ViewModel() {

    private val stateStore = AuthStateStore()
    val uiState: StateFlow<AuthUiState> = stateStore.uiState
    private var authJob: Job? = null
    private var lastMode = Mode.LAN

    private enum class Mode { LAN, CREDENTIALS }

    private class AuthStateStore {
        private val lock = Any()
        private var generation = 0L
        private val state = MutableStateFlow<AuthUiState>(AuthUiState.Checking)
        val uiState: StateFlow<AuthUiState> = state.asStateFlow()

        val value: AuthUiState get() = state.value

        fun snapshot(): AuthStateSnapshot = synchronized(lock) {
            AuthStateSnapshot(state.value, generation)
        }

        fun currentGeneration(): Long = synchronized(lock) { generation }

        fun nextGeneration(): Long = synchronized(lock) { ++generation }

        fun nextGenerationIfNotAuthenticated(): Long? = synchronized(lock) {
            if (state.value == AuthUiState.Authenticated) return@synchronized null
            ++generation
        }

        fun applyObservedAuth(isAuthenticated: Boolean) = synchronized(lock) {
            if (isAuthenticated) {
                generation++
                state.value = AuthUiState.Authenticated
            } else if (state.value is AuthUiState.Checking ||
                state.value is AuthUiState.Authenticated ||
                state.value is AuthUiState.Idle
            ) {
                state.value = AuthUiState.Idle
            }
        }

        fun updateStateIfCurrent(generation: Long, newState: AuthUiState): Boolean =
            synchronized(lock) {
                if (generation != this.generation) return@synchronized false
                state.value = newState
                true
            }

        fun updateStateIfCurrent(
            generation: Long,
            expected: AuthUiState,
            newState: AuthUiState,
        ): Boolean = synchronized(lock) {
            if (generation != this.generation || state.value != expected) {
                return@synchronized false
            }
            state.value = newState
            true
        }
    }

    init {
        observeAuthState()
    }

    private fun observeAuthState() {
        viewModelScope.launch(ioDispatcher) {
            authRepository.observeAuthState().collect { authState ->
                stateStore.applyObservedAuth(authState.isAuthenticated)
            }
        }
    }

    /** Вход логином и паролем прямо в приложении (без телефона и сервера). */
    fun startCredentialsLogin() {
        lastMode = Mode.CREDENTIALS
        val generation = stateStore.nextGenerationIfNotAuthenticated() ?: return
        authJob?.cancel()
        authJob = viewModelScope.launch(ioDispatcher) {
            try {
                currentCoroutineContext().ensureActive()
                authRepository.stopPhoneLoginSafely(logger)
                currentCoroutineContext().ensureActive()
                authRepository.beginPasswordLogin()
                currentCoroutineContext().ensureActive()
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                logger.e(TAG, "Cannot open password login", e)
                stateStore.updateStateIfCurrent(
                    generation,
                    AuthUiState.RecoverableError(R.string.auth_error_generic),
                )
                return@launch
            } catch (e: RuntimeException) {
                logger.e(TAG, "Cannot open password login", e)
                stateStore.updateStateIfCurrent(
                    generation,
                    AuthUiState.RecoverableError(R.string.auth_error_generic),
                )
                return@launch
            }
            stateStore.updateStateIfCurrent(generation, AuthUiState.EnterCredentials())
        }
    }

    fun submitCredentials(email: String, password: String, captcha: String?) {
        val generation = stateStore.currentGeneration()
        val current = stateStore.value as? AuthUiState.EnterCredentials ?: return
        if (current.submitting) return
        if (email.isBlank() || password.isEmpty()) {
            stateStore.updateStateIfCurrent(
                generation,
                current,
                current.copy(messageRes = R.string.auth_error_enter_credentials),
            )
            return
        }
        val submissionGeneration = stateStore.nextGenerationIfNotAuthenticated() ?: return
        authJob?.cancel()
        authJob = viewModelScope.launch(ioDispatcher) {
            if (!stateStore.updateStateIfCurrent(
                    submissionGeneration,
                    current.copy(submitting = true, messageRes = null),
                )
            ) {
                return@launch
            }
            val newState = try {
                when (
                    authRepository.loginWithPassword(
                        email.trim(),
                        password,
                        captcha?.trim()?.ifBlank {
                            null
                        },
                    )
                ) {
                    PasswordLoginResult.Authenticated -> AuthUiState.Authenticated
                    PasswordLoginResult.NeedCaptcha -> AuthUiState.EnterCredentials(
                        captchaImage = loadCaptchaOrNull(),
                        messageRes = R.string.auth_error_enter_captcha,
                    )
                    PasswordLoginResult.WrongCaptcha -> AuthUiState.EnterCredentials(
                        captchaImage = loadCaptchaOrNull(),
                        messageRes = R.string.auth_error_invalid_captcha,
                    )
                    PasswordLoginResult.InvalidCredentials -> AuthUiState.EnterCredentials(
                        captchaImage = if (current.captchaImage !=
                            null
                        ) {
                            loadCaptchaOrNull()
                        } else {
                            null
                        },
                        messageRes = R.string.auth_error_invalid_credentials,
                    )
                    PasswordLoginResult.VerificationFailed ->
                        current.copy(
                            submitting = false,
                            messageRes = R.string.auth_error_verification_failed,
                        )
                    PasswordLoginResult.NetworkError ->
                        current.copy(
                            submitting = false,
                            messageRes = R.string.auth_error_network,
                        )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                logger.e(TAG, "Password login failed", e)
                current.copy(submitting = false, messageRes = R.string.auth_error_generic)
            } catch (e: RuntimeException) {
                logger.e(TAG, "Password login failed", e)
                current.copy(submitting = false, messageRes = R.string.auth_error_generic)
            }
            stateStore.updateStateIfCurrent(submissionGeneration, newState)
        }
    }

    fun refreshCaptcha() {
        val snapshot = stateStore.snapshot()
        val current = snapshot.state as? AuthUiState.EnterCredentials ?: return
        viewModelScope.launch(ioDispatcher) {
            val image = loadCaptchaOrNull() ?: return@launch
            stateStore.updateStateIfCurrent(
                snapshot.generation,
                current,
                current.copy(captchaImage = image),
            )
        }
    }

    private suspend fun loadCaptchaOrNull(): ByteArray? = try {
        authRepository.loadCaptcha()
    } catch (e: CancellationException) {
        throw e
    } catch (_: IOException) {
        null
    } catch (_: RuntimeException) {
        null
    }

    /** Вход с телефона по домашней сети: ТВ показывает QR с локальным адресом, сервер не нужен. */
    fun startPhoneLoginLan() {
        lastMode = Mode.LAN
        val generation = stateStore.nextGenerationIfNotAuthenticated() ?: return
        authJob?.cancel()
        authJob = viewModelScope.launch(ioDispatcher) {
            if (!stateStore.updateStateIfCurrent(generation, AuthUiState.CreatingCode)) {
                return@launch
            }
            val result = try {
                val url = authRepository.startPhoneLogin()
                AuthUiState.WaitingForPhoneLan(url)
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                logger.e(TAG, "Cannot start LAN login", e)
                AuthUiState.RecoverableError(
                    R.string.auth_error_no_lan,
                )
            } catch (e: RuntimeException) {
                logger.e(TAG, "Cannot start LAN login", e)
                AuthUiState.RecoverableError(R.string.auth_error_phone_login_failed)
            }
            if (!stateStore.updateStateIfCurrent(generation, AuthUiState.CreatingCode, result)) {
                return@launch
            }
            val waiting = result as? AuthUiState.WaitingForPhoneLan ?: return@launch
            delay(PhoneLoginServer.LOGIN_TTL_MS)
            stateStore.updateStateIfCurrent(
                generation,
                waiting,
                AuthUiState.Expired(R.string.auth_link_expired),
            )
        }
    }

    fun retryAuth() {
        when (lastMode) {
            Mode.LAN -> startPhoneLoginLan()
            Mode.CREDENTIALS -> startCredentialsLogin()
        }
    }

    fun leaveAuthScreen() {
        if (stateStore.value != AuthUiState.Authenticated) cancelAuth()
    }

    fun cancelAuth() {
        val generation = stateStore.nextGenerationIfNotAuthenticated() ?: return
        authJob?.cancel()
        authJob = viewModelScope.launch(ioDispatcher) {
            currentCoroutineContext().ensureActive()
            authRepository.stopPhoneLoginSafely(logger)
            currentCoroutineContext().ensureActive()
            stateStore.updateStateIfCurrent(generation, AuthUiState.Idle)
        }
    }

    fun logout() {
        authJob?.cancel()
        val generation = stateStore.nextGeneration()
        authJob = viewModelScope.launch(ioDispatcher) {
            try {
                currentCoroutineContext().ensureActive()
                authRepository.stopPhoneLoginSafely(logger)
                currentCoroutineContext().ensureActive()
                authRepository.logout()
                currentCoroutineContext().ensureActive()
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                logger.e(TAG, "Logout failed", e)
                return@launch
            } catch (e: RuntimeException) {
                logger.e(TAG, "Logout failed", e)
                return@launch
            }
            stateStore.updateStateIfCurrent(generation, AuthUiState.Idle)
        }
    }
}

private data class AuthStateSnapshot(val state: AuthUiState, val generation: Long)

private const val TAG = "AuthViewModel"

@Suppress("TooGenericExceptionCaught")
private suspend fun AuthRepositoryContract.stopPhoneLoginSafely(logger: ChannelLogger) {
    try {
        stopPhoneLogin()
    } catch (e: CancellationException) {
        throw e
    } catch (e: IOException) {
        logger.e(TAG, "Cannot stop phone login", e)
    } catch (e: RuntimeException) {
        logger.e(TAG, "Cannot stop phone login", e)
    }
}
