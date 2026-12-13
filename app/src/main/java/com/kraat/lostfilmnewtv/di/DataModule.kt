package com.kraat.lostfilmnewtv.di

import android.content.Context
import com.kraat.lostfilmnewtv.AppStrings
import com.kraat.lostfilmnewtv.data.auth.AuthRepository
import com.kraat.lostfilmnewtv.data.auth.AuthRepositoryContract
import com.kraat.lostfilmnewtv.data.auth.EncryptedSessionStore
import com.kraat.lostfilmnewtv.data.db.ReleaseDao
import com.kraat.lostfilmnewtv.data.mirror.LostFilmBaseUrl
import com.kraat.lostfilmnewtv.data.network.LostFilmHttpClient
import com.kraat.lostfilmnewtv.data.network.LostFilmLoginClient
import com.kraat.lostfilmnewtv.data.network.LostFilmSessionVerifier
import com.kraat.lostfilmnewtv.data.network.accountOrigins
import com.kraat.lostfilmnewtv.data.parser.LostFilmDetailsParser
import com.kraat.lostfilmnewtv.data.parser.LostFilmListParser
import com.kraat.lostfilmnewtv.data.parser.LostFilmScheduleParser
import com.kraat.lostfilmnewtv.data.parser.LostFilmSearchParser
import com.kraat.lostfilmnewtv.data.parser.LostFilmSeasonEpisodesParser
import com.kraat.lostfilmnewtv.data.repository.FavoritesRepository
import com.kraat.lostfilmnewtv.data.repository.FavoritesRepositoryImpl
import com.kraat.lostfilmnewtv.data.repository.LostFilmRepository
import com.kraat.lostfilmnewtv.data.repository.LostFilmRepositoryImpl
import dagger.Lazy
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import okhttp3.OkHttpClient

@Module
@InstallIn(SingletonComponent::class)
object DataModule {

    @Provides
    @Singleton
    fun provideAuthRepository(
        strings: AppStrings,
        sessionStore: EncryptedSessionStore,
        sessionVerifier: LostFilmSessionVerifier,
        loginClient: LostFilmLoginClient,
        favoritesRepository: FavoritesRepository,
    ): AuthRepositoryContract = AuthRepository(
        strings = strings,
        sessionStore = sessionStore,
        sessionVerifier = sessionVerifier,
        loginClient = loginClient,
        favoritesRepository = favoritesRepository,
    )

    @Provides
    @Singleton
    fun provideLostFilmSessionVerifier(
        okHttpClient: OkHttpClient,
        mirror: LostFilmBaseUrl,
    ): LostFilmSessionVerifier = LostFilmSessionVerifier(
        okHttpClient,
        baseUrl = mirror::get,
        allowedOrigins = { accountOrigins(mirror) },
    )

    @Provides
    @Singleton
    fun provideFavoritesRepository(
        @ApplicationContext context: Context,
        @AuthenticatedHttpClient httpClient: LostFilmHttpClient,
        releaseDao: ReleaseDao,
        sessionStore: EncryptedSessionStore,
        mirror: LostFilmBaseUrl,
    ): FavoritesRepository = FavoritesRepositoryImpl(
        strings = AppStrings(context),
        httpClient = httpClient,
        mirror = mirror,
        releaseDao = releaseDao,
        cachePreferences = context.getSharedPreferences(
            "lostfilm_favorite_cache",
            Context.MODE_PRIVATE,
        ),
        hasAuthenticatedSession = {
            val session = sessionStore.read()
            session != null && !sessionStore.isExpired()
        },
    )

    @Provides
    @Singleton
    fun provideLostFilmRepository(
        strings: AppStrings,
        @AuthenticatedHttpClient httpClient: LostFilmHttpClient,
        @AnonymousHttpClient anonymousHttpClient: LostFilmHttpClient,
        releaseDao: ReleaseDao,
        favoritesRepository: Lazy<FavoritesRepository>,
        sessionStore: EncryptedSessionStore,
        mirror: LostFilmBaseUrl,
    ): LostFilmRepository = LostFilmRepositoryImpl(
        strings = strings,
        httpClient = httpClient,
        mirror = mirror,
        anonymousHttpClient = anonymousHttpClient,
        releaseDao = releaseDao,
        listParser = LostFilmListParser(mirror::get),
        detailsParser = LostFilmDetailsParser(mirror::get),
        seasonEpisodesParser = LostFilmSeasonEpisodesParser(mirror::get),
        searchParser = LostFilmSearchParser(mirror::get),
        scheduleParser = LostFilmScheduleParser(mirror::get),
        favoritesRepository = favoritesRepository,
        hasAuthenticatedSession = {
            val session = sessionStore.read()
            session != null && !sessionStore.isExpired()
        },
    )
}
