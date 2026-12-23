package com.example.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.AzureusDatabase
import com.example.data.stats.ListeningStatsRepository
import com.example.domain.model.HistoryDateFilter
import com.example.domain.model.ListeningOverview
import com.example.domain.model.ListeningSessionRecord
import com.example.domain.model.ListeningStatsCalculator
import com.example.domain.model.ListeningStatsConfig
import com.example.domain.model.StatsTab
import com.example.domain.model.StatsTimeRange
import com.example.domain.model.YearlyRecap
import com.example.playback.PlaybackPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Calendar

enum class StatsExportFormat(val extension: String, val mimeType: String, val label: String) {
    JSON("json", "application/json", "Statistics (JSON)"),
    CSV("csv", "text/csv", "Listening History (CSV)"),
}

data class ListeningStatsUiState(
    val activeTab: StatsTab = StatsTab.OVERVIEW,
    val selectedRange: StatsTimeRange = StatsTimeRange.WEEKLY,
    val allSessions: List<ListeningSessionRecord> = emptyList(),
    val overview: ListeningOverview = ListeningStatsCalculator.computeOverview(emptyList(), StatsTimeRange.WEEKLY),
    val availableYears: List<Int> = emptyList(),
    val selectedRecapYear: Int = ListeningStatsCalculator.extractYear(System.currentTimeMillis()),
    val yearlyRecap: YearlyRecap = ListeningStatsCalculator.computeYearlyRecap(
        emptyList(),
        ListeningStatsCalculator.extractYear(System.currentTimeMillis()),
    ),
    val historySearchQuery: String = "",
    val historyDateFilter: HistoryDateFilter = HistoryDateFilter.ALL,
    val filteredHistory: List<ListeningSessionRecord> = emptyList(),
    val config: ListeningStatsConfig = ListeningStatsConfig(),
    val isThresholdDialogOpen: Boolean = false,
    val isExportSheetOpen: Boolean = false,
    val isResetConfirmOpen: Boolean = false,
    val statusMessage: String? = null,
    val isLoading: Boolean = true,
)

class ListeningStatsViewModel(
    private val repository: ListeningStatsRepository,
    private val clockMs: () -> Long = System::currentTimeMillis,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ListeningStatsUiState())
    val uiState: StateFlow<ListeningStatsUiState> = _uiState.asStateFlow()

    private var pendingExportPayload: String? = null

    init {
        viewModelScope.launch {
            repository.configFlow.collect { cfg ->
                _uiState.update { it.copy(config = cfg) }
            }
        }
        viewModelScope.launch {
            repository.sessionsFlow.collect { sessions ->
                _uiState.update { current -> recomputeState(current.copy(allSessions = sessions, isLoading = false)) }
            }
        }
    }

    fun selectTab(tab: StatsTab) {
        _uiState.update { it.copy(activeTab = tab) }
    }

    fun selectRange(range: StatsTimeRange) {
        _uiState.update { current ->
            val overview = ListeningStatsCalculator.computeOverview(current.allSessions, range, clockMs())
            current.copy(selectedRange = range, overview = overview)
        }
    }

    fun selectRecapYear(year: Int) {
        _uiState.update { current ->
            current.copy(
                selectedRecapYear = year,
                yearlyRecap = ListeningStatsCalculator.computeYearlyRecap(current.allSessions, year),
            )
        }
    }

    fun updateHistorySearch(query: String) {
        _uiState.update { current ->
            val next = current.copy(historySearchQuery = query)
            next.copy(filteredHistory = filterHistory(next.allSessions, query, next.historyDateFilter, clockMs()))
        }
    }

    fun selectHistoryDateFilter(filter: HistoryDateFilter) {
        _uiState.update { current ->
            val next = current.copy(historyDateFilter = filter)
            next.copy(filteredHistory = filterHistory(next.allSessions, next.historySearchQuery, filter, clockMs()))
        }
    }

    fun openThresholdDialog() {
        _uiState.update { it.copy(isThresholdDialogOpen = true) }
    }

    fun dismissThresholdDialog() {
        _uiState.update { it.copy(isThresholdDialogOpen = false) }
    }

    fun saveThresholds(minSeconds: Int, minPercent: Int) {
        val updated = ListeningStatsConfig(
            minPlayThresholdSeconds = minSeconds.coerceIn(5, 300),
            minPlayThresholdPercent = minPercent.coerceIn(10, 100),
        )
        _uiState.update { it.copy(config = updated, isThresholdDialogOpen = false) }
        viewModelScope.launch {
            try {
                repository.saveConfig(updated)
                _uiState.update { it.copy(statusMessage = "Play threshold updated.") }
            } catch (e: Throwable) {
                _uiState.update { it.copy(statusMessage = e.message ?: "Unable to save threshold.") }
            }
        }
    }

    fun openExportSheet() {
        _uiState.update { it.copy(isExportSheetOpen = true) }
    }

    fun dismissExportSheet() {
        _uiState.update { it.copy(isExportSheetOpen = false) }
    }

    fun openResetConfirm() {
        _uiState.update { it.copy(isResetConfirmOpen = true) }
    }

    fun dismissResetConfirm() {
        _uiState.update { it.copy(isResetConfirmOpen = false) }
    }

    fun resetAllStatistics() {
        _uiState.update { it.copy(isResetConfirmOpen = false) }
        viewModelScope.launch {
            try {
                repository.clearAllStatistics()
                _uiState.update { it.copy(statusMessage = "Listening statistics cleared. Library and settings preserved.") }
            } catch (e: Throwable) {
                _uiState.update { it.copy(statusMessage = e.message ?: "Unable to clear listening statistics.") }
            }
        }
    }

    suspend fun prepareExport(format: StatsExportFormat): String {
        val payload = when (format) {
            StatsExportFormat.JSON -> repository.exportStatisticsJson()
            StatsExportFormat.CSV -> repository.exportHistoryCsv()
        }
        pendingExportPayload = payload
        _uiState.update { it.copy(isExportSheetOpen = false) }
        val stamp = ListeningStatsCalculator.formatDateKey(clockMs())
        return when (format) {
            StatsExportFormat.JSON -> "azureus_listening_stats_$stamp.json"
            StatsExportFormat.CSV -> "azureus_listening_history_$stamp.csv"
        }
    }

    fun consumePendingExportPayload(): String? {
        val payload = pendingExportPayload
        pendingExportPayload = null
        return payload
    }

    fun notifyStatus(message: String) {
        _uiState.update { it.copy(statusMessage = message) }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    private fun recomputeState(current: ListeningStatsUiState): ListeningStatsUiState {
        val now = clockMs()
        val sessions = current.allSessions
        val years = sessions.map { it.year }.distinct().sortedDescending()
        val fallbackYear = ListeningStatsCalculator.extractYear(now)
        val effectiveYear = when {
            current.selectedRecapYear in years -> current.selectedRecapYear
            years.isNotEmpty() -> years.first()
            else -> fallbackYear
        }
        return current.copy(
            overview = ListeningStatsCalculator.computeOverview(sessions, current.selectedRange, now),
            availableYears = years,
            selectedRecapYear = effectiveYear,
            yearlyRecap = ListeningStatsCalculator.computeYearlyRecap(sessions, effectiveYear),
            filteredHistory = filterHistory(sessions, current.historySearchQuery, current.historyDateFilter, now),
        )
    }

    private fun filterHistory(
        sessions: List<ListeningSessionRecord>,
        query: String,
        dateFilter: HistoryDateFilter,
        nowMs: Long,
    ): List<ListeningSessionRecord> {
        val startMs = when (dateFilter) {
            HistoryDateFilter.ALL -> Long.MIN_VALUE
            HistoryDateFilter.TODAY -> startOfDay(nowMs, 0)
            HistoryDateFilter.LAST_7_DAYS -> startOfDay(nowMs, -6)
            HistoryDateFilter.LAST_30_DAYS -> startOfDay(nowMs, -29)
        }
        val trimmed = query.trim().lowercase()
        return sessions.filter { s ->
            val inRange = s.startedAtMs >= startMs
            val matchesQuery = trimmed.isEmpty() ||
                s.trackTitle.lowercase().contains(trimmed) ||
                s.artistName.lowercase().contains(trimmed) ||
                s.albumTitle.lowercase().contains(trimmed) ||
                (s.genre?.lowercase()?.contains(trimmed) == true)
            inRange && matchesQuery
        }
    }

    private fun startOfDay(nowMs: Long, offsetDays: Int): Long {
        return Calendar.getInstance().apply {
            timeInMillis = nowMs
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (offsetDays != 0) add(Calendar.DAY_OF_YEAR, offsetDays)
        }.timeInMillis
    }

    class Factory(private val context: Context) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            val appContext = context.applicationContext
            val db = AzureusDatabase.getInstance(appContext)
            val prefs = PlaybackPreferences(appContext)
            val repo = ListeningStatsRepository(db.listeningStatsDao(), prefs)
            return ListeningStatsViewModel(repo) as T
        }
    }
}
