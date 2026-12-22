package com.example.data.scanner

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import com.example.data.local.TrackEntity
import com.example.domain.model.AudioCodec
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.Locale

data class AudioCandidate(
    val contentUri: Uri,
    val sourceType: String,
    val displayName: String,
    val folderPath: String,
    val folderDisplayName: String,
    val mimeType: String?,
    val fileSizeBytes: Long,
    val dateAddedSeconds: Long,
    val dateModifiedSeconds: Long,
    val mediaStoreTitle: String? = null,
    val mediaStoreArtist: String? = null,
    val mediaStoreAlbum: String? = null,
    val mediaStoreDurationMs: Long? = null,
    val mediaStoreTrackNumber: Int? = null,
    val mediaStoreYear: Int? = null,
    val mediaStoreAlbumArtUri: String? = null,
)

object SupportedAudioFormats {
    val EXTENSIONS = setOf("flac", "wav", "alac", "mp3", "aac", "ogg", "m4a")

    val MIME_TYPES = setOf(
        "audio/flac",
        "audio/x-flac",
        "audio/wav",
        "audio/x-wav",
        "audio/wave",
        "audio/alac",
        "audio/x-alac",
        "audio/mpeg",
        "audio/mp3",
        "audio/aac",
        "audio/x-aac",
        "audio/ogg",
        "application/ogg",
        "audio/vorbis",
        "audio/mp4",
        "audio/m4a",
        "audio/x-m4a",
    )

    fun extensionOf(displayName: String): String? {
        val dot = displayName.lastIndexOf('.')
        if (dot <= 0 || dot == displayName.lastIndex) return null
        return displayName.substring(dot + 1).lowercase(Locale.ROOT)
    }

    fun isSupported(displayName: String, mimeType: String?): Boolean {
        val ext = extensionOf(displayName)
        if (ext != null && ext in EXTENSIONS) return true
        val normalizedMime = mimeType?.lowercase(Locale.ROOT)?.substringBefore(';')?.trim()
        return normalizedMime != null && normalizedMime in MIME_TYPES
    }

    fun codecFromHint(displayName: String, mimeType: String?): AudioCodec {
        val ext = extensionOf(displayName)
        val mime = mimeType?.lowercase(Locale.ROOT).orEmpty()
        return when {
            ext == "flac" || mime.contains("flac") -> AudioCodec.FLAC
            ext == "wav" || mime.contains("wav") -> AudioCodec.WAV
            ext == "alac" || mime.contains("alac") -> AudioCodec.ALAC
            ext == "mp3" || mime.contains("mpeg") || mime.contains("mp3") -> AudioCodec.MP3
            ext == "aac" || mime.contains("aac") -> AudioCodec.AAC
            ext == "ogg" || mime.contains("ogg") || mime.contains("vorbis") -> AudioCodec.OGG
            ext == "m4a" || mime.contains("mp4") || mime.contains("m4a") -> AudioCodec.M4A
            else -> AudioCodec.UNKNOWN
        }
    }
}

/**
 * Extracts real audio metadata via [MediaMetadataRetriever] + [AudioHeaderParser]
 * without inventing missing tags, and safely caches embedded album artwork.
 */
class AudioMetadataExtractor(
    private val context: Context,
) {
    private val artworkCacheDir: File by lazy {
        File(context.filesDir, "artwork_cache").apply { mkdirs() }
    }

    fun extract(candidate: AudioCandidate, existing: TrackEntity? = null): TrackEntity? {
        val id = existing?.id ?: stableHash(candidate.contentUri.toString())
        val ext = SupportedAudioFormats.extensionOf(candidate.displayName)
        val retriever = MediaMetadataRetriever()

        var title: String? = null
        var artist: String? = null
        var album: String? = null
        var albumArtist: String? = null
        var genre: String? = null
        var durationMs: Long = candidate.mediaStoreDurationMs ?: 0L
        var trackNumber: Int? = candidate.mediaStoreTrackNumber?.takeIf { it > 0 }
        var year: Int? = candidate.mediaStoreYear?.takeIf { it > 0 }
        var bitrateKbps: Int? = null
        var sampleRateHz: Int? = null
        var bitDepth: Int? = null
        var retrieverMime: String? = null
        var embeddedArtBytes: ByteArray? = null

        var openedSuccessfully = false
        try {
            retriever.setDataSource(context, candidate.contentUri)
            openedSuccessfully = true

            title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.cleanTag()
            artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)?.cleanTag()
            album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)?.cleanTag()
            albumArtist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)?.cleanTag()
            genre = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE)?.cleanTag()
            retrieverMime = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)?.cleanTag()

            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.let {
                if (it > 0L) durationMs = it
            }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER)?.let { raw ->
                // Handles "3/12" or "3"
                raw.substringBefore('/').trim().toIntOrNull()?.takeIf { it > 0 }?.let { trackNumber = it }
            }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_YEAR)?.let { raw ->
                raw.take(4).toIntOrNull()?.takeIf { it in 1900..2100 }?.let { year = it }
            }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toLongOrNull()?.let { bps ->
                if (bps > 0L) bitrateKbps = (bps / 1000L).toInt().takeIf { it > 0 }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_SAMPLERATE)?.toIntOrNull()?.let {
                    if (it > 0) sampleRateHz = it
                }
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITS_PER_SAMPLE)?.toIntOrNull()?.let {
                    if (it > 0) bitDepth = it
                }
            }
            embeddedArtBytes = retriever.embeddedPicture
        } catch (_: Throwable) {
            // Corrupted or unsupported container — still check header parser below before discarding
        } finally {
            try {
                retriever.release()
            } catch (_: Throwable) {
                // Ignore release errors
            }
        }

        // Inspect raw container header to determine true ALAC vs AAC codec & exact FLAC/WAV sample rate/bit depth
        var prefixBytes: ByteArray? = null
        val parsedHeader = try {
            context.contentResolver.openInputStream(candidate.contentUri)?.use { stream ->
                val buffer = ByteArray(256 * 1024)
                var total = 0
                while (total < buffer.size) {
                    val read = stream.read(buffer, total, buffer.size - total)
                    if (read <= 0) break
                    total += read
                }
                val slice = if (total == buffer.size) buffer else buffer.copyOf(total)
                prefixBytes = slice
                AudioHeaderParser.parseBytes(slice, ext)
            } ?: ParsedAudioHeader()
        } catch (_: Throwable) {
            ParsedAudioHeader()
        }

        // Non-destructively read ReplayGain tags (reuse header prefix first to halve IPC opens)
        val initialRg = prefixBytes?.takeIf { it.isNotEmpty() }?.let { bytes ->
            ReplayGainParser.parseStream(bytes.inputStream(), ext)
        } ?: com.example.domain.model.ReplayGainInfo()
        val replayGain = if (initialRg.hasAnyTag || (prefixBytes != null && prefixBytes!!.size < 256 * 1024)) {
            initialRg
        } else {
            try {
                context.contentResolver.openInputStream(candidate.contentUri)?.use { stream ->
                    ReplayGainParser.parseStream(stream, ext)
                } ?: initialRg
            } catch (_: Throwable) {
                initialRg
            }
        }

        // If neither retriever nor binary header could open/validate the file, treat as unreadable
        if (!openedSuccessfully && parsedHeader.codec == null) {
            return null
        }

        val finalCodec = parsedHeader.codec
            ?: SupportedAudioFormats.codecFromHint(candidate.displayName, retrieverMime ?: candidate.mimeType)
        val finalSampleRate = sampleRateHz ?: parsedHeader.sampleRateHz
        val finalBitDepth = bitDepth ?: parsedHeader.bitDepth
        val finalBitrate = bitrateKbps ?: parsedHeader.bitrateKbps
        val finalChannels = parsedHeader.channelCount ?: existing?.channelCount
        val containerLabel = parsedHeader.containerLabel ?: ext?.uppercase(Locale.ROOT)

        val fallbackTitle = candidate.mediaStoreTitle?.cleanTag()
            ?: candidate.displayName.substringBeforeLast('.').trim().ifBlank { candidate.displayName }

        val resolvedTitle = title ?: fallbackTitle
        val resolvedArtist = artist ?: candidate.mediaStoreArtist?.cleanTag()
        val resolvedAlbum = album ?: candidate.mediaStoreAlbum?.cleanTag()

        // Never invent missing metadata; keep grouping keys deterministic
        val artistKey = "art_" + stableHash((albumArtist ?: resolvedArtist ?: "__unknown_artist__").lowercase(Locale.ROOT))
        val albumKey = "alb_" + stableHash(
            "${(resolvedAlbum ?: "__unknown_album__").lowercase(Locale.ROOT)}|${(albumArtist ?: resolvedArtist ?: "").lowercase(Locale.ROOT)}"
        )

        val artworkUri = saveEmbeddedArtworkIfPresent(id, embeddedArtBytes)
            ?: existing?.artworkUri?.takeIf { it.isNotBlank() }
            ?: candidate.mediaStoreAlbumArtUri

        val fingerprint = buildFingerprint(
            displayName = candidate.displayName,
            fileSizeBytes = candidate.fileSizeBytes,
            durationMs = durationMs,
            title = resolvedTitle,
            artist = resolvedArtist,
        )

        return TrackEntity(
            id = id,
            contentUri = candidate.contentUri.toString(),
            fingerprint = fingerprint,
            sourceType = candidate.sourceType,
            title = resolvedTitle,
            artistId = artistKey,
            artist = resolvedArtist,
            albumId = albumKey,
            album = resolvedAlbum,
            albumArtist = albumArtist,
            genre = genre,
            durationMs = durationMs.coerceAtLeast(0L),
            trackNumber = trackNumber,
            year = year,
            folderPath = candidate.folderPath,
            folderDisplayName = candidate.folderDisplayName,
            displayName = candidate.displayName,
            mimeType = retrieverMime ?: candidate.mimeType,
            fileSizeBytes = candidate.fileSizeBytes,
            dateAddedSeconds = existing?.dateAddedSeconds?.takeIf { it > 0L } ?: candidate.dateAddedSeconds,
            dateModifiedSeconds = candidate.dateModifiedSeconds,
            codec = finalCodec.name,
            bitDepth = finalBitDepth,
            sampleRateHz = finalSampleRate,
            bitrateKbps = finalBitrate,
            channelCount = finalChannels,
            containerLabel = containerLabel,
            replayGainTrackDb = replayGain.trackGainDb,
            replayGainAlbumDb = replayGain.albumGainDb,
            replayGainTrackPeak = replayGain.trackPeak,
            replayGainAlbumPeak = replayGain.albumPeak,
            artworkUri = artworkUri,
            isFavorite = existing?.isFavorite ?: false,
            playCount = existing?.playCount ?: 0,
            lastPlayedAt = existing?.lastPlayedAt,
        )
    }

    private fun saveEmbeddedArtworkIfPresent(trackId: String, artBytes: ByteArray?): String? {
        if (artBytes == null || artBytes.isEmpty()) return null
        val targetFile = File(artworkCacheDir, "$trackId.jpg")
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(artBytes, 0, artBytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var sampleSize = 1
            while (bounds.outWidth / sampleSize > 640 || bounds.outHeight / sampleSize > 640) {
                sampleSize *= 2
            }
            val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val bitmap = BitmapFactory.decodeByteArray(artBytes, 0, artBytes.size, options) ?: return null
            try {
                FileOutputStream(targetFile).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 86, out)
                }
            } finally {
                bitmap.recycle()
            }
            Uri.fromFile(targetFile).toString()
        } catch (_: Throwable) {
            null
        }
    }

    private fun String.cleanTag(): String? =
        trim().takeIf { it.isNotEmpty() && !it.equals("<unknown>", ignoreCase = true) }

    companion object {
        fun buildFingerprint(
            displayName: String,
            fileSizeBytes: Long,
            durationMs: Long,
            title: String?,
            artist: String?,
        ): String {
            val normalizedDurationSec = (durationMs / 1000L).coerceAtLeast(0L)
            val key = if (fileSizeBytes > 0L) {
                "${displayName.lowercase(Locale.ROOT)}|$fileSizeBytes|$normalizedDurationSec"
            } else {
                "${(title ?: displayName).lowercase(Locale.ROOT)}|${(artist ?: "").lowercase(Locale.ROOT)}|$normalizedDurationSec"
            }
            return stableHash(key)
        }

        fun stableHash(input: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
            return digest.take(12).joinToString("") { "%02x".format(it) }
        }
    }
}
