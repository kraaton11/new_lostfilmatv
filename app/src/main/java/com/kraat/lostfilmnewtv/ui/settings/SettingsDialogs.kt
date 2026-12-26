package com.kraat.lostfilmnewtv.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.ui.components.TvDialog
import com.kraat.lostfilmnewtv.ui.components.TvDialogPanel
import com.kraat.lostfilmnewtv.ui.home.requestFocusWhenReady

@Composable
internal fun SettingsConfirmation(
    title: String,
    action: String,
    dismiss: () -> Unit,
    confirm: () -> Unit,
) {
    TvDialog(onDismissRequest = dismiss) {
        TvDialogPanel(title = title) {
            val cancel = remember { FocusRequester() }
            LaunchedEffect(Unit) { requestFocusWhenReady(cancel) }
            SettingsRowButton(
                stringResource(R.string.action_cancel),
                "",
                dismiss,
                Modifier.focusRequester(cancel),
            )
            SettingsRowButton(action, "", {
                dismiss()
                confirm()
            })
        }
    }
}

@Composable
internal fun DraftDialog(state: SettingsUiState, actions: SettingsActions, dismiss: () -> Unit) {
    var submitted by remember { mutableStateOf(false) }
    val busy = state.savingServer || state.savingMirror
    LaunchedEffect(submitted, busy, state.hasDrafts) {
        if (!busy && submitted) {
            if (!state.hasDrafts) actions.onNavigateBack()
            submitted = false
        }
    }
    TvDialog(onDismissRequest = dismiss) {
        TvDialogPanel(title = stringResource(R.string.settings_drafts)) {
            val keep = remember { FocusRequester() }
            LaunchedEffect(Unit) { requestFocusWhenReady(keep) }
            if (state.hasUnsavedTorrServeChanges) {
                SettingsOverviewValue(
                    stringResource(R.string.settings_torrserve_title) +
                        (state.serverWriteError ?: state.torrServeStatusText)?.let {
                            " · $it"
                        }.orEmpty(),
                )
            }
            if (state.hasMirrorDraft) {
                SettingsOverviewValue(
                    stringResource(R.string.settings_mirror_title) +
                        state.lostFilmHostStatusText?.let { " · $it" }.orEmpty(),
                )
            }
            SettingsRowButton(
                stringResource(R.string.settings_continue_editing),
                "",
                dismiss,
                Modifier.focusRequester(keep),
            )
            SettingsRowButton(
                stringResource(R.string.settings_action_save),
                if (busy) stringResource(R.string.settings_saving) else "",
                {
                    if (!busy) {
                        keep.requestFocus()
                        submitted = true
                        if (state.hasUnsavedTorrServeChanges) actions.onSaveTorrServeClick()
                        if (state.hasMirrorDraft) actions.onSaveLostFilmHostClick()
                    }
                },
            )
            SettingsRowButton(
                stringResource(R.string.settings_leave),
                "",
                actions.onNavigateBack,
                enabled = !busy,
            )
        }
    }
}

@Composable
internal fun TorrServeSearchDialog(
    actions: SettingsActions,
    dismiss: () -> Unit,
    select: (String) -> Unit,
) {
    val results by produceState<List<String>?>(null) { value = actions.findTorrServe() }
    val servers = results.orEmpty()
    TvDialog(onDismissRequest = dismiss) {
        TvDialogPanel(title = stringResource(R.string.torr_search_title)) {
            val first = remember { FocusRequester() }
            LaunchedEffect(servers) { requestFocusWhenReady(first) }
            val message = when {
                results == null -> R.string.torr_search_running
                servers.isEmpty() -> R.string.torr_search_empty
                else -> R.string.torr_search_choose
            }
            SettingsOverviewValue(stringResource(message))
            Column(
                Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                servers.forEachIndexed { index, server ->
                    SettingsRowButton(
                        server,
                        "",
                        { select(server) },
                        if (index == 0) Modifier.focusRequester(first) else Modifier,
                    )
                }
            }
            SettingsRowButton(
                stringResource(R.string.action_cancel),
                "",
                dismiss,
                if (servers.isEmpty()) Modifier.focusRequester(first) else Modifier,
            )
        }
    }
}
