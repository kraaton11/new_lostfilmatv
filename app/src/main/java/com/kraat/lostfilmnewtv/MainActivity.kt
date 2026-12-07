package com.kraat.lostfilmnewtv

import com.kraat.lostfilmnewtv.data.parser.LostFilmBaseUrl
import androidx.compose.runtime.CompositionLocalProvider
import com.kraat.lostfilmnewtv.ui.components.LocalLostFilmBaseUrl
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.kraat.lostfilmnewtv.navigation.AppLaunchTarget
import com.kraat.lostfilmnewtv.navigation.AppNavGraph
import com.kraat.lostfilmnewtv.tvchannel.HomeChannelBackgroundScheduler
import com.kraat.lostfilmnewtv.updates.AppUpdateBackgroundScheduler
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTheme
import com.kraat.lostfilmnewtv.ui.theme.ThemeController
import dagger.Lazy
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject lateinit var homeChannelBackgroundScheduler: HomeChannelBackgroundScheduler
    @Inject lateinit var appUpdateBackgroundScheduler: AppUpdateBackgroundScheduler
    @Inject lateinit var themeController: Lazy<ThemeController>

    @Inject lateinit var lostFilmMirror: LostFilmBaseUrl

    private var hasResumedOnce = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.interceptKeyEvents(::handleBackHold)
        hideLauncherBars()
        val initialDetailsUrl = AppLaunchTarget.parseDetailsUrl(intent)
        lifecycleScope.launch {
            (application as? LostFilmApplication)?.awaitSettings()
            val controller = themeController.get()
            setContent {
                val theme by controller.theme.collectAsStateWithLifecycle()
                val baseUrl by lostFilmMirror.url.collectAsStateWithLifecycle()
                CompositionLocalProvider(LocalLostFilmBaseUrl provides baseUrl) {
                    LostFilmTheme(theme) {
                        LostFilmApp(initialDetailsUrl = initialDetailsUrl)
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (hasResumedOnce) {
            lifecycleScope.launch {
                (application as? LostFilmApplication)?.awaitSettings()
                homeChannelBackgroundScheduler.requestImmediateRefresh()
                appUpdateBackgroundScheduler.requestImmediateRefresh()
            }
        } else {
            hasResumedOnce = true
        }
    }

    internal fun handleBackHold(event: KeyEvent): Boolean {
        if (event.keyCode != KeyEvent.KEYCODE_BACK) return false
        if (isFinishing) return true
        if (event.action != KeyEvent.ACTION_DOWN || !event.isLongPress || event.isCanceled) return false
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
fun LostFilmApp(initialDetailsUrl: String? = null) {
    AppNavGraph(initialDetailsUrl = initialDetailsUrl)
}
