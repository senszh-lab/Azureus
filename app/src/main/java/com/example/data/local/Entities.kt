package com.example.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "tracks",
    indices = [
        Index(value = ["contentUri"], unique = true),
        Index(value = ["fingerprint"]),
        Index(value = ["albumId"]),
        Index(value = ["artistId"]),
        Index(value = ["genre"]),
        Index(value = ["folderPath"]),
        Index(value = ["dateAddedSeconds"]),
    ],
)
data class TrackEntity(
    @PrimaryKey val id: String,
    val contentUri: String,
    val fingerprint: String,
    val sourceType: String,
    val title: String,
    val artistId: String,
    val artist: String?,
    val albumId: String,
    val album: String?,
    val albumArtist: String?,
    val genre: String?,
    val durationMs: Long,
    val trackNumber: Int?,
    val year: Int?,
    val folderPath: String,
    val folderDisplayName: String,
    val displayName: String,
    val mimeType: String?,
    val fileSizeBytes: Long,
    val dateAddedSeconds: Long,
    val dateModifiedSeconds: Long,
    val codec: String,
    val bitDepth: Int?,
    val sampleRateHz: Int?,
    val bitrateKbps: Int?,
    val channelCount: Int? = null,
    val containerLabel: String?,
    val replayGainTrackDb: Float? = null,
    val replayGainAlbumDb: Float? = null,
    val replayGainTrackPeak: Float? = null,
    val replayGainAlbumPeak: Float? = null,
    val artworkUri: String?,
    val isFavorite: Boolean = false,
    val playCount: Int = 0,
    val lastPlayedAt: Long? = null,
)

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String,
    val createdAt: Long,
    val updatedAt: Long,
)

@Entity(
    tableName = "playlist_tracks",
    primaryKeys = ["playlistId", "trackId"],
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = TrackEntity::class,
            parentColumns = ["id"],
            childColumns = ["trackId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["playlistId", "position"]),
        Index(value = ["trackId"]),
    ],
)
data class PlaylistTrackCrossRef(
    val playlistId: String,
    val trackId: String,
    val position: Int,
)

@Entity(tableName = "scanned_folders")
data class ScannedFolderEntity(
    @PrimaryKey val treeUri: String,
    val displayName: String,
    val addedAt: Long,
    val lastScannedAt: Long?,
)

@Entity(
    tableName = "eq_presets",
    indices = [
        Index(value = ["category"]),
        Index(value = ["name"]),
    ],
)
data class EqPresetEntity(
    @PrimaryKey val id: String,
    val name: String,
    val category: String,
    val mode: String,
    val preampDb: Float,
    val graphicBandsJson: String,
    val parametricFiltersJson: String,
    val sourceFormat: String?,
    val sourceApp: String?,
    val originalBandCount: Int,
    val originalConfigRaw: String?,
    val warningsJson: String,
    val createdAt: Long,
    val updatedAt: Long,
)
