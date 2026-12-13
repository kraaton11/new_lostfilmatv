package com.kraat.lostfilmnewtv.data.network

import com.kraat.lostfilmnewtv.data.auth.SessionStore
import com.kraat.lostfilmnewtv.data.mirror.LostFilmBaseUrl
import com.kraat.lostfilmnewtv.data.model.CatalogSort
import com.kraat.lostfilmnewtv.data.model.FavoriteToggleNetworkResult
import com.kraat.lostfilmnewtv.data.model.LostFilmCookie
import com.kraat.lostfilmnewtv.data.model.LostFilmSession
import com.kraat.lostfilmnewtv.data.model.SeriesStatus
import com.kraat.lostfilmnewtv.data.parser.BASE_URL
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import okio.Source
import okio.Timeout
import okio.buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class AuthenticatedLostFilmHttpClientTest {

    @Test
    fun torrentPage_cancelsCallDuringBodyRead() = runTest {
        val readingBody = CompletableDeferred<Call>()
        val body = object : ResponseBody() {
            private val source = object : Source {
                override fun read(sink: Buffer, byteCount: Long): Long {
                    val call = checkNotNull(activeCall)
                    readingBody.complete(call)
                    val deadline = System.nanoTime() + 5_000_000_000L
                    while (!call.isCanceled() && System.nanoTime() < deadline) Thread.sleep(10)
                    throw IOException("Body read interrupted")
                }

                override fun timeout() = Timeout.NONE
                override fun close() = Unit
            }.buffer()

            var activeCall: Call? = null
            override fun contentType() = null
            override fun contentLength() = -1L
            override fun source() = source
        }
        val client = AuthenticatedLostFilmHttpClient(
            mirror = LostFilmBaseUrl(),
            okHttpClient = OkHttpClient.Builder().addInterceptor { chain ->
                body.activeCall = chain.call()
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(body)
                    .build()
            }.build(),
        )

        val request = launch { client.fetchTorrentPage("https://n.tracktor.site/test") }
        val call = readingBody.await()
        request.cancelAndJoin()

        assertTrue(call.isCanceled())
    }

    @Test
    fun watchedMarks_httpErrorOmitsResponseBody() = runTest {
        val client = AuthenticatedLostFilmHttpClient(
            mirror = LostFilmBaseUrl(),
            okHttpClient = OkHttpClient.Builder().addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(500)
                    .message("Server error")
                    .body("private-response-content".toResponseBody())
                    .build()
            }.build(),
        )

        val failure = runCatching {
            client.fetchSeasonWatchedEpisodeMarks("/series/test/", "42")
        }.exceptionOrNull()

        assertTrue(failure is IOException)
        assertEquals("HTTP 500 for $BASE_URL/ajaxik.php", failure?.message)
    }

    @Test
    fun fetchDetails_addsCookieHeader_whenSessionExists() = runTest {
        var capturedRequest: Request? = null
        val client = AuthenticatedLostFilmHttpClient(
            mirror = LostFilmBaseUrl(),
            sessionStore = FakeSessionStore(
                LostFilmSession(
                    cookies = listOf(
                        LostFilmCookie("lf_session", "cookie-value", ".lostfilm.today"),
                        LostFilmCookie("uid", "42", ".lostfilm.today"),
                    ),
                ),
            ),
            okHttpClient = recordingClient { request ->
                capturedRequest = request
                "ok"
            },
        )

        client.fetchDetails("https://www.lostfilm.today/series/test")

        val request = requireNotNull(capturedRequest)
        assertEquals("lf_session=cookie-value; uid=42", request.header("Cookie"))
    }

    @Test
    fun fetchDetails_skipsCookieHeader_whenSessionMissing() = runTest {
        var capturedRequest: Request? = null
        val client = AuthenticatedLostFilmHttpClient(
            mirror = LostFilmBaseUrl(),
            sessionStore = FakeSessionStore(null),
            okHttpClient = recordingClient { request ->
                capturedRequest = request
                "ok"
            },
        )

        client.fetchDetails("https://www.lostfilm.today/series/test")

        val request = requireNotNull(capturedRequest)
        assertEquals(null, request.header("Cookie"))
    }

    @Test
    fun fetchSchedulePage_requestsFilteredSchedulePage() = runTest {
        var capturedRequest: Request? = null
        val client = AuthenticatedLostFilmHttpClient(
            mirror = LostFilmBaseUrl(),
            sessionStore = FakeSessionStore(null),
            okHttpClient = recordingClient { request ->
                capturedRequest = request
                "ok"
            },
        )

        client.fetchSchedulePage()

        val request = requireNotNull(capturedRequest)
        assertEquals("https://www.lostfilm.today/schedule/my_0/type_0", request.url.toString())
    }

    @Test
    fun catalogAndSchedulePages_useConfiguredMirror() = runTest {
        var capturedRequest: Request? = null
        val mirror = LostFilmBaseUrl().apply { set("https://www.lostfilm.tv") }
        val client = OkHttpLostFilmHttpClient(
            sessionStore = FakeSessionStore(null),
            okHttpClient = recordingClient { request ->
                capturedRequest = request
                "[]"
            },
            mirror = mirror,
        )

        client.fetchMoviesPage(pageNumber = 2, sort = CatalogSort.Rating)
        assertEquals(
            "https://www.lostfilm.tv/movies/?type=search&s=1&t=0&o=20",
            requireNotNull(capturedRequest).url.toString(),
        )

        client.fetchSchedulePage()
        assertEquals(
            "https://www.lostfilm.tv/schedule/my_0/type_0",
            requireNotNull(capturedRequest).url.toString(),
        )

        client.fetchSeriesCatalogPage(
            pageNumber = 2,
            sort = CatalogSort.CompletionDate,
            status = SeriesStatus.Completed,
        )

        val seriesRequest = requireNotNull(capturedRequest)
        assertEquals("https://www.lostfilm.tv/ajaxik.php", seriesRequest.url.toString())
        assertEquals("https://www.lostfilm.tv/series/", seriesRequest.header("Referer"))
        val buffer = okio.Buffer()
        requireNotNull(seriesRequest.body).writeTo(buffer)
        assertEquals("act=serial&type=search&o=20&s=4&t=5", buffer.readUtf8())
    }

    @Test
    fun fetchMoviesPage_requestsMoviesSearchWithLatestSort() = runTest {
        var capturedRequest: Request? = null
        val client = AuthenticatedLostFilmHttpClient(
            mirror = LostFilmBaseUrl(),
            sessionStore = FakeSessionStore(null),
            okHttpClient = recordingClient { request ->
                capturedRequest = request
                "ok"
            },
        )

        client.fetchMoviesPage()

        val request = requireNotNull(capturedRequest)
        assertEquals(
            "https://www.lostfilm.today/movies/?type=search&s=6&t=0",
            request.url.toString(),
        )

        client.fetchMoviesPage(pageNumber = 2, sort = CatalogSort.Rating)

        assertEquals(
            "https://www.lostfilm.today/movies/?type=search&s=1&t=0&o=20",
            capturedRequest?.url.toString(),
        )
    }

    @Test
    fun fetchSeriesCatalogPage_postsSeriesSearchWithLatestSort() = runTest {
        var capturedRequest: Request? = null
        val client = AuthenticatedLostFilmHttpClient(
            mirror = LostFilmBaseUrl(),
            sessionStore = FakeSessionStore(null),
            okHttpClient = recordingClient { request ->
                capturedRequest = request
                "[]"
            },
        )

        client.fetchSeriesCatalogPage()

        val request = requireNotNull(capturedRequest)
        assertEquals("https://www.lostfilm.today/ajaxik.php", request.url.toString())
        assertEquals("https://www.lostfilm.today/series/", request.header("Referer"))
        val requestBody = request.body
        assertNotNull(requestBody)
        val buffer = okio.Buffer()
        requestBody!!.writeTo(buffer)
        assertEquals("act=serial&type=search&o=0&s=6&t=0", buffer.readUtf8())

        client.fetchSeriesCatalogPage(
            pageNumber = 2,
            sort = CatalogSort.CompletionDate,
            status = SeriesStatus.Completed,
        )

        requireNotNull(capturedRequest?.body).writeTo(buffer)
        assertEquals("act=serial&type=search&o=20&s=4&t=5", buffer.readUtf8())
    }

    @Test
    fun fetchSeriesCatalogPage_postsFavoriteFilterWithSession() = runTest {
        var capturedRequest: Request? = null
        val client = AuthenticatedLostFilmHttpClient(
            mirror = LostFilmBaseUrl(),
            sessionStore = FakeSessionStore(
                LostFilmSession(
                    listOf(LostFilmCookie("lf_session", "cookie-value", ".lostfilm.today")),
                ),
            ),
            okHttpClient = recordingClient { request ->
                capturedRequest = request
                "{\"data\":[]}"
            },
        )

        client.fetchSeriesCatalogPage(
            pageNumber = 2,
            sort = CatalogSort.Alphabetical,
            status = SeriesStatus.Favorites,
        )

        val request = requireNotNull(capturedRequest)
        assertEquals("https://www.lostfilm.today/ajaxik.php", request.url.toString())
        assertEquals("lf_session=cookie-value", request.header("Cookie"))
        val buffer = okio.Buffer()
        requireNotNull(request.body).writeTo(buffer)
        assertEquals("act=serial&type=search&o=20&s=2&t=99", buffer.readUtf8())
    }

    @Test
    fun fetchDetails_marksSessionExpired_whenCookieBackedRequestLooksAnonymous() = runTest {
        val sessionStore = FakeSessionStore(
            LostFilmSession(
                cookies = listOf(
                    LostFilmCookie("lf_session", "cookie-value", ".lostfilm.today"),
                ),
            ),
        )
        val client = AuthenticatedLostFilmHttpClient(
            mirror = LostFilmBaseUrl(),
            sessionStore = sessionStore,
            okHttpClient = recordingClient {
                """<html><body><form id="lf-login-form"></form></body></html>"""
            },
        )

        client.fetchDetails("https://www.lostfilm.today/series/test")

        assertTrue(sessionStore.expired)
    }

    @Test
    fun fetchDetails_rejectsThirdPartyUrlBeforeSendingCookies() = runTest {
        var capturedRequest: Request? = null
        val client = AuthenticatedLostFilmHttpClient(
            mirror = LostFilmBaseUrl(),
            sessionStore = FakeSessionStore(
                LostFilmSession(
                    cookies = listOf(
                        LostFilmCookie("lf_session", "cookie-value", ".lostfilm.today"),
                    ),
                ),
            ),
            okHttpClient = recordingClient { request ->
                capturedRequest = request
                "ok"
            },
        )

        try {
            client.fetchDetails("https://evil.example/steal")
            fail("Expected third-party URL rejection")
        } catch (_: IOException) {
            assertEquals(null, capturedRequest)
        }
    }

    @Test
    fun fetchNewPage_sendsSessionCookieToUserConfiguredMirror() = runTest {
        var capturedRequest: Request? = null
        val client = OkHttpLostFilmHttpClient(
            sessionStore = FakeSessionStore(
                LostFilmSession(
                    cookies = listOf(
                        LostFilmCookie("lf_session", "cookie-value", ".lostfilm.uno"),
                    ),
                ),
            ),
            okHttpClient = recordingClient { request ->
                capturedRequest = request
                "<html><div class=\"serials-list\"><div class=\"row\"></div></div></html>"
            },
            mirror = LostFilmBaseUrl().apply { set("https://www.lostfilm.uno") },
        )

        client.fetchNewPage(1)

        val request = requireNotNull(capturedRequest)
        assertEquals("https://www.lostfilm.uno/new/", request.url.toString())
        assertEquals("lf_session=cookie-value", request.header("Cookie"))
    }

    @Test
    fun fetchNewPage_sendsSessionCookieToCustomMirrorWithNonDefaultPort() = runTest {
        var capturedRequest: Request? = null
        val client = OkHttpLostFilmHttpClient(
            sessionStore = FakeSessionStore(
                LostFilmSession(
                    cookies = listOf(
                        LostFilmCookie("lf_session", "cookie-value", ".lostfilm.one"),
                    ),
                ),
            ),
            okHttpClient = recordingClient { request ->
                capturedRequest = request
                "<html><div class=\"serials-list\"><div class=\"row\"></div></div></html>"
            },
            mirror = LostFilmBaseUrl().apply { set("https://lostfilm.one:8443") },
        )

        client.fetchNewPage(1)

        val request = requireNotNull(capturedRequest)
        assertEquals("https://lostfilm.one:8443/new/", request.url.toString())
        assertEquals("lf_session=cookie-value", request.header("Cookie"))
    }

    @Test
    fun fetchTorrentPage_doesNotSendSessionCookieToAllowedTorrentHost() = runTest {
        var capturedRequest: Request? = null
        val client = AuthenticatedLostFilmHttpClient(
            mirror = LostFilmBaseUrl(),
            sessionStore = FakeSessionStore(
                LostFilmSession(
                    cookies = listOf(
                        LostFilmCookie("lf_session", "cookie-value", ".lostfilm.today"),
                    ),
                ),
            ),
            okHttpClient = recordingClient { request ->
                capturedRequest = request
                "torrent page"
            },
        )

        client.fetchTorrentPage("https://n.tracktor.site/td.php?s=token")

        val request = requireNotNull(capturedRequest)
        assertEquals(null, request.header("Cookie"))
    }

    @Test
    fun markEpisodeWatched_addsAjaxHeadersAndSessionCookie() = runTest {
        var capturedRequest: Request? = null
        val client = AuthenticatedLostFilmHttpClient(
            mirror = LostFilmBaseUrl(),
            sessionStore = FakeSessionStore(
                LostFilmSession(
                    cookies = listOf(
                        LostFilmCookie("lf_session", "cookie-value", ".lostfilm.today"),
                        LostFilmCookie("uid", "42", ".lostfilm.today"),
                    ),
                ),
            ),
            okHttpClient = OkHttpClient.Builder()
                .addInterceptor { chain ->
                    capturedRequest = chain.request()
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body("""{"result":"on"}""".toResponseBody())
                        .build()
                }
                .build(),
        )

        val marked = client.setEpisodeWatched(
            detailsUrl = "https://www.lostfilm.today/series/Invincible/season_4/episode_1/",
            playEpisodeId = "362009013",
            ajaxSessionToken = "ajax-session-token",
            targetWatched = true,
        )

        assertEquals(true, marked)
        val request = requireNotNull(capturedRequest)
        assertEquals("lf_session=cookie-value; uid=42", request.header("Cookie"))
        assertEquals("XMLHttpRequest", request.header("X-Requested-With"))
        assertEquals(BASE_URL, request.header("Origin"))
        assertEquals(
            "https://www.lostfilm.today/series/Invincible/season_4/episode_1/",
            request.header("Referer"),
        )
        val requestBody = request.body
        assertNotNull(requestBody)
        val buffer = okio.Buffer()
        requestBody!!.writeTo(buffer)
        assertEquals(
            "act=serial&type=markepisode&val=362009013&auto=0&mode=on&session=ajax-session-token",
            buffer.readUtf8(),
        )
    }

    @Test
    fun setEpisodeWatched_offMode_addsAjaxHeadersAndSessionCookie() = runTest {
        var capturedRequest: Request? = null
        val client = AuthenticatedLostFilmHttpClient(
            mirror = LostFilmBaseUrl(),
            sessionStore = FakeSessionStore(
                LostFilmSession(
                    cookies = listOf(
                        LostFilmCookie("lf_session", "cookie-value", ".lostfilm.today"),
                        LostFilmCookie("uid", "42", ".lostfilm.today"),
                    ),
                ),
            ),
            okHttpClient = OkHttpClient.Builder()
                .addInterceptor { chain ->
                    capturedRequest = chain.request()
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body("""{"result":"off"}""".toResponseBody())
                        .build()
                }
                .build(),
        )

        val marked = client.setEpisodeWatched(
            detailsUrl = "https://www.lostfilm.today/series/Invincible/season_4/episode_1/",
            playEpisodeId = "362009013",
            ajaxSessionToken = "ajax-session-token",
            targetWatched = false,
        )

        assertEquals(true, marked)
        val request = requireNotNull(capturedRequest)
        val requestBody = request.body
        assertNotNull(requestBody)
        val buffer = okio.Buffer()
        requestBody!!.writeTo(buffer)
        assertEquals(
            "act=serial&type=markepisode&val=362009013&auto=0&mode=off&session=ajax-session-token",
            buffer.readUtf8(),
        )
    }

    @Test
    fun toggleFavorite_addsAjaxHeadersAndSessionCookie() = runTest {
        var capturedRequest: Request? = null
        val client = AuthenticatedLostFilmHttpClient(
            mirror = LostFilmBaseUrl(),
            sessionStore = FakeSessionStore(
                LostFilmSession(
                    cookies = listOf(
                        LostFilmCookie("lf_session", "cookie-value", ".lostfilm.today"),
                        LostFilmCookie("uid", "42", ".lostfilm.today"),
                    ),
                ),
            ),
            okHttpClient = OkHttpClient.Builder()
                .addInterceptor { chain ->
                    capturedRequest = chain.request()
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body("""{"result":"on"}""".toResponseBody())
                        .build()
                }
                .build(),
        )

        val result = client.toggleFavorite(
            refererUrl = "https://www.lostfilm.today/series/Invincible/",
            favoriteTargetId = 915,
            ajaxSessionToken = "ajax-session-token",
        )

        assertEquals(FavoriteToggleNetworkResult.ToggledOn, result)
        val request = requireNotNull(capturedRequest)
        assertEquals("lf_session=cookie-value; uid=42", request.header("Cookie"))
        assertEquals("XMLHttpRequest", request.header("X-Requested-With"))
        assertEquals(BASE_URL, request.header("Origin"))
        assertEquals(
            "https://www.lostfilm.today/series/Invincible/",
            request.header("Referer"),
        )
        val requestBody = request.body
        assertNotNull(requestBody)
        val buffer = okio.Buffer()
        requestBody!!.writeTo(buffer)
        assertEquals(
            "act=serial&type=follow&id=915&session=ajax-session-token",
            buffer.readUtf8(),
        )
    }

    private class FakeSessionStore(
        private var session: LostFilmSession?,
        var expired: Boolean = false,
    ) : SessionStore {
        private val changesFlow = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

        override suspend fun read(): LostFilmSession? = session
        override suspend fun save(session: LostFilmSession) {
            this.session = session
            expired = false
            changesFlow.tryEmit(Unit)
        }
        override suspend fun markExpired() {
            expired = true
            changesFlow.tryEmit(Unit)
        }
        override suspend fun clear() {
            session = null
            expired = false
            changesFlow.tryEmit(Unit)
        }
        override suspend fun isExpired(): Boolean = expired
        override fun changes(): Flow<Unit> = changesFlow
    }

    private fun recordingClient(body: (Request) -> String): OkHttpClient = OkHttpClient.Builder()
        .addInterceptor { chain ->
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(body(chain.request()).toResponseBody())
                .build()
        }
        .build()
}
