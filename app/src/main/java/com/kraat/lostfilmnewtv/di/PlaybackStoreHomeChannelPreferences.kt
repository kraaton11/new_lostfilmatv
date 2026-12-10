package com.kraat.lostfilmnewtv.di

import com.kraat.lostfilmnewtv.playback.PlaybackPreferencesStore
import com.kraat.lostfilmnewtv.tvchannel.HomeChannelPreferences

internal class PlaybackStoreHomeChannelPreferences(private val store: PlaybackPreferencesStore) :
    HomeChannelPreferences {
    override suspend fun readMode() = store.readAndroidTvChannelMode()
    override suspend fun readChannelId() = store.readAndroidTvChannelId()
    override suspend fun writeChannelId(channelId: Long) {
        store.writeAndroidTvChannelId(channelId)
    }
    override suspend fun clearChannelId() {
        store.clearAndroidTvChannelId()
    }
    override suspend fun readFavoriteChannelId() = store.readAndroidTvFavoritesChannelId()
    override suspend fun writeFavoriteChannelId(channelId: Long) {
        store.writeAndroidTvFavoritesChannelId(channelId)
    }
    override suspend fun clearFavoriteChannelId() {
        store.clearAndroidTvFavoritesChannelId()
    }
}
