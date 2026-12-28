package com.kraat.lostfilmnewtv.playback

import android.content.Context
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.test.core.app.ApplicationProvider
import com.kraat.lostfilmnewtv.data.model.ReleaseWatchFilter
import com.kraat.lostfilmnewtv.data.security.testKeystoreCipher
import com.kraat.lostfilmnewtv.tvchannel.AndroidTvChannelMode
import com.kraat.lostfilmnewtv.ui.home.HomeFeedMode
import com.kraat.lostfilmnewtv.ui.theme.AppTheme
import com.kraat.lostfilmnewtv.ui.theme.ThemeController
import com.kraat.lostfilmnewtv.updates.UpdateCheckMode
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PlaybackPreferencesStoreTest {
    @Test
    fun autoNextDefaultsToTrueAndPersistsChanges() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "auto_next_${System.nanoTime()}"
        val store = PlaybackPreferencesStore(context, name)
        store.awaitInitialRead()
        assertEquals(true, store.readAutoNext())
        store.writeAutoNext(false).getOrThrow()
        assertEquals(false, PlaybackPreferencesStore(context, name).readAutoNext())
        store.writeAutoNext(true).getOrThrow()
        assertEquals(true, store.readAutoNext())
    }

    @Test
    fun saveTorrentsDefaultsToTrueAndPersistsChanges() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "save_torrents_${System.nanoTime()}"
        val store = PlaybackPreferencesStore(context, name)
        store.awaitInitialRead()
        assertEquals(true, store.readSaveTorrents())
        store.writeSaveTorrents(false).getOrThrow()
        assertEquals(false, PlaybackPreferencesStore(context, name).readSaveTorrents())
        store.writeSaveTorrents(true).getOrThrow()
        assertEquals(true, store.readSaveTorrents())
    }

    @Test
    fun corruptDataStoreStartsWithDefaults() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "corrupt-playback"
        context.preferencesDataStoreFile(name).apply {
            parentFile?.mkdirs()
            writeBytes(byteArrayOf(0))
        }
        assertEquals(AppTheme.CLASSIC, PlaybackPreferencesStore(context, name).readAppTheme())
    }

    @Test
    fun themeControllerStartsWithSavedThemeAndPersistsSelection() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "theme_test_${System.nanoTime()}"
        val store = PlaybackPreferencesStore(context, prefsName)
        runBlocking {
            store.awaitInitialRead()
        }
        val controller = ThemeController(store)
        controller.awaitInitialRead()
        assertEquals(AppTheme.CLASSIC, controller.theme.value)

        runBlocking {
            store.writeAppTheme(AppTheme.AMOLED)
        }
        val controller2 = ThemeController(store)
        controller2.awaitInitialRead()
        assertEquals(AppTheme.AMOLED, controller2.theme.value)

        controller.selectTheme(AppTheme.BLUE)
        assertEquals(AppTheme.BLUE, controller.theme.value)
        val persistedTheme = withTimeoutOrNull(5_000) {
            while (store.readAppTheme() != AppTheme.BLUE) delay(10)
            store.readAppTheme()
        }
        assertEquals(AppTheme.BLUE, persistedTheme)
        val key = stringPreferencesKey("app_theme")
        val persisted = PlaybackPreferencesDataStore.get(context, prefsName).data
        val savedTheme = withTimeoutOrNull(5_000) {
            while (persisted.first()[key] != AppTheme.BLUE.storageValue) delay(10)
            persisted.first()[key]
        }
        assertEquals(AppTheme.BLUE.storageValue, savedTheme)
        assertEquals(AppTheme.CLASSIC, AppTheme.fromStorageValue("unknown"))
    }

    @Test
    fun twoStoresSharingFile_seeEachOthersWrites() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "playback-store-shared-${System.nanoTime()}"
        val first = PlaybackPreferencesStore(context, prefsName)
        first.awaitInitialRead()
        first.writeDefaultQuality(PlaybackQualityPreference.Q720)
        assertEquals(PlaybackQualityPreference.Q720, first.readDefaultQuality())
        val second = PlaybackPreferencesStore(context, prefsName)
        assertEquals(PlaybackQualityPreference.Q720, second.readDefaultQuality())
    }

    @Test
    fun askAfterReturnModePersistsWithItsOwnStorageValue() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "playback-store-watched-mode"
        val store = PlaybackPreferencesStore(context, prefsName)
        runBlocking {
            store.awaitInitialRead()
        }
        runBlocking {
            store.writeWatchedMarkingMode(WatchedMarkingMode.fromStorageValue("ask_after_return"))
        }
        // Удалённый режим «Спросить после возврата» мигрирует на AUTO.
        assertEquals(
            "auto",
            PlaybackPreferencesStore(context, prefsName).readWatchedMarkingMode().storageValue,
        )
    }

    @Test
    fun firstReadMigratesValuesAndRemovesLegacyEntries() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "playback-store-migration"
        val legacy = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
        legacy.edit()
            .putString("default_quality", PlaybackQualityPreference.Q720.storageValue)
            .putBoolean("home_movies_enabled", false)
            .putLong("android_tv_channel_id", 42L)
            .putString("torrserve_login", "legacy-user")
            .putString("torrserve_password", "legacy-password")
            .putString("release_filter_${HomeFeedMode.AllNew.storageValue}", "invalid-filter")
            .commit()

        val store = PlaybackPreferencesStore(context, prefsName, testKeystoreCipher())

        runBlocking {
            store.awaitInitialRead()
        }
        assertEquals(PlaybackQualityPreference.Q720, store.readDefaultQuality())
        assertEquals(false, store.readHomeMoviesEnabled())
        assertEquals(42L, store.readAndroidTvChannelId())
        assertEquals("legacy-user", store.readTorrServeLogin())
        assertEquals("legacy-password", store.readTorrServePassword())
        assertEquals(ReleaseWatchFilter.All, store.readReleaseFilter(HomeFeedMode.AllNew))
        assertEquals(emptySet<String>(), legacy.all.keys)
    }

    @Test
    fun writesAndResetsPersistTogetherInDataStore() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "playback-store-transaction"
        val store = PlaybackPreferencesStore(context, prefsName, testKeystoreCipher())
        runBlocking {
            store.awaitInitialRead()
        }
        val persisted = PlaybackPreferencesDataStore.get(context, prefsName).data
        // Read a fresh snapshot each time. An observer can miss a write between
        // DataStore's initial read and its subscription to further updates.
        val snapshots = flow {
            while (true) {
                emit(persisted.first())
                delay(10)
            }
        }
        val endpoint = stringPreferencesKey("torrserve_base_url")
        val login = stringPreferencesKey("torrserve_login")
        val password = stringPreferencesKey("torrserve_password")
        val quality = stringPreferencesKey("default_quality")

        runBlocking {
            store.writeTorrServeBaseUrl("http://example.test:8090", "user", "password")
        }
        runBlocking {
            store.writeDefaultQuality(PlaybackQualityPreference.Q720)
        }
        val saved = withTimeoutOrNull(5_000) {
            snapshots.first { it[quality] == PlaybackQualityPreference.Q720.storageValue }
        } ?: error("DataStore did not persist TorrServe settings and playback quality")
        assertEquals("http://example.test:8090", saved[endpoint])
        assertEquals("user", saved[login])
        assertNull(saved[password])
        assertEquals("password", store.readTorrServePassword())
        assertEquals(
            okhttp3.Credentials.basic("user", "password"),
            store.readMatrixAuthorization("http://example.test:8090"),
        )
        assertNull(store.readMatrixAuthorization("https://other.example"))
        assertEquals(
            "password",
            testKeystoreCipher().decrypt(
                checkNotNull(saved[ENCRYPTED_TORRSERVE_PASSWORD]),
            ).decodeToString(),
        )

        runBlocking {
            store.resetTorrServeBaseUrl()
        }
        val reset = withTimeoutOrNull(5_000) {
            snapshots.first { it[endpoint] == null }
        } ?: error("DataStore did not persist the TorrServe reset")
        assertNull(reset[login])
        assertNull(reset[ENCRYPTED_TORRSERVE_PASSWORD])
        assertEquals(PlaybackQualityPreference.Q720.storageValue, reset[quality])
    }

    @Test
    fun writeTorrServeBaseUrl_encryptionFailure_returnsFalseAndDoesNotWriteAddress() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "playback-store-torrserve-encrypt-failure-${System.nanoTime()}"
        val failingCipher = com.kraat.lostfilmnewtv.data.security.KeystoreCipher(
            key = { error("no key") },
            deleteKey = {},
        )
        val store = PlaybackPreferencesStore(context, prefsName, failingCipher)
        store.awaitInitialRead()

        val saved = store.writeTorrServeBaseUrl("http://example.test:8090", "user", "secret")

        assertEquals(false, saved)
        assertEquals(DEFAULT_TORRSERVE_BASE_URL, store.readTorrServeBaseUrl())
        assertEquals("", store.readTorrServeLogin())
    }

    @Test
    fun siloServerBaseUrl_defaultsEmptyAndPersistsAndClears() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "playback-store-silo-${System.nanoTime()}"
        val store = PlaybackPreferencesStore(context, prefsName)
        store.awaitInitialRead()

        assertEquals("", store.readSiloServerBaseUrl())

        store.writeSiloServerBaseUrl("http://192.168.2.244:8091")
        assertEquals("http://192.168.2.244:8091", store.readSiloServerBaseUrl())

        assertEquals("http://192.168.2.244:8091", store.readTorrServeBaseUrl())
        store.writeTorrServeBaseUrl("http://127.0.0.1:17777")
        assertEquals("http://127.0.0.1:17777", store.readTorrServeBaseUrl())
        store.resetTorrServeBaseUrl()
        assertEquals("http://127.0.0.1:8090", store.readTorrServeBaseUrl())
        assertEquals("", store.readSiloServerBaseUrl())
    }

    @Test
    fun readDefaultQuality_returns1080_whenNothingWasSaved() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "playback-store-default"
        context.deleteSharedPreferences(prefsName)
        val store = PlaybackPreferencesStore(context, prefsName = prefsName)
        runBlocking {
            store.awaitInitialRead()
        }
        assertEquals(PlaybackQualityPreference.Q1080, store.readDefaultQuality())
    }

    @Test
    fun writeDefaultQuality_persistsSelectedValue() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "playback-store-write"
        context.deleteSharedPreferences(prefsName)
        val store = PlaybackPreferencesStore(context, prefsName = prefsName)
        runBlocking {
            store.awaitInitialRead()
        }
        runBlocking {
            store.writeDefaultQuality(PlaybackQualityPreference.Q720)
        }
        assertEquals(PlaybackQualityPreference.Q720, store.readDefaultQuality())
    }

    @Test
    fun readUpdateCheckMode_returnsQuietCheck_whenNothingWasSaved() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "playback-store-update-default"
        context.deleteSharedPreferences(prefsName)
        val store = PlaybackPreferencesStore(context, prefsName = prefsName)
        runBlocking {
            store.awaitInitialRead()
        }
        assertEquals(UpdateCheckMode.QUIET_CHECK, store.readUpdateCheckMode())
    }

    @Test
    fun writeUpdateCheckMode_persistsQuietCheck() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "playback-store-update-write"
        context.deleteSharedPreferences(prefsName)
        val store = PlaybackPreferencesStore(context, prefsName = prefsName)
        runBlocking {
            store.awaitInitialRead()
        }
        runBlocking {
            store.writeUpdateCheckMode(UpdateCheckMode.QUIET_CHECK)
        }
        assertEquals(UpdateCheckMode.QUIET_CHECK, store.readUpdateCheckMode())
    }

    @Test
    fun writeDefaultQualityAndUpdateCheckMode_persistTogetherInSamePrefsFile() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "playback-store-combined"
        context.deleteSharedPreferences(prefsName)

        val store = PlaybackPreferencesStore(context, prefsName = prefsName)

        runBlocking {
            store.awaitInitialRead()
        }
        runBlocking {
            store.writeDefaultQuality(PlaybackQualityPreference.Q720)
        }
        runBlocking {
            store.writeUpdateCheckMode(UpdateCheckMode.QUIET_CHECK)
        }
        val recreatedStore = PlaybackPreferencesStore(context, prefsName = prefsName)

        assertEquals(PlaybackQualityPreference.Q720, recreatedStore.readDefaultQuality())
        assertEquals(UpdateCheckMode.QUIET_CHECK, recreatedStore.readUpdateCheckMode())
    }

    @Test
    fun readAndroidTvChannelMode_returnsAllNew_whenNothingWasSaved() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "playback-store-tv-channel-default"
        context.deleteSharedPreferences(prefsName)
        val store = PlaybackPreferencesStore(context, prefsName = prefsName)
        runBlocking {
            store.awaitInitialRead()
        }
        assertEquals(AndroidTvChannelMode.ALL_NEW, store.readAndroidTvChannelMode())
    }

    @Test
    fun readAndroidTvChannelId_returnsNull_whenNothingWasSaved() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "playback-store-tv-channel-id-default"
        context.deleteSharedPreferences(prefsName)
        val store = PlaybackPreferencesStore(context, prefsName = prefsName)
        runBlocking {
            store.awaitInitialRead()
        }
        assertNull(store.readAndroidTvChannelId())
    }

    @Test
    fun writeAndroidTvChannelModeAndChannelId_persistTogether() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "playback-store-tv-channel-write"
        context.deleteSharedPreferences(prefsName)
        val store = PlaybackPreferencesStore(context, prefsName = prefsName)
        runBlocking {
            store.awaitInitialRead()
        }
        runBlocking {
            store.writeAndroidTvChannelMode(AndroidTvChannelMode.UNWATCHED)
        }
        runBlocking {
            store.writeAndroidTvChannelId(42L)
        }
        val recreatedStore = PlaybackPreferencesStore(context, prefsName = prefsName)

        assertEquals(AndroidTvChannelMode.UNWATCHED, recreatedStore.readAndroidTvChannelMode())
        assertEquals(42L, recreatedStore.readAndroidTvChannelId())
    }

    @Test
    fun clearAndroidTvChannelId_removesOnlyStoredChannelId() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "playback-store-tv-channel-clear"
        context.deleteSharedPreferences(prefsName)
        val store = PlaybackPreferencesStore(context, prefsName = prefsName)
        runBlocking {
            store.awaitInitialRead()
        }
        runBlocking {
            store.writeAndroidTvChannelMode(AndroidTvChannelMode.DISABLED)
        }
        runBlocking {
            store.writeAndroidTvChannelId(99L)
        }
        runBlocking {
            store.clearAndroidTvChannelId()
        }
        assertEquals(AndroidTvChannelMode.DISABLED, store.readAndroidTvChannelMode())
        assertNull(store.readAndroidTvChannelId())
    }

    @Test
    fun readAndroidTvFavoritesChannelId_returnsNull_whenNothingWasSaved() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "playback-store-tv-favorites-channel-id-default"
        context.deleteSharedPreferences(prefsName)
        val store = PlaybackPreferencesStore(context, prefsName = prefsName)
        runBlocking {
            store.awaitInitialRead()
        }
        assertNull(store.readAndroidTvFavoritesChannelId())
    }

    @Test
    fun writeAndClearAndroidTvFavoritesChannelId_persistIndependently() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "playback-store-tv-favorites-channel-id-write"
        context.deleteSharedPreferences(prefsName)
        val store = PlaybackPreferencesStore(context, prefsName = prefsName)
        runBlocking {
            store.awaitInitialRead()
        }
        runBlocking {
            store.writeAndroidTvChannelId(42L)
        }
        runBlocking {
            store.writeAndroidTvFavoritesChannelId(77L)
        }
        assertEquals(42L, store.readAndroidTvChannelId())
        assertEquals(77L, store.readAndroidTvFavoritesChannelId())

        runBlocking {
            store.clearAndroidTvFavoritesChannelId()
        }
        assertEquals(42L, store.readAndroidTvChannelId())
        assertNull(store.readAndroidTvFavoritesChannelId())
    }

    @Test
    fun readHomeFavoritesRailEnabled_returnsTrue_whenNothingWasSaved() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "playback-store-home-favorites-default"
        context.deleteSharedPreferences(prefsName)
        val store = PlaybackPreferencesStore(context, prefsName = prefsName)
        runBlocking {
            store.awaitInitialRead()
        }
        assertEquals(true, store.readHomeFavoritesRailEnabled())
    }

    @Test
    fun writeHomeFavoritesRailEnabled_persistsSelectedValue() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "playback-store-home-favorites-write"
        context.deleteSharedPreferences(prefsName)
        val store = PlaybackPreferencesStore(context, prefsName = prefsName)
        runBlocking {
            store.awaitInitialRead()
        }
        runBlocking {
            store.writeHomeFavoritesRailEnabled(true)
        }
        assertEquals(true, store.readHomeFavoritesRailEnabled())
    }

    @Test
    fun homeModeVisibilityPreferences_defaultToVisible_andPersistSelectedValues() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "playback-store-home-mode-visibility"
        context.deleteSharedPreferences(prefsName)
        val store = PlaybackPreferencesStore(context, prefsName = prefsName)
        runBlocking {
            store.awaitInitialRead()
        }
        assertEquals(true, store.readHomeMoviesEnabled())
        assertEquals(true, store.readHomeScheduleEnabled())
        runBlocking { store.writeHomeScheduleEnabled(false).getOrThrow() }
        assertEquals(false, store.readHomeScheduleEnabled())
        assertEquals(true, store.readHomeHistoryEnabled())
        runBlocking { store.writeHomeHistoryEnabled(false).getOrThrow() }
        assertEquals(false, store.readHomeHistoryEnabled())
        assertEquals(true, store.readHomeFiltersEnabled())
        runBlocking { store.writeHomeFiltersEnabled(false).getOrThrow() }
        assertEquals(false, store.readHomeFiltersEnabled())

        assertEquals(true, store.readHomeSeriesEnabled())

        runBlocking {
            store.writeHomeMoviesEnabled(false)
        }
        runBlocking {
            store.writeHomeSeriesEnabled(false)
        }
        assertEquals(false, store.readHomeMoviesEnabled())
        assertEquals(false, store.readHomeSeriesEnabled())
    }

    @Test
    fun readHomeSelectedFeedMode_returnsAllNew_whenNothingWasSaved() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "playback-store-home-feed-mode-default"
        context.deleteSharedPreferences(prefsName)
        val store = PlaybackPreferencesStore(context, prefsName = prefsName)
        runBlocking {
            store.awaitInitialRead()
        }
        assertEquals(HomeFeedMode.AllNew, store.readHomeSelectedFeedMode())
    }

    @Test
    fun writeHomeSelectedFeedMode_persistsFavorites() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "playback-store-home-feed-mode-write"
        context.deleteSharedPreferences(prefsName)
        val store = PlaybackPreferencesStore(context, prefsName = prefsName)
        runBlocking {
            store.awaitInitialRead()
        }
        runBlocking {
            store.writeHomeSelectedFeedMode(HomeFeedMode.Favorites)
        }
        assertEquals(HomeFeedMode.Favorites, store.readHomeSelectedFeedMode())
    }

    @Test
    fun readHomeSelectedFeedMode_fallsBackToAllNew_whenStoredValueIsUnknown() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "playback-store-home-feed-mode-unknown"
        context.deleteSharedPreferences(prefsName)
        context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
            .edit()
            .putString("home_selected_feed_mode", "unexpected")
            .apply()
        val store = PlaybackPreferencesStore(context, prefsName = prefsName)
        runBlocking {
            store.awaitInitialRead()
        }
        assertEquals(HomeFeedMode.AllNew, store.readHomeSelectedFeedMode())
    }

    @Test
    fun readHomeSelectedFeedMode_fallsBackToAllNew_whenStoredValueIsRemovedFavoriteSeries() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "playback-store-home-feed-mode-removed"
        context.deleteSharedPreferences(prefsName)
        context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
            .edit()
            .putString("home_selected_feed_mode", "favorite_series")
            .apply()
        val store = PlaybackPreferencesStore(context, prefsName = prefsName)
        runBlocking {
            store.awaitInitialRead()
        }
        assertEquals(HomeFeedMode.AllNew, store.readHomeSelectedFeedMode())
    }
}
