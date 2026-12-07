package com.kraat.lostfilmnewtv.data.db

import com.kraat.lostfilmnewtv.data.model.ReleaseKind
import org.junit.Assert.assertEquals
import org.junit.Test

class FavoriteReleaseCacheEntityTest {
    @Test
    fun toModel_fallsBackToSeriesForUnknownKind() {
        val entry = FavoriteReleaseCacheEntity(
            detailsUrl = "https://example.test/release",
            kind = "unknown",
            titleRu = "Сериал",
            episodeTitleRu = null,
            seasonNumber = 1,
            episodeNumber = 1,
            releaseDateRu = "",
            posterUrl = "",
            positionInList = 0,
            fetchedAt = 0L,
            isWatched = false,
        )

        assertEquals(ReleaseKind.SERIES, entry.toModel().kind)
    }
}
