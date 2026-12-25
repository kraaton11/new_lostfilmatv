package com.kraat.lostfilmnewtv.ui.settings

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.kraat.lostfilmnewtv.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class PlayerInfo(val player: String?, val playlists: Boolean, val overlay: Boolean)

private fun playerInfo(context: Context): PlayerInfo {
    val packages = context.packageManager
    val stream = "http://127.0.0.1/stream".toUri()
    val video = Intent(Intent.ACTION_VIEW).setDataAndType(stream, "video/*")
    val preferred = video.resolveActivity(context.packageManager)
        ?.takeUnless { it.packageName == "android" }
    val player = preferred?.let {
        try {
            packages.getActivityInfo(it, 0).loadLabel(packages).toString()
        } catch (_: android.content.pm.PackageManager.NameNotFoundException) {
            null
        }
    }
    val playlists = Intent(Intent.ACTION_VIEW).setPackage("net.gtvbox.videoplayer")
        .setDataAndType(stream, "application/vnd.gtvbox.filelist")
        .resolveActivity(packages) != null
    return PlayerInfo(player, playlists, Settings.canDrawOverlays(context))
}

@Composable
internal fun PlaybackReadiness() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var info by remember { mutableStateOf<PlayerInfo?>(null) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        scope.launch { info = withContext(Dispatchers.IO) { playerInfo(context) } }
    }
    val current = info ?: return
    SettingsGroupLabel(stringResource(R.string.settings_ready))
    SettingsOverviewValue(
        current.player?.let { stringResource(R.string.settings_player, it) }
            ?: stringResource(R.string.settings_player_unknown),
    )
    SettingsOverviewValue(
        stringResource(
            if (current.playlists) {
                R.string.settings_vimu_supported
            } else {
                R.string.settings_vimu_missing
            },
        ),
    )
    SettingsOverviewValue(
        stringResource(
            if (current.overlay) R.string.settings_overlay_yes else R.string.settings_overlay_no,
        ),
    )
}
