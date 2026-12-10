package com.kraat.lostfilmnewtv.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kraat.lostfilmnewtv.BuildConfig
import com.kraat.lostfilmnewtv.data.parser.LostFilmBaseUrl
import com.kraat.lostfilmnewtv.playback.PlaybackQualityPreference
import com.kraat.lostfilmnewtv.playback.WatchedMarkingMode
import com.kraat.lostfilmnewtv.tvchannel.AndroidTvChannelMode
import com.kraat.lostfilmnewtv.ui.home.requestFocusWhenReady
import com.kraat.lostfilmnewtv.ui.theme.AppTheme
import com.kraat.lostfilmnewtv.ui.theme.BackgroundPrimary
import com.kraat.lostfilmnewtv.ui.theme.BackgroundSurface
import com.kraat.lostfilmnewtv.ui.theme.HomeStatusError
import com.kraat.lostfilmnewtv.ui.theme.HomeTextMuted
import com.kraat.lostfilmnewtv.ui.theme.LostFilmShapes
import com.kraat.lostfilmnewtv.ui.theme.LostFilmTypography
import com.kraat.lostfilmnewtv.ui.theme.ScreenHorizontalPadding
import com.kraat.lostfilmnewtv.ui.theme.TextPrimary
import com.kraat.lostfilmnewtv.updates.UpdateCheckMode

@Composable
fun SettingsScreen(
    currentSection: SettingsSection = SettingsSection.PLAYBACK,
    selectedQuality: PlaybackQualityPreference,
    selectedUpdateMode: UpdateCheckMode,
    selectedChannelMode: AndroidTvChannelMode,
    isHomeFavoritesRailEnabled: Boolean = false,
    showFavoriteSeries: Boolean = false,
    isHomeMoviesEnabled: Boolean = true,
    isHomeSeriesEnabled: Boolean = true,
    isHomeMenuLabelsEnabled: Boolean = true,
    selectedWatchedMarkingMode: WatchedMarkingMode = WatchedMarkingMode.AUTO,
    torrServeBaseUrl: String = "",
    torrServeLogin: String = "",
    torrServePassword: String = "",
    isTorrServeConnected: Boolean = false,
    isTorrServeClientAvailable: Boolean? = null,
    torrServeStatusText: String? = null,
    isCheckingTorrServe: Boolean = false,
    lostFilmHost: String = "",
    lostFilmHostStatusText: String? = null,
    activeLostFilmHost: String = LostFilmBaseUrl.DEFAULT,
    isCheckingLostFilmHost: Boolean = false,
    isLostFilmAutomaticMirror: Boolean = false,
    isAuthenticated: Boolean = false,
    installedVersionText: String,
    latestVersionText: String?,
    statusText: String?,
    isCheckingForUpdates: Boolean,
    isDownloadingUpdate: Boolean = false,
    installDownloadProgress: Int? = null,
    installUrl: String?,
    actions: SettingsActions,
    selectedTheme: AppTheme = AppTheme.CLASSIC,
    appliedLostFilmHost: String = activeLostFilmHost,
    phoneAddressSection: SettingsSection = SettingsSection.PLAYBACK,
    phoneAddressInput: PhoneAddressInput = PhoneAddressInput.Idle,
    hasUnsavedTorrServeChanges: Boolean = false,
    cacheClearState: CacheClearState = CacheClearState.IDLE,
    settingsSaveErrorText: String? = null,
) {
    val visibleSections = SettingsSection.entries
    var selectedSectionName by rememberSaveable { mutableStateOf(currentSection.name) }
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
    val contentRequesters = remember {
        buildMap {
            qualityOptions.forEach { put(it.buttonTag(), FocusRequester()) }
            updateModes.forEach { put(it.buttonTag(), FocusRequester()) }
            put(SettingsFocusTarget.ThemePicker.toTag(), FocusRequester())
            channelModes.forEach { put(it.buttonTag(), FocusRequester()) }
            WatchedMarkingMode.entries.forEach {
                put(SettingsFocusTarget.WatchedMarking(it).toTag(), FocusRequester())
            }
            put(SettingsFocusTarget.HomeFavoritesToggle.toTag(), FocusRequester())
            put(SettingsFocusTarget.HomeFavoritesView.toTag(), FocusRequester())
            put(SettingsFocusTarget.HomeMoviesToggle.toTag(), FocusRequester())
            put(SettingsFocusTarget.HomeSeriesToggle.toTag(), FocusRequester())
            put(SettingsFocusTarget.HomeMenuLabelsToggle.toTag(), FocusRequester())
            put(SettingsFocusTarget.TorrServePhoneAddress.toTag(), FocusRequester())
            put(SettingsFocusTarget.TorrServeConfigure.toTag(), FocusRequester())
            put(SettingsFocusTarget.TorrServeLogin.toTag(), FocusRequester())
            put(SettingsFocusTarget.TorrServePassword.toTag(), FocusRequester())
            put(SettingsFocusTarget.TorrServePasswordVisibility.toTag(), FocusRequester())
            put(SettingsFocusTarget.TorrServeBaseUrl.toTag(), FocusRequester())
            put(SettingsFocusTarget.TorrServeSave.toTag(), FocusRequester())
            put(SettingsFocusTarget.TorrServeCheck.toTag(), FocusRequester())
            put(SettingsFocusTarget.TorrServeReset.toTag(), FocusRequester())
            put(SettingsFocusTarget.LostFilmPhoneAddress.toTag(), FocusRequester())
            put(SettingsFocusTarget.LostFilmHost.toTag(), FocusRequester())
            put(SettingsFocusTarget.LostFilmHostSave.toTag(), FocusRequester())
            put(SettingsFocusTarget.LostFilmHostReset.toTag(), FocusRequester())
            put(SettingsFocusTarget.LostFilmHostCheck.toTag(), FocusRequester())
            put(SettingsFocusTarget.LostFilmAutomaticMirror.toTag(), FocusRequester())
            LostFilmBaseUrl.selectableMirrors.forEach { url ->
                put(SettingsFocusTarget.LostFilmMirror(url).toTag(), FocusRequester())
            }
            put(SettingsFocusTarget.CheckForUpdates.toTag(), FocusRequester())
            put(SettingsFocusTarget.InstallUpdate.toTag(), FocusRequester())
            put(SettingsFocusTarget.AccountAuth.toTag(), FocusRequester())
            put(SettingsFocusTarget.ClearCache.toTag(), FocusRequester())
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
    LaunchedEffect(currentSection) {
        if (!initialFocusRequested || selectedSectionName != currentSection.name) {
            selectedSectionName = currentSection.name
            requestFocusWhenReady(railRequesters.getValue(currentSection))
            initialFocusRequested = true
        }
    }
    val showPhoneDialog = when (phoneAddressInput) {
        PhoneAddressInput.Idle, PhoneAddressInput.Received -> false
        else -> selectedSection == phoneAddressSection
    }
    var phoneDialogWasOpen by remember { mutableStateOf(false) }
    LaunchedEffect(phoneAddressInput, phoneAddressSection, selectedSection) {
        when {
            showPhoneDialog -> phoneDialogWasOpen = true
            phoneAddressInput == PhoneAddressInput.Received -> {
                phoneDialogWasOpen = false
                if (phoneAddressSection == SettingsSection.PLAYBACK) torrServeExpanded = true
            }
            phoneDialogWasOpen -> {
                phoneDialogWasOpen = false
                if (selectedSection == phoneAddressSection) {
                    val target = if (phoneAddressSection == SettingsSection.SOURCE) {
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
        PhoneAddressDialog(phoneAddressInput, phoneAddressSection, actions.onClosePhoneAddressInput)
    }

    BackHandler {
        if (contentHasFocus) {
            railRequesters.getValue(selectedSection).requestFocus()
            contentHasFocus = false
        } else {
            actions.onNavigateBack()
        }
    }

    val qualitySummary = selectedQuality.shortLabel()
    val watchedSummary = when (selectedWatchedMarkingMode) {
        WatchedMarkingMode.AUTO -> "авто-отметка"
        WatchedMarkingMode.ASK_AFTER_RETURN -> "спросить после возврата"
        WatchedMarkingMode.DISABLED -> "ручная отметка"
    }
    val playbackSummary = "$qualitySummary · $watchedSummary"
    val updateSummary = updateSummary(
        selectedUpdateMode = selectedUpdateMode,
        statusText = statusText,
        isCheckingForUpdates = isCheckingForUpdates,
        isDownloadingUpdate = isDownloadingUpdate,
        installDownloadProgress = installDownloadProgress,
        installUrl = installUrl,
    )
    val channelSummary = selectedChannelMode.shortLabel()
    val serverSummary = activeLostFilmHost.substringAfter("://").removePrefix("www.")
    val accountSummary = if (isAuthenticated) "Вход выполнен" else "Без входа"
    val aboutSummary = BuildConfig.VERSION_NAME

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BackgroundPrimary)
            .padding(horizontal = ScreenHorizontalPadding, vertical = 27.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = "Настройки",
            color = TextPrimary,
            style = LostFilmTypography.ScreenTitle,
        )
        if (!settingsSaveErrorText.isNullOrBlank()) {
            Text(
                text = settingsSaveErrorText,
                color = TextPrimary,
                style = LostFilmTypography.StateMessage,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(HomeStatusError, RoundedCornerShape(8.dp))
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
                interfaceSummary = selectedTheme.label(),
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
                        selectedQuality = selectedQuality,
                        selectedUpdateMode = selectedUpdateMode,
                        selectedChannelMode = selectedChannelMode,
                        installUrl = installUrl,
                        isCheckingForUpdates = isCheckingForUpdates,
                        isDownloadingUpdate = isDownloadingUpdate,
                        torrServeExpanded = torrServeExpanded,
                        activeLostFilmHost = activeLostFilmHost,
                        rememberedActionBySection = rememberedActionBySection,
                    ).let { contentRequesters.getValue(it.toTag()) }
                },
                modifier = Modifier
                    .fillMaxWidth(0.37f)
                    .fillMaxHeight(),
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(BackgroundSurface, LostFilmShapes.Large)
                    .onFocusChanged { contentHasFocus = it.hasFocus }
                    .focusGroup()
                    .padding(16.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(contentScrollState),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val rememberAction: (SettingsFocusTarget) -> Unit = { target ->
                        rememberedActionBySection =
                            rememberedActionBySection + (selectedSection.name to target)
                    }
                    when (selectedSection) {
                        SettingsSection.PLAYBACK -> {
                            PlaybackSettingsSection(
                                selectedQuality = selectedQuality,
                                onQualitySelected = actions.onQualitySelected,
                                selectedWatchedMarkingMode = selectedWatchedMarkingMode,
                                onWatchedMarkingModeSelected = actions.onWatchedMarkingModeSelected,
                                qualityOptions = qualityOptions,
                                railRequester = railRequesters.getValue(SettingsSection.PLAYBACK),
                                contentRequesters = contentRequesters,
                                onActionFocused = rememberAction,
                            )

                            TorrServeSettingsSection(
                                expanded = torrServeExpanded,
                                onExpandedChange = { torrServeExpanded = it },
                                onStartPhoneAddressInput = actions.onStartPhoneAddressInput,
                                focusSaveAfterPhoneInput =
                                phoneAddressSection == SettingsSection.PLAYBACK &&
                                    phoneAddressInput == PhoneAddressInput.Received,
                                onPhoneAddressHandled = actions.onClosePhoneAddressInput,
                                railRequester = railRequesters.getValue(SettingsSection.PLAYBACK),
                                isTorrServeConnected = isTorrServeConnected,
                                torrServeBaseUrl = torrServeBaseUrl,
                                torrServeLogin = torrServeLogin,
                                torrServePassword = torrServePassword,
                                hasUnsavedTorrServeChanges = hasUnsavedTorrServeChanges,
                                isTorrServeClientAvailable = isTorrServeClientAvailable,
                                onTorrServeLoginChanged = actions.onTorrServeLoginChanged,
                                onTorrServePasswordChanged = actions.onTorrServePasswordChanged,
                                torrServeStatusText = torrServeStatusText,
                                isCheckingTorrServe = isCheckingTorrServe,
                                onTorrServeBaseUrlChanged = actions.onTorrServeBaseUrlChanged,
                                onSaveTorrServeClick = actions.onSaveTorrServeClick,
                                onResetTorrServeClick = actions.onResetTorrServeClick,
                                onCheckTorrServeClick = actions.onCheckTorrServeClick,
                                contentRequesters = contentRequesters,
                                onActionFocused = rememberAction,
                            )
                        }

                        SettingsSection.INTERFACE -> {
                            AppearanceSettingsSection(
                                selectedTheme = selectedTheme,
                                onThemeSelected = actions.onThemeSelected,
                                railRequester = railRequesters.getValue(SettingsSection.INTERFACE),
                                contentRequesters = contentRequesters,
                                onActionFocused = rememberAction,
                            )

                            HomeScreenSettingsSection(
                                isHomeFavoritesRailEnabled = isHomeFavoritesRailEnabled,
                                showFavoriteSeries = showFavoriteSeries,
                                isHomeMoviesEnabled = isHomeMoviesEnabled,
                                isHomeSeriesEnabled = isHomeSeriesEnabled,
                                isHomeMenuLabelsEnabled = isHomeMenuLabelsEnabled,
                                onFavoriteSeriesSelected = actions.onFavoriteSeriesSelected,
                                onHomeFavoritesRailVisibilitySelected = actions.onHomeFavoritesRailVisibilitySelected,
                                onHomeMoviesVisibilitySelected = actions.onHomeMoviesVisibilitySelected,
                                onHomeSeriesVisibilitySelected = actions.onHomeSeriesVisibilitySelected,
                                onHomeMenuLabelsVisibilitySelected = actions.onHomeMenuLabelsVisibilitySelected,
                                railRequester = railRequesters.getValue(SettingsSection.INTERFACE),
                                contentRequesters = contentRequesters,
                                onActionFocused = rememberAction,
                            )
                        }

                        SettingsSection.SOURCE -> {
                            LostFilmServerSettingsSection(
                                appliedLostFilmHost = appliedLostFilmHost,
                                onStartPhoneAddressInput = actions.onStartPhoneMirrorAddressInput,
                                focusSaveAfterPhoneInput =
                                phoneAddressSection == SettingsSection.SOURCE &&
                                    phoneAddressInput == PhoneAddressInput.Received,
                                onPhoneAddressHandled = actions.onClosePhoneAddressInput,
                                railRequester = railRequesters.getValue(SettingsSection.SOURCE),
                                lostFilmHost = lostFilmHost,
                                lostFilmHostStatusText = lostFilmHostStatusText,
                                activeLostFilmHost = activeLostFilmHost,
                                isCheckingLostFilmHost = isCheckingLostFilmHost,
                                isLostFilmAutomaticMirror = isLostFilmAutomaticMirror,
                                onCheckLostFilmHostClick = actions.onCheckLostFilmHostClick,
                                onSelectLostFilmMirror = actions.onSelectLostFilmMirror,
                                onToggleLostFilmAutomaticMirror = actions.onToggleLostFilmAutomaticMirror,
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
                            selectedChannelMode = selectedChannelMode,
                            onChannelModeSelected = actions.onChannelModeSelected,
                            channelModes = channelModes,
                            railRequester = railRequesters.getValue(SettingsSection.CHANNEL),
                            contentRequesters = contentRequesters,
                            onActionFocused = rememberAction,
                        )

                        SettingsSection.UPDATES -> {
                            SettingsOptionsSection {
                                UpdatesSectionContent(
                                    selectedUpdateMode = selectedUpdateMode,
                                    installedVersionText = installedVersionText,
                                    latestVersionText = latestVersionText,
                                    statusText = statusText,
                                    isCheckingForUpdates = isCheckingForUpdates,
                                    isDownloadingUpdate = isDownloadingUpdate,
                                    installDownloadProgress = installDownloadProgress,
                                    installUrl = installUrl,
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
                            cacheClearState = cacheClearState,
                            onClearCache = actions.onClearCache,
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
private fun SettingsRemoteHints(contentHasFocus: Boolean, focusedAction: SettingsFocusTarget?) {
    val hints = when {
        !contentHasFocus -> listOf(
            "↑ ↓" to "Перейти к разделу",
            "OK / →" to "Открыть раздел",
            "Назад" to "Выйти",
        )
        focusedAction is SettingsFocusTarget.PlaybackQuality -> listOf(
            "← →" to "Переместить фокус",
            "OK" to "Выбрать",
            "Назад" to "К разделам",
        )
        focusedAction == SettingsFocusTarget.TorrServeBaseUrl ||
            focusedAction == SettingsFocusTarget.TorrServeLogin ||
            focusedAction == SettingsFocusTarget.TorrServePassword ||
            focusedAction == SettingsFocusTarget.LostFilmHost -> listOf(
            "↑ ↓" to "По настройкам",
            "Назад" to "Закрыть клавиатуру или вернуться к разделам",
        )
        else -> listOf(
            "OK" to "Выбрать",
            "Назад" to "К разделам",
        )
    }

    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        hints.forEach { (key, label) ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = key,
                    color = TextPrimary,
                    fontSize = 14.sp,
                    lineHeight = 18.sp,
                    modifier = Modifier
                        .background(BackgroundSurface, LostFilmShapes.ExtraSmall)
                        .padding(horizontal = 5.dp),
                )
                Text(text = label, color = HomeTextMuted, fontSize = 14.sp, lineHeight = 18.sp)
            }
        }
    }
}

enum class SettingsSection(val railTitle: String, val tag: String, val summaryTag: String) {
    PLAYBACK("Воспроизведение", "settings-section-playback", "settings-section-playback-summary"),
    INTERFACE("Интерфейс", "settings-section-interface", "settings-section-interface-summary"),
    SOURCE("Источник и аккаунт", "settings-section-source", "settings-section-source-summary"),
    CHANNEL("Канал Android TV", "settings-section-channel", "settings-section-channel-summary"),
    UPDATES("Обновления", "settings-section-updates", "settings-section-updates-summary"),
    ABOUT("О приложении", "settings-section-about", "settings-section-about-summary"),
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
    BoxWithConstraints(
        modifier = modifier
            .background(BackgroundSurface, LostFilmShapes.Large)
            .padding(6.dp),
    ) {
        val showGroupLabels = maxHeight >= 388.dp
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            sections.forEachIndexed { index, section ->
                if (section == SettingsSection.PLAYBACK && showGroupLabels) {
                    SettingsGroupLabel("ПРИЛОЖЕНИЕ")
                }
                if (section == SettingsSection.CHANNEL) {
                    if (showGroupLabels) {
                        SettingsGroupLabel("СИСТЕМА")
                    } else {
                        Spacer(Modifier.height(4.dp))
                    }
                }
                SettingsTvButton(
                    text = section.railTitle,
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

private fun SettingsSection.iconPath(): String = when (this) {
    SettingsSection.PLAYBACK -> "M8 4 L20 12 L8 20 Z"
    SettingsSection.SOURCE -> "M3 12 A9 9 0 1 0 21 12 A9 9 0 1 0 3 12 M3 12 H21 M12 3 C7 6 7 18 12 21 C17 18 17 6 12 3"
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
    selectedQuality: PlaybackQualityPreference,
    selectedUpdateMode: UpdateCheckMode,
    selectedChannelMode: AndroidTvChannelMode,
    installUrl: String?,
    isCheckingForUpdates: Boolean,
    isDownloadingUpdate: Boolean,
    torrServeExpanded: Boolean,
    activeLostFilmHost: String,
    rememberedActionBySection: Map<String, SettingsFocusTarget>,
): SettingsFocusTarget {
    val rememberedTarget = rememberedActionBySection[section.name]
    val isAvailable = when (rememberedTarget) {
        SettingsFocusTarget.CheckForUpdates -> !isCheckingForUpdates
        SettingsFocusTarget.InstallUpdate -> !installUrl.isNullOrBlank() && !isDownloadingUpdate
        SettingsFocusTarget.TorrServeBaseUrl, SettingsFocusTarget.TorrServeLogin,
        SettingsFocusTarget.TorrServePassword, SettingsFocusTarget.TorrServePasswordVisibility,
        SettingsFocusTarget.TorrServeSave,
        SettingsFocusTarget.TorrServeReset,
        -> {
            if (!torrServeExpanded) return SettingsFocusTarget.TorrServeConfigure
            true
        }
        else -> true
    }
    if (rememberedTarget != null && isAvailable) return rememberedTarget
    return when (section) {
        SettingsSection.PLAYBACK -> SettingsFocusTarget.PlaybackQuality(selectedQuality)
        SettingsSection.INTERFACE -> SettingsFocusTarget.ThemePicker
        SettingsSection.CHANNEL -> SettingsFocusTarget.ChannelMode(selectedChannelMode)
        SettingsSection.UPDATES -> SettingsFocusTarget.UpdateChannel(selectedUpdateMode)
        SettingsSection.SOURCE -> SettingsFocusTarget.LostFilmMirror(
            activeLostFilmHost.takeIf { it in LostFilmBaseUrl.selectableMirrors }
                ?: LostFilmBaseUrl.selectableMirrors.first(),
        )
        SettingsSection.ABOUT -> SettingsFocusTarget.ClearCache
    }
}

private fun updateSummary(
    selectedUpdateMode: UpdateCheckMode,
    statusText: String?,
    isCheckingForUpdates: Boolean,
    isDownloadingUpdate: Boolean,
    installDownloadProgress: Int?,
    installUrl: String?,
): String = when {
    isDownloadingUpdate -> installDownloadProgress?.let { "Скачивание $it%" } ?: "Скачивание"
    isCheckingForUpdates -> "Проверяем..."
    !statusText.isNullOrBlank() -> statusText
    !installUrl.isNullOrBlank() -> "Доступно обновление"
    else -> selectedUpdateMode.shortSummary()
}
