package com.kraat.lostfilmnewtv.ui.details

import androidx.annotation.StringRes
import com.kraat.lostfilmnewtv.data.model.ReleaseDetails

data class DetailsUiState(
    val isAuthenticated: Boolean = false,
    val isAuthPending: Boolean = false,
    val details: ReleaseDetails? = null,
    val seriesDescription: String? = null,
    val isLoading: Boolean = false,
    val isPlaybackLoading: Boolean = false,
    val showStaleBanner: Boolean = false,
    val errorMessage: String? = null,
    val isWatched: Boolean? = null,
    val isWatchedStateLoading: Boolean = false,
    val isWatchedMutationInFlight: Boolean = false,
    @StringRes val watchedStatusMessageRes: Int? = null,
    /** Автоматическая отметка после возврата из плеера не применилась (сеть/сессия). */
    val hasFailedWatchedMark: Boolean = false,
    @StringRes val watchedActionLabelRes: Int = 0,
    val isWatchedActionEnabled: Boolean = false,
    /** Растёт при возврате из плеера: экран должен перенести фокус на watched-кнопку. */
    val watchedFocusRequestVersion: Int = 0,
    val watchedContentVersion: Int = 0,
    val isFavoriteMutationInFlight: Boolean = false,
    @StringRes val favoriteStatusMessageRes: Int? = null,
    @StringRes val favoriteActionLabelRes: Int = 0,
    val isFavoriteActionEnabled: Boolean = false,
    @StringRes val transientErrorRes: Int? = null,
    val errorVersion: Long = 0,
    val favoriteContentVersion: Int = 0,
) {
    internal fun withError(@StringRes message: Int): DetailsUiState =
        copy(transientErrorRes = message, errorVersion = errorVersion + 1)
}
