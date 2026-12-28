package com.kraat.lostfilmnewtv.ui.home

import org.junit.Assert.assertEquals
import org.junit.Test

class HomeMenuOrderTest {
    @Test
    fun everyVisibilityAndSessionCombinationFormsOneCycle() {
        for (mask in 0 until 64) {
            for (context in 0 until 8) {
                fun enabled(bit: Int) = mask and (1 shl bit) != 0
                val signedIn = context and 1 != 0
                val resume = context and 2 != 0
                val update = context and 4 != 0
                val modes = availableModes(enabled(0), enabled(1), enabled(2))
                val menu = HomeMenuOrder(
                    modes = visibleHomeModes(modes, signedIn).map { it.name },
                    resume = "resume".takeIf { resume },
                    schedule = "schedule",
                    account = if (signedIn) "history" else "login",
                    search = "search",
                    update = "update".takeIf { update },
                    filters = "filters",
                    settings = "settings",
                    compact = "compact",
                    authenticated = signedIn,
                    showSchedule = enabled(3),
                    showHistory = enabled(4),
                    showFilters = enabled(5),
                )
                val expected = buildList {
                    add("AllNew")
                    if (signedIn && enabled(0)) add("Favorites")
                    if (enabled(1)) add("Movies")
                    if (enabled(2)) add("Series")
                    if (resume) add("resume")
                    if (enabled(3)) add("schedule")
                    if (!signedIn) add("login") else if (enabled(4)) add("history")
                    add("search")
                    if (update) add("update")
                    if (enabled(5)) add("filters")
                    add("settings")
                    add("compact")
                }
                val case = "mask=$mask context=$context"
                assertEquals(case, expected, menu.items)
                (expected + expected.first()).zipWithNext { current, next ->
                    assertEquals(case, next, menu.down(current))
                    assertEquals(case, current, menu.up(next))
                }
            }
        }
    }
}
