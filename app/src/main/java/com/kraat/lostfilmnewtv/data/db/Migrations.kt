package com.kraat.lostfilmnewtv.data.db

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Разводит TMDB- и Кинопоиск-id по разным колонкам.
 *
 * Фолбэк на Кинопоиск писал свой filmId в `tmdbId`, из-за чего описание
 * запрашивалось у TMDB с чужим идентификатором и уходило в 404 на 7 дней.
 * Существующие строки считаем TMDB, а маппинги Кинопоиска удаляем: их постер
 * уже лежит в release_summaries, а следующая попытка найдёт настоящий матч
 * (например, 615 вместо 79920 у Futurama — 79920 принадлежит чужому сериалу).
 */
val MIGRATION_21_22 = object : Migration(21, 22) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "ALTER TABLE `tmdb_poster_mappings` ADD COLUMN `source` TEXT NOT NULL DEFAULT 'TMDB'",
        )
        db.execSQL("DELETE FROM `tmdb_poster_mappings` WHERE `posterUrl` LIKE '%kp.yandex%'")
    }
}

val MIGRATION_22_23 = object : Migration(22, 23) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("DROP TABLE IF EXISTS `tmdb_poster_mappings`")
    }
}

/** Миграция 23→24: удаление устаревших полей TMDB. */
val MIGRATION_23_24 = object : Migration(23, 24) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE `new_release_summaries` (
                `detailsUrl` TEXT NOT NULL,
                `kind` TEXT NOT NULL,
                `titleRu` TEXT NOT NULL,
                `episodeTitleRu` TEXT,
                `seasonNumber` INTEGER,
                `episodeNumber` INTEGER,
                `releaseDateRu` TEXT NOT NULL,
                `posterUrl` TEXT NOT NULL,
                `pageNumber` INTEGER NOT NULL,
                `positionInPage` INTEGER NOT NULL,
                `fetchedAt` INTEGER NOT NULL,
                `isWatched` INTEGER NOT NULL,
                `backdropUrl` TEXT,
                `episodeOverviewRu` TEXT,
                `episodeOverviewSource` TEXT,
                `originalReleaseYear` INTEGER,
                PRIMARY KEY(`detailsUrl`)
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            INSERT INTO `new_release_summaries` (
                `detailsUrl`, `kind`, `titleRu`, `episodeTitleRu`,
                `seasonNumber`, `episodeNumber`, `releaseDateRu`, `posterUrl`,
                `pageNumber`, `positionInPage`, `fetchedAt`, `isWatched`,
                `backdropUrl`, `episodeOverviewRu`, `episodeOverviewSource`, `originalReleaseYear`
            )
            SELECT
                `detailsUrl`, `kind`, `titleRu`, `episodeTitleRu`,
                `seasonNumber`, `episodeNumber`, `releaseDateRu`, `posterUrl`,
                `pageNumber`, `positionInPage`, `fetchedAt`, `isWatched`,
                `backdropUrl`, `episodeOverviewRu`, `episodeOverviewSource`, `originalReleaseYear`
            FROM `release_summaries`
            """.trimIndent(),
        )
        db.execSQL("DROP TABLE `release_summaries`")
        db.execSQL("ALTER TABLE `new_release_summaries` RENAME TO `release_summaries`")

        db.execSQL(
            """
            CREATE TABLE `new_release_details` (
                `detailsUrl` TEXT NOT NULL,
                `kind` TEXT NOT NULL,
                `titleRu` TEXT NOT NULL,
                `seasonNumber` INTEGER,
                `episodeNumber` INTEGER,
                `releaseDateRu` TEXT NOT NULL,
                `posterUrl` TEXT NOT NULL,
                `backdropUrl` TEXT,
                `fetchedAt` INTEGER NOT NULL,
                `playEpisodeId` TEXT,
                `torrentLinksJson` TEXT,
                `seriesStatusRu` TEXT,
                `favoriteTargetId` INTEGER,
                `favoriteTargetKind` TEXT,
                `isFavorite` INTEGER,
                `episodeOverviewRu` TEXT,
                `episodeOverviewSource` TEXT,
                `originalReleaseYear` INTEGER,
                PRIMARY KEY(`detailsUrl`)
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            INSERT INTO `new_release_details` (
                `detailsUrl`, `kind`, `titleRu`, `seasonNumber`,
                `episodeNumber`, `releaseDateRu`, `posterUrl`, `backdropUrl`,
                `fetchedAt`, `playEpisodeId`, `torrentLinksJson`, `seriesStatusRu`,
                `favoriteTargetId`, `favoriteTargetKind`, `isFavorite`, `episodeOverviewRu`,
                `episodeOverviewSource`, `originalReleaseYear`
            )
            SELECT
                `detailsUrl`, `kind`, `titleRu`, `seasonNumber`,
                `episodeNumber`, `releaseDateRu`, `posterUrl`, `backdropUrl`,
                `fetchedAt`, `playEpisodeId`, `torrentLinksJson`, `seriesStatusRu`,
                `favoriteTargetId`, `favoriteTargetKind`, `isFavorite`, `episodeOverviewRu`,
                `episodeOverviewSource`, `originalReleaseYear`
            FROM `release_details`
            """.trimIndent(),
        )
        db.execSQL("DROP TABLE `release_details`")
        db.execSQL("ALTER TABLE `new_release_details` RENAME TO `release_details`")

        db.execSQL(
            """
            CREATE TABLE `new_favorite_release_cache` (
                `detailsUrl` TEXT NOT NULL,
                `kind` TEXT NOT NULL,
                `titleRu` TEXT NOT NULL,
                `episodeTitleRu` TEXT,
                `seasonNumber` INTEGER,
                `episodeNumber` INTEGER,
                `releaseDateRu` TEXT NOT NULL,
                `posterUrl` TEXT NOT NULL,
                `backdropUrl` TEXT,
                `positionInList` INTEGER NOT NULL,
                `fetchedAt` INTEGER NOT NULL,
                `isWatched` INTEGER NOT NULL,
                `episodeOverviewRu` TEXT,
                `episodeOverviewSource` TEXT,
                PRIMARY KEY(`detailsUrl`)
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            INSERT INTO `new_favorite_release_cache` (
                `detailsUrl`, `kind`, `titleRu`, `episodeTitleRu`,
                `seasonNumber`, `episodeNumber`, `releaseDateRu`, `posterUrl`,
                `backdropUrl`, `positionInList`, `fetchedAt`, `isWatched`,
                `episodeOverviewRu`, `episodeOverviewSource`
            )
            SELECT
                `detailsUrl`, `kind`, `titleRu`, `episodeTitleRu`,
                `seasonNumber`, `episodeNumber`, `releaseDateRu`, `posterUrl`,
                `backdropUrl`, `positionInList`, `fetchedAt`, `isWatched`,
                `episodeOverviewRu`, `episodeOverviewSource`
            FROM `favorite_release_cache`
            """.trimIndent(),
        )
        db.execSQL("DROP TABLE `favorite_release_cache`")
        db.execSQL("ALTER TABLE `new_favorite_release_cache` RENAME TO `favorite_release_cache`")

        db.execSQL(
            """
            CREATE INDEX IF NOT EXISTS `index_release_summaries_pageNumber_positionInPage`
            ON `release_summaries` (`pageNumber`, `positionInPage`)
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE INDEX IF NOT EXISTS `index_release_summaries_isWatched_pageNumber_positionInPage`
            ON `release_summaries` (`isWatched`, `pageNumber`, `positionInPage`)
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE INDEX IF NOT EXISTS `index_release_summaries_fetchedAt`
            ON `release_summaries` (`fetchedAt`)
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE INDEX IF NOT EXISTS `index_release_details_fetchedAt`
            ON `release_details` (`fetchedAt`)
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE INDEX IF NOT EXISTS `index_favorite_release_cache_fetchedAt`
            ON `favorite_release_cache` (`fetchedAt`)
            """.trimIndent(),
        )
    }
}

/** Миграции с сохранением кеша для версий 21–23. */
val ALL_MIGRATIONS = arrayOf(
    MIGRATION_21_22,
    MIGRATION_22_23,
    MIGRATION_23_24,
)
