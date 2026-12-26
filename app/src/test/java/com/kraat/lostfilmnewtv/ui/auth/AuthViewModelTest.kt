package com.kraat.lostfilmnewtv.ui.auth

import com.kraat.lostfilmnewtv.data.auth.AuthRepositoryContract
import com.kraat.lostfilmnewtv.data.auth.PasswordLoginResult
import com.kraat.lostfilmnewtv.data.auth.PhoneLoginServer
import com.kraat.lostfilmnewtv.data.model.AuthState
import com.kraat.lostfilmnewtv.tvchannel.NoOpChannelLogger
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AuthViewModelTest {
    @Test
    fun initialState_waitsForFirstSessionCheck() = runTest {
        val repository = FakeAuthRepository()
        val viewModel = AuthViewModel(
            repository,
            StandardTestDispatcher(testScheduler),
            NoOpChannelLogger(),
        )

        assertEquals(AuthUiState.Checking, viewModel.uiState.value)
        runCurrent()
        assertEquals(AuthUiState.Idle, viewModel.uiState.value)
    }

    @Test
    fun phoneLogin_showsLocalUrlThenOffersNewCodeAfterExpiry() = runTest {
        val repository = FakeAuthRepository()
        val viewModel =
            AuthViewModel(repository, StandardTestDispatcher(testScheduler), NoOpChannelLogger())

        viewModel.startPhoneLoginLan()
        runCurrent()
        assertEquals(AuthUiState.WaitingForPhoneLan(repository.url), viewModel.uiState.value)

        advanceTimeBy(PhoneLoginServer.LOGIN_TTL_MS)
        runCurrent()
        assertTrue(viewModel.uiState.value is AuthUiState.Expired)

        viewModel.retryAuth()
        runCurrent()
        assertEquals(AuthUiState.WaitingForPhoneLan(repository.url), viewModel.uiState.value)
        assertEquals(2, repository.starts)
    }

    @Test
    fun closingScreen_stopsLocalListener() = runTest {
        val repository = FakeAuthRepository()
        val viewModel =
            AuthViewModel(repository, StandardTestDispatcher(testScheduler), NoOpChannelLogger())

        viewModel.startPhoneLoginLan()
        runCurrent()
        viewModel.leaveAuthScreen()
        runCurrent()

        assertEquals(AuthUiState.Idle, viewModel.uiState.value)
        assertEquals(1, repository.stops)
    }

    @Test
    fun startingCredentialsRightAfterCancel_isNotResetToIdleByPendingCancel() = runTest {
        val repository = FakeAuthRepository(firstStopDelayMillis = 1_000)
        val viewModel =
            AuthViewModel(repository, StandardTestDispatcher(testScheduler), NoOpChannelLogger())
        viewModel.startPhoneLoginLan()
        runCurrent()

        viewModel.cancelAuth()
        runCurrent()
        viewModel.startCredentialsLogin()
        runCurrent()

        advanceTimeBy(1_000)
        runCurrent()

        assertEquals(AuthUiState.EnterCredentials(), viewModel.uiState.value)
    }

    @Test
    fun cancelAuth_completedSession_isNotResetToIdleByPendingCancel() = runTest {
        val repository = FakeAuthRepository(firstStopDelayMillis = 1_000)
        val viewModel =
            AuthViewModel(repository, StandardTestDispatcher(testScheduler), NoOpChannelLogger())
        viewModel.startPhoneLoginLan()
        runCurrent()

        viewModel.cancelAuth()
        runCurrent()
        repository.authState.value = AuthState(isAuthenticated = true)
        runCurrent()

        advanceTimeBy(1_000)
        runCurrent()

        assertEquals(AuthUiState.Authenticated, viewModel.uiState.value)
    }

    @Test
    fun staleCredentialsStart_cannotOverwriteNewerPhoneLogin() = runTest {
        val gate = CompletableDeferred<Unit>()
        val repository = FakeAuthRepository().apply { beginPasswordGate = gate }
        val viewModel =
            AuthViewModel(repository, StandardTestDispatcher(testScheduler), NoOpChannelLogger())

        viewModel.startCredentialsLogin()
        runCurrent()
        viewModel.startPhoneLoginLan()
        runCurrent()
        assertEquals(AuthUiState.WaitingForPhoneLan(repository.url), viewModel.uiState.value)

        gate.complete(Unit)
        runCurrent()

        assertEquals(AuthUiState.WaitingForPhoneLan(repository.url), viewModel.uiState.value)
    }

    @Test
    fun cancelledCredentialsSetup_doesNotBeginPasswordLogin() = runTest {
        var viewModel: AuthViewModel? = null
        var triggered = false
        val repository = FakeAuthRepository(
            onStop = {
                if (!triggered) {
                    triggered = true
                    viewModel?.startPhoneLoginLan()
                }
            },
        )
        viewModel =
            AuthViewModel(repository, StandardTestDispatcher(testScheduler), NoOpChannelLogger())

        viewModel.startCredentialsLogin()
        runCurrent()

        assertEquals(AuthUiState.WaitingForPhoneLan(repository.url), viewModel.uiState.value)
        assertEquals(0, repository.begins)
    }

    @Test
    fun startCredentials_stopFailureStillOpensCredentialsForm() = runTest {
        val repository = FakeAuthRepository(failStop = true)
        val viewModel =
            AuthViewModel(repository, StandardTestDispatcher(testScheduler), NoOpChannelLogger())

        viewModel.startCredentialsLogin()
        runCurrent()

        assertEquals(AuthUiState.EnterCredentials(), viewModel.uiState.value)
        assertEquals(1, repository.begins)
    }

    @Test
    fun cancelAuth_stopFailureStillReturnsToIdle() = runTest {
        val repository = FakeAuthRepository(failStop = true)
        val viewModel =
            AuthViewModel(repository, StandardTestDispatcher(testScheduler), NoOpChannelLogger())
        viewModel.startPhoneLoginLan()
        runCurrent()

        viewModel.cancelAuth()
        runCurrent()

        assertEquals(AuthUiState.Idle, viewModel.uiState.value)
    }

    @Test
    fun logout_stopFailureStillLogsOut() = runTest {
        val repository = FakeAuthRepository(failStop = true)
        val viewModel =
            AuthViewModel(repository, StandardTestDispatcher(testScheduler), NoOpChannelLogger())
        repository.authState.value = AuthState(isAuthenticated = true)
        runCurrent()

        viewModel.logout()
        runCurrent()

        assertEquals(1, repository.logouts)
        assertEquals(AuthUiState.Idle, viewModel.uiState.value)
    }

    @Test
    fun observedAuthenticationDuringCredentialsSetup_keepsAuthenticated() = runTest {
        val gate = CompletableDeferred<Unit>()
        val repository = FakeAuthRepository().apply { beginPasswordGate = gate }
        val viewModel =
            AuthViewModel(repository, StandardTestDispatcher(testScheduler), NoOpChannelLogger())
        viewModel.startCredentialsLogin()
        runCurrent()

        repository.authState.value = AuthState(isAuthenticated = true)
        runCurrent()
        gate.complete(Unit)
        runCurrent()

        assertEquals(AuthUiState.Authenticated, viewModel.uiState.value)
    }

    @Test
    fun observedAuthenticationDuringPhoneLoginStart_keepsAuthenticated() = runTest {
        val gate = CompletableDeferred<Unit>()
        val repository = FakeAuthRepository().apply { startGate = gate }
        val viewModel =
            AuthViewModel(repository, StandardTestDispatcher(testScheduler), NoOpChannelLogger())
        viewModel.startPhoneLoginLan()
        runCurrent()
        assertEquals(AuthUiState.CreatingCode, viewModel.uiState.value)

        repository.authState.value = AuthState(isAuthenticated = true)
        runCurrent()
        gate.complete(Unit)
        runCurrent()

        assertEquals(AuthUiState.Authenticated, viewModel.uiState.value)
    }

    @Test
    fun observedAuthenticationDuringSubmitCredentials_keepsAuthenticated() = runTest {
        val gate = CompletableDeferred<Unit>()
        val repository = FakeAuthRepository().apply { loginGate = gate }
        val viewModel =
            AuthViewModel(repository, StandardTestDispatcher(testScheduler), NoOpChannelLogger())
        viewModel.startCredentialsLogin()
        runCurrent()
        viewModel.submitCredentials("user@example.com", "secret", null)
        runCurrent()

        repository.authState.value = AuthState(isAuthenticated = true)
        runCurrent()
        gate.complete(Unit)
        runCurrent()

        assertEquals(AuthUiState.Authenticated, viewModel.uiState.value)
    }

    @Test
    fun blankCredentialsValidation_doesNotOverwriteObservedAuthentication() = runTest {
        val repository = FakeAuthRepository()
        val viewModel =
            AuthViewModel(repository, StandardTestDispatcher(testScheduler), NoOpChannelLogger())
        viewModel.startCredentialsLogin()
        runCurrent()
        assertEquals(AuthUiState.EnterCredentials(), viewModel.uiState.value)

        var armed = true
        installStateReadHook(viewModel) { store ->
            if (armed) {
                armed = false
                applyObservedAuth(store, true)
            }
        }

        viewModel.submitCredentials(email = "", password = "", captcha = null)

        assertEquals(AuthUiState.Authenticated, viewModel.uiState.value)
    }

    @Test
    fun refreshCaptcha_afterAuthCycle_doesNotOverwriteFreshCredentialsState() = runTest {
        val captchaGate = CompletableDeferred<ByteArray>()
        val repository = FakeAuthRepository().apply { this.captchaGate = captchaGate }
        val viewModel =
            AuthViewModel(repository, StandardTestDispatcher(testScheduler), NoOpChannelLogger())
        viewModel.startCredentialsLogin()
        runCurrent()
        assertEquals(AuthUiState.EnterCredentials(), viewModel.uiState.value)

        viewModel.refreshCaptcha()
        runCurrent()
        repository.authState.value = AuthState(isAuthenticated = true)
        runCurrent()
        repository.authState.value = AuthState()
        runCurrent()
        viewModel.startCredentialsLogin()
        runCurrent()

        captchaGate.complete(byteArrayOf(1, 2, 3))
        runCurrent()

        assertEquals(AuthUiState.EnterCredentials(), viewModel.uiState.value)
    }

    @Test
    fun startPhoneLoginLan_afterObservedAuthentication_keepsAuthenticated() = runTest {
        val repository = FakeAuthRepository()
        val viewModel =
            AuthViewModel(repository, StandardTestDispatcher(testScheduler), NoOpChannelLogger())
        repository.authState.value = AuthState(isAuthenticated = true)
        runCurrent()
        assertEquals(AuthUiState.Authenticated, viewModel.uiState.value)

        viewModel.startPhoneLoginLan()
        runCurrent()

        assertEquals(AuthUiState.Authenticated, viewModel.uiState.value)
        assertEquals(0, repository.starts)
    }

    @Test
    fun startCredentialsLogin_afterObservedAuthentication_keepsAuthenticated() = runTest {
        val repository = FakeAuthRepository()
        val viewModel =
            AuthViewModel(repository, StandardTestDispatcher(testScheduler), NoOpChannelLogger())
        repository.authState.value = AuthState(isAuthenticated = true)
        runCurrent()
        assertEquals(AuthUiState.Authenticated, viewModel.uiState.value)

        viewModel.startCredentialsLogin()
        runCurrent()

        assertEquals(AuthUiState.Authenticated, viewModel.uiState.value)
        assertEquals(0, repository.stops)
        assertEquals(0, repository.begins)
    }

    @Test
    fun cancelAuth_afterObservedAuthentication_keepsAuthenticated() = runTest {
        val repository = FakeAuthRepository()
        val viewModel =
            AuthViewModel(repository, StandardTestDispatcher(testScheduler), NoOpChannelLogger())
        repository.authState.value = AuthState(isAuthenticated = true)
        runCurrent()
        assertEquals(AuthUiState.Authenticated, viewModel.uiState.value)

        viewModel.cancelAuth()
        runCurrent()

        assertEquals(AuthUiState.Authenticated, viewModel.uiState.value)
        assertEquals(0, repository.stops)
    }

    @Test
    fun noLan_showsRecoverableError() = runTest {
        val repository = FakeAuthRepository(hasLan = false)
        val viewModel =
            AuthViewModel(repository, StandardTestDispatcher(testScheduler), NoOpChannelLogger())

        viewModel.startPhoneLoginLan()
        runCurrent()

        assertTrue(viewModel.uiState.value is AuthUiState.RecoverableError)
    }

    @Test
    fun observedSessionCompletesLoginAndExpiryReturnsToIdle() = runTest {
        val repository = FakeAuthRepository()
        val viewModel =
            AuthViewModel(repository, StandardTestDispatcher(testScheduler), NoOpChannelLogger())
        viewModel.startPhoneLoginLan()
        runCurrent()

        repository.authState.value = AuthState(isAuthenticated = true)
        runCurrent()
        assertEquals(AuthUiState.Authenticated, viewModel.uiState.value)

        repository.authState.value = AuthState()
        runCurrent()
        assertEquals(AuthUiState.Idle, viewModel.uiState.value)
    }

    private class FakeAuthRepository(
        private val hasLan: Boolean = true,
        private var firstStopDelayMillis: Long? = null,
        private val failStop: Boolean = false,
        private val onStop: (() -> Unit)? = null,
    ) : AuthRepositoryContract {
        var beginPasswordGate: CompletableDeferred<Unit>? = null
        var captchaGate: CompletableDeferred<ByteArray>? = null
        var startGate: CompletableDeferred<Unit>? = null
        var loginGate: CompletableDeferred<Unit>? = null
        val authState = MutableStateFlow(AuthState())
        val url = "http://192.168.1.2:8765/?t=local"
        var starts = 0
        var stops = 0
        var begins = 0
        var logouts = 0

        override suspend fun getAuthState() = authState.value
        override fun observeAuthState() = authState

        override suspend fun startPhoneLogin(): String {
            if (!hasLan) throw IOException("No local address")
            starts++
            startGate?.await()
            return url
        }

        override suspend fun stopPhoneLogin() {
            onStop?.invoke()
            val delayMillis = firstStopDelayMillis
            firstStopDelayMillis = null
            if (delayMillis != null) delay(delayMillis)
            if (failStop) throw IOException("stop failed")
            stops++
        }

        override suspend fun beginPasswordLogin() {
            begins++
            val gate = beginPasswordGate ?: return
            withContext(NonCancellable) { gate.await() }
        }

        override suspend fun loadCaptcha(): ByteArray = captchaGate?.await() ?: byteArrayOf(1, 2, 3)

        override suspend fun loginWithPassword(
            email: String,
            password: String,
            captcha: String?,
        ): PasswordLoginResult {
            loginGate?.await()
            return PasswordLoginResult.NetworkError
        }

        override suspend fun logout() {
            logouts++
            authState.value = AuthState()
        }
    }
}

private fun installStateReadHook(viewModel: AuthViewModel, onRead: (Any) -> Unit) {
    val storeField = AuthViewModel::class.java.getDeclaredField("stateStore")
    storeField.isAccessible = true
    val store = storeField.get(viewModel)!!
    val stateField = store.javaClass.getDeclaredField("state")
    stateField.isAccessible = true
    val delegate = stateField.get(store) as MutableStateFlow<AuthUiState>
    stateField.set(store, HookedStateFlow(delegate) { onRead(store) })
}

private fun applyObservedAuth(store: Any, isAuthenticated: Boolean) {
    val method = store.javaClass.getDeclaredMethod(
        "applyObservedAuth",
        java.lang.Boolean.TYPE,
    )
    method.isAccessible = true
    method.invoke(store, isAuthenticated)
}

private class HookedStateFlow<T>(
    private val delegate: MutableStateFlow<T>,
    private val onRead: () -> Unit,
) : MutableStateFlow<T> by delegate {
    override var value: T
        get() {
            val current = delegate.value
            onRead()
            return current
        }
        set(value) {
            delegate.value = value
        }
}
