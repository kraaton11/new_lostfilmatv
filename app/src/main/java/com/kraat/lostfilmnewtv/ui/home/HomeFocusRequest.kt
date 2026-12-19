package com.kraat.lostfilmnewtv.ui.home

import androidx.compose.ui.focus.FocusRequester
import com.kraat.lostfilmnewtv.data.model.ReleaseWatchFilter

// Идентичность экземпляра отличает два запроса даже при неизменной карточке.
internal sealed interface HomeFocusRequest {
    class Content(val mode: HomeFeedMode? = null) : HomeFocusRequest

    class Reload(val filter: ReleaseWatchFilter?, val matches: ((HomeUiState) -> Boolean)?) :
        HomeFocusRequest

    class Direct(val target: FocusRequester) : HomeFocusRequest
}
