package com.kraat.lostfilmnewtv.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.kraat.lostfilmnewtv.data.model.FavoriteTargetKind
import com.kraat.lostfilmnewtv.data.model.ReleaseDetails
import com.kraat.lostfilmnewtv.data.model.ReleaseKind
import com.kraat.lostfilmnewtv.data.model.TorrentLink
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Entity(
    tableName = "release_details",
    indices = [Index(value = ["fetchedAt"])],
)
data class ReleaseDetailsEntity(
    @PrimaryKey val detailsUrl: String,
    val kind: String,
    val titleRu: String,
    val seasonNumber: Int?,
    val episodeNumber: Int?,
    val releaseDateRu: String,
    val posterUrl: String,
    val backdropUrl: String?,
    val fetchedAt: Long,
    val playEpisodeId: String?,
    val torrentLinksJson: String?,
    val seriesStatusRu: String?,
    val favoriteTargetId: Int?,
    val favoriteTargetKind: String?,
    val isFavorite: Boolean?,
    val episodeOverviewRu: String? = null,
    val episodeOverviewSource: String? = null,
    // Retained for compatibility with the existing Room schema.
    val originalReleaseYear: Int? = null,
) {
    fun toModel(): ReleaseDetails = ReleaseDetails(
        detailsUrl = detailsUrl,
        kind = runCatching { ReleaseKind.valueOf(kind) }.getOrDefault(ReleaseKind.SERIES),
        titleRu = titleRu,
        seasonNumber = seasonNumber,
        episodeNumber = episodeNumber,
        releaseDateRu = releaseDateRu,
        posterUrl = posterUrl,
        backdropUrl = backdropUrl,
        fetchedAt = fetchedAt,
        playEpisodeId = playEpisodeId,
        torrentLinks = torrentLinksJson.decodeTorrentLinks(),
        seriesStatusRu = seriesStatusRu,
        favoriteTargetId = favoriteTargetId,
        favoriteTargetKind = favoriteTargetKind?.let { value ->
            runCatching { FavoriteTargetKind.valueOf(value) }.getOrNull()
        },
        isFavorite = isFavorite,
        episodeOverviewRu = episodeOverviewRu,
        episodeOverviewSource = episodeOverviewSource,
        originalReleaseYear = originalReleaseYear,
    )

    companion object {
        fun fromModel(model: ReleaseDetails): ReleaseDetailsEntity = ReleaseDetailsEntity(
            detailsUrl = model.detailsUrl,
            kind = model.kind.name,
            titleRu = model.titleRu,
            seasonNumber = model.seasonNumber,
            episodeNumber = model.episodeNumber,
            releaseDateRu = model.releaseDateRu,
            posterUrl = model.posterUrl,
            backdropUrl = model.backdropUrl,
            fetchedAt = model.fetchedAt,
            playEpisodeId = model.playEpisodeId,
            torrentLinksJson = model.torrentLinks.encodeTorrentLinks(),
            seriesStatusRu = model.seriesStatusRu,
            favoriteTargetId = model.favoriteTargetId,
            favoriteTargetKind = model.favoriteTargetKind?.name,
            isFavorite = model.isFavorite,
            episodeOverviewRu = model.episodeOverviewRu,
            episodeOverviewSource = model.episodeOverviewSource,
            originalReleaseYear = model.originalReleaseYear,
        )
    }
}

private val legacyTorrentLabel = Regex("Вариант [1-9][0-9]*")

private fun String?.decodeTorrentLinks(): List<TorrentLink> {
    if (this.isNullOrBlank()) {
        return emptyList()
    }
    return runCatching {
        Json.decodeFromString<List<TorrentLink>>(this).map { link ->
            // Older Room rows stored the generated Russian label in the JSON.
            if (link.label?.matches(legacyTorrentLabel) == true) link.copy(label = null) else link
        }
    }.getOrDefault(emptyList())
}

private fun List<TorrentLink>.encodeTorrentLinks(): String? {
    if (isEmpty()) {
        return null
    }
    return Json.encodeToString(this)
}
