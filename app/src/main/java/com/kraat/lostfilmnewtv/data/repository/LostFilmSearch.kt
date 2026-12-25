package com.kraat.lostfilmnewtv.data.repository

import com.kraat.lostfilmnewtv.AppStrings
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.data.network.LostFilmHttpClient
import com.kraat.lostfilmnewtv.data.parser.LostFilmSearchParser
import com.kraat.lostfilmnewtv.data.parser.normalizeText
import java.io.IOException
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val searchWhitespaceRegex = Regex("""\s+""")

internal class LostFilmSearch(
    private val strings: AppStrings,
    private val anonymousHttpClient: LostFilmHttpClient,
    private val searchParser: LostFilmSearchParser,
) {
    suspend fun search(query: String): SearchResultsResult {
        val normalizedQuery = query.normalizeSearchQuery()
        if (normalizedQuery.length < 2) {
            return SearchResultsResult.Success(
                query = normalizedQuery,
                items = emptyList(),
            )
        }

        return try {
            val encodedQuery = URLEncoder.encode(normalizedQuery, StandardCharsets.UTF_8.toString())
                .replace("+", "%20")
            val html = anonymousHttpClient.fetchDetails("/search/?q=$encodedQuery")
            val parsedItems = withContext(Dispatchers.Default) {
                searchParser.parse(html)
            }

            SearchResultsResult.Success(
                query = normalizedQuery,
                items = parsedItems,
            )
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: IOException) {
            SearchResultsResult.Error(
                query = normalizedQuery,
                message = strings.loadError(exception, R.string.search_failed),
            )
        } catch (exception: IllegalStateException) {
            SearchResultsResult.Error(
                query = normalizedQuery,
                message = strings.loadError(exception, R.string.search_failed),
            )
        }
    }
}

private fun String.normalizeSearchQuery(): String =
    normalizeText().replace(searchWhitespaceRegex, " ")
