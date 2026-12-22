package com.example.playback

import androidx.media3.common.PlaybackException
import com.example.domain.model.PlaybackError
import java.io.FileNotFoundException

/**
 * Translates Media3 [PlaybackException] errors into clear, actionable user-facing messages.
 */
object PlaybackErrorMapper {

    fun map(error: PlaybackException, trackTitle: String? = null): PlaybackError {
        val cause = error.cause
        val prefix = trackTitle?.takeIf { it.isNotBlank() }?.let { "\"$it\": " }.orEmpty()

        return when {
            cause is FileNotFoundException ||
                error.errorCode == PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND -> {
                PlaybackError.MissingOrDenied(
                    message = "${prefix}This audio file could not be found. It may have been moved or deleted.",
                    trackTitle = trackTitle,
                )
            }

            cause is SecurityException ||
                error.errorCode == PlaybackException.ERROR_CODE_IO_NO_PERMISSION -> {
                PlaybackError.MissingOrDenied(
                    message = "${prefix}Permission to read this file is no longer granted. Rescan or re-import it.",
                    trackTitle = trackTitle,
                )
            }

            error.errorCode == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED ||
                error.errorCode == PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED ||
                error.errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED ||
                error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED -> {
                PlaybackError.UnsupportedCodec(
                    message = "${prefix}This device does not support decoding this audio format.",
                    trackTitle = trackTitle,
                )
            }

            error.errorCode == PlaybackException.ERROR_CODE_DECODING_FAILED ||
                error.errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES ||
                error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED ||
                error.errorCode == PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED -> {
                PlaybackError.CorruptedOrUnreadable(
                    message = "${prefix}The audio file appears corrupted or cannot be decoded safely.",
                    trackTitle = trackTitle,
                )
            }

            error.errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED ||
                error.errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED ||
                error.errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_OFFLOAD_INIT_FAILED ||
                error.errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_OFFLOAD_WRITE_FAILED -> {
                PlaybackError.AudioOutputError(
                    message = "${prefix}Unable to initialize audio output on the current device route.",
                    trackTitle = trackTitle,
                )
            }

            else -> {
                PlaybackError.Generic(
                    message = "${prefix}${error.localizedMessage ?: "Playback stopped unexpectedly."}",
                    trackTitle = trackTitle,
                )
            }
        }
    }
}
