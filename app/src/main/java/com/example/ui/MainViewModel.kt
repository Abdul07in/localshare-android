package com.example.ui

import android.content.Context
import android.net.Uri
import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.model.AppSettings
import com.example.data.model.ConnectedDevice
import com.example.data.model.FileCategory
import com.example.data.model.FileFilter
import com.example.data.model.FileSortOption
import com.example.data.model.NetworkState
import com.example.data.model.ServerStatus
import com.example.data.model.SharedFileItem
import com.example.data.model.SharedNote
import com.example.data.model.StorageInfo
import com.example.data.model.ThemePreference
import com.example.data.model.TransferItem
import com.example.data.model.TransferStatus
import com.example.data.model.TransferTab
import com.example.data.model.WatchPartyState
import com.example.server.LocalShareController
import com.example.utils.SharedPayload
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class MainUiState(
    val settings: AppSettings = AppSettings(deviceName = defaultModelName()),
    val networkState: NetworkState = NetworkState(),
    val serverStatus: ServerStatus = ServerStatus.STOPPED,
    val serverError: String? = null,
    val activePort: Int = 8080,
    val files: List<SharedFileItem> = emptyList(),
    val filteredFiles: List<SharedFileItem> = emptyList(),
    val activeTransfers: List<TransferItem> = emptyList(),
    val historyTransfers: List<TransferItem> = emptyList(),
    val allTransfers: List<TransferItem> = emptyList(),
    val devices: List<ConnectedDevice> = emptyList(),
    val notes: List<SharedNote> = emptyList(),
    val watchPartyState: WatchPartyState = WatchPartyState(),
    val storageInfo: StorageInfo = StorageInfo(),
    val searchQuery: String = "",
    val fileFilter: FileFilter = FileFilter.ALL,
    val fileSort: FileSortOption = FileSortOption.DATE_DESC,
    val transferTab: TransferTab = TransferTab.ALL,
    val pinVisible: Boolean = true,
) {
    val serverUrl: String?
        get() = networkState.ipAddress?.let { "http://$it:$activePort" }

    val previewUrl: String
        get() = "http://127.0.0.1:$activePort"

    fun activeDeviceCount(nowMs: Long = System.currentTimeMillis()): Int {
        if (serverStatus != ServerStatus.RUNNING) return 0
        return devices.count { com.example.server.SessionRegistry.isDeviceActive(it, nowMs) }
    }

    val connectedDeviceCount: Int
        get() = activeDeviceCount()

    val activeTransferCount: Int
        get() = activeTransfers.count { it.status == TransferStatus.ACTIVE }
}

private fun defaultModelName(): String {
    val model = Build.MODEL?.trim().orEmpty()
    return if (model.isNotEmpty() && model != "unknown") model else "Android Hub"
}

class MainViewModel(
    private val controller: LocalShareController,
) : ViewModel() {

    private val _searchQuery = MutableStateFlow("")
    private val _fileFilter = MutableStateFlow(FileFilter.ALL)
    private val _fileSort = MutableStateFlow(FileSortOption.DATE_DESC)
    private val _transferTab = MutableStateFlow(TransferTab.ALL)
    private val _pinVisible = MutableStateFlow(true)

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private val localFilterFlow = combine(
        _searchQuery,
        _fileFilter,
        _fileSort,
        _transferTab,
        _pinVisible,
    ) { query, filter, sort, tab, pinVis ->
        FilterParams(query, filter, sort, tab, pinVis)
    }

    private val serverMetaFlow = combine(
        controller.settingsFlow,
        controller.networkState,
        controller.serverStatus,
        controller.serverError,
        controller.activePort,
    ) { settings, net, status, error, port ->
        ServerMeta(settings, net, status, error, port)
    }

    private val dataFlow = combine(
        controller.filesFlow,
        controller.activeTransfers,
        controller.transferHistoryFlow,
        controller.devices,
        controller.storageInfo,
    ) { files, active, history, devices, storage ->
        DataBundle(files, active, history, devices, storage)
    }

    val uiState: StateFlow<MainUiState> = combine(
        serverMetaFlow,
        dataFlow,
        localFilterFlow,
        controller.notes,
        controller.watchPartyState,
    ) { meta, data, filters, notes, watchParty ->
        val trimmedQuery = filters.query.trim()
        val filteredFiles = data.files
            .filter { item ->
                val matchesQuery = trimmedQuery.isEmpty() ||
                    item.name.contains(trimmedQuery, ignoreCase = true) ||
                    item.extension.contains(trimmedQuery, ignoreCase = true)
                val matchesFilter = when (filters.filter) {
                    FileFilter.ALL -> true
                    FileFilter.IMAGES -> item.category == FileCategory.IMAGE
                    FileFilter.DOCS -> item.category == FileCategory.DOCUMENT
                    FileFilter.MEDIA -> item.category == FileCategory.VIDEO || item.category == FileCategory.AUDIO
                    FileFilter.ARCHIVES -> item.category == FileCategory.ARCHIVE
                }
                matchesQuery && matchesFilter
            }
            .let { list ->
                when (filters.sort) {
                    FileSortOption.DATE_DESC -> list.sortedByDescending { it.addedAt }
                    FileSortOption.NAME_ASC -> list.sortedBy { it.name.lowercase() }
                    FileSortOption.SIZE_DESC -> list.sortedByDescending { it.sizeBytes }
                }
            }

        val activeIds = data.active.mapTo(HashSet(data.active.size)) { it.id }
        val combinedTransfers = data.active + data.history.filter { it.id !in activeIds }

        MainUiState(
            settings = meta.settings,
            networkState = meta.net,
            serverStatus = meta.status,
            serverError = meta.error,
            activePort = if (meta.status == ServerStatus.RUNNING) meta.port else meta.settings.port,
            files = data.files,
            filteredFiles = filteredFiles,
            activeTransfers = data.active,
            historyTransfers = data.history,
            allTransfers = combinedTransfers,
            devices = data.devices,
            notes = notes,
            watchPartyState = watchParty,
            storageInfo = data.storage,
            searchQuery = filters.query,
            fileFilter = filters.filter,
            fileSort = filters.sort,
            transferTab = filters.tab,
            pinVisible = filters.pinVisible,
        )
    }.flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = MainUiState(),
        )

    fun toggleSharing() {
        when (uiState.value.serverStatus) {
            ServerStatus.RUNNING, ServerStatus.STARTING -> stopSharing()
            ServerStatus.STOPPED, ServerStatus.ERROR -> startSharing()
        }
    }

    fun startSharing() {
        if (uiState.value.serverStatus == ServerStatus.STOPPED ||
            uiState.value.serverStatus == ServerStatus.ERROR
        ) {
            controller.startServer()
        }
    }

    fun stopSharing() {
        if (uiState.value.serverStatus == ServerStatus.RUNNING ||
            uiState.value.serverStatus == ServerStatus.STARTING
        ) {
            controller.stopServer()
            _messages.tryEmit("Sharing stopped")
        }
    }

    fun clearError() = controller.clearError()

    fun refreshNetwork() {
        controller.refreshNetwork()
        _messages.tryEmit("Network status refreshed")
    }

    fun openHotspotSettings(context: Context) {
        controller.openHotspotSettings(context)
    }

    fun togglePinVisibility() {
        _pinVisible.value = !_pinVisible.value
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun updateFileFilter(filter: FileFilter) {
        _fileFilter.value = filter
    }

    fun updateFileSort(sort: FileSortOption) {
        _fileSort.value = sort
    }

    fun updateTransferTab(tab: TransferTab) {
        _transferTab.value = tab
    }

    fun importFiles(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val summary = controller.importFiles(uris)
            val msg = when {
                summary.addedCount == 0 -> "Couldn't add selected files"
                summary.directCount == summary.addedCount ->
                    if (summary.addedCount == 1) "Linked 1 file directly (no copy)"
                    else "Linked ${summary.addedCount} files directly (no copy)"
                summary.copiedFallbackCount > 0 ->
                    "Added ${summary.addedCount} file${if (summary.addedCount == 1) "" else "s"} (copied where direct access wasn't allowed)"
                summary.addedCount == 1 -> "Added 1 file to share"
                else -> "Added ${summary.addedCount} files to share"
            }
            _messages.tryEmit(msg)
        }
    }

    fun deleteFile(fileId: String) {
        viewModelScope.launch {
            if (controller.deleteFile(fileId)) {
                _messages.tryEmit("File deleted")
            }
        }
    }

    fun getDiskFile(item: SharedFileItem) = controller.getShareableDiskFile(item)

    fun parseSafeContentUri(item: SharedFileItem) = controller.parseSafeContentUri(item)

    fun startWatchParty(file: SharedFileItem): Boolean {
        val started = controller.startWatchParty(file)
        if (!started) {
            _messages.tryEmit("Only video and audio files support Watch Party")
        }
        return started
    }

    fun updateWatchPartyPlayback(
        isPlaying: Boolean? = null,
        positionMs: Long? = null,
        durationMs: Long? = null,
    ) {
        controller.updateWatchPartyPlayback(
            isPlaying = isPlaying,
            positionMs = positionMs,
            durationMs = durationMs,
        )
    }

    fun stopWatchParty() {
        controller.stopWatchParty()
        _messages.tryEmit("Watch Party ended")
    }

    fun cancelTransfer(transferId: String) {
        controller.cancelTransfer(transferId)
        _messages.tryEmit("Transfer cancelled")
    }

    fun revokeDevice(deviceId: String) {
        controller.revokeDevice(deviceId)
        _messages.tryEmit("Device access revoked")
    }

    fun restoreDevice(deviceId: String) {
        controller.restoreDevice(deviceId)
        _messages.tryEmit("Device access restored")
    }

    fun addNote(rawText: String) {
        if (controller.addNote(rawText) != null) {
            _messages.tryEmit("Note shared with connected browsers")
        } else {
            _messages.tryEmit("Enter text before sending")
        }
    }

    fun deleteNote(noteId: String) {
        if (controller.deleteNote(noteId)) {
            _messages.tryEmit("Note removed")
        }
    }

    fun clearNotes() {
        controller.clearNotes()
        _messages.tryEmit("All notes cleared")
    }

    fun handleSharedPayload(payload: SharedPayload) {
        viewModelScope.launch {
            when (payload) {
                is SharedPayload.Files -> {
                    val summary = controller.importFiles(payload.uris, allowDirect = false)
                    _messages.tryEmit(
                        when {
                            summary.addedCount == 1 -> "Added 1 shared file (saved to hub)"
                            summary.addedCount > 1 -> "Added ${summary.addedCount} shared files (saved to hub)"
                            else -> "Couldn't import shared files"
                        },
                    )
                }
                is SharedPayload.Text -> {
                    if (controller.addNote(payload.text) != null) {
                        _messages.tryEmit("Shared text added to Quick Notes")
                    }
                }
                is SharedPayload.Mixed -> {
                    val summary = controller.importFiles(payload.uris, allowDirect = false)
                    val noteAdded = controller.addNote(payload.text) != null
                    _messages.tryEmit(
                        buildString {
                            if (summary.addedCount > 0) append("Added ${summary.addedCount} file${if (summary.addedCount == 1) "" else "s"}")
                            if (summary.addedCount > 0 && noteAdded) append(" & ")
                            if (noteAdded) append("shared note")
                            if (summary.addedCount == 0 && !noteAdded) append("Nothing to share")
                        },
                    )
                }
            }
        }
    }

    fun clearTransferHistory() {
        viewModelScope.launch {
            controller.clearTransferHistory()
            _messages.tryEmit("Transfer history cleared")
        }
    }

    fun updateDeviceName(name: String) = viewModelScope.launch {
        controller.updateDeviceName(name)
        _messages.tryEmit("Device name updated")
    }

    fun updatePort(port: Int) = viewModelScope.launch {
        controller.updatePort(port)
        _messages.tryEmit("Port saved (applies on next start)")
    }

    fun updatePinRequired(required: Boolean) = viewModelScope.launch {
        controller.updatePinRequired(required)
        _messages.tryEmit(if (required) "Session PIN required" else "Session PIN disabled")
    }

    fun updateSessionPin(pin: String) = viewModelScope.launch {
        controller.updateSessionPin(pin)
        _messages.tryEmit("Session PIN updated")
    }

    fun regeneratePin() = viewModelScope.launch {
        controller.regeneratePin()
        _messages.tryEmit("New session PIN generated")
    }

    fun updateAllowDeleteByPeers(allowed: Boolean) = viewModelScope.launch {
        controller.updateAllowDeleteByPeers(allowed)
    }

    fun updateMaxConcurrentTransfers(value: Int) = viewModelScope.launch {
        controller.updateMaxConcurrentTransfers(value)
    }

    fun updateMaxUploadSizeMb(mb: Int) = viewModelScope.launch {
        controller.updateMaxUploadSizeMb(mb)
    }

    fun updateDirectTransferEnabled(enabled: Boolean) = viewModelScope.launch {
        controller.updateDirectTransferEnabled(enabled)
        _messages.tryEmit(
            if (enabled) "Direct transfer enabled (no copy)"
            else "Picked files will copy to hub storage",
        )
    }

    fun updateAutoStopMinutes(minutes: Int) = viewModelScope.launch {
        controller.updateAutoStopMinutes(minutes)
    }

    fun updateSessionExpireMinutes(minutes: Int) = viewModelScope.launch {
        controller.updateSessionExpireMinutes(minutes)
    }

    fun updateThemePreference(theme: ThemePreference) = viewModelScope.launch {
        controller.updateThemePreference(theme)
    }

    fun cycleTheme() = viewModelScope.launch {
        val next = when (uiState.value.settings.themePreference) {
            ThemePreference.SYSTEM -> ThemePreference.DARK
            ThemePreference.DARK -> ThemePreference.LIGHT
            ThemePreference.LIGHT -> ThemePreference.SYSTEM
        }
        controller.updateThemePreference(next)
    }

    fun updateStorageLabel(label: String) = viewModelScope.launch {
        controller.updateStorageLabel(label)
    }

    private data class FilterParams(
        val query: String,
        val filter: FileFilter,
        val sort: FileSortOption,
        val tab: TransferTab,
        val pinVisible: Boolean,
    )

    private data class ServerMeta(
        val settings: AppSettings,
        val net: NetworkState,
        val status: ServerStatus,
        val error: String?,
        val port: Int,
    )

    private data class DataBundle(
        val files: List<SharedFileItem>,
        val active: List<TransferItem>,
        val history: List<TransferItem>,
        val devices: List<ConnectedDevice>,
        val storage: StorageInfo,
    )

    class Factory(private val controller: LocalShareController) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MainViewModel(controller) as T
        }
    }
}
