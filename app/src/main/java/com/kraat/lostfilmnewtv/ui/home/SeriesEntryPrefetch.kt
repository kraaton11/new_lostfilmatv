package com.kraat.lostfilmnewtv.ui.home

import com.kraat.lostfilmnewtv.data.network.RequestDemand
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val SERIES_FOCUS_DELAY_MS = 700L

internal class SeriesEntryPrefetch(
    private val scope: CoroutineScope,
    private val resolve: suspend (String) -> String?,
) {
    private var job: Job? = null
    private var loadingUrl: String? = null

    fun focus(url: String?) {
        job?.cancel()
        job = null
        loadingUrl = null
        if (url == null) return
        job = scope.launch(RequestDemand.preview) {
            delay(SERIES_FOCUS_DELAY_MS)
            loadingUrl = url
            try {
                resolve(url)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // При открытии карточки повторим запрос обычным путём.
            }
        }
    }

    fun opening(url: String) {
        // Запущенный запрос остаётся в scope главного экрана при переходе в детали.
        if (loadingUrl == url) job = null
        focus(null)
    }
}
