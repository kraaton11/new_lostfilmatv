package com.kraat.lostfilmnewtv

import org.junit.Assert.assertEquals
import org.junit.Test

class AppShellSmokeTest {
    @Test
    fun applicationId_matchesPlan() {
        val expectedApplicationId = if (BuildConfig.DEBUG) {
            "com.kraat.lostfilmnewtv.debug"
        } else {
            "com.kraat.lostfilmnewtv"
        }
        assertEquals(expectedApplicationId, BuildConfig.APPLICATION_ID)
    }
}
