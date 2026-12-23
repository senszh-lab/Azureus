package com.example.data.local

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

@Entity(
    tableName = "track_lyrics",
    indices = [
        Index(value = ["trackId", "sourceType"], unique = true),
        Index(value = ["trackId"]),
        Index(value = ["isManualOverride"]),
    ],
)
data class TrackLyricsEntity(
    @PrimaryKey val id: String,
    val trackId: String,
    val sourceType: String,
    val syncType: String,
    val providerName: String?,
    val providerTrackId: String?,
    val providerAttribution: String?,
    val language: String?,
    val isInstrumental: Boolean,
    val isManualOverride: Boolean,
    val offsetMs: Long,
    val plainText: String,
    val rawContent: String?,
    val titleTag: String?,
    val artistTag: String?,
    val albumTag: String?,
    val embeddedOffsetMs: Long,
    val updatedAtMs: Long,
    val cachedAtMs: Long?,
)

@Entity(
    tableName = "lyrics_lines",
    foreignKeys = [
        ForeignKey(
            entity = TrackLyricsEntity::class,
            parentColumns = ["id"],
            childColumns = ["lyricsId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["lyricsId", "orderIndex"]),
    ],
)
data class LyricsLineEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val lyricsId: String,
    val orderIndex: Int,
    val timestampMs: Long?,
    val text: String,
    val translation: String?,
    val isRepeatedTimestamp: Boolean,
)

@Entity(tableName = "track_lyrics_offsets")
data class TrackLyricsOffsetEntity(
    @PrimaryKey val trackId: String,
    val offsetMs: Long,
    val updatedAtMs: Long,
)

@Entity(tableName = "lyrics_search_cache")
data class LyricsSearchCacheEntity(
    @PrimaryKey val cacheKey: String,
    val searchedAtMs: Long,
    val foundAny: Boolean,
    val resultsJson: String?,
)

data class TrackLyricsWithLines(
    @Embedded val lyrics: TrackLyricsEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "lyricsId",
    )
    val lines: List<LyricsLineEntity>,
)
