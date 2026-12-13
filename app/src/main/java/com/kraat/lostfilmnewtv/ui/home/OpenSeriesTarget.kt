package com.kraat.lostfilmnewtv.ui.home

/** Куда вести после выбора сериала в каталоге: в карточку серии или в список серий. */
sealed interface OpenSeriesTarget {
    data class Episode(val detailsUrl: String) : OpenSeriesTarget

    data class SeriesGuide(val seriesUrl: String) : OpenSeriesTarget
}
