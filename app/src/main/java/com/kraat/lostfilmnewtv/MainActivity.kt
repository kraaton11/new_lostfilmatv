package com.kraat.lostfilmnewtv

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.KeyEvent
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.tv.material3.Button
import com.kraat.lostfilmnewtv.data.mirror.LostFilmBaseUrl
import com.kraat.lostfilmnewtv.navigation.AppLaunchTarget
import com.kraat.lostfilmnewtv.navigation.AppNavGraph
import com.kraat.lostfilmnewtv.playback.ViewingList
import com.kraat.lostfilmnewtv.playback.ViewingProgress
import com.kraat.lostfilmnewtv.tvchannel.HomeChannelBackgroundScheduler
import com.kraat.lostfilmnewtv.ui.components.LocalLostFilmBaseUrl
import com.kraat.lostfilmnewtv.ui.components.LocalProgressActions
import com.kraat.lostfilmnewtv.ui.components.LocalViewing
import com.kraat.lostfilmnewtv.ui.home.HomeHints
import com.kraat.lostfilmnewtv.ui.home.LocalHomeHints
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTheme
import com.kraat.lostfilmnewtv.ui.theme.ThemeController
import com.kraat.lostfilmnewtv.updates.AppUpdateBackgroundScheduler
import dagger.Lazy
import dagger.hilt.android.AndroidEntryPoint
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject lateinit var homeChannelBackgroundScheduler: HomeChannelBackgroundScheduler

    @Inject lateinit var appUpdateBackgroundScheduler: AppUpdateBackgroundScheduler

    @Inject internal lateinit var homeHints: HomeHints

    @Inject lateinit var themeController: Lazy<ThemeController>

    @Inject internal lateinit var viewing: ViewingProgress

    @Inject lateinit var lostFilmMirror: LostFilmBaseUrl

    private var pendingDetailsUrl by mutableStateOf<String?>(null)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        AppLaunchTarget.parseDetailsUrl(intent)?.let { pendingDetailsUrl = it }
    }

    private var hasResumedOnce = false

    @Suppress("TooGenericExceptionCaught") // Report initialization failures at the UI boundary.
    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(R.style.Theme_LostFilmNewTv)
        super.onCreate(savedInstanceState)
        window.interceptKeyEvents(::handleBackHold)
        hideLauncherBars()
        if (savedInstanceState == null) pendingDetailsUrl = AppLaunchTarget.parseDetailsUrl(intent)
        setContent {
            var attempt by remember { mutableIntStateOf(0) }
            val startup by produceState<StartupState>(StartupState.Loading, attempt) {
                value = StartupState.Loading
                value = try {
                    (application as? LostFilmApplication)?.awaitSettings(retry = attempt > 0)
                    val controller = themeController.get()
                    controller.awaitInitialRead()
                    StartupState.Ready(controller)
                } catch (failure: CancellationException) {
                    throw failure
                } catch (failure: IOException) {
                    Log.e("MainActivity", "Could not initialize settings", failure)
                    StartupState.Failed
                } catch (failure: IllegalStateException) {
                    Log.e("MainActivity", "Could not initialize settings", failure)
                    StartupState.Failed
                }
            }
            when (val state = startup) {
                StartupState.Loading -> startupScreen()
                StartupState.Failed -> startupScreen(onRetry = { attempt++ })
                is StartupState.Ready -> {
                    val theme by state.controller.theme.collectAsStateWithLifecycle()
                    val baseUrl by lostFilmMirror.url.collectAsStateWithLifecycle()
                    val entries by viewing.entries.collectAsStateWithLifecycle(ViewingList())
                    CompositionLocalProvider(
                        LocalViewing provides entries,
                        LocalProgressActions provides viewing,
                        LocalLostFilmBaseUrl provides baseUrl,
                        LocalHomeHints provides homeHints,
                    ) {
                        LostFilmTheme(theme) {
                            LostFilmApp(pendingDetailsUrl) { pendingDetailsUrl = null }
                        }
                    }
                }
            }
        }
    }

    private sealed interface StartupState {
        data object Loading : StartupState
        data object Failed : StartupState
        data class Ready(val controller: ThemeController) : StartupState
    }

    @Composable
    private fun startupScreen(onRetry: (() -> Unit)? = null) {
        if (onRetry == null) {
            Image(
                painter = painterResource(R.drawable.launch_wordmark),
                contentDescription = null,
                modifier = Modifier.fillMaxSize()
                    .background(colorResource(R.color.launch_background)),
                contentScale = ContentScale.None,
            )
            return
        }
        LostFilmTheme {
            Surface(Modifier.fillMaxSize()) {
                Box(Modifier.padding(32.dp), contentAlignment = Alignment.Center) {
                    val retryFocus = remember { FocusRequester() }
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Text(stringResource(R.string.startup_settings_error))
                        Button(
                            onClick = onRetry,
                            modifier = Modifier.focusRequester(retryFocus),
                        ) {
                            androidx.tv.material3.Text(
                                stringResource(R.string.startup_settings_retry),
                            )
                        }
                    }
                    LaunchedEffect(retryFocus) { retryFocus.requestFocus() }
                }
            }
        }
    }

    @Suppress("TooGenericExceptionCaught") // Background refresh depends on initialized settings.
    override fun onResume() {
        super.onResume()
        if (hasResumedOnce) {
            lifecycleScope.launch {
                try {
                    (application as? LostFilmApplication)?.awaitSettings()
                } catch (failure: CancellationException) {
                    throw failure
                } catch (failure: IOException) {
                    Log.e("MainActivity", "Could not load settings for background refresh", failure)
                    return@launch
                } catch (failure: IllegalStateException) {
                    Log.e("MainActivity", "Could not load settings for background refresh", failure)
                    return@launch
                }
                homeChannelBackgroundScheduler.requestImmediateRefresh()
                appUpdateBackgroundScheduler.requestImmediateRefresh()
            }
        } else {
            hasResumedOnce = true
        }
    }

    // Long-press Back-to-exit is a TV-remote behaviour, not gesture navigation:
    // predictive-back callbacks cannot observe long-presses, so keep the key interception
    // and silence the lint check that recommends migrating gesture handling to callbacks.
    @SuppressLint("GestureBackNavigation")
    @Suppress("ReturnCount")
    internal fun handleBackHold(event: KeyEvent): Boolean {
        if (event.keyCode != KeyEvent.KEYCODE_BACK) return false
        if (isFinishing) return true
        if (event.action != KeyEvent.ACTION_DOWN ||
            !event.isLongPress ||
            event.isCanceled
        ) {
            return false
        }
        finish()
        return true
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideLauncherBars()
    }

    private fun hideLauncherBars() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        @Suppress("DEPRECATION")
        run {
            window.decorView.systemUiVisibility = FULLSCREEN_FLAGS
        }
        WindowInsetsControllerCompat(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    private companion object {
        @Suppress("DEPRECATION")
        const val FULLSCREEN_FLAGS =
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
    }
}

@Composable
fun LostFilmApp(initialDetailsUrl: String? = null, onOpened: () -> Unit = {}) {
    AppNavGraph(initialDetailsUrl, onOpened)
}
