package com.kraat.lostfilmnewtv.ui.home

import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

internal const val FOCUS_KEY = "home.focused_item_key"
internal const val FOCUS_INDEX_KEY = "home.focused_item_index"

internal class HomeFocusTracker(
    initialUiState: HomeUiState,
    private val savedStateHandle: SavedStateHandle,
) {
    private val current = MutableStateFlow(
        HomeFocusState.from(initialUiState).copy(
            selectedItemIndex = savedStateHandle[FOCUS_INDEX_KEY],
        ),
    )
    val state = current.asStateFlow()

    fun onItemFocused(
        mode: HomeFeedMode,
        selectedMode: HomeFeedMode,
        normalizedKey: String,
        index: Int,
    ) {
        val previous = current.value
        val sameItem = previous.selectedItemKey == normalizedKey &&
            previous.selectedItemIndex == index
        if (mode == selectedMode &&
            sameItem &&
            previous.rememberedItemKeyByMode[mode] == normalizedKey
        ) {
            return
        }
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

        if (savedStateHandle.get<String>(FOCUS_KEY) != normalizedKey) {
            savedStateHandle[FOCUS_KEY] = normalizedKey
        }
        if (mode == selectedMode) savedStateHandle[FOCUS_INDEX_KEY] = index
    }

    fun restore(state: HomeUiState) {
        current.value = HomeFocusState.from(state)
    }

    fun update(change: (HomeFocusState) -> HomeFocusState) {
        current.update(change)
    }
}
