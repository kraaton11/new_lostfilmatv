package com.kraat.lostfilmnewtv.ui.home

internal fun visibleHomeModes(modes: List<HomeFeedMode>, authenticated: Boolean) =
    HomeFeedMode.entries.filter {
        it in modes && (authenticated || it != HomeFeedMode.Favorites)
    }

internal class HomeMenuOrder<T : Any>(
    modes: List<T>,
    resume: T?,
    schedule: T,
    account: T,
    search: T,
    update: T?,
    filters: T,
    settings: T,
    compact: T,
    authenticated: Boolean,
    showSchedule: Boolean,
    showHistory: Boolean,
    showFilters: Boolean,
) {
    val showAccount = !authenticated || showHistory
    val items = buildList {
        addAll(modes)
        resume?.let { add(it) }
        if (showSchedule) add(schedule)
        if (showAccount) add(account)
        add(search)
        update?.let { add(it) }
        if (showFilters) add(filters)
        add(settings)
        add(compact)
    }

    fun up(current: T): T = items[(items.indexOf(current) + items.lastIndex) % items.size]

    fun down(current: T): T = items[(items.indexOf(current) + 1) % items.size]
}
