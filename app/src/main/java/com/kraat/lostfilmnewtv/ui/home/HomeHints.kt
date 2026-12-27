package com.kraat.lostfilmnewtv.ui.home

import android.content.Context
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.sp
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.ui.theme.HomeTextSecondary
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.delay

internal enum class HomeHint {
    Menu,
    Sections,
    Back,
    Filter,
    Sort,
    Favorites,
    Status,
    Exit,
}

@Singleton
internal class HomeHints @Inject constructor(@ApplicationContext context: Context) {
    private val prefs = context.getSharedPreferences("ui_hints", Context.MODE_PRIVATE)
    var enabled by mutableStateOf(prefs.getBoolean("enabled", true))
        private set

    fun toggle() {
        enabled = !enabled
        prefs.edit().putBoolean("enabled", enabled).apply()
    }
}

internal val LocalHomeHints = staticCompositionLocalOf<HomeHints?> { null }

@Composable
internal fun rememberHomeHints(): HomeHints {
    val context = LocalContext.current.applicationContext
    return LocalHomeHints.current ?: remember(context) { HomeHints(context) }
}

internal fun availableHints(mode: HomeFeedMode, seriesView: Boolean, canSwitch: Boolean) =
    buildList {
        add(HomeHint.Menu)
        if (canSwitch) add(HomeHint.Sections)
        add(HomeHint.Back)
        when (mode) {
            HomeFeedMode.AllNew -> add(HomeHint.Filter)
            HomeFeedMode.Movies -> add(HomeHint.Sort)
            HomeFeedMode.Series -> {
                add(HomeHint.Status)
                add(HomeHint.Sort)
            }
            HomeFeedMode.Favorites -> {
                add(HomeHint.Favorites)
                add(if (seriesView) HomeHint.Sort else HomeHint.Filter)
            }
        }
        add(HomeHint.Exit)
    }

@Composable
internal fun HomeHintLine(
    hints: HomeHints,
    mode: HomeFeedMode,
    seriesView: Boolean,
    canSwitch: Boolean,
    modifier: Modifier = Modifier,
    inMenu: Boolean = false,
    hasCards: Boolean = true,
    continuing: Boolean = false,
    grouped: Boolean = true,
) {
    if (!hints.enabled) return
    val options = when {
        continuing && inMenu -> listOf(
            R.string.resume_hint_to_cards,
            R.string.resume_hint_settings,
        )
        continuing -> listOfNotNull(
            R.string.resume_hint_open,
            R.string.resume_remove,
            R.string.resume_hint_latest.takeIf { grouped },
            R.string.resume_hint_rewind,
        )
        inMenu -> buildList {
            if (hasCards) add(R.string.home_hint_to_cards)
            add(R.string.home_hint_menu_navigation)
            add(R.string.home_hint_exit)
        }
        else -> availableHints(mode, seriesView, canSwitch).map { it.label(mode, seriesView) }
    }
    var index by remember(options) { mutableIntStateOf(0) }
    LaunchedEffect(options) {
        while (options.size > 1) {
            delay(10_000)
            index = (index + 1) % options.size
        }
    }
    HintLine(stringResource(options[index]), modifier)
}

@Composable
internal fun HintLine(label: String, modifier: Modifier = Modifier) {
    key(label) {
        Text(
            text = stringResource(R.string.home_hint_message, label),
            modifier = modifier.clipToBounds().loopingTitle(),
            color = HomeTextSecondary.copy(alpha = 0.62f),
            fontSize = 13.sp,
            maxLines = 1,
        )
    }
}

private fun HomeHint.label(mode: HomeFeedMode, seriesView: Boolean): Int = when (this) {
    HomeHint.Menu -> menuHint(mode, seriesView)
    HomeHint.Sections -> R.string.home_hint_sections
    HomeHint.Back -> R.string.home_hint_back
    HomeHint.Filter -> R.string.home_hint_colors_filter
    HomeHint.Sort -> R.string.home_hint_colors_sort
    HomeHint.Favorites -> R.string.home_hint_favorites
    HomeHint.Status -> R.string.home_hint_status
    HomeHint.Exit -> R.string.home_hint_exit
}

private fun menuHint(mode: HomeFeedMode, seriesView: Boolean): Int = when (mode) {
    HomeFeedMode.AllNew -> R.string.home_hint_filter
    HomeFeedMode.Series -> R.string.home_hint_sort_status
    HomeFeedMode.Movies -> R.string.home_hint_sort
    HomeFeedMode.Favorites -> if (seriesView) {
        R.string.home_hint_sort_view
    } else {
        R.string.home_hint_filter_view
    }
}
