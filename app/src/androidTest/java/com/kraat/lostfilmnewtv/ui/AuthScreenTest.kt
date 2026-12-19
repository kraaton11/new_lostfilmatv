package com.kraat.lostfilmnewtv.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.kraat.lostfilmnewtv.data.auth.AuthRepositoryContract
import com.kraat.lostfilmnewtv.data.model.AuthState
import com.kraat.lostfilmnewtv.ui.auth.AuthScreen
import com.kraat.lostfilmnewtv.ui.auth.AuthViewModel
import com.kraat.lostfilmnewtv.ui.theme.AppTheme
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTheme
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test

class AuthScreenTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun startSignIn_showsLocalQrCode() {
        setAuthContent(theme = AppTheme.PORCELAIN)

        composeRule.onNodeWithContentDescription("QR code for phone login")
            .assertIsDisplayed()
            .assertWidthIsAtLeast(320.dp)
        composeRule.onNodeWithText("Ожидаем подключения телефона").assertIsDisplayed()
        composeRule.onNodeWithText("по HTTP без шифрования", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Ссылка действует 10 минут").assertIsDisplayed()
        composeRule.onNodeWithText("Отмена").assertIsDisplayed()
    }

    @Test
    fun autoStartWithoutLan_offersRetry() {
        setAuthContent(theme = AppTheme.BLUE, hasLan = false)

        composeRule.onNodeWithText("Получить новый код").assertIsDisplayed()
        composeRule.onNodeWithText("Назад").assertIsDisplayed()
        composeRule.onNodeWithText("Ввести логин и пароль на ТВ").performClick()
        composeRule.onNodeWithText("Пароль").assertIsDisplayed()
    }

    private fun setAuthContent(
        theme: AppTheme,
        hasLan: Boolean = true,
    ) {
        val viewModel = AuthViewModel(FakeAuthRepository(hasLan), Dispatchers.Main.immediate)
        composeRule.setContent {
            LostFilmTheme(theme) {
                AuthScreen(
                    viewModel = viewModel,
                    onAuthComplete = {},
                    onNavigateBack = {},
                )
            }
        }
    }

    private class FakeAuthRepository(private val hasLan: Boolean) : AuthRepositoryContract {
        private val authState = MutableStateFlow(AuthState())

        override suspend fun getAuthState() = authState.value
        override fun observeAuthState() = authState
        override suspend fun logout() = Unit

        override suspend fun startPhoneLogin(): String {
            if (!hasLan) throw IOException("No local address")
            return "http://192.168.1.2:8765/?t=local"
        }
    }
}
