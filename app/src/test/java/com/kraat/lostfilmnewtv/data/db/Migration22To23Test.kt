package com.kraat.lostfilmnewtv.data.db

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Миграция 22→23 только удаляет таблицу `tmdb_poster_mappings`
 * (её функциональность убрана вместе с TMDB-интеграцией).
 * Все остальные таблицы и данные обязаны остаться нетронутыми.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class Migration22To23Test {

    @Test
    fun migrate_dropsTmdbPosterMappingsTable() {
        migrated { db ->
            db.query(
                "SELECT name FROM sqlite_master WHERE type = 'table' AND name = 'tmdb_poster_mappings'",
            ).use { cursor ->
                assertFalse(
                    "Таблица tmdb_poster_mappings должна быть удалена",
                    cursor.moveToFirst(),
                )
            }
        }
    }

    @Test
    fun migrate_keepsOtherTablesAndTheirData() {
        migrated { db ->
            for (table in listOf(
                "release_summaries",
                "release_details",
                "page_cache_metadata",
                "favorite_release_cache",
                "favorite_release_cache_metadata",
            )) {
                db.query(
                    "SELECT name FROM sqlite_master WHERE type = 'table' AND name = '$table'",
                ).use { cursor ->
                    assertTrue("Таблица $table должна существовать", cursor.moveToFirst())
                }
            }
            assertEquals(
                "Episode",
                db.stringOf(
                    "SELECT titleRu FROM release_summaries WHERE detailsUrl = '/series/test/'",
                ),
            )
            assertEquals(
                "Episode overview",
                db.stringOf(
                    "SELECT episodeOverviewRu FROM release_details " +
                        "WHERE detailsUrl = '/series/test/'",
                ),
            )
            assertEquals(
                "Episode",
                db.stringOf(
                    "SELECT titleRu FROM favorite_release_cache WHERE detailsUrl = '/series/test/'",
                ),
            )
            assertEquals(
                "5",
                db.stringOf("SELECT itemCount FROM page_cache_metadata WHERE pageNumber = 1"),
            )
        }
    }

    @Test
    fun migrate_isIdempotentWhenTableAlreadyAbsent() {
        migrated { db ->
            // Повторное применение на уже мигрированной базе не должно падать:
            // DROP TABLE IF EXISTS в самой миграции.
            MIGRATION_22_23.migrate(db)
            db.query(
                "SELECT name FROM sqlite_master WHERE type = 'table' AND name = 'tmdb_poster_mappings'",
            ).use { cursor ->
                assertFalse(cursor.moveToFirst())
            }
        }
    }

    private fun migrated(block: (SupportSQLiteDatabase) -> Unit) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "migration-22-23-${System.nanoTime()}.db"
        context.deleteDatabase(dbName)
        val helper = androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory().create(
            androidx.sqlite.db.SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(
                    object : androidx.sqlite.db.SupportSQLiteOpenHelper.Callback(version = 22) {
                        override fun onCreate(db: SupportSQLiteDatabase) = Unit
                        override fun onUpgrade(
                            db: SupportSQLiteDatabase,
                            oldVersion: Int,
                            newVersion: Int,
                        ) = Unit
                    },
                )
                .build(),
        )
        val supportDb = helper.writableDatabase
        createSchema22Raw(supportDb)
        seedSupport(supportDb)
        MIGRATION_22_23.migrate(supportDb)
        block(supportDb)
        helper.close()
        context.deleteDatabase(dbName)
    }

    private fun createSchema22Raw(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE `release_summaries` (
                `detailsUrl` TEXT NOT NULL, `kind` TEXT NOT NULL, `titleRu` TEXT NOT NULL,
                `episodeTitleRu` TEXT, `seasonNumber` INTEGER, `episodeNumber` INTEGER,
                `releaseDateRu` TEXT NOT NULL, `posterUrl` TEXT NOT NULL,
                `pageNumber` INTEGER NOT NULL, `positionInPage` INTEGER NOT NULL,
                `fetchedAt` INTEGER NOT NULL, `isWatched` INTEGER NOT NULL,
                `backdropUrl` TEXT, `episodeOverviewRu` TEXT, `episodeOverviewSource` TEXT,
                `seriesOverviewRu` TEXT, `movieOverviewRu` TEXT, `tmdbRating` TEXT,
                `originalReleaseYear` INTEGER, PRIMARY KEY(`detailsUrl`)
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE `release_details` (
                `detailsUrl` TEXT NOT NULL, `kind` TEXT NOT NULL, `titleRu` TEXT NOT NULL,
                `seasonNumber` INTEGER, `episodeNumber` INTEGER, `releaseDateRu` TEXT NOT NULL,
                `posterUrl` TEXT NOT NULL, `backdropUrl` TEXT, `fetchedAt` INTEGER NOT NULL,
                `playEpisodeId` TEXT, `torrentLinksJson` TEXT, `seriesStatusRu` TEXT,
                `favoriteTargetId` INTEGER, `favoriteTargetKind` TEXT, `isFavorite` INTEGER,
                `episodeOverviewRu` TEXT, `episodeOverviewSource` TEXT, `movieOverviewRu` TEXT,
                `tmdbRating` TEXT, `originalReleaseYear` INTEGER, PRIMARY KEY(`detailsUrl`)
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE `page_cache_metadata` (
                `pageNumber` INTEGER NOT NULL, `fetchedAt` INTEGER NOT NULL,
                `itemCount` INTEGER NOT NULL, `hasNextPage` INTEGER NOT NULL,
                PRIMARY KEY(`pageNumber`)
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE `favorite_release_cache` (
                `detailsUrl` TEXT NOT NULL, `kind` TEXT NOT NULL, `titleRu` TEXT NOT NULL,
                `episodeTitleRu` TEXT, `seasonNumber` INTEGER, `episodeNumber` INTEGER,
                `releaseDateRu` TEXT NOT NULL, `posterUrl` TEXT NOT NULL, `backdropUrl` TEXT,
                `positionInList` INTEGER NOT NULL, `fetchedAt` INTEGER NOT NULL,
                `isWatched` INTEGER NOT NULL, `episodeOverviewRu` TEXT,
                `episodeOverviewSource` TEXT, `seriesOverviewRu` TEXT, `movieOverviewRu` TEXT,
                `tmdbRating` TEXT, PRIMARY KEY(`detailsUrl`)
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE `favorite_release_cache_metadata` (
                `id` INTEGER NOT NULL, `fetchedAt` INTEGER NOT NULL,
                `favoriteSeriesCount` INTEGER NOT NULL, `itemCount` INTEGER NOT NULL,
                PRIMARY KEY(`id`)
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE `tmdb_poster_mappings` (
                `detailsUrl` TEXT NOT NULL, `tmdbId` INTEGER NOT NULL, `tmdbType` TEXT NOT NULL,
                `posterUrl` TEXT NOT NULL, `backdropUrl` TEXT NOT NULL,
                `fetchedAt` INTEGER NOT NULL, `isNegative` INTEGER NOT NULL,
                `rating` TEXT, `source` TEXT NOT NULL DEFAULT 'TMDB',
                PRIMARY KEY(`detailsUrl`)
            )
            """.trimIndent(),
        )
    }

    private fun seedSupport(db: SupportSQLiteDatabase) {
        db.execSQL(
            "INSERT INTO release_summaries (detailsUrl, kind, titleRu, releaseDateRu, " +
                "posterUrl, pageNumber, positionInPage, fetchedAt, isWatched) VALUES " +
                "('/series/test/', 'SERIES', 'Episode', '', '', 1, 0, 123, 1)",
        )
        db.execSQL(
            "INSERT INTO release_details (detailsUrl, kind, titleRu, releaseDateRu, " +
                "posterUrl, fetchedAt, episodeOverviewRu) VALUES " +
                "('/series/test/', 'SERIES', 'Episode', '', '', 123, 'Episode overview')",
        )
        db.execSQL(
            "INSERT INTO favorite_release_cache (detailsUrl, kind, titleRu, releaseDateRu, " +
                "posterUrl, positionInList, fetchedAt, isWatched) VALUES " +
                "('/series/test/', 'SERIES', 'Episode', '', '', 0, 123, 1)",
        )
        db.execSQL(
            "INSERT INTO page_cache_metadata (pageNumber, fetchedAt, itemCount, hasNextPage) " +
                "VALUES (1, 123, 5, 1)",
        )
        db.execSQL(
            "INSERT INTO tmdb_poster_mappings (detailsUrl, tmdbId, tmdbType, posterUrl, " +
                "backdropUrl, fetchedAt, isNegative) VALUES " +
                "('/series/test/', 42, 'TV', 'https://example/poster.jpg', '', 123, 0)",
        )
    }

    private fun SupportSQLiteDatabase.stringOf(sql: String): String = query(sql).use { cursor ->
        check(cursor.moveToFirst()) { "Запрос не вернул строк: $sql" }
        cursor.getString(0)
    }
}
