package com.kraat.lostfilmnewtv.ui.details

import com.kraat.lostfilmnewtv.data.model.ReleaseDetails
import com.kraat.lostfilmnewtv.data.model.ReleaseKind
import org.junit.Assert.assertEquals
import org.junit.Test

class DetailsStageModelsTest {
    private val labels = DetailsStageLabels(
        season = "%d сезон",
        episode = "%d серия",
        nextEpisode = "Следующая серия %s",
        nextEpisodeLowercase = "следующая серия %s",
    )

    @Test
    fun buildStageUi_waitsForAuthBeforeOfferingSignIn() {
        fun action(isAuthPending: Boolean) = buildDetailsStageUi(
            labels = labels,
            state = DetailsUiState(details = seriesDetails(), isAuthPending = isAuthPending),
            isAuthenticated = false,
            availableTorrentRowsCount = 0,
            playbackRow = null,
            activeTorrServeRowId = null,
            isTorrServeBusy = false,
        ).primaryAction

        assertEquals(DetailsStageActionType.NONE, action(isAuthPending = true).actionType)
        assertEquals(false, action(isAuthPending = true).enabled)
        assertEquals(DetailsStageActionType.OPEN_AUTH, action(isAuthPending = false).actionType)
    }

    @Test
    fun buildStageUi_usesResolvedPlaybackRow_asPrimaryWatchAction() {
        val playbackRow = DetailsTorrentRowUiModel(
            rowId = "row-1",
            label = "720p",
            url = "https://example.com/720",
            isTorrServeSupported = true,
        )

        val ui = buildDetailsStageUi(
            labels = labels,
            state = DetailsUiState(details = seriesDetails()),
            isAuthenticated = true,
            availableTorrentRowsCount = 2,
            playbackRow = playbackRow,
            activeTorrServeRowId = null,
            isTorrServeBusy = false,
        )

        assertEquals("row-1", ui.activeRowId)
        assertEquals(
            DetailsUiText.Res(com.kraat.lostfilmnewtv.R.string.details_action_watch),
            ui.primaryAction.label,
        )
        assertEquals("row-1", ui.primaryAction.rowId)
        assertEquals("720p", ui.primaryAction.qualityLabel)
        assertEquals(DetailsUiText.Literal("720p"), ui.primaryAction.subtitle)
        assertEquals(DetailsStageActionType.OPEN_TORRSERVE, ui.primaryAction.actionType)
    }

    @Test
    fun buildStageUi_offersTorrentChoicesOnlyToAuthenticatedUsersWithMultipleRows() {
        val preferred = DetailsTorrentRowUiModel("preferred", "1080p", "https://example.com/1080")
        val alternative = DetailsTorrentRowUiModel("alternative", "720p", "https://example.com/720")
        fun buildUi(isAuthenticated: Boolean, rows: List<DetailsTorrentRowUiModel>) =
            buildDetailsStageUi(
                labels = labels,
                state = DetailsUiState(details = seriesDetails()),
                isAuthenticated = isAuthenticated,
                availableTorrentRowsCount = rows.size,
                playbackRow = preferred,
                activeTorrServeRowId = null,
                isTorrServeBusy = false,
                torrentRows = rows,
            )

        val rows = listOf(preferred, alternative)
        val ui = buildUi(isAuthenticated = true, rows = rows)
        assertEquals(preferred.rowId, ui.primaryAction.rowId)
        assertEquals(
            listOf(preferred.rowId, alternative.rowId),
            ui.overflowActions.map {
                it.rowId
            },
        )
        assertEquals(
            listOf(DetailsUiText.Literal("1080p"), DetailsUiText.Literal("720p")),
            ui.overflowActions.map {
                it.label
            },
        )
        assertEquals(emptyList<DetailsStageActionUiModel>(), buildUi(false, rows).overflowActions)
        assertEquals(
            emptyList<DetailsStageActionUiModel>(),
            buildUi(true, listOf(preferred)).overflowActions,
        )
    }

    @Test
    fun buildStageUi_routesPrimaryWatchActionToAuth_whenAnonymous() {
        val playbackRow = DetailsTorrentRowUiModel(
            rowId = "row-1",
            label = "720p",
            url = "https://example.com/720",
            isTorrServeSupported = true,
        )

        val ui = buildDetailsStageUi(
            labels = labels,
            state = DetailsUiState(details = seriesDetails()),
            isAuthenticated = false,
            availableTorrentRowsCount = 1,
            playbackRow = playbackRow,
            activeTorrServeRowId = null,
            isTorrServeBusy = false,
        )

        assertEquals(
            DetailsUiText.Res(com.kraat.lostfilmnewtv.R.string.details_sign_in_to_lostfilm),
            ui.primaryAction.label,
        )
        assertEquals(DetailsUiText.Literal(""), ui.primaryAction.subtitle)
        assertEquals(DetailsStageActionType.OPEN_AUTH, ui.primaryAction.actionType)
        assertEquals(true, ui.primaryAction.enabled)
        assertEquals(
            listOf(
                DetailsStageActionType.OPEN_SERIES_OVERVIEW,
                DetailsStageActionType.OPEN_SERIES_GUIDE,
            ),
            ui.secondaryActions.map { it.actionType },
        )
    }

    @Test
    fun buildStageUi_routesPrimaryWatchActionToAuth_whenAnonymousAndNoPlaybackRow() {
        val ui = buildDetailsStageUi(
            labels = labels,
            state = DetailsUiState(details = seriesDetails()),
            isAuthenticated = false,
            availableTorrentRowsCount = 0,
            playbackRow = null,
            activeTorrServeRowId = null,
            isTorrServeBusy = false,
        )

        assertEquals(null, ui.activeRowId)
        assertEquals(
            DetailsUiText.Res(com.kraat.lostfilmnewtv.R.string.details_sign_in_to_lostfilm),
            ui.primaryAction.label,
        )
        assertEquals(DetailsUiText.Literal(""), ui.primaryAction.subtitle)
        assertEquals(DetailsStageActionType.OPEN_AUTH, ui.primaryAction.actionType)
        assertEquals(true, ui.primaryAction.enabled)
        assertEquals(
            listOf(
                DetailsStageActionType.OPEN_SERIES_OVERVIEW,
                DetailsStageActionType.OPEN_SERIES_GUIDE,
            ),
            ui.secondaryActions.map { it.actionType },
        )
    }

    @Test
    fun buildStageUi_addsGuideAction_forSeriesDetails() {
        val ui = buildDetailsStageUi(
            labels = labels,
            state = DetailsUiState(
                details = seriesDetails(),
                isWatched = false,
                isWatchedActionEnabled = true,
                watchedActionLabelRes = com.kraat.lostfilmnewtv.R.string.details_not_watched_label,
            ),
            isAuthenticated = true,
            availableTorrentRowsCount = 1,
            playbackRow = DetailsTorrentRowUiModel("row-0", "1080p", "https://example.com/1080"),
            activeTorrServeRowId = null,
            isTorrServeBusy = false,
        )

        assertEquals(
            true,
            ui.secondaryActions.any { it.actionType == DetailsStageActionType.OPEN_SERIES_GUIDE },
        )
        assertEquals(
            true,
            ui.secondaryActions.any {
                it.actionType == DetailsStageActionType.OPEN_SERIES_OVERVIEW
            },
        )
        assertEquals(
            DetailsStageActionType.OPEN_SERIES_OVERVIEW,
            ui.secondaryActions.first().actionType,
        )
        assertEquals(
            true,
            ui.secondaryActions.any { it.actionType == DetailsStageActionType.TOGGLE_WATCHED },
        )
        assertEquals(
            false,
            ui.secondaryActions.first {
                it.actionType == DetailsStageActionType.TOGGLE_WATCHED
            }.isHighlighted,
        )
    }

    @Test
    fun buildStageUi_highlightsWatchedAction_whenEpisodeAlreadyWatched() {
        val ui = buildDetailsStageUi(
            labels = labels,
            state = DetailsUiState(
                details = seriesDetails(),
                isWatched = true,
                isWatchedActionEnabled = true,
                watchedActionLabelRes = com.kraat.lostfilmnewtv.R.string.details_watched_done,
            ),
            isAuthenticated = true,
            availableTorrentRowsCount = 1,
            playbackRow = DetailsTorrentRowUiModel("row-0", "1080p", "https://example.com/1080"),
            activeTorrServeRowId = null,
            isTorrServeBusy = false,
        )

        assertEquals(
            true,
            ui.secondaryActions.first {
                it.actionType == DetailsStageActionType.TOGGLE_WATCHED
            }.isHighlighted,
        )
    }

    @Test
    fun buildStageUi_keepsFavoriteActionOutsideOverflow() {
        val ui = buildDetailsStageUi(
            labels = labels,
            state = DetailsUiState(
                details = seriesDetails().copy(
                    favoriteTargetId = 915,
                    isFavorite = false,
                ),
                favoriteActionLabelRes = com.kraat.lostfilmnewtv.R.string.details_add_to_favorites,
                isFavoriteActionEnabled = true,
            ),
            isAuthenticated = true,
            availableTorrentRowsCount = 1,
            playbackRow = DetailsTorrentRowUiModel("row-0", "1080p", "https://example.com/1080"),
            activeTorrServeRowId = null,
            isTorrServeBusy = false,
        )

        val action = ui.secondaryActions.first {
            it.actionType ==
                DetailsStageActionType.TOGGLE_FAVORITE
        }
        assertEquals(
            DetailsUiText.Res(com.kraat.lostfilmnewtv.R.string.details_add_to_favorites),
            action.label,
        )
        assertEquals(
            false,
            ui.overflowActions.any { it.actionType == DetailsStageActionType.TOGGLE_FAVORITE },
        )
    }

    @Test
    fun heroMetaUsesTranslatedNumberOrder() {
        val ui = buildDetailsStageUi(
            labels = labels.copy(season = "Season %d", episode = "Episode %d"),
            state = DetailsUiState(details = seriesDetails()),
            isAuthenticated = false,
            availableTorrentRowsCount = 0,
            playbackRow = null,
            activeTorrServeRowId = null,
            isTorrServeBusy = false,
        )

        assertEquals("Season 1 · Episode 5", ui.heroMetaLine)
    }

    @Test
    fun buildStageUi_exposesCompactHeroMetaLines() {
        val ui = buildDetailsStageUi(
            labels = labels,
            state = DetailsUiState(
                details = seriesDetails(),
            ),
            isAuthenticated = true,
            availableTorrentRowsCount = 1,
            playbackRow = DetailsTorrentRowUiModel(
                rowId = "row-0",
                label = "1080p",
                url = "https://example.com/1080",
                isTorrServeSupported = true,
            ),
            activeTorrServeRowId = null,
            isTorrServeBusy = false,
        )

        assertEquals("The Engineer", ui.heroEpisodeTitle)
        assertEquals("1 сезон · 5 серия", ui.heroMetaLine)
        assertEquals("Идет 1 сезон · следующая серия 12 апреля 2026 года", ui.heroStatusLine)
    }

    @Test
    fun buildStageUi_usesMovieMetaInHero() {
        val ui = buildDetailsStageUi(
            labels = labels,
            state = DetailsUiState(
                details = movieDetails(),
            ),
            isAuthenticated = true,
            availableTorrentRowsCount = 1,
            playbackRow = DetailsTorrentRowUiModel(
                rowId = "row-0",
                label = "1080p",
                url = "https://example.com/1080",
                isTorrServeSupported = true,
            ),
            activeTorrServeRowId = null,
            isTorrServeBusy = false,
        )

        assertEquals("", ui.heroEpisodeTitle)
        assertEquals("", ui.heroMetaLine)
        assertEquals("", ui.heroStatusLine)
        assertEquals(
            true,
            ui.secondaryActions.any { it.actionType == DetailsStageActionType.OPEN_MOVIE_OVERVIEW },
        )
        assertEquals(
            false,
            ui.secondaryActions.any {
                it.actionType == DetailsStageActionType.OPEN_SERIES_OVERVIEW
            },
        )
    }

    @Test
    fun buildStageUi_offersFavoriteAndWatchedActionsForAuthenticatedMovie() {
        val ui = buildDetailsStageUi(
            labels = labels,
            state = DetailsUiState(
                details = movieDetails().copy(
                    favoriteTargetId = 915,
                    isFavorite = false,
                    playEpisodeId = "915000000",
                ),
                isWatched = false,
                isFavoriteActionEnabled = true,
                isWatchedActionEnabled = true,
            ),
            isAuthenticated = true,
            availableTorrentRowsCount = 0,
            playbackRow = null,
            activeTorrServeRowId = null,
            isTorrServeBusy = false,
            torrServeMessageText = null,
        )

        val accountActions = setOf(
            DetailsStageActionType.TOGGLE_FAVORITE,
            DetailsStageActionType.TOGGLE_WATCHED,
        )
        assertEquals(
            accountActions,
            ui.secondaryActions.filter { it.enabled }.map { it.actionType }
                .filter { it in accountActions }.toSet(),
        )
    }

    @Test
    fun buildStageUi_handlesTorrServeFallback() {
        val ui = buildDetailsStageUi(
            labels = labels,
            state = DetailsUiState(
                details = movieDetails(),
                showStaleBanner = true,
            ),
            isAuthenticated = false,
            availableTorrentRowsCount = 1,
            playbackRow = DetailsTorrentRowUiModel(
                rowId = "row-0",
                label = "1080p",
                url = "https://example.com/1080",
                isTorrServeSupported = true,
            ),
            activeTorrServeRowId = null,
            isTorrServeBusy = false,
            torrServeMessageText = "Не удалось открыть TorrServe",
        )

        assertEquals("Dune", ui.title)
        assertEquals(
            listOf(DetailsStageActionType.OPEN_MOVIE_OVERVIEW),
            ui.secondaryActions.map { it.actionType },
        )
    }

    @Test
    fun buildStageUi_disablesPrimaryPlaybackActionWhileBusy() {
        val ui = buildDetailsStageUi(
            labels = labels,
            state = DetailsUiState(details = seriesDetails()),
            isAuthenticated = true,
            availableTorrentRowsCount = 2,
            playbackRow = DetailsTorrentRowUiModel(
                "row-0",
                "1080p",
                "https://example.com/1080",
                isTorrServeSupported = true,
            ),
            activeTorrServeRowId = "row-0",
            isTorrServeBusy = true,
        )

        assertEquals(false, ui.primaryAction.enabled)
        assertEquals("1 сезон · 5 серия", ui.heroMetaLine)
        assertEquals(
            true,
            ui.secondaryActions.any { it.actionType == DetailsStageActionType.OPEN_SERIES_GUIDE },
        )
    }

    @Test
    fun buildStageUi_usesDisabledPrimaryActionWhenNoPlaybackRowExists() {
        val ui = buildDetailsStageUi(
            labels = labels,
            state = DetailsUiState(details = seriesDetails()),
            isAuthenticated = true,
            availableTorrentRowsCount = 0,
            playbackRow = null,
            activeTorrServeRowId = null,
            isTorrServeBusy = false,
        )

        assertEquals(null, ui.activeRowId)
        assertEquals(DetailsStageActionType.NONE, ui.primaryAction.actionType)
        assertEquals(false, ui.primaryAction.enabled)
        assertEquals(
            DetailsUiText.Res(com.kraat.lostfilmnewtv.R.string.details_action_watch),
            ui.primaryAction.label,
        )
        assertEquals("1 сезон · 5 серия", ui.heroMetaLine)
        assertEquals(
            true,
            ui.secondaryActions.any { it.actionType == DetailsStageActionType.OPEN_SERIES_GUIDE },
        )
    }

    @Test
    fun buildStageUi_showsStatusWithoutNextEpisode() {
        val ui = buildDetailsStageUi(
            labels = labels,
            state = DetailsUiState(
                details = seriesDetails().copy(seriesStatusRu = "Статус: Завершён"),
            ),
            isAuthenticated = true,
            availableTorrentRowsCount = 1,
            playbackRow = DetailsTorrentRowUiModel(
                rowId = "row-0",
                label = "1080p",
                url = "https://example.com/1080",
                isTorrServeSupported = true,
            ),
            activeTorrServeRowId = null,
            isTorrServeBusy = false,
        )

        assertEquals("Завершён", ui.heroStatusLine)
    }
}

private fun seriesDetails(): ReleaseDetails = ReleaseDetails(
    detailsUrl = "https://example.com/series",
    kind = ReleaseKind.SERIES,
    titleRu = "Silo",
    seasonNumber = 1,
    episodeNumber = 5,
    releaseDateRu = "21 марта 2026",
    posterUrl = "https://example.com/poster.jpg",
    fetchedAt = 0L,
    playEpisodeId = "362009013",
    episodeTitleRu = "The Engineer",
    seriesStatusRu = "Идет 1 сезон. Следующая серия: 12 апреля 2026 года",
)

private fun movieDetails(): ReleaseDetails = ReleaseDetails(
    detailsUrl = "https://example.com/movie",
    kind = ReleaseKind.MOVIE,
    titleRu = "Dune",
    seasonNumber = null,
    episodeNumber = null,
    releaseDateRu = "21 марта 2026",
    posterUrl = "https://example.com/poster.jpg",
    fetchedAt = 0L,
)
