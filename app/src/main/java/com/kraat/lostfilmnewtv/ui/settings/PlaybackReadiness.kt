package com.kraat.lostfilmnewtv.ui.settings

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.ui.theme.HomeAccentGold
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
internal fun PlaybackReadiness(modifier: Modifier, onFocused: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var info by remember { mutableStateOf<PlayerInfo?>(null) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        scope.launch { info = withContext(Dispatchers.IO) { playerInfo(context) } }
    }
    var focused by remember { mutableStateOf(false) }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag(SettingsFocusTarget.Readiness.toTag())
            .onFocusChanged {
                focused = it.isFocused
                if (focused) onFocused()
            }
            .focusable()
            .border(
                2.dp,
                if (focused) HomeAccentGold else Color.Transparent,
                RoundedCornerShape(12.dp),
            )
            .padding(10.dp),
    ) {
        SettingsGroupLabel(stringResource(R.string.settings_ready), HomeAccentGold)
        val current = info
        SettingsOverviewValue(
            when {
                current == null -> "…"
                current.player == null -> stringResource(R.string.settings_player_unknown)
                else -> stringResource(R.string.settings_player, current.player)
            },
        )
        SettingsOverviewValue(
            when (current?.playlists) {
                null -> "…"
                true -> stringResource(R.string.settings_vimu_supported)
                false -> stringResource(R.string.settings_vimu_missing)
            },
        )
        SettingsOverviewValue(
            when (current?.overlay) {
                null -> "…"
                true -> stringResource(R.string.settings_overlay_yes)
                false -> stringResource(R.string.settings_overlay_no)
            },
        )
    }
}
