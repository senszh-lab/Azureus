package com.example.data.repository

import android.net.Uri
import com.example.data.local.PlaylistDao
import com.example.data.local.PlaylistEntity
import com.example.data.local.ScannedFolderDao
import com.example.data.local.TrackDao
import com.example.data.local.TrackEntity
import com.example.data.scanner.AudioMetadataExtractor
import com.example.data.scanner.MusicScanner
import com.example.domain.model.Album
import com.example.domain.model.Artist
import com.example.domain.model.ArtworkSpec
import com.example.domain.model.AudioCodec
import com.example.domain.model.AudioFormatSpec
import com.example.domain.model.FolderItem
import com.example.domain.model.Genre
import com.example.domain.model.Playlist
import com.example.domain.model.ReplayGainInfo
import com.example.domain.model.ScanProgress
import com.example.domain.model.ScannedFolder
import com.example.domain.model.Track
import com.example.domain.repository.MusicRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID

/**
 * Room-backed [MusicRepository] aggregating real scanned tracks into Albums, Artists, Genres,
 * Folders, and persistent Playlists with zero hardcoded music metadata.
 */
class RoomMusicRepository(
    private val trackDao: TrackDao,
    private val playlistDao: PlaylistDao,
    private val folderDao: ScannedFolderDao,
    private val scanner: MusicScanner,
    private val unknownArtistLabel: String = "Unknown Artist",
    private val unknownAlbumLabel: String = "Unknown Album",
    private val favoritesPlaylistTitle: String = "Liked Songs",
    private val favoritesPlaylistSubtitle: String = "Tracks you marked as favorite",
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) : MusicRepository {

    companion object {
        const val FAVORITES_PLAYLIST_ID = "__azureus_favorites__"
    }

    private val _tracks = MutableStateFlow<List<Track>>(emptyList())
    override val tracks: StateFlow<List<Track>> = _tracks.asStateFlow()

    private val _albums = MutableStateFlow<List<Album>>(emptyList())
    override val albums: StateFlow<List<Album>> = _albums.asStateFlow()

    private val _artists = MutableStateFlow<List<Artist>>(emptyList())
    override val artists: StateFlow<List<Artist>> = _artists.asStateFlow()

    private val _genres = MutableStateFlow<List<Genre>>(emptyList())
    override val genres: StateFlow<List<Genre>> = _genres.asStateFlow()

    private val _folders = MutableStateFlow<List<FolderItem>>(emptyList())
    override val folders: StateFlow<List<FolderItem>> = _folders.asStateFlow()

    private val _playlists = MutableStateFlow<List<Playlist>>(emptyList())
    override val playlists: StateFlow<List<Playlist>> = _playlists.asStateFlow()

    private val _scannedFolders = MutableStateFlow<List<ScannedFolder>>(emptyList())
    override val scannedFolders: StateFlow<List<ScannedFolder>> = _scannedFolders.asStateFlow()

    override val scanProgress: StateFlow<ScanProgress> = scanner.progress

    init {
        scope.launch {
            trackDao.observeAllTracks().collect { entities ->
                val domainTracks = entities.map { it.toDomain() }
                _tracks.value = domainTracks
                _albums.value = deriveAlbums(domainTracks)
                _artists.value = deriveArtists(domainTracks)
                _genres.value = deriveGenres(domainTracks)
                _folders.value = deriveFolders(domainTracks)
            }
        }

        scope.launch {
            combine(
                _tracks,
                playlistDao.observePlaylists(),
                playlistDao.observeAllCrossRefs(),
            ) { domainTracks, playlistEntities, refs ->
                val trackById = domainTracks.associateBy { it.id }
                val favTracks = domainTracks.filter { it.isFavorite }
                val refsByPlaylist = refs.groupBy { it.playlistId }

                buildList {
                    if (favTracks.isNotEmpty()) {
                        add(
                            Playlist(
                                id = FAVORITES_PLAYLIST_ID,
                                title = favoritesPlaylistTitle,
                                subtitle = favoritesPlaylistSubtitle,
                                trackIds = favTracks.map { it.id },
                                artwork = favTracks.firstNotNullOfOrNull {
                                    it.artwork.takeUnless { art -> art is ArtworkSpec.Placeholder }
                                } ?: ArtworkSpec.Placeholder,
                                isSystemFavorites = true,
                                isPinned = true,
                            )
                        )
                    }
                    playlistEntities.forEach { entity ->
                        val orderedIds = refsByPlaylist[entity.id]
                            ?.sortedBy { it.position }
                            ?.map { it.trackId }
                            ?.filter { it in trackById }
                            .orEmpty()
                        val firstArt = orderedIds.firstNotNullOfOrNull { id ->
                            val art = trackById[id]?.artwork
                            art?.takeUnless { it is ArtworkSpec.Placeholder }
                        } ?: ArtworkSpec.Placeholder
                        add(
                            Playlist(
                                id = entity.id,
                                title = entity.name,
                                subtitle = entity.description.ifBlank { "Custom playlist" },
                                trackIds = orderedIds,
                                artwork = firstArt,
                                isSystemFavorites = false,
                                isPinned = false,
                            )
                        )
                    }
                }
            }.collect { combinedPlaylists ->
                _playlists.value = combinedPlaylists
            }
        }

        scope.launch {
            folderDao.observeFolders().collect { entities ->
                _scannedFolders.value = entities.map {
                    ScannedFolder(
                        treeUri = it.treeUri,
                        displayName = it.displayName,
                        addedAt = it.addedAt,
                        lastScannedAt = it.lastScannedAt,
                    )
                }
            }
        }
    }

    override fun recentlyPlayedTracks(): Flow<List<Track>> =
        trackDao.observeRecentlyPlayed().map { list -> list.map { it.toDomain() } }

    override fun recentlyAddedAlbums(): Flow<List<Album>> =
        _albums.map { list -> list.sortedByDescending { it.latestAddedSeconds }.take(12) }

    override fun mostPlayedTracks(): Flow<List<Track>> =
        trackDao.observeMostPlayed().map { list -> list.map { it.toDomain() } }

    override suspend fun toggleFavorite(trackId: String) {
        trackDao.toggleFavorite(trackId)
    }

    override suspend fun recordTrackSelection(trackId: String) {
        trackDao.recordTrackSelection(trackId, System.currentTimeMillis())
    }

    override suspend fun scanDeviceLibrary() {
        scanner.scanMediaStoreAndSavedFolders()
    }

    override suspend fun addAndScanFolder(treeUri: Uri, displayName: String) {
        scanner.scanSafFolder(treeUri, displayName)
    }

    override suspend fun removeScannedFolder(treeUri: String) {
        folderDao.deleteFolder(treeUri)
    }

    override suspend fun importAudioFiles(uris: List<Uri>) {
        if (uris.isNotEmpty()) {
            scanner.importIndividualFiles(uris)
        }
    }

    override suspend fun createPlaylist(name: String, description: String): String {
        val id = "pl_" + UUID.randomUUID().toString().replace("-", "").take(12)
        val now = System.currentTimeMillis()
        playlistDao.upsertPlaylist(
            PlaylistEntity(
                id = id,
                name = name.trim(),
                description = description.trim(),
                createdAt = now,
                updatedAt = now,
            )
        )
        return id
    }

    override suspend fun renamePlaylist(playlistId: String, name: String, description: String) {
        if (playlistId == FAVORITES_PLAYLIST_ID) return
        playlistDao.renamePlaylist(
            playlistId = playlistId,
            name = name.trim(),
            description = description.trim(),
            updatedAt = System.currentTimeMillis(),
        )
    }

    override suspend fun deletePlaylist(playlistId: String) {
        if (playlistId == FAVORITES_PLAYLIST_ID) return
        playlistDao.deletePlaylist(playlistId)
    }

    override suspend fun addTracksToPlaylist(playlistId: String, trackIds: List<String>) {
        if (playlistId == FAVORITES_PLAYLIST_ID || trackIds.isEmpty()) return
        playlistDao.addTracksToPlaylist(playlistId, trackIds, System.currentTimeMillis())
    }

    override suspend fun removeTrackFromPlaylist(playlistId: String, trackId: String) {
        if (playlistId == FAVORITES_PLAYLIST_ID) {
            trackDao.toggleFavorite(trackId)
            return
        }
        playlistDao.removeTrackFromPlaylist(playlistId, trackId)
        playlistDao.touchPlaylist(playlistId, System.currentTimeMillis())
    }

    override suspend fun moveTrackInPlaylist(playlistId: String, fromIndex: Int, toIndex: Int) {
        if (playlistId == FAVORITES_PLAYLIST_ID) return
        val currentRefs = playlistDao.getCrossRefsForPlaylist(playlistId).sortedBy { it.position }
        if (fromIndex !in currentRefs.indices || toIndex !in currentRefs.indices || fromIndex == toIndex) return
        val mutableIds = currentRefs.map { it.trackId }.toMutableList()
        val moved = mutableIds.removeAt(fromIndex)
        mutableIds.add(toIndex, moved)
        playlistDao.replacePlaylistOrder(playlistId, mutableIds, System.currentTimeMillis())
    }

    override fun tracksForAlbum(albumId: String): List<Track> =
        _tracks.value.filter { it.albumId == albumId }
            .sortedWith(compareBy<Track>({ it.trackNumber ?: Int.MAX_VALUE }, { it.title.lowercase(Locale.ROOT) }))

    override fun tracksForArtist(artistId: String): List<Track> =
        _tracks.value.filter { it.artistId == artistId }

    override fun tracksForGenre(genreId: String): List<Track> =
        _tracks.value.filter { track ->
            val name = track.genre?.takeIf { it.isNotBlank() } ?: return@filter false
            genreKey(name) == genreId
        }

    override fun tracksForPlaylist(playlistId: String): List<Track> {
        val ids = _playlists.value.find { it.id == playlistId }?.trackIds.orEmpty()
        val byId = _tracks.value.associateBy { it.id }
        return ids.mapNotNull { byId[it] }
    }

    override fun tracksForFolder(folderPath: String): List<Track> =
        _tracks.value.filter { it.sourceFolder == folderPath }

    private fun TrackEntity.toDomain(): Track {
        val codecEnum = AudioCodec.fromStoredName(codec)
        val art = artworkUri?.takeIf { it.isNotBlank() }?.let(ArtworkSpec::LocalUri)
            ?: ArtworkSpec.Placeholder
        return Track(
            id = id,
            contentUri = contentUri,
            title = title,
            artistId = artistId,
            artistName = artist?.takeIf { it.isNotBlank() } ?: unknownArtistLabel,
            albumId = albumId,
            albumTitle = album?.takeIf { it.isNotBlank() } ?: unknownAlbumLabel,
            albumArtist = albumArtist,
            durationMs = durationMs,
            trackNumber = trackNumber,
            year = year,
            genre = genre,
            audioFormat = AudioFormatSpec(
                codec = codecEnum,
                bitDepth = bitDepth,
                sampleRateHz = sampleRateHz,
                bitrateKbps = bitrateKbps,
                channelCount = channelCount,
                containerLabel = containerLabel,
            ),
            replayGain = ReplayGainInfo(
                trackGainDb = replayGainTrackDb,
                albumGainDb = replayGainAlbumDb,
                trackPeak = replayGainTrackPeak,
                albumPeak = replayGainAlbumPeak,
            ),
            playCount = playCount,
            dateAddedSeconds = dateAddedSeconds,
            lastPlayedAt = lastPlayedAt,
            isFavorite = isFavorite,
            artwork = art,
            sourceFolder = folderPath,
            folderDisplayName = folderDisplayName,
            fileSizeBytes = fileSizeBytes,
            displayName = displayName,
        )
    }

    private fun deriveAlbums(tracks: List<Track>): List<Album> =
        tracks.groupBy { it.albumId }.map { (albumId, group) ->
            val rep = group.first()
            val art = group.firstNotNullOfOrNull { t -> t.artwork.takeUnless { it is ArtworkSpec.Placeholder } }
                ?: ArtworkSpec.Placeholder
            val formatLine = group.firstNotNullOfOrNull { it.audioFormat.fullFormatLine.takeIf(String::isNotBlank) }
            Album(
                id = albumId,
                title = rep.albumTitle,
                artistId = rep.artistId,
                artistName = rep.albumArtist ?: rep.artistName,
                year = group.firstNotNullOfOrNull { it.year },
                genre = group.firstNotNullOfOrNull { it.genre },
                trackCount = group.size,
                totalDurationMs = group.sumOf { it.durationMs },
                formatLabel = formatLine,
                isHiRes = group.any { it.audioFormat.isHiRes },
                latestAddedSeconds = group.maxOfOrNull { it.dateAddedSeconds } ?: 0L,
                playCount = group.sumOf { it.playCount },
                artwork = art,
            )
        }.sortedBy { it.title.lowercase(Locale.ROOT) }

    private fun deriveArtists(tracks: List<Track>): List<Artist> =
        tracks.groupBy { it.artistId }.map { (artistId, group) ->
            val rep = group.first()
            val art = group.firstNotNullOfOrNull { t -> t.artwork.takeUnless { it is ArtworkSpec.Placeholder } }
                ?: ArtworkSpec.Placeholder
            Artist(
                id = artistId,
                name = rep.albumArtist ?: rep.artistName,
                albumCount = group.map { it.albumId }.distinct().size,
                trackCount = group.size,
                genre = group.firstNotNullOfOrNull { it.genre },
                artwork = art,
            )
        }.sortedBy { it.name.lowercase(Locale.ROOT) }

    private fun deriveGenres(tracks: List<Track>): List<Genre> =
        tracks.mapNotNull { t -> t.genre?.takeIf { it.isNotBlank() }?.let { it to t } }
            .groupBy { (genreName, _) -> genreName.lowercase(Locale.ROOT) }
            .map { (_, pairs) ->
                val displayName = pairs.first().first
                val groupTracks = pairs.map { it.second }
                val art = groupTracks.firstNotNullOfOrNull { t -> t.artwork.takeUnless { it is ArtworkSpec.Placeholder } }
                    ?: ArtworkSpec.Placeholder
                Genre(
                    id = genreKey(displayName),
                    name = displayName,
                    trackCount = groupTracks.size,
                    artwork = art,
                )
            }
            .sortedBy { it.name.lowercase(Locale.ROOT) }

    private fun deriveFolders(tracks: List<Track>): List<FolderItem> =
        tracks.groupBy { it.sourceFolder }.map { (path, group) ->
            val codecs = group.map { it.audioFormat.codec.displayName }.distinct().take(3).joinToString(" / ")
            val art = group.firstNotNullOfOrNull { t -> t.artwork.takeUnless { it is ArtworkSpec.Placeholder } }
                ?: ArtworkSpec.Placeholder
            FolderItem(
                id = "fld_" + AudioMetadataExtractor.stableHash(path),
                name = group.first().folderDisplayName,
                path = path,
                trackCount = group.size,
                formatSummary = codecs.ifBlank { "Audio" },
                previewArtwork = art,
            )
        }.sortedBy { it.name.lowercase(Locale.ROOT) }

    private fun genreKey(name: String): String =
        "gen_" + AudioMetadataExtractor.stableHash(name.trim().lowercase(Locale.ROOT))
}
