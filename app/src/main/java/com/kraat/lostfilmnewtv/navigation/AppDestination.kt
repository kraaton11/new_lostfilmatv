package com.kraat.lostfilmnewtv.navigation

import android.net.Uri

sealed interface AppDestination {
    val route: String

    data object Home : AppDestination {
        override val route: String = "home"
    }

    data object Search : AppDestination {
        override val route: String = "search"
    }

    data object History : AppDestination {
        override val route = "history"
    }

    data object Schedule : AppDestination {
        override val route: String = "schedule"
    }

    data object Details : AppDestination {
        const val DETAILS_URL_ARG: String = "detailsUrl"

        override val route: String = "details/{$DETAILS_URL_ARG}"

        fun createRoute(detailsUrl: String): String = "details/${Uri.encode(detailsUrl)}"
    }

    data object SeriesGuide : AppDestination {
        const val DETAILS_URL_ARG: String = "detailsUrl"

        override val route: String = "series-guide/{$DETAILS_URL_ARG}"

        fun createRoute(detailsUrl: String): String = "series-guide/${Uri.encode(detailsUrl)}"
    }

    data object SeriesOverview : AppDestination {
        const val DETAILS_URL_ARG: String = "detailsUrl"

        override val route: String = "series-overview/{$DETAILS_URL_ARG}"

        fun createRoute(detailsUrl: String): String = "series-overview/${Uri.encode(detailsUrl)}"
    }

    data object MovieOverview : AppDestination {
        const val DETAILS_URL_ARG: String = "detailsUrl"

        override val route: String = "movie-overview/{$DETAILS_URL_ARG}"

        fun createRoute(detailsUrl: String): String = "movie-overview/${Uri.encode(detailsUrl)}"
    }

    data object Auth : AppDestination {
        const val AUTO_START_ARG: String = "autoStart"
        private const val BASE_ROUTE: String = "auth"

        override val route: String = "$BASE_ROUTE?$AUTO_START_ARG={$AUTO_START_ARG}"

        fun createRoute(autoStart: Boolean = false): String =
            "$BASE_ROUTE?$AUTO_START_ARG=$autoStart"
    }

    data object Settings : AppDestination {
        override val route: String = "settings?section={section}"

        fun createRoute(section: String? = null): String =
            if (section.isNullOrBlank()) "settings" else "settings?section=$section"
    }
}
