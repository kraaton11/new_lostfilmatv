package com.kraat.lostfilmnewtv.platform.torrserve

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowPackageManager

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TorrServeLauncherTest {

    @Before
    fun resetPackageManagerState() {
        ShadowPackageManager.reset()
    }

    @Test
    fun launch_returns_true_when_resolveActivity_is_not_null() = runBlocking {
        val context = Robolectric.buildActivity(android.app.Activity::class.java).get()
        val shadowPackageManager = org.robolectric.Shadows.shadowOf(context.packageManager)
        val componentName = ComponentName(
            TorrServeLauncher.TORRSERVE_PACKAGE,
            TorrServeLauncher.TORRSERVE_PLAY_ACTIVITY,
        )
        shadowPackageManager.addActivityIfNotPresent(componentName)
        shadowPackageManager.addIntentFilterForActivity(
            componentName,
            IntentFilter(Intent.ACTION_VIEW).apply {
                addDataScheme(Uri.parse("http://example.com/torrent").scheme)
            },
        )

        val launcher = TorrServeLauncher(Dispatchers.Unconfined)
        val result = launcher.launch(context, "http://example.com/torrent", "Test Title", "")

        assertTrue(result)
    }

    @Test
    fun launch_grants_read_permission_for_content_torrent_uri() = runBlocking {
        val activity = Robolectric.buildActivity(android.app.Activity::class.java).get()
        val shadowPackageManager = org.robolectric.Shadows.shadowOf(activity.packageManager)
        val componentName = ComponentName(
            TorrServeLauncher.TORRSERVE_PACKAGE,
            TorrServeLauncher.TORRSERVE_PLAY_ACTIVITY,
        )
        shadowPackageManager.addActivityIfNotPresent(componentName)
        shadowPackageManager.addIntentFilterForActivity(
            componentName,
            IntentFilter(Intent.ACTION_VIEW).apply {
                addDataScheme("content")
                addDataType(TorrServeLauncher.TORRENT_MIME_TYPE)
            },
        )
        val uri = "content://com.kraat.lostfilmnewtv.fileprovider/torrents/test.torrent"

        val launcher = TorrServeLauncher(Dispatchers.Unconfined) { false }
        val result = launcher.launch(activity, uri, "Test Title", "")

        assertTrue(result)
        val startedIntent = org.robolectric.Shadows.shadowOf(activity).nextStartedActivity
        assertEquals("play", startedIntent.getStringExtra("action"))
        assertEquals(Uri.parse(uri), startedIntent.data)
        assertEquals(TorrServeLauncher.TORRENT_MIME_TYPE, startedIntent.type)
        assertTrue(startedIntent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
    }

    @Test
    fun firstMatrixLaunchRequestsResultAndPreservesReadGrant() = runBlocking {
        val activity = Robolectric.buildActivity(android.app.Activity::class.java).get()
        val manager = org.robolectric.Shadows.shadowOf(activity.packageManager)
        val component = ComponentName(
            TorrServeLauncher.TORRSERVE_PACKAGE,
            TorrServeLauncher.TORRSERVE_PLAY_ACTIVITY,
        )
        manager.addActivityIfNotPresent(component)
        manager.addIntentFilterForActivity(
            component,
            IntentFilter(Intent.ACTION_VIEW).apply {
                addDataScheme("content")
                addDataType(TorrServeLauncher.TORRENT_MIME_TYPE)
            },
        )
        val uri = "content://com.kraat.lostfilmnewtv.fileprovider/torrents/test.torrent"
        var request: Intent? = null
        val launcher = TorrServeLauncher(Dispatchers.Unconfined)
        assertTrue(launcher.launchMatrixForResult(activity, uri, "Title", "") { request = it })
        assertEquals(component, request?.component)
        val intent = requireNotNull(request)
        assertEquals(Uri.parse(uri), intent.data)
        assertTrue(intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        assertEquals(0, intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK)
        assertNull(org.robolectric.Shadows.shadowOf(activity).nextStartedActivity)
    }

    @Test
    fun matrixReadsHistoryPreferenceForEachLaunch() = runBlocking {
        val activity = Robolectric.buildActivity(android.app.Activity::class.java).get()
        val manager = org.robolectric.Shadows.shadowOf(activity.packageManager)
        val component = ComponentName(
            TorrServeLauncher.TORRSERVE_PACKAGE,
            TorrServeLauncher.TORRSERVE_PLAY_ACTIVITY,
        )
        manager.addActivityIfNotPresent(component)
        manager.addIntentFilterForActivity(
            component,
            IntentFilter(Intent.ACTION_VIEW).apply { addDataScheme("magnet") },
        )
        var save = false
        val launcher = TorrServeLauncher(Dispatchers.Unconfined) { save }
        val url = "magnet:?xt=urn:btih:0123456789012345678901234567890123456789"
        val shadow = org.robolectric.Shadows.shadowOf(activity)
        assertTrue(launcher.launch(activity, url, "Title", "poster"))
        val intent = shadow.nextStartedActivity
        assertEquals(component, intent.component)
        assertEquals("play", intent.getStringExtra("action"))
        assertEquals(Uri.parse(url), intent.data)
        save = true
        assertTrue(launcher.launch(activity, url, "Title", "poster"))
        assertFalse(shadow.nextStartedActivity.hasExtra("action"))
    }

    @Test
    fun launch_returns_false_when_resolveActivity_is_null() = runBlocking {
        val context = Robolectric.buildActivity(android.app.Activity::class.java).get()

        val launcher = TorrServeLauncher(Dispatchers.Unconfined)
        val result = launcher.launch(context, "http://example.com/torrent", "Test Title", "")

        assertFalse(result)
    }

    @Test
    fun siloStreamOpensInVideoPlayerWithoutTargetingTorrentClient() = runBlocking {
        val activity = Robolectric.buildActivity(android.app.Activity::class.java).get()
        val url = "http://127.0.0.1:8091/api/stream/abc/0"
        val launcher = TorrServeLauncher(Dispatchers.Unconfined)
        assertTrue(launcher.launchVideo(activity, url, "Title"))
        val intent = org.robolectric.Shadows.shadowOf(activity).nextStartedActivity
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals(Uri.parse(url), intent.data)
        assertEquals("video/*", intent.type)
        assertNull(intent.component)
        assertNull(intent.`package`)
    }

    @Test
    fun launch_silo_passes_magnet_to_magnet_activity() = runBlocking {
        val activity = Robolectric.buildActivity(android.app.Activity::class.java).get()
        val shadowPackageManager = org.robolectric.Shadows.shadowOf(activity.packageManager)
        val componentName = ComponentName(
            TorrServeClient.SILO_PACKAGE,
            TorrServeClient.SILO_MAGNET_ACTIVITY,
        )
        shadowPackageManager.addActivityIfNotPresent(componentName)
        shadowPackageManager.addIntentFilterForActivity(
            componentName,
            IntentFilter(Intent.ACTION_VIEW).apply {
                addDataScheme("magnet")
            },
        )
        val url = "magnet:?xt=urn:btih:0123456789012345678901234567890123456789"

        val launcher = TorrServeLauncher(Dispatchers.Unconfined)
        val result = launcher.launch(
            activity,
            url,
            "Test Title",
            "poster-url",
            TorrServeClient.SILO,
        )

        assertTrue(result)
        val startedIntent = org.robolectric.Shadows.shadowOf(activity).nextStartedActivity
        assertEquals(componentName, startedIntent.component)
        assertEquals(Uri.parse(url), startedIntent.data)
        assertNull(startedIntent.type)
        assertEquals("Test Title", startedIntent.getStringExtra("title"))
        assertEquals("poster-url", startedIntent.getStringExtra("poster"))
        assertEquals(
            "play",
            startedIntent.getStringExtra("action"),
        )
        assertEquals(0, startedIntent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
}
