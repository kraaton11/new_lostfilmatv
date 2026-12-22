package com.kraat.lostfilmnewtv.di

import android.content.Context
import androidx.room.Room
import com.kraat.lostfilmnewtv.data.db.ALL_MIGRATIONS
import com.kraat.lostfilmnewtv.data.db.LostFilmDatabase
import com.kraat.lostfilmnewtv.data.db.ProgressDao
import com.kraat.lostfilmnewtv.data.db.ProgressDatabase
import com.kraat.lostfilmnewtv.data.db.ReleaseDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun progressDao(@ApplicationContext context: Context): ProgressDao =
        Room.databaseBuilder(context, ProgressDatabase::class.java, "playback-progress.db")
            .build().progress()

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): LostFilmDatabase =
        Room.databaseBuilder(
            context,
            LostFilmDatabase::class.java,
            "lostfilm-new-tv.db",
        ).addMigrations(*ALL_MIGRATIONS)
            .fallbackToDestructiveMigrationFrom(true, *(1..20).toList().toIntArray())
            .build()

    @Provides
    fun provideReleaseDao(database: LostFilmDatabase): ReleaseDao = database.releaseDao()
}
