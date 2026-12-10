package com.kraat.lostfilmnewtv.ui.theme

import com.kraat.lostfilmnewtv.playback.PlaybackPreferencesStore
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

@Singleton
class ThemeController @Inject constructor(private val preferencesStore: PlaybackPreferencesStore) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val selectedTheme = MutableStateFlow(AppTheme.CLASSIC)
    val theme: StateFlow<AppTheme> = selectedTheme.asStateFlow()

    /** Загружает сохранённую тему; вызывающий код сам решает, когда это делать. */
    suspend fun awaitInitialRead() {
        selectedTheme.value = preferencesStore.readAppTheme()
    }

    fun selectTheme(theme: AppTheme) {
        if (selectedTheme.value == theme) return
        selectedTheme.value = theme
        scope.launch {
            preferencesStore.writeAppTheme(theme)
        }
    }
}
