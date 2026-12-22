package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface TrackDao {
    @Query("SELECT * FROM tracks ORDER BY title COLLATE NOCASE ASC")
    fun observeAllTracks(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks WHERE lastPlayedAt IS NOT NULL ORDER BY lastPlayedAt DESC LIMIT 12")
    fun observeRecentlyPlayed(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks ORDER BY dateAddedSeconds DESC LIMIT 20")
    fun observeRecentlyAdded(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks WHERE playCount > 0 ORDER BY playCount DESC, lastPlayedAt DESC LIMIT 10")
    fun observeMostPlayed(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks WHERE isFavorite = 1 ORDER BY title COLLATE NOCASE ASC")
    fun observeFavorites(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks")
    suspend fun getAllTracksSnapshot(): List<TrackEntity>

    @Query("SELECT * FROM tracks WHERE contentUri = :uri LIMIT 1")
    suspend fun findByContentUri(uri: String): TrackEntity?

    @Query("SELECT * FROM tracks WHERE fingerprint = :fingerprint LIMIT 1")
    suspend fun findByFingerprint(fingerprint: String): TrackEntity?

    @Query("SELECT * FROM tracks WHERE id = :id LIMIT 1")
    suspend fun findById(id: String): TrackEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTracks(tracks: List<TrackEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTrack(track: TrackEntity)

    @Query("UPDATE tracks SET isFavorite = NOT isFavorite WHERE id = :trackId")
    suspend fun toggleFavorite(trackId: String)

    @Query("UPDATE tracks SET playCount = playCount + 1, lastPlayedAt = :timestampMs WHERE id = :trackId")
    suspend fun recordTrackSelection(trackId: String, timestampMs: Long)

    @Query("DELETE FROM tracks WHERE sourceType = :sourceType AND contentUri NOT IN (:activeUris)")
    suspend fun deleteStaleBySource(sourceType: String, activeUris: List<String>)

    @Query("DELETE FROM tracks WHERE sourceType = :sourceType")
    suspend fun deleteAllBySource(sourceType: String)

    @Query("DELETE FROM tracks WHERE sourceType = :sourceType AND folderPath = :folderPath")
    suspend fun deleteBySourceAndFolder(sourceType: String, folderPath: String)

    @Query("DELETE FROM tracks WHERE id = :trackId")
    suspend fun deleteById(trackId: String)

    @Query("DELETE FROM tracks WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<String>)
}

@Dao
interface PlaylistDao {
    @Query("SELECT * FROM playlists ORDER BY updatedAt DESC")
    fun observePlaylists(): Flow<List<PlaylistEntity>>

    @Query("SELECT * FROM playlist_tracks ORDER BY playlistId ASC, position ASC")
    fun observeAllCrossRefs(): Flow<List<PlaylistTrackCrossRef>>

    @Query("SELECT * FROM playlist_tracks WHERE playlistId = :playlistId ORDER BY position ASC")
    suspend fun getCrossRefsForPlaylist(playlistId: String): List<PlaylistTrackCrossRef>

    @Query("SELECT COALESCE(MAX(position), -1) FROM playlist_tracks WHERE playlistId = :playlistId")
    suspend fun getMaxPosition(playlistId: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlaylist(playlist: PlaylistEntity)

    @Update
    suspend fun updatePlaylist(playlist: PlaylistEntity)

    @Query("UPDATE playlists SET name = :name, description = :description, updatedAt = :updatedAt WHERE id = :playlistId")
    suspend fun renamePlaylist(playlistId: String, name: String, description: String, updatedAt: Long)

    @Query("UPDATE playlists SET updatedAt = :updatedAt WHERE id = :playlistId")
    suspend fun touchPlaylist(playlistId: String, updatedAt: Long)

    @Query("DELETE FROM playlists WHERE id = :playlistId")
    suspend fun deletePlaylist(playlistId: String)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertCrossRefs(refs: List<PlaylistTrackCrossRef>)

    @Query("DELETE FROM playlist_tracks WHERE playlistId = :playlistId AND trackId = :trackId")
    suspend fun removeTrackFromPlaylist(playlistId: String, trackId: String)

    @Query("DELETE FROM playlist_tracks WHERE playlistId = :playlistId")
    suspend fun clearPlaylistTracks(playlistId: String)

    @Transaction
    suspend fun replacePlaylistOrder(playlistId: String, orderedTrackIds: List<String>, updatedAt: Long) {
        clearPlaylistTracks(playlistId)
        val refs = orderedTrackIds.distinct().mapIndexed { index, trackId ->
            PlaylistTrackCrossRef(playlistId = playlistId, trackId = trackId, position = index)
        }
        if (refs.isNotEmpty()) {
            insertCrossRefs(refs)
        }
        touchPlaylist(playlistId, updatedAt)
    }

    @Transaction
    suspend fun addTracksToPlaylist(playlistId: String, trackIds: List<String>, updatedAt: Long) {
        val existing = getCrossRefsForPlaylist(playlistId).map { it.trackId }.toSet()
        var nextPos = getMaxPosition(playlistId) + 1
        val newRefs = trackIds.distinct().filter { it !in existing }.map { trackId ->
            PlaylistTrackCrossRef(playlistId = playlistId, trackId = trackId, position = nextPos++)
        }
        if (newRefs.isNotEmpty()) {
            insertCrossRefs(newRefs)
            touchPlaylist(playlistId, updatedAt)
        }
    }
}

@Dao
interface ScannedFolderDao {
    @Query("SELECT * FROM scanned_folders ORDER BY addedAt DESC")
    fun observeFolders(): Flow<List<ScannedFolderEntity>>

    @Query("SELECT * FROM scanned_folders ORDER BY addedAt DESC")
    suspend fun getFoldersSnapshot(): List<ScannedFolderEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFolder(folder: ScannedFolderEntity)

    @Query("UPDATE scanned_folders SET lastScannedAt = :timestampMs WHERE treeUri = :treeUri")
    suspend fun updateLastScanned(treeUri: String, timestampMs: Long)

    @Query("DELETE FROM scanned_folders WHERE treeUri = :treeUri")
    suspend fun deleteFolder(treeUri: String)
}

@Dao
interface EqPresetDao {
    @Query("SELECT * FROM eq_presets ORDER BY updatedAt DESC, name COLLATE NOCASE ASC")
    fun observeAllPresets(): Flow<List<EqPresetEntity>>

    @Query("SELECT * FROM eq_presets")
    suspend fun getAllPresetsSnapshot(): List<EqPresetEntity>

    @Query("SELECT * FROM eq_presets WHERE id = :id LIMIT 1")
    suspend fun findById(id: String): EqPresetEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPreset(preset: EqPresetEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnore(presets: List<EqPresetEntity>)

    @Query("UPDATE eq_presets SET name = :name, updatedAt = :updatedAt WHERE id = :id")
    suspend fun renamePreset(id: String, name: String, updatedAt: Long)

    @Query("DELETE FROM eq_presets WHERE id = :id")
    suspend fun deletePreset(id: String)
}
