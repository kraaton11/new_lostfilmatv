package com.kraat.lostfilmnewtv.ui.details

import androidx.annotation.StringRes
import com.kraat.lostfilmnewtv.data.model.ReleaseDetails

data class DetailsUiState(
    val isAuthenticated: Boolean = false,
    val details: ReleaseDetails? = null,
    val isLoading: Boolean = false,
    val showStaleBanner: Boolean = false,
    val errorMessage: String? = null,
    val isWatched: Boolean? = null,
    val isWatchedStateLoading: Boolean = false,
    val isWatchedMutationInFlight: Boolean = false,
    @StringRes val watchedStatusMessageRes: Int? = null,
    @StringRes val watchedActionLabelRes: Int = 0,
    val isWatchedActionEnabled: Boolean = false,
    val watchedContentVersion: Int = 0,
    val isFavoriteMutationInFlight: Boolean = false,
    @StringRes val favoriteStatusMessageRes: Int? = null,
    @StringRes val favoriteActionLabelRes: Int = 0,
    val isFavoriteActionEnabled: Boolean = false,
    val favoriteContentVersion: Int = 0,
)
