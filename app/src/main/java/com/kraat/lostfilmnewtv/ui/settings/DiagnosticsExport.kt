package com.kraat.lostfilmnewtv.ui.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LifecycleStartEffect
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.data.settings.saveDiagnostics
import com.kraat.lostfilmnewtv.data.settings.serveDiagnostics
import com.kraat.lostfilmnewtv.ui.auth.QrCodeGenerator
import com.kraat.lostfilmnewtv.ui.components.TvDialog
import com.kraat.lostfilmnewtv.ui.components.tvPanelSurface
import com.kraat.lostfilmnewtv.ui.home.requestFocusWhenReady
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTypography
import com.kraat.lostfilmnewtv.ui.theme.TextPrimary
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private const val DOWNLOAD_TIMEOUT_MS = 300_000L

private enum class ExportStep { CHOOSE, PHONE, FILE }

@Composable
internal fun DiagnosticsExport(reports: Flow<String>) {
    var report by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(reports) { reports.collect { report = it } }
    report?.let { text ->
        LifecycleEventEffect(Lifecycle.Event.ON_STOP) { report = null }
        TvDialog(onDismissRequest = { report = null }) {
            DiagnosticsContent(text) { report = null }
        }
    }
}

@Composable
private fun DiagnosticsContent(report: String, onClose: () -> Unit) {
    var step by remember { mutableStateOf(ExportStep.CHOOSE) }
    val focus = remember(step) { FocusRequester() }
    LaunchedEffect(focus) { requestFocusWhenReady(focus) }
    Column(
        modifier = Modifier.width(400.dp).tvPanelSurface(gradient = true).padding(18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            stringResource(R.string.settings_send_diagnostics_title),
            color = TextPrimary,
            style = LostFilmTypography.PanelTitle,
        )
        when (step) {
            ExportStep.CHOOSE -> {
                SettingsRowButton(
                    title = stringResource(R.string.diagnostics_phone),
                    value = "",
                    onClick = { step = ExportStep.PHONE },
                    modifier = Modifier.focusRequester(focus),
                )
                SettingsRowButton(
                    title = stringResource(R.string.diagnostics_save),
                    value = "",
                    onClick = { step = ExportStep.FILE },
                )
            }
            ExportStep.PHONE -> PhoneDownload(report)
            ExportStep.FILE -> FileExport(report)
        }
        SettingsRowButton(
            title = stringResource(R.string.action_close),
            value = "",
            onClick = onClose,
            modifier = if (step == ExportStep.CHOOSE) Modifier else Modifier.focusRequester(focus),
        )
    }
}

@Composable
private fun PhoneDownload(report: String) {
    var url by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf(R.string.diagnostics_network) }
    val scope = rememberCoroutineScope()
    LifecycleStartEffect(report) {
        val download = scope.launch {
            message = try {
                withTimeoutOrNull(DOWNLOAD_TIMEOUT_MS) {
                    withContext(Dispatchers.IO) { serveDiagnostics(report) { url = it } }
                }
                R.string.diagnostics_expired
            } catch (_: IOException) {
                R.string.diagnostics_network_error
            } catch (_: SecurityException) {
                R.string.diagnostics_network_error
            }
            url = null
        }
        onStopOrDispose { download.cancel() }
    }
    Text(stringResource(message), color = TextPrimary)
    url?.let { link ->
        Image(
            bitmap = remember(link) { QrCodeGenerator.generateImageBitmap(link, 320) },
            contentDescription = stringResource(R.string.diagnostics_phone),
            modifier = Modifier.size(172.dp),
        )
    }
}

@Composable
private fun FileExport(report: String) {
    val context = LocalContext.current
    var path by remember { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(report) {
        path = try {
            withContext(Dispatchers.IO) { saveDiagnostics(context, report) }
        } catch (_: IOException) {
            null
        } catch (_: SecurityException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        } catch (_: android.database.SQLException) {
            null
        }
        failed = path == null
    }
    val message = when {
        failed -> stringResource(R.string.diagnostics_save_error)
        path != null -> stringResource(R.string.diagnostics_saved, path.orEmpty())
        else -> stringResource(R.string.diagnostics_saving)
    }
    Text(message, color = TextPrimary)
}
