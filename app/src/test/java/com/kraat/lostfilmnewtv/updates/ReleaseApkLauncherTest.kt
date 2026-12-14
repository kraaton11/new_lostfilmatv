package com.kraat.lostfilmnewtv.updates

import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ReleaseApkLauncherTest {

    @Test
    fun cancellationResetsDownloadingAndRemovesPartialFile() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody(checksumPaddedTo(64)))
            server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
            val context = RecordingContext(ApplicationProvider.getApplicationContext())
            val launcher = TestReleaseApkLauncher(context, OkHttpClient())
            val changes = mutableListOf<Boolean>()
            val url = server.url("/app.apk").toString()
            val job = launch(Dispatchers.IO) { launcher.launch(url, { changes.add(it) }) }
            repeat(2) { checkNotNull(server.takeRequest(5, java.util.concurrent.TimeUnit.SECONDS)) }
            job.cancelAndJoin()
            assertEquals(listOf(true, false), changes)
            val files = context.cacheDir.resolve("updates").listFiles().orEmpty()
            assertFalse(files.any { it.extension == "part" })
        }
    }

    @Test
    fun launch_rejectsTruncatedApkAndRemovesPartialFile() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody(checksumPaddedTo(64)))
            server.enqueue(
                MockResponse().setBody("fake-apk-payload")
                    .setHeader("Content-Length", "100")
                    .setSocketPolicy(SocketPolicy.DISCONNECT_AT_END),
            )
            val context = RecordingContext(ApplicationProvider.getApplicationContext())
            val launcher = TestReleaseApkLauncher(context, OkHttpClient())

            assertEquals(ApkLaunchResult.FAILED, launcher.launch(server.url("/app.apk").toString()))
            assertEquals(null, context.startedIntent)
            assertTrue(context.cacheDir.resolve("updates").listFiles().orEmpty().isEmpty())
        }
    }

    @Test
    fun launch_acceptsOneKiBChecksumAndReportsCompletionAfterDownload() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody(checksumPaddedTo(1024)))
            server.enqueue(MockResponse().setBody("fake-apk-payload"))
            val context = RecordingContext(ApplicationProvider.getApplicationContext())
            val launcher = TestReleaseApkLauncher(context, OkHttpClient())
            val progress = mutableListOf<Int>()

            val launched = launcher.launch(server.url("/app.apk").toString()) { progress.add(it) }

            assertEquals(ApkLaunchResult.OPENED, launched)
            assertEquals(100, progress.last())
            assertEquals(99, progress.dropLast(1).last())
            assertTrue(progress.dropLast(1).all { it in 0..99 })
        }
    }

    @Test
    fun launch_rejectsOversizedChecksumBeforeRequestingApk() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody(checksumPaddedTo(1025)))
            server.enqueue(MockResponse().setBody("fake-apk-payload"))
            val context = RecordingContext(ApplicationProvider.getApplicationContext())
            val launcher = TestReleaseApkLauncher(context, OkHttpClient())

            val result = launcher.launch(server.url("/app.apk").toString())
            assertEquals(ApkLaunchResult.CHECKSUM_FAILED, result)
            assertEquals(1, server.requestCount)
            assertEquals(null, context.startedIntent)
        }
    }

    private fun checksumPaddedTo(bytes: Int): String =
        java.security.MessageDigest.getInstance("SHA-256")
            .digest("fake-apk-payload".encodeToByteArray())
            .joinToString("") { "%02x".format(it) }
            .padEnd(bytes)

    @Test
    fun launch_rejectsInvalidChecksum() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("0".repeat(64)))
            server.enqueue(MockResponse().setBody("fake-apk-payload"))
            val context = RecordingContext(ApplicationProvider.getApplicationContext())
            val launcher = TestReleaseApkLauncher(context, OkHttpClient())

            val result = launcher.launch(server.url("/app.apk").toString())
            assertEquals(ApkLaunchResult.CHECKSUM_FAILED, result)
            assertEquals(null, context.startedIntent)
        }
    }

    @Test
    fun hasEnoughDiskSpace_usesExistingCacheDirWhenUpdatesDirMissing() {
        val base = ApplicationProvider.getApplicationContext<Context>()
        val updatesDir = File(base.cacheDir, "updates")
        if (updatesDir.exists()) {
            updatesDir.deleteRecursively()
        }
        val launcher = DiskSpaceCheckReleaseApkLauncher(base)

        assertTrue(base.cacheDir.freeSpace > 0)
        assertTrue(launcher.canDownload())
    }

    @Test
    fun launch_downloadsApkAndStartsInstallIntent() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse().setBody(
                java.security.MessageDigest.getInstance("SHA-256")
                    .digest("fake-apk-payload".encodeToByteArray())
                    .joinToString("") { "%02x".format(it) } + "  app.apk\n",
            ),
        )
        server.enqueue(MockResponse().setBody("fake-apk-payload"))
        server.start()
        val base = ApplicationProvider.getApplicationContext<Context>()
        val context = RecordingContext(base)
        val launcher = TestReleaseApkLauncher(
            context = context,
            httpClient = OkHttpClient(),
        )

        val result = launcher.launch(server.url("/app.apk").toString())

        assertEquals(ApkLaunchResult.OPENED, result)
        assertEquals(Intent.ACTION_VIEW, context.startedIntent?.action)
        assertEquals("application/vnd.android.package-archive", context.startedIntent?.type)
        assertEquals("content", context.startedIntent?.data?.scheme)
        server.shutdown()
    }

    @Test
    fun launch_removesFilesLeftByPreviousDownloads() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse().setBody(
                    java.security.MessageDigest.getInstance("SHA-256")
                        .digest("fake-apk-payload".encodeToByteArray())
                        .joinToString("") { "%02x".format(it) } + "  app.apk\n",
                ),
            )
            server.enqueue(MockResponse().setBody("fake-apk-payload"))
            val context = RecordingContext(ApplicationProvider.getApplicationContext())
            val updatesDir = context.cacheDir.resolve("updates").apply { mkdirs() }
            val staleApk = updatesDir.resolve("release-old.apk").apply { writeText("old apk") }
            val stalePart = updatesDir.resolve("release-old.part").apply { writeText("old part") }
            val launcher = TestReleaseApkLauncher(context, OkHttpClient())

            assertEquals(ApkLaunchResult.OPENED, launcher.launch(server.url("/app.apk").toString()))

            assertFalse(staleApk.exists())
            assertFalse(stalePart.exists())
            // Остаётся только свежескачанный APK, кэш не растёт от обновления к обновлению.
            assertEquals(1, updatesDir.listFiles().orEmpty().size)
        }
    }

    @Test
    fun launch_rejectsApkWithMismatchedSignatureAndDeletesFile() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse().setBody(
                java.security.MessageDigest.getInstance("SHA-256")
                    .digest("fake-apk-payload".encodeToByteArray())
                    .joinToString("") { "%02x".format(it) } + "  app.apk\n",
            ),
        )
        server.enqueue(MockResponse().setBody("fake-apk-payload"))
        server.start()
        val base = ApplicationProvider.getApplicationContext<Context>()
        val context = RecordingContext(base)
        val launcher = TestReleaseApkLauncher(
            context = context,
            httpClient = OkHttpClient(),
            apkVerified = false,
        )

        val result = launcher.launch(server.url("/app.apk").toString())

        assertEquals(ApkLaunchResult.PACKAGE_REJECTED, result)
        assertEquals(null, context.startedIntent)
        val updatesDir = context.cacheDir.resolve("updates")
        assertTrue(updatesDir.listFiles().orEmpty().isEmpty())
        server.shutdown()
    }

    @Test
    fun launch_rejectsMissingChecksumBeforeRequestingApk() = runBlocking {
        val server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(404))
        server.start()
        val base = ApplicationProvider.getApplicationContext<Context>()
        val context = RecordingContext(base)
        val launcher = TestReleaseApkLauncher(context, OkHttpClient())

        val result = launcher.launch(server.url("/missing.apk").toString())

        assertEquals(ApkLaunchResult.CHECKSUM_FAILED, result)
        assertEquals(1, server.requestCount)
        assertEquals(null, context.startedIntent)
        server.shutdown()
    }

    @Test
    fun launch_fails_whenUrlIsNotHttps() = runBlocking {
        val base = ApplicationProvider.getApplicationContext<Context>()
        val context = RecordingContext(base)
        val launcher = ReleaseApkLauncher(
            appContext = context,
            httpClient = OkHttpClient(),
            ioDispatcher = Dispatchers.Unconfined,
            mainDispatcher = Dispatchers.Unconfined,
        )

        val result = launcher.launch("http://example.test/app.apk")

        assertEquals(ApkLaunchResult.FAILED, result)
        assertEquals(null, context.startedIntent)
    }

    @Test
    fun launch_fails_whenHttpsUrlIsNotExpectedGitHubDownload() = runBlocking {
        val base = ApplicationProvider.getApplicationContext<Context>()
        val context = RecordingContext(base)
        val launcher = ReleaseApkLauncher(
            appContext = context,
            httpClient = OkHttpClient(),
            ioDispatcher = Dispatchers.Unconfined,
            mainDispatcher = Dispatchers.Unconfined,
        )

        val result = launcher.launch("https://evil.example/app.apk")

        assertEquals(ApkLaunchResult.FAILED, result)
        assertEquals(null, context.startedIntent)
    }

    @Test
    fun launch_fails_whenDiskSpaceInsufficient() = runBlocking {
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody("fake-apk-payload"))
        server.start()
        val base = ApplicationProvider.getApplicationContext<Context>()
        val context = RecordingContext(base)
        val launcher = object : ReleaseApkLauncher(
            appContext = context,
            httpClient = OkHttpClient(),
            ioDispatcher = Dispatchers.Unconfined,
            mainDispatcher = Dispatchers.Unconfined,
        ) {
            override fun hasEnoughDiskSpace(): Boolean = false
            override fun isAllowedDirectDownloadUrl(url: HttpUrl): Boolean = true
        }

        val result = launcher.launch(server.url("/app.apk").toString())

        assertEquals(ApkLaunchResult.NO_SPACE, result)
        assertEquals(null, context.startedIntent)
        server.shutdown()
    }
}

/**
 * Robolectric не подставляет meta-data FileProvider; проверяем скачивание и intent без реального FileProvider.
 */
private class TestReleaseApkLauncher(
    private val context: Context,
    httpClient: OkHttpClient,
    private val apkVerified: Boolean = true,
) : ReleaseApkLauncher(context, httpClient, Dispatchers.Unconfined, Dispatchers.Unconfined) {
    override fun verifyDownloadedApk(apkFile: File): Boolean = apkVerified

    override fun hasEnoughDiskSpace(): Boolean = true

    override fun isAllowedDirectDownloadUrl(url: HttpUrl): Boolean = true

    override fun startPackageInstaller(apkFile: File): Boolean {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(
                Uri.parse("content://${context.packageName}.fileprovider/updates/app-update.apk"),
                "application/vnd.android.package-archive",
            )
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (context !is android.app.Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        context.startActivity(intent)
        return true
    }
}

private class RecordingContext(base: Context) : ContextWrapper(base) {
    private val packageManager = mock(PackageManager::class.java)
    var startedIntent: Intent? = null

    override fun getPackageManager(): PackageManager = packageManager

    override fun startActivity(intent: Intent?) {
        startedIntent = intent
    }
}

private class DiskSpaceCheckReleaseApkLauncher(context: Context) :
    ReleaseApkLauncher(
        appContext = context,
        httpClient = OkHttpClient(),
        ioDispatcher = Dispatchers.Unconfined,
        mainDispatcher = Dispatchers.Unconfined,
    ) {
    fun canDownload(): Boolean = hasEnoughDiskSpace()
}
