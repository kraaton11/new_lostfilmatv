package com.kraat.lostfilmnewtv.ui.home

internal fun visibleHomeModes(modes: List<HomeFeedMode>, authenticated: Boolean) =
    HomeFeedMode.entries.filter {
        it in modes && (authenticated || it != HomeFeedMode.Favorites)
    }

internal class MenuDestinations<T : Any>(
    val schedule: T,
    val account: T,
    val search: T,
    val filters: T,
    val settings: T,
    val compact: T,
)

internal class MenuVisibility(
    authenticated: Boolean,
    val showSchedule: Boolean,
    showHistory: Boolean,
    val showFilters: Boolean,
) {
    val showAccount = !authenticated || showHistory
}

internal class HomeMenuOrder<T : Any>(
    modes: List<T>,
    destinations: MenuDestinations<T>,
    resume: T?,
    update: T?,
    visibility: MenuVisibility,
) {
    val showAccount = visibility.showAccount
    val items = buildList {
        addAll(modes)
        resume?.let { add(it) }
        if (visibility.showSchedule) add(destinations.schedule)
        if (showAccount) add(destinations.account)
        add(destinations.search)
        update?.let { add(it) }
        if (visibility.showFilters) add(destinations.filters)
        add(destinations.settings)
        add(destinations.compact)
    }

    fun up(current: T): T = items[(items.indexOf(current) + items.lastIndex) % items.size]

    fun down(current: T): T = items[(items.indexOf(current) + 1) % items.size]
}
