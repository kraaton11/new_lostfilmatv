package com.kraat.lostfilmnewtv.tvchannel

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class HomeChannelSyncManager(
    private val programSource: HomeChannelProgramSource,
    private val preferences: HomeChannelPreferences,
    private val publisher: HomeChannelPublisher,
    private val programLimit: Int = DEFAULT_PROGRAM_LIMIT,
    private val logger: ChannelLogger = AndroidChannelLogger(),
    private val onSyncFailure: (Throwable) -> Unit = {},
) {
    private val syncMutex = Mutex()

    suspend fun syncNow() = sync(resetPrograms = false)

    suspend fun syncAfterSessionChange() = sync(resetPrograms = true)

    private suspend fun sync(resetPrograms: Boolean) {
        syncMutex.withLock {
            logger.d(TAG, "syncNow() started")
            try {
                when (val mode = preferences.readMode()) {
                    AndroidTvChannelMode.DISABLED -> {
                        logger.d(TAG, "Channels disabled, deleting stored channels")
                        deleteChannelIfPresent(preferences.readChannelId())
                        deleteChannelIfPresent(preferences.readFavoriteChannelId())
                        preferences.clearChannelId()
                        preferences.clearFavoriteChannelId()
                        logger.d(TAG, "Stored channels deleted successfully")
                    }

                    AndroidTvChannelMode.ALL_NEW,
                    AndroidTvChannelMode.UNWATCHED,
                    -> {
                        // Remove the previous account's rows before movie and favorite lookups
                        // that may time out offline. Keep channel IDs and launcher preferences.
                        if (resetPrograms) {
                            preferences.readFavoriteChannelId()?.let { id ->
                                publisher.reconcileFavorites(id, emptyList())
                            }
                            preferences.readChannelId()?.let { id ->
                                publisher.reconcile(mode, id, emptyList())
                            }
                        }
                        syncPrimaryChannel(mode)
                        syncFavoriteChannel()
                    }
                }
                logger.d(TAG, "syncNow() completed successfully")
            } catch (error: CancellationException) {
                // Отмена не должна выглядеть ошибкой канала и обязана дойти до
                // вызывающего: иначе отменённая синхронизация продолжит работу.
                throw error
            } catch (error: Exception) {
                logger.e(TAG, "Channel sync failed", error)
                onSyncFailure(error)
            }
        }
    }

    private companion object {
        const val DEFAULT_PROGRAM_LIMIT = 30
        const val TAG = "HomeChannelSyncManager"
    }

    private suspend fun syncPrimaryChannel(mode: AndroidTvChannelMode) {
        val existingChannelId = preferences.readChannelId()
        logger.d(
            TAG,
            "Syncing primary channel in mode: $mode, existingChannelId: $existingChannelId",
        )

        val programs = programSource.loadPrograms(mode, programLimit)
        logger.d(TAG, "Loaded ${programs.size} programs for primary channel")

        if (programs.isEmpty()) {
            logger.w(TAG, "No programs loaded for primary channel, channel will be empty!")
        }

        val result = publisher.reconcile(
            mode = mode,
            existingChannelId = existingChannelId,
            programs = programs,
        )
        preferences.writeChannelId(result.channelId)
        logger.d(TAG, "Primary channel synced successfully, channelId: ${result.channelId}")
    }

    private suspend fun syncFavoriteChannel() {
        val existingChannelId = preferences.readFavoriteChannelId()
        logger.d(TAG, "Syncing favorites channel, existingChannelId: $existingChannelId")

        val programs = programSource.loadFavoritePrograms(programLimit)
        logger.d(TAG, "Loaded ${programs.size} programs for favorites channel")

        if (programs.isEmpty()) {
            logger.d(TAG, "Favorites channel has no content, deleting stale channel if needed")
            deleteChannelIfPresent(existingChannelId)
            preferences.clearFavoriteChannelId()
            return
        }

        val result = publisher.reconcileFavorites(
            existingChannelId = existingChannelId,
            programs = programs,
        )
        preferences.writeFavoriteChannelId(result.channelId)
        logger.d(TAG, "Favorites channel synced successfully, channelId: ${result.channelId}")
    }

    private suspend fun deleteChannelIfPresent(channelId: Long?) {
        channelId?.let { publisher.deleteChannel(it) }
    }
}

interface HomeChannelPreferences {
    suspend fun readMode(): AndroidTvChannelMode

    suspend fun readChannelId(): Long?

    suspend fun writeChannelId(channelId: Long)

    suspend fun clearChannelId()

    suspend fun readFavoriteChannelId(): Long? = null

    suspend fun writeFavoriteChannelId(channelId: Long) = Unit

    suspend fun clearFavoriteChannelId() = Unit
}
