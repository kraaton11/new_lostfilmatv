package com.kraat.lostfilmnewtv.ui.home

import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal const val FOCUS_KEY = "home.focused_item_key"
internal const val FOCUS_INDEX_KEY = "home.focused_item_index"

internal class HomeFocusTracker(
    initialUiState: HomeUiState,
    private val savedStateHandle: SavedStateHandle,
    private val scope: CoroutineScope,
) {
    private val current = MutableStateFlow(
        HomeFocusState.from(initialUiState).copy(
            selectedItemIndex = savedStateHandle[FOCUS_INDEX_KEY],
        ),
    )
    val state = current.asStateFlow()

    fun onItemFocused(mode: HomeFeedMode, selectedMode: HomeFeedMode, itemKey: String, index: Int) {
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
                selectedItemIndex = if (mode == selectedMode) index else focus.selectedItemIndex,
            )
        }

        savedStateHandle[FOCUS_KEY] = normalizedKey
        if (mode == selectedMode) savedStateHandle[FOCUS_INDEX_KEY] = index
    }

    fun restore(state: HomeUiState) {
        current.value = HomeFocusState.from(state)
    }

    fun update(change: (HomeFocusState) -> HomeFocusState) {
        current.update(change)
    }
}
