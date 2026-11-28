package com.jumptool.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface SessionDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(session: SessionEntity): Long

    @Query("SELECT * FROM sessions ORDER BY startedAt DESC")
    fun observeAll(): Flow<List<SessionEntity>>

    @Query("SELECT * FROM sessions ORDER BY startedAt DESC")
    suspend fun getAll(): List<SessionEntity>

    @Query("SELECT COALESCE(SUM(jumpCount), 0) FROM sessions")
    fun observeTotalJumps(): Flow<Int>

    @Query("SELECT COALESCE(SUM(durationMs), 0) FROM sessions")
    fun observeTotalDuration(): Flow<Long>

    @Query("SELECT * FROM sessions WHERE startedAt >= :since ORDER BY startedAt ASC")
    suspend fun getSince(since: Long): List<SessionEntity>

    @Query("SELECT COUNT(*) FROM sessions")
    fun observeSessionCount(): Flow<Int>

    @Query("SELECT COALESCE(MAX(jumpCount), 0) FROM sessions")
    fun observeBestJumps(): Flow<Int>
}
