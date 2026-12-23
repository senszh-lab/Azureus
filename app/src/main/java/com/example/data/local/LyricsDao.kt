package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface LyricsDao {

    @Transaction
    @Query("SELECT * FROM track_lyrics WHERE trackId = :trackId ORDER BY isManualOverride DESC, updatedAtMs DESC LIMIT 1")
    fun observePrimaryForTrack(trackId: String): Flow<TrackLyricsWithLines?>

    @Transaction
    @Query("SELECT * FROM track_lyrics WHERE trackId = :trackId ORDER BY isManualOverride DESC, updatedAtMs DESC LIMIT 1")
    suspend fun getPrimaryForTrack(trackId: String): TrackLyricsWithLines?

    @Transaction
    @Query("SELECT * FROM track_lyrics WHERE trackId = :trackId AND sourceType = :sourceType LIMIT 1")
    suspend fun getByTrackAndSource(trackId: String, sourceType: String): TrackLyricsWithLines?

    @Transaction
    @Query("SELECT * FROM track_lyrics WHERE trackId = :trackId ORDER BY isManualOverride DESC, updatedAtMs DESC")
    suspend fun getAllForTrack(trackId: String): List<TrackLyricsWithLines>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLyrics(entity: TrackLyricsEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLines(lines: List<LyricsLineEntity>)

    @Query("DELETE FROM lyrics_lines WHERE lyricsId = :lyricsId")
    suspend fun deleteLinesForLyrics(lyricsId: String)

    @Query("DELETE FROM track_lyrics WHERE trackId = :trackId AND sourceType = :sourceType")
    suspend fun deleteByTrackAndSource(trackId: String, sourceType: String)

    @Query("DELETE FROM track_lyrics WHERE trackId = :trackId AND isManualOverride = 1")
    suspend fun deleteManualForTrack(trackId: String)

    @Query("DELETE FROM track_lyrics WHERE id = :lyricsId")
    suspend fun deleteById(lyricsId: String)

    @Transaction
    suspend fun replaceLyricsWithLines(entity: TrackLyricsEntity, lines: List<LyricsLineEntity>) {
        // Enforce deduplication by (trackId, sourceType) even if caller generated a new ID
        deleteByTrackAndSource(entity.trackId, entity.sourceType)
        upsertLyrics(entity)
        deleteLinesForLyrics(entity.id)
        if (lines.isNotEmpty()) {
            insertLines(lines)
        }
    }

    @Query("SELECT offsetMs FROM track_lyrics_offsets WHERE trackId = :trackId LIMIT 1")
    fun observeOffsetForTrack(trackId: String): Flow<Long?>

    @Query("SELECT offsetMs FROM track_lyrics_offsets WHERE trackId = :trackId LIMIT 1")
    suspend fun getOffsetForTrack(trackId: String): Long?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertOffset(entity: TrackLyricsOffsetEntity)

    @Query("DELETE FROM track_lyrics_offsets WHERE trackId = :trackId")
    suspend fun clearOffset(trackId: String)

    @Query("SELECT * FROM lyrics_search_cache WHERE cacheKey = :cacheKey LIMIT 1")
    suspend fun getSearchCache(cacheKey: String): LyricsSearchCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSearchCache(entity: LyricsSearchCacheEntity)

    @Query("DELETE FROM lyrics_search_cache WHERE searchedAtMs < :olderThanMs")
    suspend fun pruneSearchCache(olderThanMs: Long)
}
