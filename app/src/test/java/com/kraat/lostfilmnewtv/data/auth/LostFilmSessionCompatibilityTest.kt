package com.kraat.lostfilmnewtv.data.auth

import com.kraat.lostfilmnewtv.data.model.LostFilmSession
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class LostFilmSessionCompatibilityTest {
    @Test
    fun oldSessionWithAccountIdStillRestoresCookies() {
        val json = Json { ignoreUnknownKeys = true }
        val session = json.decodeFromString<LostFilmSession>(
            """{"cookies":[{"name":"session","value":"old-cookie","domain":"www.lostfilm.today"}],"accountId":"old-id"}""",
        )

        assertEquals("session=old-cookie", session.toCookieString())
    }
}
