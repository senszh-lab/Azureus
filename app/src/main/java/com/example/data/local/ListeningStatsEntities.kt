package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.domain.model.ListeningSessionRecord

@Entity(
    tableName = "listening_sessions",
    indices = [
        Index(value = ["startedAtMs"]),
        Index(value = ["trackId"]),
        Index(value = ["artistId"]),
        Index(value = ["albumId"]),
        Index(value = ["dateKey"]),
        Index(value = ["year"]),
        Index(value = ["yearMonthKey"]),
        Index(value = ["countedAsPlay"]),
    ],
)
data class ListeningSessionEntity(
    @PrimaryKey val sessionId: String,
    val trackId: String,
    val trackTitle: String,
    val artistId: String,
    val artistName: String,
    val albumId: String,
    val albumTitle: String,
    val genre: String?,
    val artworkUri: String?,
    val startedAtMs: Long,
    val endedAtMs: Long,
    val listenedDurationMs: Long,
    val trackDurationMs: Long,
    val lastPositionMs: Long,
    val countedAsPlay: Boolean,
    val completed: Boolean,
    val interrupted: Boolean,
    val dateKey: String,
    val yearMonthKey: String,
    val year: Int,
    val hourOfDay: Int,
) {
    fun toDomain(): ListeningSessionRecord = ListeningSessionRecord(
        sessionId = sessionId,
        trackId = trackId,
        trackTitle = trackTitle,
        artistId = artistId,
        artistName = artistName,
        albumId = albumId,
        albumTitle = albumTitle,
        genre = genre,
        artworkUri = artworkUri,
        startedAtMs = startedAtMs,
        endedAtMs = endedAtMs,
        listenedDurationMs = listenedDurationMs,
        trackDurationMs = trackDurationMs,
        lastPositionMs = lastPositionMs,
        countedAsPlay = countedAsPlay,
        completed = completed,
        interrupted = interrupted,
        dateKey = dateKey,
        yearMonthKey = yearMonthKey,
        year = year,
        hourOfDay = hourOfDay,
    )

    companion object {
        fun fromDomain(record: ListeningSessionRecord): ListeningSessionEntity = ListeningSessionEntity(
            sessionId = record.sessionId,
            trackId = record.trackId,
            trackTitle = record.trackTitle,
            artistId = record.artistId,
            artistName = record.artistName,
            albumId = record.albumId,
            albumTitle = record.albumTitle,
            genre = record.genre,
            artworkUri = record.artworkUri,
            startedAtMs = record.startedAtMs,
            endedAtMs = record.endedAtMs,
            listenedDurationMs = record.listenedDurationMs,
            trackDurationMs = record.trackDurationMs,
            lastPositionMs = record.lastPositionMs,
            countedAsPlay = record.countedAsPlay,
            completed = record.completed,
            interrupted = record.interrupted,
            dateKey = record.dateKey,
            yearMonthKey = record.yearMonthKey,
            year = record.year,
            hourOfDay = record.hourOfDay,
        )
    }
}
