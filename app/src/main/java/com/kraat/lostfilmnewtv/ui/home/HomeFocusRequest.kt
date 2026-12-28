package com.kraat.lostfilmnewtv.ui.home

import androidx.compose.ui.focus.FocusRequester
import com.kraat.lostfilmnewtv.data.model.ReleaseWatchFilter

// Идентичность экземпляра отличает два запроса даже при неизменной карточке.
internal sealed interface HomeFocusRequest {
    class Content : HomeFocusRequest

    class RestoreCard(val url: String?, val index: Int) : HomeFocusRequest

    // При переходе между рядами null обозначает «Продолжить просмотр».
    class SwitchMode(val mode: HomeFeedMode?) : HomeFocusRequest

    class Reload(
        val filter: ReleaseWatchFilter?,
        val matches: ((HomeUiState) -> Boolean)?,
        val target: FocusRequester? = null,
    ) : HomeFocusRequest {
        val isUnfiltered: Boolean
            get() = matches != null && filter == null && target == null
    }

    class Direct(val target: FocusRequester) : HomeFocusRequest
}
