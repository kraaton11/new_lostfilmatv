package com.kraat.lostfilmnewtv.playback

import android.app.Activity
import android.content.Intent
import androidx.activity.result.ActivityResult
import com.kraat.lostfilmnewtv.platform.torrserve.TorrentServerClient
import com.kraat.lostfilmnewtv.platform.torrserve.normalizeServerBaseUrl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

private val torrentHash = Regex("[0-9a-fA-F]{40}")

// MatriX returns the player's ACTION_VIEW intent, not the server configuration.
internal fun matrixStreamOrigin(result: ActivityResult): String? {
    val data = result.data
    val stream = data?.dataString?.toHttpUrlOrNull() ?: return null
    val valid = result.resultCode == Activity.RESULT_OK &&
        data.action == Intent.ACTION_VIEW &&
        stream.username.isEmpty() &&
        stream.password.isEmpty() &&
        stream.encodedPath.startsWith("/stream/") &&
        torrentHash.matches(stream.queryParameter("link").orEmpty()) &&
        (stream.queryParameter("index")?.toIntOrNull() ?: 0) > 0
    return if (valid) normalizeServerBaseUrl(stream.toString()) else null
}

internal suspend fun learnMatrixAddress(
    result: ActivityResult,
    preferences: PlaybackPreferencesStore,
    client: TorrentServerClient,
): Boolean {
    val base = matrixStreamOrigin(result)
    if (base == null || !preferences.needsMatrixAddress()) return false
    val probe = withContext(Dispatchers.IO) {
        val echo = client.probeMatrix(base)
        if (echo.available) echo else client.probeMatrixSettings(echo, null)
    }
    return probe.available && preferences.saveMatrixAddressIfUnset(probe.baseUrl)
}
