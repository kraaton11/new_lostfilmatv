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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kraat.lostfilmnewtv.BuildConfig
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.data.mirror.LostFilmBaseUrl
import com.kraat.lostfilmnewtv.playback.PlaybackQualityPreference
import com.kraat.lostfilmnewtv.playback.WatchedMarkingMode
import com.kraat.lostfilmnewtv.tvchannel.AndroidTvChannelMode
import com.kraat.lostfilmnewtv.ui.home.LostFilmWordmark
import com.kraat.lostfilmnewtv.ui.home.requestFocusWhenReady
import com.kraat.lostfilmnewtv.ui.theme.BackgroundPrimary
import com.kraat.lostfilmnewtv.ui.theme.BackgroundSurface
import com.kraat.lostfilmnewtv.ui.theme.CompactScreenPadding
import com.kraat.lostfilmnewtv.ui.theme.HomeAccentGold
import com.kraat.lostfilmnewtv.ui.theme.HomeStatusError
import com.kraat.lostfilmnewtv.ui.theme.HomeTextMuted
import com.kraat.lostfilmnewtv.ui.theme.LostFilmShapes
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTypography
import com.kraat.lostfilmnewtv.ui.theme.RemoteKeySpacing
import com.kraat.lostfilmnewtv.ui.theme.TextPrimary
import com.kraat.lostfilmnewtv.updates.UpdateCheckMode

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
    var torrServeExpanded by rememberSaveable { mutableStateOf(false) }
    val qualityOptions =
        remember {
            listOf(
                PlaybackQualityPreference.Q1080,
                PlaybackQualityPreference.Q720,
                PlaybackQualityPreference.Q480,
            )
        }
    val updateModes = remember { listOf(UpdateCheckMode.QUIET_CHECK, UpdateCheckMode.MANUAL) }
    val channelModes =
        remember {
            listOf(
                AndroidTvChannelMode.ALL_NEW,
                AndroidTvChannelMode.UNWATCHED,
                AndroidTvChannelMode.DISABLED,
            )
        }
    val contentScrollState = rememberScrollState()
    val railRequesters = remember(visibleSections) {
        visibleSections.associateWith { FocusRequester() }
    }
    // The active mirror may be a user-configured one (e.g. lostfilm.one) rather than a
    // built-in preset, so its focus requester must exist even though no radio row for it
    // is rendered. getOrPut keeps this safe if the active mirror changes later.
    val contentRequesters = remember {
        buildMap {
            qualityOptions.forEach { put(it.buttonTag(), FocusRequester()) }
            updateModes.forEach { put(it.buttonTag(), FocusRequester()) }
            put(SettingsFocusTarget.ThemePicker.toTag(), FocusRequester())
            channelModes.forEach { put(it.buttonTag(), FocusRequester()) }
            put(SettingsFocusTarget.WatchedMarking.toTag(), FocusRequester())
            put(SettingsFocusTarget.HomeFavoritesToggle.toTag(), FocusRequester())
            put(SettingsFocusTarget.HomeFavoritesView.toTag(), FocusRequester())
            put(SettingsFocusTarget.HomeMoviesToggle.toTag(), FocusRequester())
            put(SettingsFocusTarget.HomeSeriesToggle.toTag(), FocusRequester())
            put(SettingsFocusTarget.HintsToggle.toTag(), FocusRequester())
            put(SettingsFocusTarget.HomeMenuLabelsToggle.toTag(), FocusRequester())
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
            put(SettingsFocusTarget.SaveTorrents.toTag(), FocusRequester())
            put(SettingsFocusTarget.MatrixSpeed.toTag(), FocusRequester())
            put(SettingsFocusTarget.TorrServeCheck.toTag(), FocusRequester())
            put(SettingsFocusTarget.TorrServeReset.toTag(), FocusRequester())
            put(SettingsFocusTarget.LostFilmPhoneAddress.toTag(), FocusRequester())
            put(SettingsFocusTarget.LostFilmHost.toTag(), FocusRequester())
            put(SettingsFocusTarget.LostFilmHostSave.toTag(), FocusRequester())
            put(SettingsFocusTarget.LostFilmHostReset.toTag(), FocusRequester())
            put(SettingsFocusTarget.LostFilmHostCheck.toTag(), FocusRequester())
            put(SettingsFocusTarget.LostFilmAutomaticMirror.toTag(), FocusRequester())
            (LostFilmBaseUrl.selectableMirrors + activeLostFilmHost)
                .filter { it.isNotBlank() }
                .forEach { url ->
                    put(SettingsFocusTarget.LostFilmMirror(url).toTag(), FocusRequester())
                }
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
    var initialFocusRequested by remember { mutableStateOf(false) }
    var rememberedActionBySection by remember {
        mutableStateOf(emptyMap<String, SettingsFocusTarget>())
    }

    LaunchedEffect(selectedSection) {
        contentScrollState.scrollTo(0)
    }
    LaunchedEffect(state.currentSection) {
        if (!initialFocusRequested || selectedSectionName != state.currentSection.name) {
            selectedSectionName = state.currentSection.name
            requestFocusWhenReady(railRequesters.getValue(state.currentSection))
            initialFocusRequested = true
        }
    }
    val showPhoneDialog = when (state.phoneAddressInput) {
        PhoneAddressInput.Idle, PhoneAddressInput.Received -> false
        else -> selectedSection == state.phoneAddressSection
    }
    var phoneDialogWasOpen by remember { mutableStateOf(false) }
    LaunchedEffect(state.phoneAddressInput, state.phoneAddressSection, selectedSection) {
        when {
            showPhoneDialog -> phoneDialogWasOpen = true
            state.phoneAddressInput == PhoneAddressInput.Received -> {
                phoneDialogWasOpen = false
                if (state.phoneAddressSection == SettingsSection.PLAYBACK) torrServeExpanded = true
            }
            phoneDialogWasOpen -> {
                phoneDialogWasOpen = false
                if (selectedSection == state.phoneAddressSection) {
                    val target = if (state.phoneAddressSection == SettingsSection.SOURCE) {
                        SettingsFocusTarget.LostFilmPhoneAddress
                    } else {
                        SettingsFocusTarget.TorrServePhoneAddress
                    }
                    requestFocusWhenReady(contentRequesters.getValue(target.toTag()))
                }
            }
        }
    }
    if (showPhoneDialog) {
        PhoneAddressDialog(
            state.phoneAddressInput,
            state.phoneAddressSection,
            actions.onClosePhoneAddressInput,
        )
    }

    BackHandler {
        if (contentHasFocus) {
            railRequesters.getValue(selectedSection).requestFocus()
            contentHasFocus = false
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
        statusText = state.statusText,
        isCheckingForUpdates = state.isCheckingForUpdates,
        isDownloadingUpdate = state.isDownloadingUpdate,
        installDownloadProgress = state.installDownloadProgress,
        installUrl = state.installUrl,
    )
    val channelSummary = state.channelMode.shortLabel()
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BackgroundPrimary)
            .padding(CompactScreenPadding),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        LostFilmWordmark()
        if (!state.settingsSaveErrorText.isNullOrBlank()) {
            Text(
                text = state.settingsSaveErrorText,
                color = TextPrimary,
                style = LostFilmTypography.StateMessage,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(HomeStatusError, LostFilmShapes.Small)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            SettingsSectionRail(
                selectedSection = selectedSection,
                playbackSummary = playbackSummary,
                updateSummary = updateSummary,
                channelSummary = channelSummary,
                interfaceSummary = state.appTheme.label(),
                sourceSummary = "$serverSummary · $accountSummary",
                aboutSummary = aboutSummary,
                sections = visibleSections,
                onSectionSelected = {
                    selectedSectionName = it.name
                    actions.onSectionSelected(it)
                },
                focusRequesterForSection = { railRequesters.getValue(it) },
                contentRequesterForSection = { section ->
                    targetContentTag(
                        section = section,
                        playbackQuality = state.playbackQuality,
                        updateMode = state.updateMode,
                        channelMode = state.channelMode,
                        installUrl = state.installUrl,
                        isCheckingForUpdates = state.isCheckingForUpdates,
                        isDownloadingUpdate = state.isDownloadingUpdate,
                        torrServeExpanded = torrServeExpanded,
                        activeLostFilmHost = activeLostFilmHost,
                        rememberedActionBySection = rememberedActionBySection,
                    ).let { target ->
                        @Suppress("UNCHECKED_CAST")
                        (contentRequesters as MutableMap<String, FocusRequester>)
                            .getOrPut(target.toTag()) { FocusRequester() }
                    }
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
                SettingsContentColumn(contentScrollState) {
                    SettingsPanelTitle(selectedSection)
                    val rememberAction: (SettingsFocusTarget) -> Unit = { target ->
                        rememberedActionBySection =
                            rememberedActionBySection + (selectedSection.name to target)
                    }
                    when (selectedSection) {
                        SettingsSection.PLAYBACK -> {
                            PlaybackSettingsSection(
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

                            TorrServeSettingsSection(
                                state = state,
                                actions = actions,
                                expanded = torrServeExpanded,
                                onExpandedChange = { torrServeExpanded = it },
                                railRequester = railRequesters.getValue(SettingsSection.PLAYBACK),
                                contentRequesters = contentRequesters,
                                onActionFocused = rememberAction,
                            )
                        }

                        SettingsSection.INTERFACE -> {
                            AppearanceSettingsSection(
                                selectedTheme = state.appTheme,
                                onThemeSelected = actions.onThemeSelected,
                                railRequester = railRequesters.getValue(SettingsSection.INTERFACE),
                                contentRequesters = contentRequesters,
                                onActionFocused = rememberAction,
                            )

                            HomeScreenSettingsSection(
                                isHomeFavoritesRailEnabled = state.isHomeFavoritesRailEnabled,
                                showFavoriteSeries = state.showFavoriteSeries,
                                isHomeMoviesEnabled = state.isHomeMoviesEnabled,
                                isHomeSeriesEnabled = state.isHomeSeriesEnabled,
                                isHomeMenuLabelsEnabled = state.isHomeMenuLabelsEnabled,
                                onFavoriteSeriesSelected = actions.onFavoriteSeriesSelected,
                                onHomeFavoritesRailVisibilitySelected =
                                actions.onHomeFavoritesRailVisibilitySelected,
                                onHomeMoviesVisibilitySelected =
                                actions.onHomeMoviesVisibilitySelected,
                                onHomeSeriesVisibilitySelected =
                                actions.onHomeSeriesVisibilitySelected,
                                onHomeMenuLabelsVisibilitySelected =
                                actions.onHomeMenuLabelsVisibilitySelected,
                                railRequester = railRequesters.getValue(SettingsSection.INTERFACE),
                                contentRequesters = contentRequesters,
                                onActionFocused = rememberAction,
                            )
                        }

                        SettingsSection.SOURCE -> {
                            LostFilmServerSettingsSection(
                                appliedLostFilmHost = state.appliedLostFilmHost,
                                onStartPhoneAddressInput = actions.onStartPhoneMirrorAddressInput,
                                focusSaveAfterPhoneInput =
                                state.phoneAddressSection == SettingsSection.SOURCE &&
                                    state.phoneAddressInput == PhoneAddressInput.Received,
                                onPhoneAddressHandled = actions.onClosePhoneAddressInput,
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

                            AccountSettingsSection(
                                isAuthenticated = isAuthenticated,
                                onAuthClick = actions.onAuthClick,
                                accountSummary = accountSummary,
                                railRequester = railRequesters.getValue(SettingsSection.SOURCE),
                                contentRequesters = contentRequesters,
                                onActionFocused = rememberAction,
                            )
                        }

                        SettingsSection.CHANNEL -> ChannelSettingsSection(
                            selectedChannelMode = state.channelMode,
                            onChannelModeSelected = actions.onChannelModeSelected,
                            channelModes = channelModes,
                            railRequester = railRequesters.getValue(SettingsSection.CHANNEL),
                            contentRequesters = contentRequesters,
                            onActionFocused = rememberAction,
                        )

                        SettingsSection.UPDATES -> {
                            SettingsOptionsSection {
                                UpdatesSectionContent(
                                    selectedUpdateMode = state.updateMode,
                                    installedVersionText = state.installedVersionText,
                                    latestVersionText = state.latestVersionText,
                                    statusText = state.statusText,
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
    CompositionLocalProvider(LocalBringIntoViewSpec provides settingsScrollSpec) {
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(scrollState),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = content,
        )
    }
}

@Composable
private fun SettingsRemoteHints(contentHasFocus: Boolean, focusedAction: SettingsFocusTarget?) {
    val back = stringResource(R.string.action_back)
    val hints = when {
        !contentHasFocus -> listOf(
            "↑ ↓" to stringResource(R.string.settings_hint_navigate),
            "OK / →" to stringResource(R.string.settings_hint_open_section),
            back to stringResource(R.string.settings_hint_exit),
        )
        focusedAction is SettingsFocusTarget.PlaybackQuality -> listOf(
            "← →" to stringResource(R.string.settings_hint_move_focus),
            "OK" to stringResource(R.string.settings_hint_select),
            back to stringResource(R.string.settings_hint_to_sections),
        )
        focusedAction == SettingsFocusTarget.TorrServeBaseUrl ||
            focusedAction == SettingsFocusTarget.TorrServeLogin ||
            focusedAction == SettingsFocusTarget.TorrServePassword ||
            focusedAction == SettingsFocusTarget.LostFilmHost -> listOf(
            "↑ ↓" to stringResource(R.string.settings_hint_settings_nav),
            back to stringResource(R.string.settings_hint_close_keyboard),
        )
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
    INTERFACE(
        R.string.settings_section_interface,
        "settings-section-interface",
        "settings-section-interface-summary",
    ),
    SOURCE(
        R.string.settings_section_source,
        "settings-section-source",
        "settings-section-source-summary",
    ),
    CHANNEL(
        R.string.settings_section_channel,
        "settings-section-channel",
        "settings-section-channel-summary",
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
            "QUALITY", "TORRSERVE" -> PLAYBACK
            "HOME_SCREEN", "APPEARANCE" -> INTERFACE
            "SERVER", "ACCOUNT" -> SOURCE
            else -> entries.firstOrNull { it.name == name }
        }
    }
}

@Composable
private fun SettingsSectionRail(
    selectedSection: SettingsSection,
    playbackSummary: String,
    updateSummary: String,
    channelSummary: String,
    interfaceSummary: String,
    sourceSummary: String,
    aboutSummary: String,
    sections: List<SettingsSection>,
    onSectionSelected: (SettingsSection) -> Unit,
    focusRequesterForSection: (SettingsSection) -> FocusRequester,
    contentRequesterForSection: (SettingsSection) -> FocusRequester,
    modifier: Modifier = Modifier,
) {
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
                if (section == SettingsSection.CHANNEL) {
                    if (showGroupLabels) {
                        SettingsGroupLabel(stringResource(R.string.settings_group_system))
                    } else {
                        Spacer(Modifier.height(4.dp))
                    }
                }
                SettingsTvButton(
                    text = stringResource(section.railTitleRes),
                    iconPath = section.iconPath(),
                    summary = when (section) {
                        SettingsSection.PLAYBACK -> playbackSummary
                        SettingsSection.INTERFACE -> interfaceSummary
                        SettingsSection.SOURCE -> sourceSummary
                        SettingsSection.CHANNEL -> channelSummary
                        SettingsSection.UPDATES -> updateSummary
                        SettingsSection.ABOUT -> aboutSummary
                    },
                    summaryTag = section.summaryTag,
                    isSelected = section == selectedSection,
                    tag = section.tag,
                    onClick = { onSectionSelected(section) },
                    onFocused = { onSectionSelected(section) },
                    modifier = Modifier
                        .focusRequester(focusRequesterForSection(section))
                        .onPreviewKeyEvent { event ->
                            val isConfirmButton = when (event.key) {
                                Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> true
                                else -> false
                            }
                            if (!isConfirmButton ||
                                section != selectedSection
                            ) {
                                return@onPreviewKeyEvent false
                            }
                            if (event.type == KeyEventType.KeyUp) {
                                contentRequesterForSection(section).requestFocus()
                            }
                            true
                        }
                        .focusProperties {
                            right = contentRequesterForSection(section)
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
    SettingsSection.CHANNEL -> "M3 4 H21 V17 H3 Z M8 21 H16"
    SettingsSection.UPDATES -> "M20 8 A9 9 0 1 0 21 14 M20 3 V9 H14"
    SettingsSection.ABOUT -> "M3 12 A9 9 0 1 0 21 12 A9 9 0 1 0 3 12 M12 11 V17 M12 7 V8"
}

@Composable
internal fun SettingsGroupLabel(text: String, color: Color = HomeTextMuted) {
    Text(
        text = text,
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

private fun targetContentTag(
    section: SettingsSection,
    playbackQuality: PlaybackQualityPreference,
    updateMode: UpdateCheckMode,
    channelMode: AndroidTvChannelMode,
    installUrl: String?,
    isCheckingForUpdates: Boolean,
    isDownloadingUpdate: Boolean,
    torrServeExpanded: Boolean,
    activeLostFilmHost: String,
    rememberedActionBySection: Map<String, SettingsFocusTarget>,
): SettingsFocusTarget {
    val rememberedTarget = rememberedActionBySection[section.name]
    val torrServeTargets = setOf(
        SettingsFocusTarget.TorrServeBaseUrl,
        SettingsFocusTarget.TorrServeLogin,
        SettingsFocusTarget.TorrServePassword,
        SettingsFocusTarget.TorrServePasswordVisibility,
        SettingsFocusTarget.TorrServeSave,
        SettingsFocusTarget.TorrServeReset,
    )
    if (rememberedTarget in torrServeTargets && !torrServeExpanded) {
        return SettingsFocusTarget.TorrServeConfigure
    }
    val isAvailable = when (rememberedTarget) {
        SettingsFocusTarget.CheckForUpdates -> !isCheckingForUpdates
        SettingsFocusTarget.InstallUpdate -> !installUrl.isNullOrBlank() && !isDownloadingUpdate
        in torrServeTargets -> true
        else -> true
    }
    if (rememberedTarget != null && isAvailable) return rememberedTarget
    return when (section) {
        SettingsSection.PLAYBACK -> SettingsFocusTarget.PlaybackQuality(playbackQuality)
        SettingsSection.INTERFACE -> SettingsFocusTarget.ThemePicker
        SettingsSection.CHANNEL -> SettingsFocusTarget.ChannelMode(channelMode)
        SettingsSection.UPDATES -> SettingsFocusTarget.UpdateChannel(updateMode)
        SettingsSection.SOURCE -> SettingsFocusTarget.LostFilmMirror(
            activeLostFilmHost.ifBlank { LostFilmBaseUrl.DEFAULT },
        )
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
