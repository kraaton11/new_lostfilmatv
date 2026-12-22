package com.kraat.lostfilmnewtv.data.db

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "playback_progress")
data class ProgressEntity(
    @PrimaryKey val path: String,
    val title: String,
    val episodeTitle: String?,
    val season: Int?,
    val episode: Int?,
    val kind: String,
    val poster: String,
    val position: Long,
    val duration: Long,
    val updated: Long,
)

@Dao
interface ProgressDao {
    @Query("SELECT * FROM playback_progress ORDER BY updated DESC, path")
    fun observe(): Flow<List<ProgressEntity>>

    @Query("SELECT * FROM playback_progress WHERE path = :path")
    suspend fun find(path: String): ProgressEntity?

    @Upsert
    suspend fun save(row: ProgressEntity)

    @Query("DELETE FROM playback_progress WHERE path = :path")
    suspend fun remove(path: String)

    @Query("DELETE FROM playback_progress")
    suspend fun clear()
}

// User data has a separate lifecycle from the disposable release cache.
@Database(entities = [ProgressEntity::class], version = 1, exportSchema = true)
abstract class ProgressDatabase : RoomDatabase() {
    abstract fun progress(): ProgressDao
}
