package com.example.data.stats

import com.example.data.local.ListeningSessionEntity
import com.example.data.local.ListeningStatsDao
import com.example.domain.model.ListeningSessionRecord
import com.example.domain.model.ListeningStatsConfig
import com.example.playback.PlaybackPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/**
 * Coordinates persistent listening records in Room and configurable
 * play thresholds in DataStore.
 */
class ListeningStatsRepository(
    private val dao: ListeningStatsDao,
    private val preferences: PlaybackPreferences? = null,
) {
    val sessionsFlow: Flow<List<ListeningSessionRecord>> =
        dao.observeAllSessions().map { list -> list.map { it.toDomain() } }

    val availableYearsFlow: Flow<List<Int>> = dao.observeAvailableYears()

    val configFlow: Flow<ListeningStatsConfig>
        get() = preferences?.listeningStatsConfigFlow
            ?: kotlinx.coroutines.flow.flowOf(ListeningStatsConfig())

    suspend fun upsertSession(record: ListeningSessionRecord) = withContext(Dispatchers.IO) {
        dao.upsertSession(ListeningSessionEntity.fromDomain(record))
    }

    suspend fun getAllSessionsSnapshot(): List<ListeningSessionRecord> = withContext(Dispatchers.IO) {
        dao.getAllSessionsSnapshot().map { it.toDomain() }
    }

    suspend fun readConfig(): ListeningStatsConfig = withContext(Dispatchers.IO) {
        preferences?.readListeningStatsConfig() ?: ListeningStatsConfig()
    }

    suspend fun saveConfig(config: ListeningStatsConfig) = withContext(Dispatchers.IO) {
        preferences?.saveListeningStatsConfig(config)
    }

    suspend fun clearAllStatistics() = withContext(Dispatchers.IO) {
        dao.deleteAllSessions()
    }

    suspend fun exportStatisticsJson(): String = withContext(Dispatchers.IO) {
        val sessions = dao.getAllSessionsSnapshot().map { it.toDomain() }
        val config = preferences?.readListeningStatsConfig() ?: ListeningStatsConfig()
        ListeningStatsExporter.exportStatisticsJson(sessions, config)
    }

    suspend fun exportHistoryCsv(): String = withContext(Dispatchers.IO) {
        val sessions = dao.getAllSessionsSnapshot().map { it.toDomain() }
        ListeningStatsExporter.exportHistoryCsv(sessions)
    }
}
