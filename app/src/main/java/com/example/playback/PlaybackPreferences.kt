package com.example.playback

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.eq.EqPresetRepository
import com.example.discord.DiscordConfiguration
import com.example.domain.model.AdvancedAudioSettings
import com.example.domain.model.BuiltInEqPresets
import com.example.domain.model.DiscordConfig
import com.example.domain.model.EqMode
import com.example.domain.model.EqualizerState
import com.example.domain.model.ListeningStatsConfig
import com.example.domain.model.RepeatMode
import com.example.domain.model.ReplayGainMode
import androidx.datastore.preferences.core.floatPreferencesKey
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.playbackDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "azureus_playback_state"
)

data class PersistedPlaybackState(
    val lastTrackId: String? = null,
    val lastPositionMs: Long = 0L,
    val queueTrackIds: List<String> = emptyList(),
    val sourceLabel: String = "Library",
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
)

/**
 * Persists playback queue, position, and advanced audio preferences across app restarts
 * using DataStore Preferences. Restoring never auto-resumes audio without explicit user action.
 */
class PlaybackPreferences(private val context: Context) {

    private object Keys {
        val LAST_TRACK_ID = stringPreferencesKey("last_track_id")
        val LAST_POSITION_MS = longPreferencesKey("last_position_ms")
        val QUEUE_TRACK_IDS = stringPreferencesKey("queue_track_ids")
        val SOURCE_LABEL = stringPreferencesKey("source_label")
        val SHUFFLE_ENABLED = booleanPreferencesKey("shuffle_enabled")
        val REPEAT_MODE = intPreferencesKey("repeat_mode")

        // Step 04 Advanced Audio settings
        val GAPLESS_ENABLED = booleanPreferencesKey("gapless_enabled")
        val CROSSFADE_ENABLED = booleanPreferencesKey("crossfade_enabled")
        val CROSSFADE_DURATION_SEC = intPreferencesKey("crossfade_duration_sec")
        val REPLAY_GAIN_MODE = intPreferencesKey("replay_gain_mode")
        val PLAYBACK_SPEED = floatPreferencesKey("playback_speed")

        // Step 05/06 Equalizer state
        val EQ_ENABLED = booleanPreferencesKey("eq_enabled")
        val EQ_MODE = stringPreferencesKey("eq_mode")
        val EQ_PREAMP_DB = floatPreferencesKey("eq_preamp_db")
        val EQ_GRAPHIC_BANDS = stringPreferencesKey("eq_graphic_bands")
        val EQ_PARAMETRIC_FILTERS = stringPreferencesKey("eq_parametric_filters")
        val EQ_ACTIVE_PRESET_ID = stringPreferencesKey("eq_active_preset_id")
        val EQ_ACTIVE_PRESET_NAME = stringPreferencesKey("eq_active_preset_name")

        // Discord Rich Presence settings
        val DISCORD_ENABLED = booleanPreferencesKey("discord_enabled")
        val DISCORD_APP_ID = stringPreferencesKey("discord_application_id")
        val DISCORD_INCLUDE_ALBUM = booleanPreferencesKey("discord_include_album")
        val DISCORD_SHOW_ELAPSED = booleanPreferencesKey("discord_show_elapsed")

        // Listening Statistics thresholds
        val STATS_MIN_THRESHOLD_SEC = intPreferencesKey("stats_min_threshold_sec")
        val STATS_MIN_THRESHOLD_PERCENT = intPreferencesKey("stats_min_threshold_percent")
    }

    val stateFlow = context.playbackDataStore.data.map { prefs ->
        val rawQueue = prefs[Keys.QUEUE_TRACK_IDS].orEmpty()
        val ids = if (rawQueue.isBlank()) emptyList() else rawQueue.split(QUEUE_DELIMITER).filter { it.isNotBlank() }
        val repeatOrdinal = prefs[Keys.REPEAT_MODE] ?: RepeatMode.OFF.ordinal
        val repeat = RepeatMode.entries.getOrElse(repeatOrdinal) { RepeatMode.OFF }
        PersistedPlaybackState(
            lastTrackId = prefs[Keys.LAST_TRACK_ID]?.takeIf { it.isNotBlank() },
            lastPositionMs = (prefs[Keys.LAST_POSITION_MS] ?: 0L).coerceAtLeast(0L),
            queueTrackIds = ids,
            sourceLabel = prefs[Keys.SOURCE_LABEL]?.takeIf { it.isNotBlank() } ?: "Library",
            shuffleEnabled = prefs[Keys.SHUFFLE_ENABLED] ?: false,
            repeatMode = repeat,
        )
    }

    val audioSettingsFlow = context.playbackDataStore.data.map { prefs ->
        val rgOrdinal = prefs[Keys.REPLAY_GAIN_MODE] ?: ReplayGainMode.OFF.ordinal
        val rgMode = ReplayGainMode.entries.getOrElse(rgOrdinal) { ReplayGainMode.OFF }
        val rawSpeed = prefs[Keys.PLAYBACK_SPEED] ?: 1.0f
        val rawCrossfade = prefs[Keys.CROSSFADE_DURATION_SEC] ?: 4
        AdvancedAudioSettings(
            gaplessEnabled = prefs[Keys.GAPLESS_ENABLED] ?: true,
            crossfadeEnabled = prefs[Keys.CROSSFADE_ENABLED] ?: false,
            crossfadeDurationSec = AdvancedAudioSettings.clampCrossfadeSec(rawCrossfade),
            replayGainMode = rgMode,
            playbackSpeed = AdvancedAudioSettings.clampSpeed(rawSpeed),
        )
    }

    suspend fun readSnapshot(): PersistedPlaybackState = stateFlow.first()

    suspend fun readAudioSettings(): AdvancedAudioSettings = audioSettingsFlow.first()

    val equalizerStateFlow = context.playbackDataStore.data.map { prefs ->
        val modeRaw = prefs[Keys.EQ_MODE] ?: EqMode.GRAPHIC.name
        val mode = EqMode.entries.firstOrNull { it.name == modeRaw } ?: EqMode.GRAPHIC
        val bandsJson = prefs[Keys.EQ_GRAPHIC_BANDS]
        val filtersJson = prefs[Keys.EQ_PARAMETRIC_FILTERS]
        EqualizerState(
            isEnabled = prefs[Keys.EQ_ENABLED] ?: false,
            mode = mode,
            preampDb = prefs[Keys.EQ_PREAMP_DB] ?: 0f,
            graphicBands10 = if (bandsJson.isNullOrBlank()) List(10) { 0f }
            else EqPresetRepository.decodeBandsJson(bandsJson),
            parametricFilters = if (filtersJson.isNullOrBlank()) emptyList()
            else EqPresetRepository.decodeFiltersJson(filtersJson),
            activePresetId = prefs[Keys.EQ_ACTIVE_PRESET_ID] ?: BuiltInEqPresets.FLAT_ID,
            activePresetName = prefs[Keys.EQ_ACTIVE_PRESET_NAME] ?: "Flat",
        )
    }

    suspend fun readEqualizerState(): EqualizerState = equalizerStateFlow.first()

    suspend fun saveEqualizerState(state: EqualizerState) {
        context.playbackDataStore.edit { prefs ->
            prefs[Keys.EQ_ENABLED] = state.isEnabled
            prefs[Keys.EQ_MODE] = state.mode.name
            prefs[Keys.EQ_PREAMP_DB] = state.preampDb
            prefs[Keys.EQ_GRAPHIC_BANDS] = EqPresetRepository.encodeBandsJson(state.normalizedBands10)
            prefs[Keys.EQ_PARAMETRIC_FILTERS] = EqPresetRepository.encodeFiltersJson(state.parametricFilters)
            if (state.activePresetId.isNullOrBlank()) prefs.remove(Keys.EQ_ACTIVE_PRESET_ID)
            else prefs[Keys.EQ_ACTIVE_PRESET_ID] = state.activePresetId
            if (state.activePresetName.isNullOrBlank()) prefs.remove(Keys.EQ_ACTIVE_PRESET_NAME)
            else prefs[Keys.EQ_ACTIVE_PRESET_NAME] = state.activePresetName
        }
    }

    val discordConfigFlow = context.playbackDataStore.data.map { prefs ->
        val storedAppId = prefs[Keys.DISCORD_APP_ID]?.trim().orEmpty()
        val resolvedAppId = if (
            storedAppId.isEmpty() ||
            storedAppId == DiscordConfiguration.UNCONFIGURED_PLACEHOLDER ||
            storedAppId.all { it == '0' }
        ) {
            DiscordConfiguration.DISCORD_APPLICATION_ID
        } else {
            storedAppId
        }
        DiscordConfig(
            enabled = prefs[Keys.DISCORD_ENABLED] ?: false,
            applicationId = resolvedAppId,
            includeAlbumName = prefs[Keys.DISCORD_INCLUDE_ALBUM] ?: true,
            showElapsedTime = prefs[Keys.DISCORD_SHOW_ELAPSED] ?: true,
        )
    }

    suspend fun readDiscordConfig(): DiscordConfig = discordConfigFlow.first()

    suspend fun saveDiscordConfig(config: DiscordConfig) {
        context.playbackDataStore.edit { prefs ->
            prefs[Keys.DISCORD_ENABLED] = config.enabled
            prefs[Keys.DISCORD_APP_ID] = config.trimmedApplicationId.ifBlank {
                DiscordConfiguration.DISCORD_APPLICATION_ID
            }
            prefs[Keys.DISCORD_INCLUDE_ALBUM] = config.includeAlbumName
            prefs[Keys.DISCORD_SHOW_ELAPSED] = config.showElapsedTime
        }
    }

    val listeningStatsConfigFlow = context.playbackDataStore.data.map { prefs ->
        ListeningStatsConfig(
            minPlayThresholdSeconds = (prefs[Keys.STATS_MIN_THRESHOLD_SEC]
                ?: ListeningStatsConfig.DEFAULT_MIN_THRESHOLD_SECONDS).coerceIn(5, 300),
            minPlayThresholdPercent = (prefs[Keys.STATS_MIN_THRESHOLD_PERCENT]
                ?: ListeningStatsConfig.DEFAULT_MIN_THRESHOLD_PERCENT).coerceIn(10, 100),
        )
    }

    suspend fun readListeningStatsConfig(): ListeningStatsConfig = listeningStatsConfigFlow.first()

    suspend fun saveListeningStatsConfig(config: ListeningStatsConfig) {
        context.playbackDataStore.edit { prefs ->
            prefs[Keys.STATS_MIN_THRESHOLD_SEC] = config.clampedSeconds
            prefs[Keys.STATS_MIN_THRESHOLD_PERCENT] = config.clampedPercent
        }
    }

    suspend fun save(state: PersistedPlaybackState) {
        context.playbackDataStore.edit { prefs ->
            if (state.lastTrackId.isNullOrBlank()) {
                prefs.remove(Keys.LAST_TRACK_ID)
            } else {
                prefs[Keys.LAST_TRACK_ID] = state.lastTrackId
            }
            prefs[Keys.LAST_POSITION_MS] = state.lastPositionMs.coerceAtLeast(0L)
            prefs[Keys.QUEUE_TRACK_IDS] = state.queueTrackIds.joinToString(QUEUE_DELIMITER)
            prefs[Keys.SOURCE_LABEL] = state.sourceLabel.ifBlank { "Library" }
            prefs[Keys.SHUFFLE_ENABLED] = state.shuffleEnabled
            prefs[Keys.REPEAT_MODE] = state.repeatMode.ordinal
        }
    }

    suspend fun saveAudioSettings(settings: AdvancedAudioSettings) {
        context.playbackDataStore.edit { prefs ->
            prefs[Keys.GAPLESS_ENABLED] = settings.gaplessEnabled
            prefs[Keys.CROSSFADE_ENABLED] = settings.crossfadeEnabled
            prefs[Keys.CROSSFADE_DURATION_SEC] = AdvancedAudioSettings.clampCrossfadeSec(settings.crossfadeDurationSec)
            prefs[Keys.REPLAY_GAIN_MODE] = settings.replayGainMode.ordinal
            prefs[Keys.PLAYBACK_SPEED] = AdvancedAudioSettings.clampSpeed(settings.playbackSpeed)
        }
    }

    suspend fun updatePosition(positionMs: Long, trackId: String?) {
        context.playbackDataStore.edit { prefs ->
            if (!trackId.isNullOrBlank()) {
                prefs[Keys.LAST_TRACK_ID] = trackId
            }
            prefs[Keys.LAST_POSITION_MS] = positionMs.coerceAtLeast(0L)
        }
    }

    companion object {
        private const val QUEUE_DELIMITER = "\u001F"
    }
}
