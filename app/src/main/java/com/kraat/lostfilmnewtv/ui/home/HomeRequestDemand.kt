package com.kraat.lostfilmnewtv.ui.home

import com.kraat.lostfilmnewtv.data.network.RequestDemand
import com.kraat.lostfilmnewtv.data.network.RequestPriority
import kotlinx.coroutines.flow.StateFlow

internal fun StateFlow<HomeUiState>.demandFor(mode: HomeFeedMode): RequestDemand {
    val state = value
    val data = state.modeData(mode)
    val retry =
        data.pagingErrorMessage != null ||
            data.contentState is HomeModeContentState.Error ||
            (mode == HomeFeedMode.AllNew && state.fullScreenErrorMessage != null)
    return RequestDemand {
        when {
            value.selectedMode != mode -> RequestPriority.Background
            retry -> RequestPriority.User
            else -> RequestPriority.Screen
        }
    }
}
