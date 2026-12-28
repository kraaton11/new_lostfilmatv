package com.kraat.lostfilmnewtv.playback

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.byteArrayPreferencesKey
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.kraat.lostfilmnewtv.data.mirror.LostFilmBaseUrl
import com.kraat.lostfilmnewtv.data.model.CatalogSort
import com.kraat.lostfilmnewtv.data.model.ReleaseWatchFilter
import com.kraat.lostfilmnewtv.data.model.SeriesStatus
import com.kraat.lostfilmnewtv.data.model.WatchHistoryFilter
import com.kraat.lostfilmnewtv.data.security.KeystoreCipher
import com.kraat.lostfilmnewtv.tvchannel.AndroidTvChannelMode
import com.kraat.lostfilmnewtv.ui.home.ContinueFilter
import com.kraat.lostfilmnewtv.ui.home.HomeFeedMode
import com.kraat.lostfilmnewtv.ui.theme.AppTheme
import com.kraat.lostfilmnewtv.updates.UpdateCheckMode
import java.security.GeneralSecurityException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal const val DEFAULT_TORRSERVE_BASE_URL = "http://127.0.0.1:8090"

internal const val TORRSERVE_KEY_ALIAS = "lostfilm.torrserve.v1"
internal val LEGACY_TORRSERVE_PASSWORD = stringPreferencesKey("torrserve_password")
internal val ENCRYPTED_TORRSERVE_PASSWORD = byteArrayPreferencesKey("torrserve_password_encrypted")

class PlaybackPreferencesStore internal constructor(
    context: Context,
    prefsName: String,
    private val cipher: KeystoreCipher,
) {
    constructor(context: Context, prefsName: String = DEFAULT_PREFS_NAME) :
        this(context, prefsName, KeystoreCipher(TORRSERVE_KEY_ALIAS))

    private val prefs = PlaybackPreferencesDataStore.get(context, prefsName, cipher)

    // Общая очередь для старого и нового экранов настроек при пересоздании.
    private val settingsMutex = Mutex()

    internal val hasPendingSettingsWrite: Boolean get() = settingsMutex.isLocked

    internal suspend fun <T> withSettingsLock(block: suspend () -> T): T =
        settingsMutex.withLock { block() }

    internal suspend fun awaitInitialRead() {
        prefs.awaitInitialRead()
    }

    internal suspend fun snapshot(): Preferences = prefs.awaitSnapshot()

    fun readAppTheme(): AppTheme =
        AppTheme.fromStorageValue((prefs.peekSnapshot() ?: emptyPreferences())[KEY_APP_THEME])

    suspend fun writeAppTheme(value: AppTheme): Result<Unit> =
        prefs.update { this[KEY_APP_THEME] = value.storageValue }

    fun readDefaultQuality(): PlaybackQualityPreference =
        PlaybackQualityPreference.fromStorageValue(
            (prefs.peekSnapshot() ?: emptyPreferences())[KEY_DEFAULT_QUALITY],
        )

    suspend fun writeDefaultQuality(value: PlaybackQualityPreference): Result<Unit> =
        prefs.update { this[KEY_DEFAULT_QUALITY] = value.storageValue }

    fun readUpdateCheckMode(): UpdateCheckMode = UpdateCheckMode.fromStorageValue(
        (prefs.peekSnapshot() ?: emptyPreferences())[KEY_UPDATE_CHECK_MODE],
    )

    suspend fun writeUpdateCheckMode(value: UpdateCheckMode): Result<Unit> =
        prefs.update { this[KEY_UPDATE_CHECK_MODE] = value.storageValue }

    fun readAndroidTvChannelMode(): AndroidTvChannelMode = AndroidTvChannelMode.fromStorageValue(
        (prefs.peekSnapshot() ?: emptyPreferences())[KEY_ANDROID_TV_CHANNEL_MODE],
    )

    suspend fun writeAndroidTvChannelMode(value: AndroidTvChannelMode): Result<Unit> =
        prefs.update { this[KEY_ANDROID_TV_CHANNEL_MODE] = value.storageValue }

    fun readAndroidTvChannelId(): Long? =
        (prefs.peekSnapshot() ?: emptyPreferences())[KEY_ANDROID_TV_CHANNEL_ID]

    suspend fun writeAndroidTvChannelId(value: Long): Result<Unit> =
        prefs.update { this[KEY_ANDROID_TV_CHANNEL_ID] = value }

    suspend fun clearAndroidTvChannelId(): Result<Unit> =
        prefs.update { remove(KEY_ANDROID_TV_CHANNEL_ID) }

    fun readAndroidTvFavoritesChannelId(): Long? =
        (prefs.peekSnapshot() ?: emptyPreferences())[KEY_ANDROID_TV_FAVORITES_CHANNEL_ID]

    suspend fun writeAndroidTvFavoritesChannelId(value: Long): Result<Unit> =
        prefs.update { this[KEY_ANDROID_TV_FAVORITES_CHANNEL_ID] = value }

    suspend fun clearAndroidTvFavoritesChannelId(): Result<Unit> =
        prefs.update { remove(KEY_ANDROID_TV_FAVORITES_CHANNEL_ID) }

    fun readHomeFavoritesRailEnabled(): Boolean =
        (prefs.peekSnapshot() ?: emptyPreferences())[KEY_HOME_FAVORITES_RAIL_ENABLED] ?: true

    suspend fun writeHomeFavoritesRailEnabled(value: Boolean): Result<Unit> =
        prefs.update { this[KEY_HOME_FAVORITES_RAIL_ENABLED] = value }

    fun readHomeMoviesEnabled(): Boolean =
        (prefs.peekSnapshot() ?: emptyPreferences())[KEY_HOME_MOVIES_ENABLED] ?: true

    suspend fun writeHomeMoviesEnabled(value: Boolean): Result<Unit> =
        prefs.update { this[KEY_HOME_MOVIES_ENABLED] = value }

    fun readHomeSeriesEnabled(): Boolean =
        (prefs.peekSnapshot() ?: emptyPreferences())[KEY_HOME_SERIES_ENABLED] ?: true

    suspend fun writeHomeSeriesEnabled(value: Boolean): Result<Unit> =
        prefs.update { this[KEY_HOME_SERIES_ENABLED] = value }

    fun readHomeScheduleEnabled(): Boolean =
        (prefs.peekSnapshot() ?: emptyPreferences())[KEY_HOME_SCHEDULE_ENABLED] ?: true

    suspend fun writeHomeScheduleEnabled(value: Boolean): Result<Unit> =
        prefs.update { this[KEY_HOME_SCHEDULE_ENABLED] = value }

    fun readHomeHistoryEnabled(): Boolean =
        (prefs.peekSnapshot() ?: emptyPreferences())[KEY_HOME_HISTORY_ENABLED] ?: true

    suspend fun writeHomeHistoryEnabled(value: Boolean): Result<Unit> =
        prefs.update { this[KEY_HOME_HISTORY_ENABLED] = value }

    fun readHomeFiltersEnabled(): Boolean =
        (prefs.peekSnapshot() ?: emptyPreferences())[KEY_HOME_FILTERS_ENABLED] ?: true

    suspend fun writeHomeFiltersEnabled(value: Boolean): Result<Unit> =
        prefs.update { this[KEY_HOME_FILTERS_ENABLED] = value }

    fun readHomeMenuLabelsEnabled(): Boolean =
        (prefs.peekSnapshot() ?: emptyPreferences())[KEY_HOME_MENU_LABELS_ENABLED] ?: true

    suspend fun writeHomeMenuLabelsEnabled(value: Boolean): Result<Unit> =
        prefs.update { this[KEY_HOME_MENU_LABELS_ENABLED] = value }

    fun readHomeMenuAutoHideEnabled(): Boolean =
        prefs.peekSnapshot()?.get(KEY_HOME_MENU_AUTO_HIDE_ENABLED) ?: false

    suspend fun writeHomeMenuAutoHideEnabled(value: Boolean): Result<Unit> =
        prefs.update { this[KEY_HOME_MENU_AUTO_HIDE_ENABLED] = value }

    @Volatile
    internal var syncPosition = false

    internal val rememberPosition = prefs.data.map {
        it[KEY_POSITION] ?: true
    }.distinctUntilChanged()

    fun readRememberPosition(): Boolean = prefs.peekSnapshot()?.get(KEY_POSITION) ?: true

    suspend fun writeRememberPosition(value: Boolean): Result<Unit> =
        prefs.update { this[KEY_POSITION] = value }

    fun readAutoNext(): Boolean = prefs.peekSnapshot()?.get(KEY_AUTO_NEXT) ?: true

    suspend fun writeAutoNext(value: Boolean): Result<Unit> =
        prefs.update { this[KEY_AUTO_NEXT] = value }

    fun readSaveTorrents(): Boolean = prefs.peekSnapshot()?.get(KEY_SAVE_TORRENTS) ?: true

    internal suspend fun awaitSaveTorrents(): Boolean =
        prefs.awaitSnapshot()[KEY_SAVE_TORRENTS] ?: true

    suspend fun writeSaveTorrents(value: Boolean): Result<Unit> =
        prefs.update { this[KEY_SAVE_TORRENTS] = value }

    fun readWatchedMarkingMode(): WatchedMarkingMode = WatchedMarkingMode.fromStorageValue(
        (prefs.peekSnapshot() ?: emptyPreferences())[KEY_WATCHED_MARKING_MODE],
    )

    suspend fun writeWatchedMarkingMode(value: WatchedMarkingMode): Result<Unit> =
        prefs.update { this[KEY_WATCHED_MARKING_MODE] = value.storageValue }

    private fun Preferences.canLearnMatrixAddress(): Boolean =
        this[KEY_TORRSERVE_BASE_URL].isNullOrBlank() &&
            this[KEY_SILO_SERVER_BASE_URL].isNullOrBlank() &&
            this[KEY_TORRSERVE_LOGIN].isNullOrBlank() &&
            !contains(ENCRYPTED_TORRSERVE_PASSWORD)

    internal suspend fun needsMatrixAddress(): Boolean =
        prefs.awaitSnapshot().canLearnMatrixAddress()

    private val learnedAddress = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    internal val matrixAddressLearned = learnedAddress.asSharedFlow()

    internal suspend fun saveMatrixAddressIfUnset(base: String): Boolean = withSettingsLock {
        var saved = false
        val result = prefs.update {
            if (canLearnMatrixAddress()) {
                this[KEY_TORRSERVE_BASE_URL] = base
                saved = true
            }
        }
        val persisted = saved && result.isSuccess
        if (persisted) learnedAddress.tryEmit(Unit)
        persisted
    }

    fun readTorrServeBaseUrl(): String = readSiloServerBaseUrl().takeIf { it.isNotBlank() }
        ?: (prefs.peekSnapshot() ?: emptyPreferences())[KEY_TORRSERVE_BASE_URL]
            ?.takeIf { it.isNotBlank() }
        ?: DEFAULT_TORRSERVE_BASE_URL

    fun readTorrServeLogin(): String =
        if (hasSeparateSiloHost()) "" else prefs.peekSnapshot()?.get(KEY_TORRSERVE_LOGIN).orEmpty()

    private fun hasSeparateSiloHost(): Boolean {
        val snapshot = prefs.peekSnapshot() ?: return false
        val silo = snapshot[KEY_SILO_SERVER_BASE_URL]
        val matrix = snapshot[KEY_TORRSERVE_BASE_URL] ?: DEFAULT_TORRSERVE_BASE_URL
        return !silo.isNullOrBlank() && silo != matrix
    }

    fun readTorrServePassword(): String =
        if (hasSeparateSiloHost()) "" else decryptPassword(prefs.peekSnapshot())

    // Bind the credentials to the same address snapshot even if settings change during playback.
    internal fun readMatrixAuthorization(baseUrl: String): String? {
        val snapshot = prefs.peekSnapshot() ?: return null
        val current = snapshot[KEY_TORRSERVE_BASE_URL] == baseUrl
        val login = snapshot[KEY_TORRSERVE_LOGIN].orEmpty()
        val password = decryptPassword(snapshot)
        return if (current && (login.isNotEmpty() || password.isNotEmpty())) {
            okhttp3.Credentials.basic(login, password)
        } else {
            null
        }
    }

    private fun decryptPassword(snapshot: Preferences?): String {
        val encrypted = snapshot?.get(ENCRYPTED_TORRSERVE_PASSWORD) ?: return ""
        return runCatching { cipher.decrypt(encrypted).decodeToString() }.getOrDefault("")
    }

    suspend fun writeTorrServeBaseUrl(
        value: String,
        login: String? = null,
        password: String? = null,
    ): Boolean {
        val encrypted = if (password.isNullOrEmpty()) {
            null
        } else {
            try {
                withContext(Dispatchers.IO) { cipher.encrypt(password.encodeToByteArray()) }
            } catch (_: GeneralSecurityException) {
                return false
            } catch (_: IllegalStateException) {
                return false
            }
        }
        return prefs.update {
            remove(KEY_SILO_SERVER_BASE_URL)
            this[KEY_TORRSERVE_BASE_URL] = value
            if (login != null) this[KEY_TORRSERVE_LOGIN] = login
            if (encrypted != null) this[ENCRYPTED_TORRSERVE_PASSWORD] = encrypted
            if (password == "") remove(ENCRYPTED_TORRSERVE_PASSWORD)
        }.isSuccess
    }

    suspend fun resetTorrServeBaseUrl(): Result<Unit> = prefs.update {
        remove(KEY_SILO_SERVER_BASE_URL)
        remove(KEY_TORRSERVE_BASE_URL)
        remove(KEY_TORRSERVE_LOGIN)
        remove(ENCRYPTED_TORRSERVE_PASSWORD)
    }

    /** Старый отдельный адрес SiLO сохраняет приоритет до первого сохранения общего адреса. */
    fun readSiloServerBaseUrl(): String =
        (prefs.peekSnapshot() ?: emptyPreferences())[KEY_SILO_SERVER_BASE_URL].orEmpty()

    suspend fun writeSiloServerBaseUrl(value: String): Result<Unit> = prefs.update {
        if (value.isBlank()) {
            remove(KEY_SILO_SERVER_BASE_URL)
        } else {
            this[KEY_SILO_SERVER_BASE_URL] =
                value
        }
    }

    // Keep existing manual setups manual until the user explicitly enables failover.
    private fun Preferences.automaticMirror(): Boolean =
        this[KEY_LOSTFILM_AUTOMATIC_MIRROR] ?: this[KEY_LOSTFILM_BASE_URL].isNullOrBlank()

    fun readLostFilmAutomaticMirror(): Boolean =
        (prefs.peekSnapshot() ?: emptyPreferences()).automaticMirror()

    suspend fun writeLostFilmAutomaticMirror(enabled: Boolean): Result<Unit> =
        prefs.update { this[KEY_LOSTFILM_AUTOMATIC_MIRROR] = enabled }

    fun readLostFilmBaseUrl(): String =
        (prefs.peekSnapshot() ?: emptyPreferences())[KEY_LOSTFILM_BASE_URL]
            ?.takeIf { it.isNotBlank() }
            ?: DEFAULT_LOSTFILM_BASE_URL

    suspend fun writeLostFilmBaseUrl(value: String): Result<Unit> = prefs.update {
        this[KEY_LOSTFILM_AUTOMATIC_MIRROR] = automaticMirror()
        this[KEY_LOSTFILM_BASE_URL] = value
    }

    suspend fun resetLostFilmBaseUrl(): Result<Unit> = prefs.update {
        this[KEY_LOSTFILM_AUTOMATIC_MIRROR] = automaticMirror()
        remove(KEY_LOSTFILM_BASE_URL)
    }

    fun readHomeSelectedFeedMode(): HomeFeedMode = HomeFeedMode.fromStorageValue(
        (prefs.peekSnapshot() ?: emptyPreferences())[KEY_HOME_SELECTED_FEED_MODE],
    )

    suspend fun writeHomeSelectedFeedMode(value: HomeFeedMode): Result<Unit> =
        prefs.update { this[KEY_HOME_SELECTED_FEED_MODE] = value.storageValue }

    fun readHomeFavoriteSeriesEnabled(): Boolean =
        (prefs.peekSnapshot() ?: emptyPreferences())[KEY_HOME_FAVORITE_SERIES_ENABLED] ?: false

    suspend fun writeHomeFavoriteSeriesEnabled(value: Boolean): Result<Unit> =
        prefs.update { this[KEY_HOME_FAVORITE_SERIES_ENABLED] = value }

    fun readLatestFavoriteEpisodesOnly(): Boolean =
        prefs.peekSnapshot()?.get(KEY_LATEST_FAVORITE_EPISODES_ONLY) ?: false

    suspend fun writeLatestFavoriteEpisodesOnly(value: Boolean): Result<Unit> =
        prefs.update { this[KEY_LATEST_FAVORITE_EPISODES_ONLY] = value }

    fun readContinueFilter(): ContinueFilter = readEnum(KEY_CONTINUE_FILTER, ContinueFilter.All)

    fun readContinueAllEpisodes(): Boolean =
        prefs.peekSnapshot()?.get(KEY_CONTINUE_ALL_EPISODES) ?: false

    suspend fun writeContinueOptions(filter: ContinueFilter, allEpisodes: Boolean): Result<Unit> =
        prefs.update {
            this[KEY_CONTINUE_FILTER] = filter.name
            this[KEY_CONTINUE_ALL_EPISODES] = allEpisodes
        }

    fun readReleaseFilter(mode: HomeFeedMode): ReleaseWatchFilter = readEnum(
        stringPreferencesKey("release_filter_${mode.storageValue}"),
        ReleaseWatchFilter.All,
    )

    suspend fun writeReleaseFilter(mode: HomeFeedMode, filter: ReleaseWatchFilter): Result<Unit> =
        prefs.update {
            this[stringPreferencesKey("release_filter_${mode.storageValue}")] =
                filter.name
        }

    fun readCatalogSort(mode: HomeFeedMode): CatalogSort =
        readEnum(stringPreferencesKey("catalog_sort_${mode.storageValue}"), CatalogSort.Added)

    fun readSeriesStatus(): SeriesStatus = readEnum(KEY_SERIES_STATUS, SeriesStatus.All)

    suspend fun writeCatalogSelection(
        mode: HomeFeedMode,
        sort: CatalogSort,
        status: SeriesStatus,
    ): Result<Unit> = prefs.update {
        this[stringPreferencesKey("catalog_sort_${mode.storageValue}")] = sort.name
        if (mode == HomeFeedMode.Series) this[KEY_SERIES_STATUS] = status.name
    }

    fun readHistoryFilter(): WatchHistoryFilter =
        readEnum(KEY_HISTORY_FILTER, WatchHistoryFilter.All)

    suspend fun writeHistoryFilter(filter: WatchHistoryFilter): Result<Unit> =
        prefs.update { this[KEY_HISTORY_FILTER] = filter.name }

    fun readScheduleFavoritesOnly(): Boolean =
        (prefs.peekSnapshot() ?: emptyPreferences())[KEY_SCHEDULE_FAVORITES_ONLY] ?: false

    suspend fun writeScheduleFavoritesOnly(favoritesOnly: Boolean): Result<Unit> =
        prefs.update { this[KEY_SCHEDULE_FAVORITES_ONLY] = favoritesOnly }

    private inline fun <reified T : Enum<T>> readEnum(
        key: Preferences.Key<String>,
        default: T,
    ): T {
        val storedName = (prefs.peekSnapshot() ?: emptyPreferences())[key]
        return enumValues<T>().firstOrNull { it.name == storedName } ?: default
    }

    private companion object {
        const val DEFAULT_PREFS_NAME = "lostfilm_playback_prefs"
        val KEY_APP_THEME = stringPreferencesKey("app_theme")
        val KEY_LATEST_FAVORITE_EPISODES_ONLY =
            booleanPreferencesKey("home_latest_favorite_episodes_only")
        val KEY_CONTINUE_FILTER = stringPreferencesKey("home_continue_filter")
        val KEY_CONTINUE_ALL_EPISODES = booleanPreferencesKey("home_continue_all_episodes")
        val KEY_SERIES_STATUS = stringPreferencesKey("series_status")
        val KEY_HISTORY_FILTER = stringPreferencesKey("history_filter")
        val KEY_SCHEDULE_FAVORITES_ONLY = booleanPreferencesKey("schedule_favorites_only")
        val KEY_DEFAULT_QUALITY = stringPreferencesKey("default_quality")
        val KEY_UPDATE_CHECK_MODE = stringPreferencesKey("update_check_mode")
        val KEY_ANDROID_TV_CHANNEL_MODE = stringPreferencesKey("android_tv_channel_mode")
        val KEY_ANDROID_TV_CHANNEL_ID = longPreferencesKey("android_tv_channel_id")
        val KEY_ANDROID_TV_FAVORITES_CHANNEL_ID =
            longPreferencesKey("android_tv_favorites_channel_id")
        val KEY_HOME_FAVORITE_SERIES_ENABLED = booleanPreferencesKey("home_favorite_series_enabled")
        val KEY_HOME_FAVORITES_RAIL_ENABLED = booleanPreferencesKey("home_favorites_rail_enabled")
        val KEY_HOME_MOVIES_ENABLED = booleanPreferencesKey("home_movies_enabled")
        val KEY_HOME_SERIES_ENABLED = booleanPreferencesKey("home_series_enabled")
        val KEY_HOME_SCHEDULE_ENABLED = booleanPreferencesKey("home_schedule_enabled")
        val KEY_HOME_HISTORY_ENABLED = booleanPreferencesKey("home_history_enabled")
        val KEY_HOME_FILTERS_ENABLED = booleanPreferencesKey("home_filters_enabled")
        val KEY_HOME_MENU_LABELS_ENABLED = booleanPreferencesKey("home_menu_labels_enabled")
        val KEY_HOME_MENU_AUTO_HIDE_ENABLED = booleanPreferencesKey("home_menu_auto_hide_enabled")
        val KEY_HOME_SELECTED_FEED_MODE = stringPreferencesKey("home_selected_feed_mode")
        val KEY_POSITION = booleanPreferencesKey("remember_position")
        val KEY_AUTO_NEXT = booleanPreferencesKey("vimu_auto_next")
        val KEY_SAVE_TORRENTS = booleanPreferencesKey("save_torrents")
        val KEY_WATCHED_MARKING_MODE = stringPreferencesKey("watched_marking_mode")
        val KEY_TORRSERVE_LOGIN = stringPreferencesKey("torrserve_login")
        val KEY_LOSTFILM_AUTOMATIC_MIRROR = booleanPreferencesKey("lostfilm_automatic_mirror")
        val KEY_TORRSERVE_BASE_URL = stringPreferencesKey("torrserve_base_url")
        val KEY_SILO_SERVER_BASE_URL = stringPreferencesKey("silo_server_base_url")
        val KEY_LOSTFILM_BASE_URL = stringPreferencesKey("lostfilm_base_url")
        const val DEFAULT_LOSTFILM_BASE_URL = LostFilmBaseUrl.DEFAULT
    }
}
