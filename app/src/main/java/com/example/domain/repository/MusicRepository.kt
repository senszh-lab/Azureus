package com.example.domain.repository

import android.net.Uri
import com.example.domain.model.Album
import com.example.domain.model.Artist
import com.example.domain.model.FolderItem
import com.example.domain.model.Genre
import com.example.domain.model.Playlist
import com.example.domain.model.ScanProgress
import com.example.domain.model.ScannedFolder
import com.example.domain.model.Track
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * Source of real local music library metadata, playlists, favorites, and scanning.
 * Backed by Room Database + MediaStore + Storage Access Framework.
 */
interface MusicRepository {
    val tracks: StateFlow<List<Track>>
    val albums: StateFlow<List<Album>>
    val artists: StateFlow<List<Artist>>
    val genres: StateFlow<List<Genre>>
    val folders: StateFlow<List<FolderItem>>
    val playlists: StateFlow<List<Playlist>>
    val scannedFolders: StateFlow<List<ScannedFolder>>
    val scanProgress: StateFlow<ScanProgress>

    fun recentlyPlayedTracks(): Flow<List<Track>>
    fun recentlyAddedAlbums(): Flow<List<Album>>
    fun mostPlayedTracks(): Flow<List<Track>>

    suspend fun toggleFavorite(trackId: String)
    suspend fun recordTrackSelection(trackId: String)

    // Scanner actions
    suspend fun scanDeviceLibrary()
    suspend fun addAndScanFolder(treeUri: Uri, displayName: String)
    suspend fun removeScannedFolder(treeUri: String)
    suspend fun importAudioFiles(uris: List<Uri>)

    // Playlist CRUD & Reordering
    suspend fun createPlaylist(name: String, description: String): String
    suspend fun renamePlaylist(playlistId: String, name: String, description: String)
    suspend fun deletePlaylist(playlistId: String)
    suspend fun addTracksToPlaylist(playlistId: String, trackIds: List<String>)
    suspend fun removeTrackFromPlaylist(playlistId: String, trackId: String)
    suspend fun moveTrackInPlaylist(playlistId: String, fromIndex: Int, toIndex: Int)

    // Lookup helpers
    fun tracksForAlbum(albumId: String): List<Track>
    fun tracksForArtist(artistId: String): List<Track>
    fun tracksForGenre(genreId: String): List<Track>
    fun tracksForPlaylist(playlistId: String): List<Track>
    fun tracksForFolder(folderPath: String): List<Track>
}
