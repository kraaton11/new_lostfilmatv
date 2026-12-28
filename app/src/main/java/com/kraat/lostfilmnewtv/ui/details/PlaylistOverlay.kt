package com.kraat.lostfilmnewtv.ui.details

import android.content.Context
import android.graphics.PixelFormat
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.data.model.SeriesGuideEpisode
import com.kraat.lostfilmnewtv.platform.torrserve.StreamProgress
import com.kraat.lostfilmnewtv.ui.theme.AppTheme
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

internal data class EpisodeLoading(
    val episode: SeriesGuideEpisode,
    val quality: String? = null,
    val posterUrl: String? = null,
    val connecting: Boolean = false,
    val percent: Int? = null,
    val stats: StreamProgress.Stats? = null,
    val waitingForTail: Boolean = false,
) {
    val stage: Int
        get() = when {
            !connecting -> R.string.playlist_torrent
            percent == null -> R.string.playlist_connecting
            else -> loadingStage(stats, percent, waitingForTail)
        }

    fun progress(event: StreamProgress): EpisodeLoading = when (event) {
        is StreamProgress.Buffer -> copy(percent = event.percent, waitingForTail = false)
        is StreamProgress.Stats -> copy(stats = event)
        StreamProgress.WaitingForTail -> copy(waitingForTail = true)
    }
}

internal class PlaylistLoading {
    val state = MutableStateFlow<EpisodeLoading?>(null)

    fun begin(episode: SeriesGuideEpisode) {
        state.value = EpisodeLoading(episode)
    }

    fun change(episode: SeriesGuideEpisode, transform: (EpisodeLoading) -> EpisodeLoading?) {
        // A late response from a skipped episode must not overwrite the new one.
        state.update { if (it?.episode == episode) transform(it) else it }
    }
}

internal class PlaylistOverlay(
    private val context: Context,
    private val theme: AppTheme,
    private val seriesTitle: String,
) {
    private val manager = context.getSystemService(WindowManager::class.java)
    private var window: LoadingWindow? = null

    fun render(state: EpisodeLoading?) {
        if (state == null || !Settings.canDrawOverlays(context)) return hide()
        val current = window
        if (current != null) {
            current.loading = state
            return
        }
        val params = WindowManager.LayoutParams(
            // Measure the panel against the display, not a repeatedly shrinking wrap-content window.
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.CENTER }
        val created = LoadingWindow(state)
        try {
            manager.addView(created.view, params)
            window = created
        } catch (_: WindowManager.BadTokenException) {
            created.dispose()
        } catch (_: SecurityException) {
            created.dispose()
        }
    }

    fun hide() {
        val current = window ?: return
        window = null
        manager.removeViewImmediate(current.view)
        current.dispose()
    }

    // The activity is stopped while ViMu is in front. Each overlay owns its own composition and clock.
    private inner class LoadingWindow(initial: EpisodeLoading) : SavedStateRegistryOwner {
        override val lifecycle = LifecycleRegistry(this)
        private val controller = SavedStateRegistryController.create(this)
        override val savedStateRegistry get() = controller.savedStateRegistry
        var loading by mutableStateOf(initial)
        val view = ComposeView(context)

        init {
            controller.performRestore(null)
            lifecycle.currentState = Lifecycle.State.RESUMED
            view.setViewTreeLifecycleOwner(this)
            view.setViewTreeSavedStateRegistryOwner(this)
            view.setContent {
                val state = loading
                val item = state.episode
                LostFilmTheme(theme) {
                    key(item.detailsUrl) {
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            PlaybackLoadingPanel(
                                PlaybackHeading(
                                    seriesTitle,
                                    item.seasonNumber,
                                    item.episodeNumber,
                                    item.episodeTitleRu,
                                    state.quality,
                                    state.posterUrl,
                                ),
                                state.stats,
                                state.percent,
                                state.waitingForTail,
                                state.stage,
                            )
                        }
                    }
                }
            }
        }

        fun dispose() {
            view.disposeComposition()
            lifecycle.currentState = Lifecycle.State.DESTROYED
        }
    }
}
