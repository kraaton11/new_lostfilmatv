package com.kraat.lostfilmnewtv.data.db

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert

@Dao
interface ReleaseDao {
    @Query(
        """
        SELECT * FROM release_summaries
        WHERE pageNumber = :pageNumber
        ORDER BY positionInPage ASC
        """,
    )
    suspend fun getPageSummaries(pageNumber: Int): List<ReleaseSummaryEntity>

    @Query(
        """
        SELECT * FROM release_summaries
        WHERE pageNumber <= :pageNumber
        ORDER BY pageNumber ASC, positionInPage ASC
        """,
    )
    suspend fun getSummariesUpToPage(pageNumber: Int): List<ReleaseSummaryEntity>

    @Query(
        """
        SELECT * FROM release_summaries
        ORDER BY pageNumber ASC, positionInPage ASC
        LIMIT :limit
        """,
    )
    suspend fun getLatestSummariesForChannel(limit: Int): List<ReleaseSummaryEntity>

    @Query(
        """
        SELECT * FROM release_summaries
        WHERE isWatched = 0
        ORDER BY pageNumber ASC, positionInPage ASC
        LIMIT :limit
        """,
    )
    suspend fun getLatestUnwatchedSummariesForChannel(limit: Int): List<ReleaseSummaryEntity>

    @Query("SELECT * FROM page_cache_metadata WHERE pageNumber = :pageNumber")
    suspend fun getPageMetadata(pageNumber: Int): PageCacheMetadataEntity?

    @Query("SELECT * FROM release_details WHERE detailsUrl = :detailsUrl")
    suspend fun getReleaseDetails(detailsUrl: String): ReleaseDetailsEntity?

    @Query("SELECT * FROM release_summaries WHERE detailsUrl = :detailsUrl LIMIT 1")
    suspend fun getSummary(detailsUrl: String): ReleaseSummaryEntity?

    @Query("UPDATE release_summaries SET isWatched = :isWatched WHERE detailsUrl = :detailsUrl")
    suspend fun updateSummaryWatched(detailsUrl: String, isWatched: Boolean)

    @Upsert
    suspend fun upsertSummaries(summaries: List<ReleaseSummaryEntity>)

    @Query(
        """
        UPDATE release_details
        SET episodeOverviewRu = :overview, episodeOverviewSource = :source
        WHERE detailsUrl = :detailsUrl AND fetchedAt = :expectedTimestamp
          AND episodeOverviewSource IS NOT :source
    """,
    )
    suspend fun updateDetailsOverview(
        detailsUrl: String,
        overview: String?,
        source: String,
        expectedTimestamp: Long,
    ): Int

    @Upsert
    suspend fun upsertDetails(details: ReleaseDetailsEntity)

    @Transaction
    suspend fun savePreview(preview: ReleaseDetailsEntity, expectedTimestamp: Long?) {
        val current = getReleaseDetails(preview.detailsUrl)
        if (current?.fetchedAt != expectedTimestamp) return
        if (current == null) {
            upsertDetails(preview)
            return
        }
        upsertDetails(
            preview.copy(
                playEpisodeId = preview.playEpisodeId ?: current.playEpisodeId,
                torrentLinksJson = if (preview.playEpisodeId == null ||
                    preview.playEpisodeId == current.playEpisodeId
                ) {
                    current.torrentLinksJson ?: preview.torrentLinksJson
                } else {
                    preview.torrentLinksJson
                },
                seriesStatusRu = preview.seriesStatusRu ?: current.seriesStatusRu,
                favoriteTargetId = preview.favoriteTargetId ?: current.favoriteTargetId,
                favoriteTargetKind = preview.favoriteTargetKind ?: current.favoriteTargetKind,
                isFavorite = preview.isFavorite ?: current.isFavorite,
            ),
        )
    }

    // Playback and metadata finish independently. Never replace the other result
    // or apply an old request to a newer preview of the same episode.
    @Transaction
    suspend fun updatePlayback(result: ReleaseDetailsEntity) {
        val current = getReleaseDetails(result.detailsUrl) ?: return
        if (current.fetchedAt == result.fetchedAt) {
            upsertDetails(
                current.copy(
                    playEpisodeId = result.playEpisodeId,
                    torrentLinksJson = result.torrentLinksJson ?: current.torrentLinksJson,
                ),
            )
        }
    }

    @Transaction
    suspend fun updateMetadata(result: ReleaseDetailsEntity) {
        val current = getReleaseDetails(result.detailsUrl) ?: return
        if (current.fetchedAt == result.fetchedAt) {
            upsertDetails(
                current.copy(
                    seriesStatusRu = result.seriesStatusRu,
                    favoriteTargetId = result.favoriteTargetId,
                    favoriteTargetKind = result.favoriteTargetKind,
                    isFavorite = result.isFavorite,
                ),
            )
        }
    }

    @Upsert
    suspend fun upsertPageMetadata(metadata: PageCacheMetadataEntity)

    @Query("DELETE FROM release_summaries WHERE pageNumber = :pageNumber")
    suspend fun deleteSummariesForPage(pageNumber: Int)

    @Query("DELETE FROM release_summaries WHERE fetchedAt < :threshold")
    suspend fun deleteExpiredSummaries(threshold: Long)

    @Query("DELETE FROM release_details WHERE fetchedAt < :threshold")
    suspend fun deleteExpiredDetails(threshold: Long)

    @Query("DELETE FROM page_cache_metadata WHERE fetchedAt < :threshold")
    suspend fun deleteExpiredPageMetadata(threshold: Long)

    @Query("SELECT * FROM favorite_release_cache ORDER BY positionInList ASC")
    suspend fun getFavoriteReleasesCache(): List<FavoriteReleaseCacheEntity>

    @Query("SELECT * FROM favorite_release_cache_metadata WHERE id = 1")
    suspend fun getFavoriteReleaseCacheMetadata(): FavoriteReleaseCacheMetadataEntity?

    @Query("DELETE FROM favorite_release_cache")
    suspend fun deleteAllFavoriteReleasesCache()

    @Query("DELETE FROM favorite_release_cache_metadata")
    suspend fun deleteAllFavoriteReleasesCacheMetadata()

    @Query("DELETE FROM favorite_release_cache WHERE fetchedAt < :threshold")
    suspend fun deleteExpiredFavoriteReleasesCache(threshold: Long)

    @Query("DELETE FROM favorite_release_cache_metadata WHERE fetchedAt < :threshold")
    suspend fun deleteExpiredFavoriteReleasesCacheMetadata(threshold: Long)

    @Upsert
    suspend fun upsertFavoriteReleasesCache(items: List<FavoriteReleaseCacheEntity>)

    @Upsert
    suspend fun upsertFavoriteReleasesCacheMetadata(metadata: FavoriteReleaseCacheMetadataEntity)

    @Transaction
    suspend fun replaceFavoriteReleasesCache(
        items: List<FavoriteReleaseCacheEntity>,
        metadata: FavoriteReleaseCacheMetadataEntity,
    ) {
        deleteAllFavoriteReleasesCache()
        deleteAllFavoriteReleasesCacheMetadata()
        upsertFavoriteReleasesCache(items)
        upsertFavoriteReleasesCacheMetadata(metadata)
    }

    @Transaction
    suspend fun replacePage(
        pageNumber: Int,
        summaries: List<ReleaseSummaryEntity>,
        metadata: PageCacheMetadataEntity,
    ) {
        deleteSummariesForPage(pageNumber)
        upsertSummaries(summaries)
        upsertPageMetadata(metadata)
    }

    @Transaction
    suspend fun clearReleaseCache() {
        deleteExpiredSummaries(Long.MAX_VALUE)
        deleteExpiredDetails(Long.MAX_VALUE)
        deleteExpiredPageMetadata(Long.MAX_VALUE)
    }

    @Transaction
    suspend fun deleteExpiredData(threshold: Long) {
        deleteExpiredSummaries(threshold)
        deleteExpiredDetails(threshold)
        deleteExpiredPageMetadata(threshold)
        deleteExpiredFavoriteReleasesCache(threshold)
        deleteExpiredFavoriteReleasesCacheMetadata(threshold)
    }
}
