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
    source: ReleaseDetailsLoader.Source,
    private val anonymousHttpClient: LostFilmHttpClient,
    private val seasonEpisodesParser: LostFilmSeasonEpisodesParser,
    private val seriesOverviewParser: LostFilmSeriesOverviewParser,
) {
    private val httpClient = source.httpClient
    private val mirror = source.mirror
    private val hasAuthenticatedSession = source.hasAuthenticatedSession
    private val readContext = source.readContext
    private val overviews = SingleFlight<Pair<ReadContext, String>, SeriesOverviewResult>()
    private val guides = SingleFlight<Pair<ReadContext, String>, SeriesGuideResult>()

    suspend fun loadSeriesGuide(detailsUrl: String, strings: AppStrings): SeriesGuideResult {
        val normalizedDetailsUrl = resolveUrl(detailsUrl, mirror.get())
        val seriesRootUrl = seriesRootUrl(normalizedDetailsUrl, mirror)
            ?: return SeriesGuideResult.Error(strings[R.string.guide_unavailable])
        val context = readContext()
        return guides.readPage(context, seriesRootUrl) {
            fetchGuide(seriesRootUrl, context, strings)
        }.let { result ->
            if (result is SeriesGuideResult.Success) {
                result.copy(
                    guide = result.guide.copy(selectedEpisodeDetailsUrl = normalizedDetailsUrl),
                )
            } else {
                result
            }
        }
    }

    private suspend fun fetchGuide(
        seriesRootUrl: String,
        context: ReadContext,
        strings: AppStrings,
    ): SeriesGuideResult {
        val seasonsUrl = "${seriesRootUrl.trimEnd('/')}/seasons"

        return try {
            withContext(Dispatchers.Default) {
                val root = async {
                    val html = httpClient.fetchDetails(seriesRootUrl)
                    seasonEpisodesParser.parseGuideRoot(html)
                }
                val seasonsHtml = httpClient.fetchDetails(seasonsUrl)
                val watchedEpisodeIdsFromMarks = loadWatchedMarks(seasonsUrl, seasonsHtml)
                val (rootPoster, rootWatchedIds) = root.await()
                context.checkCurrent(readContext())
                val guideDocument = Jsoup.parse(seasonsHtml, mirror.get())
                val seriesTitleRu = guideDocument
                    .selectFirst(".title-block .title-ru, h1.title-ru, h1")
                    .textOrEmpty()
                    .ifBlank { fallbackSeriesTitle(seriesRootUrl) }

                val posterUrl = guideDocument.lostFilmImagePath(".main_poster img", mirror.get())
                    ?: rootPoster

                SeriesGuideResult.Success(
                    guide = SeriesGuide(
                        seriesTitleRu = seriesTitleRu,
                        posterUrl = posterUrl,
                        selectedEpisodeDetailsUrl = seriesRootUrl,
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
            SeriesGuideResult.Error(strings.loadError(exception, R.string.guide_failed))
        } catch (exception: IllegalStateException) {
            SeriesGuideResult.Error(strings.loadError(exception, R.string.guide_failed))
        }
    }

    private suspend fun loadWatchedMarks(seasonsUrl: String, seasonsHtml: String): Set<String> {
        val serialId = if (hasAuthenticatedSession()) {
            seasonEpisodesParser.parseSerialId(seasonsHtml)
        } else {
            null
        }
        if (serialId == null) return emptySet()
        return try {
            val marks = httpClient.fetchSeasonWatchedEpisodeMarks(
                refererUrl = seasonsUrl,
                serialId = serialId,
            )
            seasonEpisodesParser.parseWatchedEpisodeIds(marks).orEmpty()
        } catch (e: IOException) {
            Log.w(TAG, "Failed to fetch watched marks for series guide", e)
            emptySet()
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

        return overviews.readPage(readContext(), seriesRootUrl) {
            fetchOverview(seriesRootUrl, strings)
        }
    }

    private suspend fun fetchOverview(
        seriesRootUrl: String,
        strings: AppStrings,
    ): SeriesOverviewResult = try {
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
        SeriesOverviewResult.Error(strings.loadError(exception, R.string.overview_failed))
    } catch (exception: IllegalStateException) {
        SeriesOverviewResult.Error(strings.loadError(exception, R.string.overview_failed))
    }

    private fun fallbackSeriesTitle(seriesRootUrl: String): String = seriesRootUrl
        .removePrefix("${mirror.get()}/series/")
        .trim('/')
        .replace('_', ' ')
        .normalizeText()
}
