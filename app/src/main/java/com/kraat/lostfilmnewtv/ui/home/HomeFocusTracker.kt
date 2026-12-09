package com.kraat.lostfilmnewtv.ui.home

import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal const val FOCUS_KEY = "home.focused_item_key"

internal class HomeFocusTracker(
    initialUiState: HomeUiState,
    private val savedStateHandle: SavedStateHandle,
    private val scope: CoroutineScope,
    private val dispatcher: CoroutineDispatcher,
) {
    private val current = MutableStateFlow(HomeFocusState.from(initialUiState))
    val state = current.asStateFlow()
    private var saveFocusJob: Job? = null

    fun onItemFocused(mode: HomeFeedMode, selectedMode: HomeFeedMode, itemKey: String) {
        val normalizedKey = preferredDetailsUrl(itemKey) ?: itemKey
        current.update { focus ->
            focus.copy(
                rememberedItemKeyByMode = focus.rememberedItemKeyByMode + (mode to normalizedKey),
                selectedItemKey = if (mode ==
                    selectedMode
                ) {
                    normalizedKey
                } else {
                    focus.selectedItemKey
                },
            )
        }

        saveFocusJob?.cancel()
        saveFocusJob = scope.launch(dispatcher) {
            delay(500)
            savedStateHandle[FOCUS_KEY] = normalizedKey
        }
    }

    fun restore(state: HomeUiState) {
        current.value = HomeFocusState.from(state)
    }

    fun update(change: (HomeFocusState) -> HomeFocusState) {
        current.update(change)
    }
}
