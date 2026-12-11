package com.kraat.lostfilmnewtv.data.db

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.kraat.lostfilmnewtv.di.DatabaseModule
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MigrationFromBuild180Test {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val databaseName = "lostfilm-new-tv.db"

    @After
    fun deleteTestDatabase() {
        context.deleteDatabase(databaseName)
    }

    @Test
    fun upgradesOldestRetainedVersionAndPreservesCachedData() {
        assertUpgradePreservesCachedData(21)
    }

    @Test
    fun upgradesBuild180DatabaseAndPreservesCachedData() {
        assertUpgradePreservesCachedData(22)
    }

    @Test
    fun upgradesVersion23DatabaseAndPreservesCachedData() {
        assertUpgradePreservesCachedData(23)
    }

    private fun assertUpgradePreservesCachedData(version: Int) {
        createLegacyDatabase(version)

        withAppDatabase { database ->
            val db = database.openHelper.writableDatabase
            assertEquals(24, db.version)
            val removedColumns = setOf("tmdbRating", "seriesOverviewRu", "movieOverviewRu")
            for (table in listOf(
                "release_summaries",
                "release_details",
                "favorite_release_cache",
            )) {
                db.query("PRAGMA table_info(`$table`)").use { columns ->
                    val nameIndex = columns.getColumnIndexOrThrow("name")
                    while (columns.moveToNext()) {
                        assertFalse(columns.getString(nameIndex) in removedColumns)
                    }
                }
            }
            db.query(
                "SELECT episodeOverviewRu FROM release_details WHERE detailsUrl = '/episode'",
            ).use {
                assertTrue(it.moveToFirst())
                assertEquals("Episode overview", it.getString(0))
            }
            // Значимые поля всех пересоздаваемых таблиц переживают миграцию.
            db.query(
                "SELECT kind, titleRu, fetchedAt, isWatched, pageNumber, positionInPage " +
                    "FROM release_summaries WHERE detailsUrl = '/episode'",
            ).use {
                assertTrue(it.moveToFirst())
                assertEquals("SERIES", it.getString(0))
                assertEquals("Episode", it.getString(1))
                assertEquals(123L, it.getLong(2))
                assertEquals(1, it.getInt(3))
                assertEquals(1, it.getInt(4))
                assertEquals(0, it.getInt(5))
            }
            db.query(
                "SELECT kind, titleRu, fetchedAt, episodeOverviewRu " +
                    "FROM release_details WHERE detailsUrl = '/episode'",
            ).use {
                assertTrue(it.moveToFirst())
                assertEquals("SERIES", it.getString(0))
                assertEquals("Episode", it.getString(1))
                assertEquals(123L, it.getLong(2))
                assertEquals("Episode overview", it.getString(3))
            }
            db.query(
                "SELECT kind, titleRu, fetchedAt, isWatched, positionInList " +
                    "FROM favorite_release_cache WHERE detailsUrl = '/episode'",
            ).use {
                assertTrue(it.moveToFirst())
                assertEquals("SERIES", it.getString(0))
                assertEquals("Episode", it.getString(1))
                assertEquals(123L, it.getLong(2))
                assertEquals(1, it.getInt(3))
                assertEquals(0, it.getInt(4))
            }
            assertFinalSchema(db)
            db.query("SELECT name FROM sqlite_master WHERE name = 'tmdb_poster_mappings'").use {
                assertFalse(it.moveToFirst())
            }
            db.query("SELECT isWatched FROM release_summaries WHERE detailsUrl = '/episode'").use {
                assertTrue(it.moveToFirst())
                assertEquals(1, it.getInt(0))
            }
            db.query(
                "SELECT titleRu FROM favorite_release_cache WHERE detailsUrl = '/episode'",
            ).use {
                assertTrue(it.moveToFirst())
                assertEquals("Episode", it.getString(0))
            }
            db.query("SELECT itemCount FROM page_cache_metadata WHERE pageNumber = 1").use {
                assertTrue(it.moveToFirst())
                assertEquals(5, it.getInt(0))
            }
        }
    }

    @Test
    fun recreatesCacheFromVersionsOutsideRetainedMigrationChain() {
        for (version in listOf(4, 20)) {
            context.deleteDatabase(databaseName)
            context.openOrCreateDatabase(databaseName, Context.MODE_PRIVATE, null).use { db ->
                db.execSQL("CREATE TABLE legacy_cache (value TEXT NOT NULL)")
                db.execSQL("INSERT INTO legacy_cache VALUES ('cached')")
                db.version = version
            }

            withAppDatabase { database ->
                val db = database.openHelper.writableDatabase
                assertEquals(24, db.version)
                db.query("SELECT name FROM sqlite_master WHERE name = 'legacy_cache'").use {
                    assertFalse(it.moveToFirst())
                }
                db.query("SELECT COUNT(*) FROM release_summaries").use {
                    assertTrue(it.moveToFirst())
                    assertEquals(0, it.getInt(0))
                }
            }
        }
    }

    private fun withAppDatabase(block: (LostFilmDatabase) -> Unit) {
        val database = DatabaseModule.provideDatabase(context)
        try {
            block(database)
        } finally {
            database.close()
        }
    }

    /**
     * Итоговая схема после миграции обязана совпадать с экспортированной схемой v24:
     * те же колонки каждой таблицы и те же индексы.
     */
    private fun assertFinalSchema(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        val schema = checkNotNull(
            javaClass.getResourceAsStream(
                "/${LostFilmDatabase::class.java.name}/24.json",
            ),
        ).bufferedReader().use { JSONObject(it.readText()).getJSONObject("database") }
        val entities = schema.getJSONArray("entities")
        for (i in 0 until entities.length()) {
            val entity = entities.getJSONObject(i)
            val tableName = entity.getString("tableName")
            val expectedColumns = mutableListOf<String>()
            val fields = entity.getJSONArray("fields")
            for (j in 0 until fields.length()) {
                expectedColumns += fields.getJSONObject(j).getString("columnName")
            }
            val actualColumns = mutableListOf<String>()
            db.query("PRAGMA table_info(`$tableName`)").use { columns ->
                val nameIndex = columns.getColumnIndexOrThrow("name")
                while (columns.moveToNext()) {
                    actualColumns += columns.getString(nameIndex)
                }
            }
            assertEquals(
                "Колонки таблицы $tableName после миграции расходятся со схемой v24",
                expectedColumns,
                actualColumns,
            )
            val indices = entity.optJSONArray("indices")
            if (indices != null) {
                for (j in 0 until indices.length()) {
                    val indexName = indices.getJSONObject(j).getString("name")
                    db.query(
                        "SELECT name FROM sqlite_master WHERE type = 'index' AND name = '$indexName'",
                    ).use { indexCursor ->
                        assertTrue(
                            "Индекс $indexName должен существовать",
                            indexCursor.moveToFirst(),
                        )
                    }
                }
            }
        }
    }

    private fun createLegacyDatabase(version: Int) {
        // The version 21 schema predates the source column added by MIGRATION_21_22.
        val exportedVersion = if (version == 21) 22 else version
        val schema = checkNotNull(
            javaClass.getResourceAsStream(
                "/${LostFilmDatabase::class.java.name}/$exportedVersion.json",
            ),
        ).bufferedReader().use { JSONObject(it.readText()).getJSONObject("database") }

        context.openOrCreateDatabase(databaseName, Context.MODE_PRIVATE, null).use { db ->
            val entities = schema.getJSONArray("entities")
            for (i in 0 until entities.length()) {
                val entity = entities.getJSONObject(i)
                val tableName = entity.getString("tableName")
                val createSql = entity.getString("createSql").replace("\${TABLE_NAME}", tableName)
                val legacySql = if (version == 21 && tableName == "tmdb_poster_mappings") {
                    createSql.replace(", `source` TEXT NOT NULL", "")
                } else {
                    createSql
                }
                db.execSQL(legacySql)
                val indices = entity.optJSONArray("indices") ?: continue
                for (j in 0 until indices.length()) {
                    db.execSQL(
                        indices.getJSONObject(
                            j,
                        ).getString("createSql").replace("\${TABLE_NAME}", tableName),
                    )
                }
            }
            val setupQueries = schema.getJSONArray("setupQueries")
            for (i in 0 until setupQueries.length()) {
                db.execSQL(setupQueries.getString(i))
            }

            db.execSQL(
                """
                INSERT INTO release_summaries
                (detailsUrl, kind, titleRu, releaseDateRu, posterUrl, pageNumber, positionInPage, fetchedAt, isWatched)
                VALUES ('/episode', 'SERIES', 'Episode', '', '', 1, 0, 123, 1)
                """.trimIndent(),
            )
            db.execSQL(
                """
                INSERT INTO favorite_release_cache
                (detailsUrl, kind, titleRu, releaseDateRu, posterUrl, positionInList, fetchedAt, isWatched)
                VALUES ('/episode', 'SERIES', 'Episode', '', '', 0, 123, 1)
                """.trimIndent(),
            )
            db.execSQL(
                """
                INSERT INTO release_details
                (detailsUrl, kind, titleRu, releaseDateRu, posterUrl, fetchedAt, episodeOverviewRu, tmdbRating)
                VALUES ('/episode', 'SERIES', 'Episode', '', '', 123, 'Episode overview', '8.1')
                """.trimIndent(),
            )
            db.execSQL(
                "INSERT INTO page_cache_metadata (pageNumber, fetchedAt, itemCount, hasNextPage) VALUES (1, 123, 5, 1)",
            )
            db.version = version
        }
    }
}
