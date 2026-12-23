package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ListeningStatsDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSession(session: ListeningSessionEntity)

    @Query("SELECT * FROM listening_sessions ORDER BY startedAtMs DESC")
    fun observeAllSessions(): Flow<List<ListeningSessionEntity>>

    @Query("SELECT * FROM listening_sessions ORDER BY startedAtMs DESC")
    suspend fun getAllSessionsSnapshot(): List<ListeningSessionEntity>

    @Query("SELECT * FROM listening_sessions WHERE startedAtMs >= :startMs AND startedAtMs <= :endMs ORDER BY startedAtMs DESC")
    suspend fun getSessionsInRange(startMs: Long, endMs: Long): List<ListeningSessionEntity>

    @Query("SELECT * FROM listening_sessions WHERE year = :year ORDER BY startedAtMs DESC")
    suspend fun getSessionsForYear(year: Int): List<ListeningSessionEntity>

    @Query("SELECT DISTINCT year FROM listening_sessions ORDER BY year DESC")
    fun observeAvailableYears(): Flow<List<Int>>

    @Query("SELECT COUNT(*) FROM listening_sessions")
    suspend fun getSessionCount(): Int

    @Query("SELECT * FROM listening_sessions WHERE sessionId = :sessionId LIMIT 1")
    suspend fun getById(sessionId: String): ListeningSessionEntity?

    @Query(
        """
        SELECT * FROM listening_sessions
        WHERE trackTitle LIKE '%' || :query || '%'
           OR artistName LIKE '%' || :query || '%'
           OR albumTitle LIKE '%' || :query || '%'
        ORDER BY startedAtMs DESC
        LIMIT :limit
        """
    )
    suspend fun searchHistory(query: String, limit: Int = 200): List<ListeningSessionEntity>

    @Query("DELETE FROM listening_sessions")
    suspend fun deleteAllSessions()
}
