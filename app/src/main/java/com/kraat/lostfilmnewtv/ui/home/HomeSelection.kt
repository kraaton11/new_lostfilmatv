package com.kraat.lostfilmnewtv.ui.home

internal fun HomeUiState.withResolvedHomeSelection(
    focusState: HomeFocusState = HomeFocusState(
        rememberedItemKeyByMode = rememberedItemKeyByMode,
        selectedItemKey = selectedItemKey,
    ),
): HomeUiState {
    val resolvedRails = if (rails.matchesHomeRailInputs(this)) {
        rails
    } else {
        buildHomeRails(
            items = items,
            favoriteItems = favoriteItems,
            movieItems = movieItems,
            seriesItems = seriesItems,
            isFavoritesRailVisible = isFavoritesRailVisible,
            isMoviesVisible = isMoviesModeVisible,
            isSeriesVisible = isSeriesModeVisible,
        )
    }
    val normalizedSelectedMode = if (selectedMode in
        availableModes
    ) {
        selectedMode
    } else {
        HomeFeedMode.AllNew
    }
    val activeItems = itemsForMode(normalizedSelectedMode)
    val preferredKey = focusState.rememberedItemKeyByMode[normalizedSelectedMode]
        ?: preferredDetailsUrl(focusState.selectedItemKey)
        ?: rememberedItemKeyByMode[normalizedSelectedMode]
        ?: preferredDetailsUrl(selectedItemKey)
    val indexedItem = focusState.selectedItemIndex?.let(activeItems::getOrNull)
    val selectedItem = indexedItem?.takeIf { it.detailsUrl == preferredKey }
        ?: activeItems.firstOrNull { it.detailsUrl == preferredKey }
        ?: indexedItem
        ?: activeItems.firstOrNull()
    return copy(
        selectedMode = normalizedSelectedMode,
        availableModes = availableModes(
            isFavoritesVisible = isFavoritesRailVisible,
            isMoviesVisible = isMoviesModeVisible,
            isSeriesVisible = isSeriesModeVisible,
        ),
        rails = resolvedRails,
        rememberedItemKeyByMode = focusState.rememberedItemKeyByMode
            .withDefaultRememberedKeys(this),
        selectedItem = selectedItem,
        selectedItemKey = selectedItem?.detailsUrl
            ?: preferredKey.takeIf { activeItems.isEmpty() },
    )
}
