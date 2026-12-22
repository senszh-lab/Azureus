package com.example.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.extensions.ExtensionDownloadManager
import com.example.data.extensions.ExtensionJsRuntime
import com.example.data.extensions.MornyeRegistryParser
import com.example.data.extensions.ProviderAdapter
import com.example.data.extensions.RepositoryManager
import com.example.data.extensions.RoomExtensionStorageBridge
import com.example.data.extensions.SflxPackageManager
import com.example.data.local.AzureusDatabase
import com.example.domain.model.DiscoveryEntityType
import com.example.domain.model.DiscoveryResultItem
import com.example.domain.model.ExtensionCatalogItem
import com.example.domain.model.ExtensionCategory
import com.example.domain.model.ExtensionDownloadItem
import com.example.domain.model.ExtensionInstallState
import com.example.domain.model.ExtensionRepositoryInfo
import com.example.domain.model.InstalledExtension
import com.example.domain.model.MornyeOfficialConfig
import com.example.domain.model.RegistryExtensionEntry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class DiscoverSection(val label: String) {
    DISCOVER("Discover"),
    EXTENSIONS("Extensions"),
    REPOSITORY("Repository"),
    DOWNLOADS("Downloads"),
}

data class ExtensionsUiState(
    val activeSection: DiscoverSection = DiscoverSection.DISCOVER,
    val selectedCategory: ExtensionCategory = ExtensionCategory.ALL,
    val repositories: List<ExtensionRepositoryInfo> = emptyList(),
    val catalogItems: List<ExtensionCatalogItem> = emptyList(),
    val installedExtensions: List<InstalledExtension> = emptyList(),
    val downloads: List<ExtensionDownloadItem> = emptyList(),
    val installingIds: Set<String> = emptySet(),
    val isRefreshingRepos: Boolean = false,
    val searchQuery: String = "",
    val searchEntityType: DiscoveryEntityType = DiscoveryEntityType.TRACK,
    val selectedProviderFilterId: String? = null,
    val isSearching: Boolean = false,
    val searchResults: List<DiscoveryResultItem> = emptyList(),
    val searchErrors: List<String> = emptyList(),
    val hasSearched: Boolean = false,
    val statusMessage: String? = null,
    val selectedDetailItem: ExtensionCatalogItem? = null,
    val selectedDiscoveryItem: DiscoveryResultItem? = null,
) {
    val updatesCount: Int get() = catalogItems.count { it.installState == ExtensionInstallState.UPDATE_AVAILABLE }
    val activeDownloadsCount: Int
        get() = downloads.count {
            it.status.name == "QUEUED" || it.status.name == "RUNNING" || it.status.name == "PAUSED"
        }
}

class ExtensionsViewModel(
    private val database: AzureusDatabase,
    private val repositoryManager: RepositoryManager,
    private val packageManager: SflxPackageManager,
    private val providerAdapter: ProviderAdapter,
    private val downloadManager: ExtensionDownloadManager,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ExtensionsUiState())
    val uiState: StateFlow<ExtensionsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            repositoryManager.ensureOfficialRepositorySeeded()
        }

        viewModelScope.launch {
            combine(
                repositoryManager.repositories,
                repositoryManager.registryEntries,
                providerAdapter.installedExtensions,
                downloadManager.downloads,
            ) { repos, entries, installed, downloads ->
                CombinedExtensionData(repos, entries, installed, downloads)
            }.collect { data ->
                val installing = _uiState.value.installingIds
                val installedMap = data.installed.associateBy { it.id }
                val catalog = data.entries.map { entry ->
                    val inst = installedMap[entry.id]
                    val compatibility = MornyeRegistryParser.evaluateRegistryCompatibility(entry)
                    val state = when {
                        entry.id in installing -> ExtensionInstallState.INSTALLING
                        entry.isPythonRuntime -> ExtensionInstallState.UNSUPPORTED
                        inst != null && MornyeRegistryParser.isNewerVersion(entry.version, inst.version) ->
                            ExtensionInstallState.UPDATE_AVAILABLE
                        inst != null -> ExtensionInstallState.INSTALLED
                        else -> ExtensionInstallState.NOT_INSTALLED
                    }
                    ExtensionCatalogItem(
                        entry = entry,
                        installed = inst,
                        installState = state,
                        compatibility = compatibility,
                    )
                }

                _uiState.update { current ->
                    val refreshedDetail = current.selectedDetailItem?.let { prev ->
                        catalog.firstOrNull { it.entry.id == prev.entry.id && it.entry.repositoryId == prev.entry.repositoryId }
                    }
                    current.copy(
                        repositories = data.repos,
                        catalogItems = catalog,
                        installedExtensions = data.installed,
                        downloads = data.downloads,
                        selectedDetailItem = refreshedDetail,
                    )
                }
            }
        }
    }

    fun selectSection(section: DiscoverSection) {
        _uiState.update { it.copy(activeSection = section) }
    }

    fun selectCategory(category: ExtensionCategory) {
        _uiState.update { it.copy(selectedCategory = category) }
    }

    fun openExtensionDetails(item: ExtensionCatalogItem) {
        _uiState.update { it.copy(selectedDetailItem = item) }
    }

    fun closeExtensionDetails() {
        _uiState.update { it.copy(selectedDetailItem = null) }
    }

    fun openDiscoveryDetails(item: DiscoveryResultItem) {
        _uiState.update { it.copy(selectedDiscoveryItem = item) }
    }

    fun closeDiscoveryDetails() {
        _uiState.update { it.copy(selectedDiscoveryItem = null) }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun selectSearchEntityType(type: DiscoveryEntityType) {
        _uiState.update { it.copy(searchEntityType = type) }
    }

    fun selectProviderFilter(providerId: String?) {
        _uiState.update { it.copy(selectedProviderFilterId = providerId) }
    }

    fun refreshAllRepositories() {
        if (_uiState.value.isRefreshingRepos) return
        _uiState.update { it.copy(isRefreshingRepos = true) }
        viewModelScope.launch {
            val outcomes = repositoryManager.refreshAllEnabled()
            val failures = outcomes.values.count { it.isFailure }
            val totalExtensions = outcomes.values.mapNotNull { it.getOrNull()?.extensions?.size }.sum()
            val message = when {
                outcomes.isEmpty() -> "No enabled repositories to sync."
                failures == outcomes.size -> outcomes.values.firstNotNullOfOrNull { it.exceptionOrNull()?.message }
                    ?: "Failed to reach repository."
                failures > 0 -> "Synced $totalExtensions extensions ($failures repo error)."
                else -> "Synced $totalExtensions extensions from Mornye registry."
            }
            _uiState.update { it.copy(isRefreshingRepos = false, statusMessage = message) }
        }
    }

    fun refreshRepository(repoId: String) {
        if (_uiState.value.isRefreshingRepos) return
        _uiState.update { it.copy(isRefreshingRepos = true) }
        viewModelScope.launch {
            val res = repositoryManager.refreshRepository(repoId)
            val msg = res.fold(
                onSuccess = { parsed ->
                    if (parsed.rejectedPythonCount > 0) {
                        "Synced ${parsed.extensions.size} JS extensions (${parsed.rejectedPythonCount} Python skipped)."
                    } else {
                        "Synced ${parsed.extensions.size} extensions."
                    }
                },
                onFailure = { err -> err.message ?: "Failed to refresh repository." },
            )
            _uiState.update { it.copy(isRefreshingRepos = false, statusMessage = msg) }
        }
    }

    fun addCustomRepository(name: String, url: String) {
        viewModelScope.launch {
            val res = repositoryManager.addCustomRepository(name, url)
            val msg = res.fold(
                onSuccess = { info -> "Added '${info.name}' (${info.extensionCount} extensions)." },
                onFailure = { err -> err.message ?: "Unable to add repository." },
            )
            _uiState.update { it.copy(statusMessage = msg) }
        }
    }

    fun removeCustomRepository(repoId: String) {
        viewModelScope.launch {
            repositoryManager.removeCustomRepository(repoId)
            _uiState.update { it.copy(statusMessage = "Repository removed.") }
        }
    }

    fun installOrUpdateExtension(entry: RegistryExtensionEntry) {
        if (entry.id in _uiState.value.installingIds) return
        _uiState.update { it.copy(installingIds = it.installingIds + entry.id) }
        viewModelScope.launch {
            val res = packageManager.installFromRegistry(entry)
            _uiState.update { current ->
                val msg = res.fold(
                    onSuccess = { "${it.manifest.displayName} v${it.manifest.version} installed (${it.compatibility.status.label})." },
                    onFailure = { err -> "Install failed: ${err.message ?: "unknown error"}" },
                )
                current.copy(
                    installingIds = current.installingIds - entry.id,
                    statusMessage = msg,
                )
            }
        }
    }

    fun uninstallExtension(extensionId: String, displayName: String) {
        viewModelScope.launch {
            val res = packageManager.uninstall(extensionId)
            val msg = res.fold(
                onSuccess = { "Uninstalled $displayName." },
                onFailure = { err -> err.message ?: "Failed to uninstall $displayName." },
            )
            _uiState.update { it.copy(statusMessage = msg, selectedDetailItem = null) }
        }
    }

    fun rollbackExtension(extensionId: String) {
        viewModelScope.launch {
            val res = packageManager.rollback(extensionId)
            val msg = res.fold(
                onSuccess = { "Rolled back ${it.displayName} to v${it.version}." },
                onFailure = { err -> err.message ?: "Rollback unavailable." },
            )
            _uiState.update { it.copy(statusMessage = msg) }
        }
    }

    fun setExtensionEnabled(extensionId: String, enabled: Boolean) {
        viewModelScope.launch {
            database.installedExtensionDao().setEnabled(extensionId, enabled, System.currentTimeMillis())
        }
    }

    fun setExtensionIncludeInSearch(extensionId: String, include: Boolean) {
        viewModelScope.launch {
            database.installedExtensionDao().setIncludeInSearch(extensionId, include, System.currentTimeMillis())
        }
    }

    fun moveExtensionPriority(extensionId: String, moveUp: Boolean) {
        viewModelScope.launch {
            val ordered = _uiState.value.installedExtensions.sortedBy { it.priority }.toMutableList()
            val idx = ordered.indexOfFirst { it.id == extensionId }
            if (idx < 0) return@launch
            val swapIdx = if (moveUp) idx - 1 else idx + 1
            if (swapIdx !in ordered.indices) return@launch
            val temp = ordered[idx]
            ordered[idx] = ordered[swapIdx]
            ordered[swapIdx] = temp
            val now = System.currentTimeMillis()
            val dao = database.installedExtensionDao()
            ordered.forEachIndexed { index, ext -> dao.setPriority(ext.id, index, now) }
        }
    }

    fun runDiscoverySearch() {
        val state = _uiState.value
        val query = state.searchQuery.trim()
        if (query.isEmpty()) return
        if (state.installedExtensions.none { it.isEnabled && it.includeInSearch }) {
            _uiState.update {
                it.copy(
                    hasSearched = true,
                    searchResults = emptyList(),
                    searchErrors = listOf("No compatible provider extensions are installed and enabled. Visit Extensions to install a provider."),
                )
            }
            return
        }
        _uiState.update { it.copy(isSearching = true, hasSearched = true, searchErrors = emptyList()) }
        viewModelScope.launch {
            val (results, errors) = providerAdapter.searchAcrossProviders(
                query = query,
                entityType = state.searchEntityType,
                providerFilterId = state.selectedProviderFilterId,
            )
            _uiState.update {
                it.copy(
                    isSearching = false,
                    searchResults = results,
                    searchErrors = errors,
                )
            }
        }
    }

    fun requestTrackDownload(item: DiscoveryResultItem) {
        viewModelScope.launch {
            val resolvedRes = providerAdapter.resolveAuthorizedDownload(item.providerId, item.id)
            if (!resolvedRes.isSuccess || resolvedRes.value == null) {
                _uiState.update {
                    it.copy(statusMessage = resolvedRes.error ?: "Download unavailable for this provider.")
                }
                return@launch
            }
            val enqueueRes = downloadManager.enqueueDownload(item, resolvedRes.value)
            val msg = enqueueRes.fold(
                onSuccess = { "Queued '${item.title}' for download." },
                onFailure = { err -> err.message ?: "Unable to queue download." },
            )
            _uiState.update { it.copy(statusMessage = msg, selectedDiscoveryItem = null) }
        }
    }

    fun pauseDownload(id: String) = viewModelScope.launch { downloadManager.pauseDownload(id) }
    fun resumeDownload(id: String) = viewModelScope.launch { downloadManager.resumeDownload(id) }
    fun retryDownload(id: String) = viewModelScope.launch { downloadManager.retryDownload(id) }
    fun cancelDownload(id: String) = viewModelScope.launch { downloadManager.cancelDownload(id) }
    fun clearFinishedDownloads() = viewModelScope.launch { downloadManager.clearFinished() }

    private data class CombinedExtensionData(
        val repos: List<ExtensionRepositoryInfo>,
        val entries: List<RegistryExtensionEntry>,
        val installed: List<InstalledExtension>,
        val downloads: List<ExtensionDownloadItem>,
    )

    class Factory(private val context: Context) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            val appContext = context.applicationContext
            val db = AzureusDatabase.getInstance(appContext)
            val repoMgr = RepositoryManager(db.repositoryDao())
            val pkgMgr = SflxPackageManager(appContext, db.installedExtensionDao())
            val runtime = ExtensionJsRuntime(
                storageBridge = RoomExtensionStorageBridge(db.installedExtensionDao()),
            )
            val adapter = ProviderAdapter(db.installedExtensionDao(), runtime)
            val dlMgr = ExtensionDownloadManager(appContext, db.extensionDownloadDao())
            return ExtensionsViewModel(db, repoMgr, pkgMgr, adapter, dlMgr) as T
        }
    }
}
