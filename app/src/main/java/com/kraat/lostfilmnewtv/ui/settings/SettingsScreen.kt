package com.kraat.lostfilmnewtv.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kraat.lostfilmnewtv.BuildConfig
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.data.mirror.LostFilmBaseUrl
import com.kraat.lostfilmnewtv.playback.PlaybackQualityPreference
import com.kraat.lostfilmnewtv.playback.WatchedMarkingMode
import com.kraat.lostfilmnewtv.tvchannel.AndroidTvChannelMode
import com.kraat.lostfilmnewtv.ui.components.TvErrorPanel
import com.kraat.lostfilmnewtv.ui.home.LostFilmWordmark
import com.kraat.lostfilmnewtv.ui.home.requestFocusWhenReady
import com.kraat.lostfilmnewtv.ui.theme.BackgroundPrimary
import com.kraat.lostfilmnewtv.ui.theme.BackgroundSurface
import com.kraat.lostfilmnewtv.ui.theme.CompactScreenPadding
import com.kraat.lostfilmnewtv.ui.theme.HomeAccentGold
import com.kraat.lostfilmnewtv.ui.theme.HomeTextMuted
import com.kraat.lostfilmnewtv.ui.theme.LostFilmShapes
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTypography
import com.kraat.lostfilmnewtv.ui.theme.RemoteKeySpacing
import com.kraat.lostfilmnewtv.ui.theme.TextPrimary
import com.kraat.lostfilmnewtv.updates.UpdateCheckMode

private enum class InterfacePicker(val opener: SettingsFocusTarget) {
    THEME(SettingsFocusTarget.ThemePicker),
    TABS(SettingsFocusTarget.HomeTabs),
    CHANNEL(SettingsFocusTarget.ChannelPicker),
}

@Composable
fun SettingsScreen(
    state: SettingsUiState,
    actions: SettingsActions,
    activeLostFilmHost: String = LostFilmBaseUrl.DEFAULT,
    isAuthenticated: Boolean = false,
) {
    val visibleSections = SettingsSection.entries
    var selectedSectionName by rememberSaveable { mutableStateOf(state.currentSection.name) }
    val selectedSection = SettingsSection.fromName(selectedSectionName) ?: SettingsSection.PLAYBACK
    var picker by rememberSaveable(selectedSection) { mutableStateOf<InterfacePicker?>(null) }
    var restorePickerFocus by remember { mutableStateOf<SettingsFocusTarget?>(null) }
    val dismissPicker = {
        restorePickerFocus = picker?.opener
        picker = null
    }
    var torrServeExpanded by rememberSaveable { mutableStateOf(false) }
    var mirrorExpanded by rememberSaveable { mutableStateOf(false) }
    val qualityOptions =
        remember {
            listOf(
                PlaybackQualityPreference.Q1080,
                PlaybackQualityPreference.Q720,
                PlaybackQualityPreference.Q480,
            )
        }
    val updateModes = remember { listOf(UpdateCheckMode.QUIET_CHECK, UpdateCheckMode.MANUAL) }
    val contentScrollStates = remember {
        visibleSections.associateWith { ScrollState(0) }
    }
    val railRequesters = remember(visibleSections) {
        visibleSections.associateWith { FocusRequester() }
    }
    val contentRequesters = remember {
        buildMap {
            qualityOptions.forEach { put(it.buttonTag(), FocusRequester()) }
            updateModes.forEach { put(it.buttonTag(), FocusRequester()) }
            put(SettingsFocusTarget.ChannelPicker.toTag(), FocusRequester())
            put(SettingsFocusTarget.CustomMirror.toTag(), FocusRequester())
            put(SettingsFocusTarget.ServerCancel.toTag(), FocusRequester())
            put(SettingsFocusTarget.MirrorCancel.toTag(), FocusRequester())
            put(SettingsFocusTarget.ThemePicker.toTag(), FocusRequester())
            put(SettingsFocusTarget.WatchedMarking.toTag(), FocusRequester())
            put(SettingsFocusTarget.HomeTabs.toTag(), FocusRequester())
            put(SettingsFocusTarget.HomeFavoritesView.toTag(), FocusRequester())
            put(SettingsFocusTarget.HintsToggle.toTag(), FocusRequester())
            put(SettingsFocusTarget.HomeMenuLabelsToggle.toTag(), FocusRequester())
            put(SettingsFocusTarget.HomeMenuAutoHideToggle.toTag(), FocusRequester())
            put(SettingsFocusTarget.TorrServePhoneAddress.toTag(), FocusRequester())
            put(SettingsFocusTarget.TorrServeConfigure.toTag(), FocusRequester())
            put(SettingsFocusTarget.TorrServeLogin.toTag(), FocusRequester())
            put(SettingsFocusTarget.TorrServePassword.toTag(), FocusRequester())
            put(SettingsFocusTarget.TorrServePasswordVisibility.toTag(), FocusRequester())
            put(SettingsFocusTarget.TorrServeBaseUrl.toTag(), FocusRequester())
            put(SettingsFocusTarget.TorrServeSave.toTag(), FocusRequester())
            put(SettingsFocusTarget.AutoNext.toTag(), FocusRequester())
            put(SettingsFocusTarget.RememberPosition.toTag(), FocusRequester())
            put(SettingsFocusTarget.SyncPosition.toTag(), FocusRequester())
            put(SettingsFocusTarget.ClearPosition.toTag(), FocusRequester())
            put(SettingsFocusTarget.Readiness.toTag(), FocusRequester())
            put(SettingsFocusTarget.SaveTorrents.toTag(), FocusRequester())
            put(SettingsFocusTarget.MatrixSpeed.toTag(), FocusRequester())
            put(SettingsFocusTarget.TorrServeSearch.toTag(), FocusRequester())
            put(SettingsFocusTarget.TorrServeCheck.toTag(), FocusRequester())
            put(SettingsFocusTarget.TorrServeReset.toTag(), FocusRequester())
            put(SettingsFocusTarget.LostFilmPhoneAddress.toTag(), FocusRequester())
            put(SettingsFocusTarget.LostFilmHost.toTag(), FocusRequester())
            put(SettingsFocusTarget.LostFilmHostSave.toTag(), FocusRequester())
            put(SettingsFocusTarget.LostFilmHostReset.toTag(), FocusRequester())
            put(SettingsFocusTarget.LostFilmHostCheck.toTag(), FocusRequester())
            put(SettingsFocusTarget.LostFilmAutomaticMirror.toTag(), FocusRequester())
            put(SettingsFocusTarget.MirrorPicker.toTag(), FocusRequester())
            put(SettingsFocusTarget.CheckForUpdates.toTag(), FocusRequester())
            put(SettingsFocusTarget.InstallUpdate.toTag(), FocusRequester())
            put(SettingsFocusTarget.AccountAuth.toTag(), FocusRequester())
            put(SettingsFocusTarget.RemoteHelp.toTag(), FocusRequester())
            put(SettingsFocusTarget.ClearCache.toTag(), FocusRequester())
            put(SettingsFocusTarget.ClearAppData.toTag(), FocusRequester())
            put(SettingsFocusTarget.Diagnostics.toTag(), FocusRequester())
            put(SettingsFocusTarget.AboutGitHubLink.toTag(), FocusRequester())
            put(SettingsFocusTarget.AboutTelegramLink.toTag(), FocusRequester())
        }
    }
    var contentHasFocus by remember { mutableStateOf(false) }
    var returningFromAuth by rememberSaveable { mutableStateOf(false) }
    var initialFocusRequested by remember { mutableStateOf(false) }
    var rememberedActionBySection by remember {
        mutableStateOf(emptyMap<String, SettingsFocusTarget>())
    }

    val rowFocus = remember { SettingsRowFocus() }
    var activeAction by remember { mutableStateOf<SettingsFocusTarget?>(null) }
    val replacement = activeAction?.replacement(state, torrServeExpanded)
    val restoring by rememberUpdatedState(replacement != null || restorePickerFocus != null)
    LaunchedEffect(activeAction, replacement) {
        if (replacement != null) {
            val requester = contentRequesters.getValue(replacement.toTag())
            if (!requestFocusWhenReady(requester)) activeAction = null
        }
    }

    LaunchedEffect(restorePickerFocus) {
        val opener = restorePickerFocus ?: return@LaunchedEffect
        requestFocusWhenReady(contentRequesters.getValue(opener.toTag()))
        restorePickerFocus = null
    }
    LaunchedEffect(state.currentSection) {
        if (picker != null && selectedSection == state.currentSection) return@LaunchedEffect
        if (!initialFocusRequested || selectedSectionName != state.currentSection.name) {
            selectedSectionName = state.currentSection.name
            val target = if (returningFromAuth && state.currentSection == SettingsSection.SOURCE) {
                contentRequesters.getValue(SettingsFocusTarget.AccountAuth.toTag())
            } else {
                railRequesters.getValue(state.currentSection)
            }
            returningFromAuth = false
            requestFocusWhenReady(target)
            initialFocusRequested = true
        }
    }
    val showPhoneDialog = when (state.phoneAddressInput) {
        PhoneAddressInput.Idle, PhoneAddressInput.Received -> false
        else -> selectedSection == state.phoneAddressSection
    }
    var phoneDialogWasOpen by remember { mutableStateOf(false) }
    LaunchedEffect(state.phoneAddressInput, state.phoneAddressSection, selectedSection) {
        val returning = phoneDialogWasOpen
        phoneDialogWasOpen = showPhoneDialog
        val received = state.phoneAddressInput == PhoneAddressInput.Received
        if (!showPhoneDialog && (returning || received)) {
            val mirror = state.phoneAddressSection == SettingsSection.SOURCE
            val opener = if (mirror) {
                SettingsFocusTarget.LostFilmPhoneAddress
            } else {
                SettingsFocusTarget.TorrServePhoneAddress
            }
            val target = when {
                !received -> opener
                mirror -> SettingsFocusTarget.LostFilmHostSave
                else -> SettingsFocusTarget.TorrServeSave
            }
            if (selectedSection == state.phoneAddressSection && activeAction == opener) {
                requestFocusWhenReady(contentRequesters.getValue(target.toTag())) {
                    activeAction == opener
                }
            }
            if (received) actions.onClosePhoneAddressInput()
        }
    }
    if (showPhoneDialog) {
        PhoneAddressDialog(
            state.phoneAddressInput,
            state.phoneAddressSection,
            actions.onClosePhoneAddressInput,
        )
    }

    val pendingEntry = remember { mutableStateOf<SettingsSection?>(null) }
    var confirmExit by remember { mutableStateOf(false) }
    if (confirmExit) DraftDialog(state, actions) { confirmExit = false }
    BackHandler {
        if (picker != null) {
            dismissPicker()
        } else if (pendingEntry.value != null) {
            pendingEntry.value = null
        } else if (contentHasFocus) {
            railRequesters.getValue(selectedSection).requestFocus()
            contentHasFocus = false
        } else if (state.hasDrafts || state.savingServer || state.savingMirror) {
            confirmExit = true
        } else {
            actions.onNavigateBack()
        }
    }

    val qualitySummary = state.playbackQuality.shortLabel()
    val watchedSummary = when (state.watchedMarkingMode) {
        WatchedMarkingMode.AUTO -> stringResource(R.string.settings_marking_auto_short)
        WatchedMarkingMode.DISABLED -> stringResource(R.string.settings_marking_manual_short)
    }
    val playbackSummary = "$qualitySummary · $watchedSummary"
    val updateSummary = updateSummary(
        updateMode = state.updateMode,
        statusText = state.statusText.takeUnless { state.updateFailed },
        isCheckingForUpdates = state.isCheckingForUpdates,
        isDownloadingUpdate = state.isDownloadingUpdate,
        installDownloadProgress = state.installDownloadProgress,
        installUrl = state.installUrl,
    )
    val channelSummary = stringResource(
        when (state.channelMode) {
            AndroidTvChannelMode.ALL_NEW -> R.string.settings_channel_new
            AndroidTvChannelMode.UNWATCHED -> R.string.settings_channel_unseen
            AndroidTvChannelMode.DISABLED -> R.string.settings_channel_off
        },
    )
    val serverSummary = activeLostFilmHost.substringAfter("://").removePrefix("www.")
    val accountSummary =
        stringResource(
            if (isAuthenticated) {
                R.string.settings_account_signed_in
            } else {
                R.string.settings_account_signed_out
            },
        )
    val aboutSummary = BuildConfig.VERSION_NAME

    SettingsFrame(
        picker = picker,
        state = state,
        actions = actions,
        onDismissPicker = dismissPicker,
    ) {
        LostFilmWordmark()
        if (!state.settingsSaveErrorText.isNullOrBlank()) {
            TvErrorPanel(state.settingsSaveErrorText, Modifier.fillMaxWidth())
        }
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            SettingsSectionRail(
                pendingEntry = pendingEntry,
                selectedSection = selectedSection,
                summaries = mapOf(
                    SettingsSection.PLAYBACK to playbackSummary,
                    SettingsSection.TORRSERVE to state.serverSummary(),
                    SettingsSection.SOURCE to if (state.hasMirrorDraft) {
                        stringResource(R.string.settings_draft_check, accountSummary)
                    } else {
                        "$serverSummary · $accountSummary"
                    },
                    SettingsSection.INTERFACE to "${state.appTheme.label()} · $channelSummary",
                    SettingsSection.UPDATES to updateSummary,
                    SettingsSection.ABOUT to aboutSummary,
                ),
                sections = visibleSections,
                onSectionSelected = {
                    // При удалении кнопки Compose временно выбирает первый раздел.
                    if (!restoring) {
                        activeAction = null
                        selectedSectionName = it.name
                        actions.onSectionSelected(it)
                    }
                },
                focusRequesterForSection = { railRequesters.getValue(it) },
                contentRequesterForSection = { section ->
                    section.targetContentTag(
                        state = state,
                        torrServeExpanded = torrServeExpanded,
                        isAuthenticated = isAuthenticated,
                        activeLostFilmHost = activeLostFilmHost,
                        rememberedActionBySection = rememberedActionBySection,
                    ).let { target -> contentRequesters.getValue(target.toTag()) }
                },
                modifier = Modifier
                    .fillMaxWidth(0.33f)
                    .fillMaxHeight(),
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(BackgroundSurface, LostFilmShapes.Large)
                    .onFocusChanged { contentHasFocus = it.hasFocus }
                    .focusGroup()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                SettingsContentColumn(contentScrollStates.getValue(selectedSection)) {
                    SettingsPanelTitle(selectedSection)
                    val rememberAction: (SettingsFocusTarget) -> Unit = { target ->
                        rowFocus.record(target)
                        activeAction = target
                        rememberedActionBySection =
                            rememberedActionBySection + (selectedSection.name to target)
                    }
                    when (selectedSection) {
                        SettingsSection.PLAYBACK -> {
                            PlaybackSettingsSection(
                                rowFocus = rowFocus,
                                autoNext = state.autoNext,
                                rememberPosition = state.rememberPosition,
                                syncPosition = state.syncPosition,
                                onToggleAutoNext = actions.onToggleAutoNext,
                                onToggleRememberPosition = actions.onToggleRememberPosition,
                                onToggleSyncPosition = actions.onToggleSyncPosition,
                                selectedQuality = state.playbackQuality,
                                onQualitySelected = actions.onQualitySelected,
                                selectedWatchedMarkingMode = state.watchedMarkingMode,
                                onWatchedMarkingModeSelected = actions.onWatchedMarkingModeSelected,
                                qualityOptions = qualityOptions,
                                railRequester = railRequesters.getValue(SettingsSection.PLAYBACK),
                                contentRequesters = contentRequesters,
                                onActionFocused = rememberAction,
                            )
                        }
                        SettingsSection.TORRSERVE -> {
                            TorrServeSettingsSection(
                                rowFocus = rowFocus,
                                state = state,
                                actions = actions,
                                expanded = torrServeExpanded,
                                onExpandedChange = { torrServeExpanded = it },
                                railRequester = railRequesters.getValue(SettingsSection.TORRSERVE),
                                contentRequesters = contentRequesters,
                                onActionFocused = rememberAction,
                            )
                        }

                        SettingsSection.INTERFACE -> {
                            AppearanceSettingsSection(
                                selectedTheme = state.appTheme,
                                onOpenThemes = { picker = InterfacePicker.THEME },
                                railRequester = railRequesters.getValue(SettingsSection.INTERFACE),
                                contentRequesters = contentRequesters,
                                onActionFocused = rememberAction,
                            )

                            HomeScreenSettingsSection(
                                state = state,
                                actions = actions,
                                onOpenTabs = { picker = InterfacePicker.TABS },
                                railRequester = railRequesters.getValue(SettingsSection.INTERFACE),
                                contentRequesters = contentRequesters,
                                onActionFocused = rememberAction,
                            )
                            ChannelSettingsSection(
                                selectedChannelMode = state.channelMode,
                                onOpenChannelModes = { picker = InterfacePicker.CHANNEL },
                                railRequester = railRequesters.getValue(SettingsSection.INTERFACE),
                                contentRequesters = contentRequesters,
                                onActionFocused = rememberAction,
                            )
                        }

                        SettingsSection.SOURCE -> {
                            AccountSettingsSection(
                                isAuthenticated = isAuthenticated,
                                onAuthClick = {
                                    returningFromAuth = !isAuthenticated
                                    actions.onAuthClick()
                                },
                                accountSummary = accountSummary,
                                railRequester = railRequesters.getValue(SettingsSection.SOURCE),
                                contentRequesters = contentRequesters,
                                onActionFocused = rememberAction,
                            )
                            LostFilmServerSettingsSection(
                                rowFocus = rowFocus,
                                expanded = mirrorExpanded,
                                onExpand = { mirrorExpanded = it },
                                appliedLostFilmHost = state.appliedLostFilmHost,
                                onStartPhoneAddressInput = actions.onStartPhoneMirrorAddressInput,
                                railRequester = railRequesters.getValue(SettingsSection.SOURCE),
                                lostFilmHost = state.lostFilmHost,
                                lostFilmHostStatusText = state.lostFilmHostStatusText,
                                activeLostFilmHost = activeLostFilmHost,
                                isCheckingLostFilmHost = state.isCheckingLostFilmHost,
                                isLostFilmAutomaticMirror = state.isLostFilmAutomaticMirror,
                                onCheckLostFilmHostClick = actions.onCheckLostFilmHostClick,
                                onSelectLostFilmMirror = actions.onSelectLostFilmMirror,
                                onToggleLostFilmAutomaticMirror =
                                actions.onToggleLostFilmAutomaticMirror,
                                onLostFilmHostChanged = actions.onLostFilmHostChanged,
                                onSaveLostFilmHostClick = actions.onSaveLostFilmHostClick,
                                onResetLostFilmHostClick = actions.onResetLostFilmHostClick,
                                contentRequesters = contentRequesters,
                                onActionFocused = rememberAction,
                            )
                        }

                        SettingsSection.UPDATES -> {
                            SettingsOptionsSection {
                                UpdatesSectionContent(
                                    selectedUpdateMode = state.updateMode,
                                    installedVersionText = state.installedVersionText,
                                    latestVersionText = state.latestVersionText,
                                    statusText = state.statusText,
                                    updateFailed = state.updateFailed,
                                    isCheckingForUpdates = state.isCheckingForUpdates,
                                    isDownloadingUpdate = state.isDownloadingUpdate,
                                    installDownloadProgress = state.installDownloadProgress,
                                    installUrl = state.installUrl,
                                    updateModes = updateModes,
                                    onUpdateModeSelected = actions.onUpdateModeSelected,
                                    onCheckForUpdatesClick = actions.onCheckForUpdatesClick,
                                    onInstallUpdateClick = actions.onInstallUpdateClick,
                                    railRequester = railRequesters.getValue(
                                        SettingsSection.UPDATES,
                                    ),
                                    contentRequesters = contentRequesters,
                                    onActionFocused = rememberAction,
                                )
                            }
                        }

                        SettingsSection.ABOUT -> AboutSettingsSection(
                            cacheClearState = state.cacheClearState,
                            diagnosticsState = state.diagnosticsState,
                            onClearCache = actions.onClearCache,
                            onClearAppData = actions.onClearAppData,
                            onSendDiagnostics = actions.onSendDiagnostics,
                            railRequester = railRequesters.getValue(SettingsSection.ABOUT),
                            contentRequesters = contentRequesters,
                            onActionFocused = rememberAction,
                        )
                    }
                }
            }
        }
        SettingsRemoteHints(
            contentHasFocus = contentHasFocus,
            focusedAction = rememberedActionBySection[selectedSection.name],
        )
    }
}

@Composable
private fun SettingsFrame(
    picker: InterfacePicker?,
    state: SettingsUiState,
    actions: SettingsActions,
    onDismissPicker: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(BackgroundPrimary)
                .imePadding()
                .padding(CompactScreenPadding)
                .then(if (picker == null) Modifier else Modifier.clearAndSetSemantics {}),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            content = content,
        )
        when (picker) {
            InterfacePicker.THEME -> ThemePickerOverlay(state.appTheme, actions.onThemeSelected, onDismissPicker)
            InterfacePicker.TABS -> HomeTabsOverlay(state, actions, onDismissPicker)
            InterfacePicker.CHANNEL -> ChannelPickerOverlay(
                state.channelMode,
                actions.onChannelModeSelected,
                onDismissPicker,
            )
            null -> Unit
        }
    }
}

// Стандартная прокрутка без привязки к позиции на ТВ оставляет видимое поле
// на месте, даже когда поле и курсор по очереди запрашивают прокрутку.
@OptIn(ExperimentalFoundationApi::class)
private val settingsScrollSpec = object : BringIntoViewSpec {}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SettingsContentColumn(
    scrollState: ScrollState,
    content: @Composable ColumnScope.() -> Unit,
) {
    val indicator = HomeTextMuted
    CompositionLocalProvider(LocalBringIntoViewSpec provides settingsScrollSpec) {
        Column(
            modifier = Modifier.fillMaxSize().drawWithContent {
                drawContent()
                val range = scrollState.maxValue
                if (range > 0) {
                    val height = size.height * size.height / (size.height + range)
                    val y = (size.height - height) * scrollState.value / range
                    val x = size.width + 7.dp.toPx()
                    drawLine(indicator, Offset(x, y), Offset(x, y + height), 2.dp.toPx())
                }
            }.verticalScroll(scrollState),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = content,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingsRemoteHints(contentHasFocus: Boolean, focusedAction: SettingsFocusTarget?) {
    val back = stringResource(R.string.action_back)
    val hints = when {
        !contentHasFocus -> listOf(
            "↑ ↓" to stringResource(R.string.settings_hint_navigate),
            "OK / →" to stringResource(R.string.settings_hint_open_section),
            back to stringResource(R.string.settings_hint_exit),
        )
        focusedAction?.row != null -> listOf(
            "← →" to stringResource(R.string.settings_hint_move_focus),
            "OK" to stringResource(R.string.settings_hint_select),
            back to stringResource(R.string.settings_hint_to_sections),
        )
        focusedAction == SettingsFocusTarget.TorrServeBaseUrl ||
            focusedAction == SettingsFocusTarget.TorrServeLogin ||
            focusedAction == SettingsFocusTarget.TorrServePassword ||
            focusedAction == SettingsFocusTarget.LostFilmHost -> if (WindowInsets.isImeVisible) {
            listOf(
                "← →" to stringResource(R.string.settings_hint_cursor),
                back to stringResource(R.string.settings_hint_hide),
            )
        } else {
            listOf(
                "OK" to stringResource(R.string.settings_hint_edit),
                "↑ ↓" to stringResource(R.string.settings_hint_fields),
                back to stringResource(R.string.settings_hint_to_sections),
            )
        }
        else -> listOf(
            "OK" to stringResource(R.string.settings_hint_select),
            back to stringResource(R.string.settings_hint_to_sections),
        )
    }

    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        hints.forEach { (key, label) ->
            Row(horizontalArrangement = Arrangement.spacedBy(RemoteKeySpacing)) {
                Text(
                    text = key,
                    color = TextPrimary,
                    style = LocalTextStyle.current.merge(LostFilmTypography.RemoteHint),
                    modifier = Modifier
                        .background(BackgroundSurface, LostFilmShapes.ExtraSmall)
                        .padding(horizontal = 5.dp),
                )
                Text(
                    text = label,
                    color = HomeTextMuted,
                    style = LocalTextStyle.current.merge(LostFilmTypography.RemoteHint),
                )
            }
        }
    }
}

enum class SettingsSection(
    @androidx.annotation.StringRes val railTitleRes: Int,
    val tag: String,
    val summaryTag: String,
) {
    PLAYBACK(
        R.string.settings_section_playback,
        "settings-section-playback",
        "settings-section-playback-summary",
    ),
    TORRSERVE(
        R.string.settings_torrserve_title,
        "settings-section-torrserve",
        "settings-section-torrserve-summary",
    ),
    SOURCE(
        R.string.settings_section_source,
        "settings-section-source",
        "settings-section-source-summary",
    ),
    INTERFACE(
        R.string.settings_section_interface,
        "settings-section-interface",
        "settings-section-interface-summary",
    ),
    UPDATES(
        R.string.settings_section_updates,
        "settings-section-updates",
        "settings-section-updates-summary",
    ),
    ABOUT(
        R.string.settings_section_about,
        "settings-section-about",
        "settings-section-about-summary",
    ),
    ;

    companion object {
        fun fromName(name: String): SettingsSection? = when (name) {
            "QUALITY" -> PLAYBACK
            "CHANNEL", "HOME_SCREEN", "APPEARANCE" -> INTERFACE
            "SERVER", "ACCOUNT" -> SOURCE
            else -> entries.firstOrNull { it.name == name }
        }
    }
}

@Composable
private fun SettingsSectionRail(
    pendingEntry: MutableState<SettingsSection?>,
    selectedSection: SettingsSection,
    summaries: Map<SettingsSection, String>,
    sections: List<SettingsSection>,
    onSectionSelected: (SettingsSection) -> Unit,
    focusRequesterForSection: (SettingsSection) -> FocusRequester,
    contentRequesterForSection: (SettingsSection) -> FocusRequester,
    modifier: Modifier = Modifier,
) {
    LaunchedEffect(selectedSection, pendingEntry.value) {
        if (pendingEntry.value == selectedSection) {
            contentRequesterForSection(selectedSection).requestFocus()
            pendingEntry.value = null
        }
    }
    BoxWithConstraints(modifier) {
        val showGroupLabels = maxHeight >= 388.dp
        val spacing = if (maxHeight >= 420.dp) 6.dp else 2.dp
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(spacing),
        ) {
            Text(
                text = stringResource(R.string.settings_title),
                color = TextPrimary,
                style = LostFilmTypography.ScreenTitle,
            )
            sections.forEachIndexed { index, section ->
                if (section == SettingsSection.PLAYBACK && showGroupLabels) {
                    SettingsGroupLabel(stringResource(R.string.settings_group_app))
                }
                if (section == SettingsSection.UPDATES) {
                    if (showGroupLabels) {
                        SettingsGroupLabel(stringResource(R.string.settings_group_system))
                    } else {
                        Spacer(Modifier.height(4.dp))
                    }
                }
                SettingsTvButton(
                    text = stringResource(section.railTitleRes),
                    iconPath = section.iconPath(),
                    summary = summaries.getValue(section),
                    summaryTag = section.summaryTag,
                    isSelected = section == selectedSection,
                    tag = section.tag,
                    onClick = { onSectionSelected(section) },
                    onFocused = {
                        pendingEntry.value = null
                        onSectionSelected(section)
                    },
                    modifier = Modifier
                        .focusRequester(focusRequesterForSection(section))
                        .onPreviewKeyEvent { event ->
                            // На границе не запускаем общий поиск фокуса, в том числе при удержании.
                            when (event.key) {
                                Key.DirectionUp -> index == 0
                                Key.DirectionDown -> index == sections.lastIndex
                                else -> false
                            }
                        }
                        .openSectionOnConfirm(onLeft = { pendingEntry.value = null }) {
                            if (section == selectedSection) {
                                contentRequesterForSection(section).requestFocus()
                            } else {
                                pendingEntry.value = section
                            }
                        }
                        .focusProperties {
                            left = FocusRequester.Cancel
                            up =
                                if (index >
                                    0
                                ) {
                                    focusRequesterForSection(sections[index - 1])
                                } else {
                                    FocusRequester.Cancel
                                }
                            down =
                                if (index <
                                    sections.lastIndex
                                ) {
                                    focusRequesterForSection(sections[index + 1])
                                } else {
                                    FocusRequester.Cancel
                                }
                        },
                )
            }
        }
    }
}

@Composable
private fun SettingsPanelTitle(section: SettingsSection) {
    val title = when (section) {
        SettingsSection.ABOUT -> R.string.settings_about_title
        SettingsSection.UPDATES -> R.string.settings_updates_title
        else -> section.railTitleRes
    }
    Row(
        modifier = Modifier.padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SettingsIcon(section.iconPath(), HomeAccentGold, 32.dp)
        Text(
            text = stringResource(title),
            color = TextPrimary,
            fontSize = 27.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.testTag("settings-panel-title"),
        )
    }
}

private fun SettingsSection.iconPath(): String = when (this) {
    SettingsSection.PLAYBACK -> "M8 4 L20 12 L8 20 Z"
    SettingsSection.SOURCE ->
        "M3 12 A9 9 0 1 0 21 12 A9 9 0 1 0 3 12 M3 12 H21 M12 3 C7 6 7 18 12 21 C17 18 17 6 12 3"
    SettingsSection.INTERFACE -> "M12 3 A9 9 0 1 0 21 12 A9 9 0 0 0 12 3 M12 3 V21"
    SettingsSection.TORRSERVE -> "M3 3 H21 V10 H3 Z M3 14 H21 V21 H3 Z M6 6.5 H9 M6 17.5 H9"
    SettingsSection.UPDATES -> "M20 8 A9 9 0 1 0 21 14 M20 3 V9 H14"
    SettingsSection.ABOUT -> "M3 12 A9 9 0 1 0 21 12 A9 9 0 1 0 3 12 M12 11 V17 M12 7 V8"
}

@Composable
internal fun SettingsGroupLabel(text: String, color: Color = HomeAccentGold) {
    Text(
        text = text.uppercase(),
        color = color,
        fontSize = 12.sp,
        lineHeight = 15.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 1.4.sp,
        modifier = Modifier.padding(top = 4.dp, start = 8.dp),
    )
}

@Composable
internal fun SettingsOptionsSection(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content,
    )
}

private fun SettingsSection.targetContentTag(
    state: SettingsUiState,
    torrServeExpanded: Boolean,
    isAuthenticated: Boolean,
    activeLostFilmHost: String,
    rememberedActionBySection: Map<String, SettingsFocusTarget>,
): SettingsFocusTarget {
    val remembered = rememberedActionBySection[name]
    if (remembered != null) return remembered.replacement(state, torrServeExpanded) ?: remembered
    return when (this) {
        SettingsSection.PLAYBACK -> SettingsFocusTarget.PlaybackQuality(state.playbackQuality)
        SettingsSection.INTERFACE -> SettingsFocusTarget.ThemePicker
        SettingsSection.TORRSERVE -> SettingsFocusTarget.TorrServePhoneAddress
        SettingsSection.UPDATES -> SettingsFocusTarget.UpdateChannel(state.updateMode)
        SettingsSection.SOURCE -> {
            val host = activeLostFilmHost.ifBlank { LostFilmBaseUrl.DEFAULT }
            if (!isAuthenticated) {
                SettingsFocusTarget.AccountAuth
            } else if (host in LostFilmBaseUrl.selectableMirrors) {
                SettingsFocusTarget.MirrorPicker
            } else {
                SettingsFocusTarget.CustomMirror
            }
        }
        SettingsSection.ABOUT -> SettingsFocusTarget.RemoteHelp
    }
}

@Composable
private fun updateSummary(
    updateMode: UpdateCheckMode,
    statusText: String?,
    isCheckingForUpdates: Boolean,
    isDownloadingUpdate: Boolean,
    installDownloadProgress: Int?,
    installUrl: String?,
): String {
    // Ресурсы и shortSummary вычисляем безусловно: условные вызовы
    // stringResource создают группы, которые при смене статуса
    // сдвигают слоты последующих элементов.
    val downloadingProgressText = installDownloadProgress?.let {
        stringResource(R.string.settings_download_progress, it)
    }
    val downloadingPlainText = stringResource(R.string.settings_download_plain)
    val checkingText = stringResource(R.string.settings_updates_checking)
    val updateAvailableText = stringResource(R.string.settings_updates_available)
    val modeSummaryText = updateMode.shortSummary()
    return when {
        isDownloadingUpdate -> downloadingProgressText ?: downloadingPlainText
        isCheckingForUpdates -> checkingText
        !statusText.isNullOrBlank() -> statusText
        !installUrl.isNullOrBlank() -> updateAvailableText
        else -> modeSummaryText
    }
}
