package com.kraat.lostfilmnewtv.data.repository

/**
 * Подтверждённое изменение отметки просмотра одного эпизода.
 *
 * [detailsUrl] — адрес карточки эпизода (ключ ленты Home и строки Guide),
 * [playEpisodeId] — id эпизода на сайте (ключ пометок Guide, может быть null,
 * когда изменение пришло из загрузки состояния без разбора страницы эпизода).
 */
data class EpisodeWatchedChange(
    val detailsUrl: String,
    val playEpisodeId: String? = null,
    val isWatched: Boolean,
)
