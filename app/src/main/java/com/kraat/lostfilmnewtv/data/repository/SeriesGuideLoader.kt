package com.kraat.lostfilmnewtv.data.repository

import android.util.Log
import com.kraat.lostfilmnewtv.AppStrings
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.data.mirror.LostFilmBaseUrl
import com.kraat.lostfilmnewtv.data.model.SeriesGuide
import com.kraat.lostfilmnewtv.data.network.LostFilmHttpClient
import com.kraat.lostfilmnewtv.data.parser.LostFilmSeasonEpisodesParser
import com.kraat.lostfilmnewtv.data.parser.LostFilmSeriesOverviewParser
import com.kraat.lostfilmnewtv.data.parser.lostFilmImagePath
import com.kraat.lostfilmnewtv.data.parser.normalizeText
import com.kraat.lostfilmnewtv.data.parser.resolveUrl
import com.kraat.lostfilmnewtv.data.parser.textOrEmpty
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup

private const val TAG = "LostFilmRepository"

private fun seriesRootUrlRegex(baseUrl: String) =
    Regex("""${Regex.escape(baseUrl)}/series/([^/]+)(?:/.*)?/?""")

internal fun seriesRootUrl(detailsUrl: String, mirror: LostFilmBaseUrl): String? {
    val normalizedDetailsUrl = resolveUrl(detailsUrl, mirror.get()).trimEnd('/')
    val match = seriesRootUrlRegex(mirror.get()).matchEntire(normalizedDetailsUrl) ?: return null
    return "${mirror.get()}/series/${match.groupValues[1]}/"
}

internal class SeriesGuideLoader(
    private val httpClient: LostFilmHttpClient,
    private val anonymousHttpClient: LostFilmHttpClient,
    private val mirror: LostFilmBaseUrl,
    private val seasonEpisodesParser: LostFilmSeasonEpisodesParser,
    private val seriesOverviewParser: LostFilmSeriesOverviewParser,
    private val hasAuthenticatedSession: suspend () -> Boolean,
) {
    suspend fun loadSeriesGuide(detailsUrl: String, strings: AppStrings): SeriesGuideResult {
        val normalizedDetailsUrl = resolveUrl(detailsUrl, mirror.get())
        val seriesRootUrl = seriesRootUrl(normalizedDetailsUrl, mirror)
            ?: return SeriesGuideResult.Error(strings[R.string.guide_unavailable])
        val seasonsUrl = "${seriesRootUrl.trimEnd('/')}/seasons"

        return try {
            withContext(Dispatchers.Default) {
                val root = async {
                    val html = httpClient.fetchDetails(seriesRootUrl)
                    html to seasonEpisodesParser.parseWatchedEpisodeIdsFromPage(html)
                }
                val seasonsHtml = httpClient.fetchDetails(seasonsUrl)
                val watchedEpisodeIdsFromMarks = if (hasAuthenticatedSession()) {
                    seasonEpisodesParser.parseSerialId(seasonsHtml)
                        ?.let { serialId ->
                            try {
                                seasonEpisodesParser.parseWatchedEpisodeIds(
                                    httpClient.fetchSeasonWatchedEpisodeMarks(
                                        refererUrl = seasonsUrl,
                                        serialId = serialId,
                                    ),
                                )
                            } catch (e: IOException) {
                                Log.w(TAG, "Failed to fetch watched marks for series guide", e)
                                emptySet()
                            }
                        }
                        .orEmpty()
                } else {
                    emptySet()
                }
                val guideDocument = Jsoup.parse(seasonsHtml, mirror.get())
                val (seriesRootHtml, rootWatchedIds) = root.await()
                val seriesTitleRu = guideDocument
                    .selectFirst(".title-block .title-ru, h1.title-ru, h1")
                    .textOrEmpty()
                    .ifBlank { fallbackSeriesTitle(seriesRootUrl) }

                val posterUrl = guideDocument.lostFilmImagePath(".main_poster img", mirror.get())
                    ?: Jsoup.parse(
                        seriesRootHtml,
                        mirror.get(),
                    ).lostFilmImagePath(".main_poster img", mirror.get())

                SeriesGuideResult.Success(
                    guide = SeriesGuide(
                        seriesTitleRu = seriesTitleRu,
                        posterUrl = posterUrl,
                        selectedEpisodeDetailsUrl = normalizedDetailsUrl,
                        seasons = seasonEpisodesParser.parseGuide(
                            document = guideDocument,
                            watchedEpisodeIds = rootWatchedIds + watchedEpisodeIdsFromMarks,
                        ),
                    ),
                )
            }
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: IOException) {
            SeriesGuideResult.Error(exception.message ?: strings[R.string.guide_failed])
        } catch (exception: IllegalStateException) {
            SeriesGuideResult.Error(exception.message ?: strings[R.string.guide_failed])
        }
    }

    /**
     * Серия, на которой логично открыть сериал из каталога: первая непросмотренная,
     * иначе последняя. Без авторизации отметок о просмотре нет, поэтому анонимному
     * зрителю показываем последнюю серию.
     */
    suspend fun resolveEntryEpisodeUrl(seriesUrl: String, strings: AppStrings): String? {
        val guide = (loadSeriesGuide(seriesUrl, strings) as? SeriesGuideResult.Success)?.guide
        val episodes = guide?.seasons
            ?.sortedBy { it.seasonNumber }
            ?.flatMap { season -> season.episodes.sortedBy { it.episodeNumber } }
            .orEmpty()
        val latest = episodes.lastOrNull()
        val entryEpisode = when {
            latest == null -> null
            !hasAuthenticatedSession() -> latest
            else -> episodes.firstOrNull { !it.isWatched } ?: latest
        }
        return entryEpisode?.detailsUrl
    }

    suspend fun loadSeriesOverview(detailsUrl: String, strings: AppStrings): SeriesOverviewResult {
        val normalizedDetailsUrl = resolveUrl(detailsUrl, mirror.get())
        val seriesRootUrl = seriesRootUrl(normalizedDetailsUrl, mirror)
            ?: return SeriesOverviewResult.Error(strings[R.string.overview_unavailable])

        return try {
            val overviewHtml = anonymousHttpClient.fetchDetails(seriesRootUrl)
            val parsedOverview = withContext(Dispatchers.Default) {
                seriesOverviewParser.parse(
                    html = overviewHtml,
                    seriesUrl = seriesRootUrl,
                )
            }
            SeriesOverviewResult.Success(overview = parsedOverview)
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: IOException) {
            SeriesOverviewResult.Error(exception.message ?: strings[R.string.overview_failed])
        } catch (exception: IllegalStateException) {
            SeriesOverviewResult.Error(exception.message ?: strings[R.string.overview_failed])
        }
    }

    private fun fallbackSeriesTitle(seriesRootUrl: String): String = seriesRootUrl
        .removePrefix("${mirror.get()}/series/")
        .trim('/')
        .replace('_', ' ')
        .normalizeText()
}
