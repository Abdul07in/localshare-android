package com.example.server

import android.content.Context
import android.net.Uri
import com.example.data.files.FileRepository
import com.example.data.model.AppSettings
import com.example.data.model.ConnectedDevice
import com.example.data.model.NetworkMode
import com.example.data.model.NetworkState
import com.example.data.model.ServerStatus
import com.example.data.model.SharedFileItem
import com.example.data.model.SharedNote
import com.example.data.model.StorageInfo
import com.example.data.model.ThemePreference
import com.example.data.model.TransferItem
import com.example.data.model.TransferStatus
import com.example.data.model.WatchPartyState
import com.example.data.settings.SettingsStore
import com.example.network.NetworkMonitor
import com.example.utils.ShortcutHelper
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class LocalShareController(
    private val context: Context,
    val settingsStore: SettingsStore,
    val fileRepository: FileRepository,
    val networkMonitor: NetworkMonitor,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val watchPartyJson = Json { encodeDefaults = true; ignoreUnknownKeys = true }

    val sessionRegistry = SessionRegistry()
    val transferTracker = TransferTracker(fileRepository)
    val noteStore = NoteStore()
    val watchPartyManager = WatchPartyManager(
        onStateChanged = { next ->
            transferTracker.notifyWatchPartyChanged(watchPartyJson.encodeToString(next))
        },
    )

    @Volatile
    private var latestSettings: AppSettings = AppSettings(deviceName = "Android Hub")

    private val _serverStatus = MutableStateFlow(ServerStatus.STOPPED)
    val serverStatus: StateFlow<ServerStatus> = _serverStatus.asStateFlow()

    private val _serverError = MutableStateFlow<String?>(null)
    val serverError: StateFlow<String?> = _serverError.asStateFlow()

    private val _activePort = MutableStateFlow(8080)
    val activePort: StateFlow<Int> = _activePort.asStateFlow()

    private val _storageInfo = MutableStateFlow(StorageInfo())
    val storageInfo: StateFlow<StorageInfo> = _storageInfo.asStateFlow()

    val settingsFlow: Flow<AppSettings> = settingsStore.settingsFlow
    val filesFlow: Flow<List<SharedFileItem>> = fileRepository.filesFlow
    val transferHistoryFlow: Flow<List<TransferItem>> = fileRepository.transferHistoryFlow
    val activeTransfers: StateFlow<List<TransferItem>> = transferTracker.activeTransfers
    val devices: StateFlow<List<ConnectedDevice>> = sessionRegistry.devices
    val notes: StateFlow<List<SharedNote>> = noteStore.notes
    val watchPartyState: StateFlow<WatchPartyState> = watchPartyManager.state
    val networkState: StateFlow<NetworkState> = networkMonitor.networkState

    private var autoStopJob: Job? = null
    private var storageRefreshJob: Job? = null

    private val httpServer = LocalShareHttpServer(
        context = context,
        fileRepository = fileRepository,
        sessionRegistry = sessionRegistry,
        transferTracker = transferTracker,
        noteStore = noteStore,
        watchPartyManager = watchPartyManager,
        settingsProvider = { latestSettings },
        networkProvider = { networkMonitor.networkState.value },
        onStopRequested = { stopServer() },
    )

    init {
        networkMonitor.startMonitoring()
        ShortcutHelper.syncDynamicShortcut(context, isRunning = false)
        scope.launch {
            settingsStore.ensurePinInitialized()
            settingsStore.settingsFlow.collect { s ->
                latestSettings = s
                refreshStorageInfo()
            }
        }
        scope.launch {
            fileRepository.filesFlow.collect {
                refreshStorageInfo()
            }
        }
        scope.launch {
            combine(
                _serverStatus,
                networkMonitor.networkState,
                sessionRegistry.devices,
                transferTracker.activeTransfers,
            ) { status, net, devs, active ->
                if (status != ServerStatus.RUNNING) return@combine null
                val activeOnly = active.filter { it.status == TransferStatus.ACTIVE }
                val first = activeOnly.firstOrNull()
                val label = first?.let {
                    val arrow = if (it.direction == com.example.data.model.TransferDirection.UPLOAD) "↑" else "↓"
                    val pct = (it.progress * 100f).toInt().coerceIn(0, 100)
                    "$arrow ${it.fileName} ($pct%)"
                }
                val progress = if (activeOnly.size == 1 && first != null) {
                    (first.progress * 100f).toInt().coerceIn(0, 100)
                } else {
                    -1
                }
                val modeLabel = when (net.mode) {
                    NetworkMode.WIFI -> "Wi-Fi"
                    NetworkMode.HOTSPOT -> "Hotspot"
                    NetworkMode.DISCONNECTED -> "Offline"
                }
                val url = net.ipAddress?.let { "http://$it:${_activePort.value}" }
                    ?: "http://127.0.0.1:${_activePort.value}"
                val activeDevices = devs.count { SessionRegistry.isDeviceActive(it) }
                NotificationUpdate(
                    url = url,
                    modeLabel = modeLabel,
                    deviceCount = activeDevices,
                    activeCount = activeOnly.size,
                    label = label,
                    progress = progress,
                )
            }.collect { update ->
                if (update != null) {
                    val now = System.currentTimeMillis()
                    if (now - lastNotifUpdateMs >= 450L || update.activeCount == 0) {
                        lastNotifUpdateMs = now
                        LocalShareService.update(
                            context = context,
                            url = update.url,
                            modeLabel = update.modeLabel,
                            deviceCount = update.deviceCount,
                            activeTransfers = update.activeCount,
                            transferLabel = update.label,
                            transferProgress = update.progress,
                        )
                    }
                }
            }
        }
    }

    @Volatile
    private var lastNotifUpdateMs: Long = 0L

    private data class NotificationUpdate(
        val url: String,
        val modeLabel: String,
        val deviceCount: Int,
        val activeCount: Int,
        val label: String?,
        val progress: Int,
    )

    fun startServer() {
        if (_serverStatus.value == ServerStatus.RUNNING || _serverStatus.value == ServerStatus.STARTING) return
        _serverError.value = null
        _serverStatus.value = ServerStatus.STARTING
        networkMonitor.refresh()

        scope.launch {
            try {
                val settings = settingsStore.current()
                latestSettings = settings
                val port = settings.port
                httpServer.start(port)
                _activePort.value = port
                _serverStatus.value = ServerStatus.RUNNING
                ShortcutHelper.syncDynamicShortcut(context, isRunning = true)
                sessionRegistry.touchGlobalActivity()

                val net = networkMonitor.networkState.value
                val ip = net.ipAddress
                val url = if (ip != null) "http://$ip:$port" else "http://127.0.0.1:$port"
                val modeLabel = when (net.mode) {
                    NetworkMode.WIFI -> "Wi-Fi"
                    NetworkMode.HOTSPOT -> "Hotspot"
                    NetworkMode.DISCONNECTED -> "Local Network"
                }
                LocalShareService.start(
                    context = context,
                    url = url,
                    modeLabel = modeLabel,
                    deviceCount = sessionRegistry.activeDeviceCount(),
                )
                networkMonitor.registerNsdService("LocalShare-${settings.deviceName}", port)
                startAutoStopMonitor()
            } catch (t: Throwable) {
                _serverStatus.value = ServerStatus.ERROR
                _serverError.value = t.message ?: "Unable to bind port ${latestSettings.port}. Try another port in Settings."
            }
        }
    }

    fun stopServer() {
        stopServerInternal()
        LocalShareService.stop(context)
    }

    fun stopServerInternal() {
        autoStopJob?.cancel()
        autoStopJob = null
        networkMonitor.unregisterNsdService()
        watchPartyManager.stopParty()
        httpServer.stop()
        sessionRegistry.reset()
        _serverStatus.value = ServerStatus.STOPPED
        _serverError.value = null
        ShortcutHelper.syncDynamicShortcut(context, isRunning = false)
    }

    fun clearError() {
        _serverError.value = null
        if (_serverStatus.value == ServerStatus.ERROR) {
            _serverStatus.value = ServerStatus.STOPPED
        }
    }

    fun refreshNetwork() {
        networkMonitor.refresh()
    }

    fun openHotspotSettings(activityContext: Context) {
        networkMonitor.openHotspotSettings(activityContext)
    }

    fun cancelTransfer(transferId: String) {
        transferTracker.cancelTransfer(transferId)
    }

    fun revokeDevice(deviceId: String) {
        val revokedIp = sessionRegistry.revokeDevice(deviceId)
        if (revokedIp != null) {
            httpServer.disconnectClientIp(revokedIp)
        }
        transferTracker.notifyDevicesChanged()
    }

    fun restoreDevice(deviceId: String) {
        sessionRegistry.restoreDevice(deviceId)
        transferTracker.notifyDevicesChanged()
    }

    fun addNote(rawText: String): SharedNote? {
        val note = noteStore.addNote(
            rawText = rawText,
            authorName = latestSettings.deviceName,
            authorIp = networkMonitor.networkState.value.ipAddress ?: "Host",
        ) ?: return null
        sessionRegistry.touchGlobalActivity()
        transferTracker.notifyNotesChanged()
        return note
    }

    fun deleteNote(noteId: String): Boolean {
        val deleted = noteStore.deleteNote(noteId)
        if (deleted) {
            transferTracker.notifyNotesChanged()
        }
        return deleted
    }

    fun clearNotes() {
        noteStore.clear()
        transferTracker.notifyNotesChanged()
    }

    data class ImportSummary(
        val addedCount: Int,
        val directCount: Int,
        val copiedFallbackCount: Int,
    )

    suspend fun importFiles(uris: List<Uri>, allowDirect: Boolean = latestSettings.directTransferEnabled): ImportSummary {
        var count = 0
        var directCount = 0
        var fallbackCount = 0
        for (uri in uris) {
            runCatching {
                val res = fileRepository.importDocumentUri(uri, preferDirect = allowDirect)
                if (res != null) {
                    count++
                    if (res.usedDirectMode) directCount++
                    if (res.fellBackToCopy) fallbackCount++
                }
            }
        }
        if (count > 0) {
            transferTracker.notifyFilesChanged()
            refreshStorageInfo()
        }
        return ImportSummary(count, directCount, fallbackCount)
    }

    suspend fun deleteFile(fileId: String): Boolean {
        val deleted = fileRepository.deleteFile(fileId)
        if (deleted) {
            watchPartyManager.onFileDeleted(fileId)
            transferTracker.notifyFilesChanged()
            refreshStorageInfo()
        }
        return deleted
    }

    fun startWatchParty(file: SharedFileItem): Boolean {
        val mediaType = WatchPartyManager.detectWatchPartyMediaType(file) ?: return false
        watchPartyManager.startParty(file, mediaType)
        sessionRegistry.touchGlobalActivity()
        return true
    }

    fun updateWatchPartyPlayback(
        isPlaying: Boolean? = null,
        positionMs: Long? = null,
        durationMs: Long? = null,
    ) {
        watchPartyManager.updatePlayback(
            isPlaying = isPlaying,
            positionMs = positionMs,
            durationMs = durationMs,
        )
        if (isPlaying == true) {
            sessionRegistry.touchGlobalActivity()
        }
    }

    fun stopWatchParty() {
        watchPartyManager.stopParty()
    }

    fun parseSafeContentUri(item: SharedFileItem): Uri? = fileRepository.parseSafeContentUri(item)

    fun getShareableDiskFile(item: SharedFileItem) = runCatching {
        fileRepository.resolveDiskFile(item)
    }.getOrNull()

    suspend fun clearTransferHistory() {
        fileRepository.clearTransferHistory()
    }

    suspend fun updateDeviceName(name: String) = settingsStore.updateDeviceName(name)
    suspend fun updatePort(port: Int) = settingsStore.updatePort(port)
    suspend fun updatePinRequired(required: Boolean) {
        settingsStore.updatePinRequired(required)
        sessionRegistry.invalidateAllSessions()
    }
    suspend fun updateSessionPin(pin: String) {
        settingsStore.updateSessionPin(pin)
        sessionRegistry.invalidateAllSessions()
    }
    suspend fun regeneratePin(): String {
        val newPin = settingsStore.regeneratePin()
        sessionRegistry.invalidateAllSessions()
        return newPin
    }
    suspend fun updateAllowDeleteByPeers(allowed: Boolean) = settingsStore.updateAllowDeleteByPeers(allowed)
    suspend fun updateMaxConcurrentTransfers(value: Int) = settingsStore.updateMaxConcurrentTransfers(value)
    suspend fun updateMaxUploadSizeMb(mb: Int) = settingsStore.updateMaxUploadSizeMb(mb)
    suspend fun updateDirectTransferEnabled(enabled: Boolean) = settingsStore.updateDirectTransferEnabled(enabled)
    suspend fun updateAutoStopMinutes(minutes: Int) {
        settingsStore.updateAutoStopMinutes(minutes)
        if (_serverStatus.value == ServerStatus.RUNNING) startAutoStopMonitor()
    }
    suspend fun updateSessionExpireMinutes(minutes: Int) = settingsStore.updateSessionExpireMinutes(minutes)
    suspend fun updateThemePreference(theme: ThemePreference) = settingsStore.updateThemePreference(theme)
    suspend fun updateStorageLabel(label: String) = settingsStore.updateStorageLabel(label)

    fun refreshStorageInfo() {
        storageRefreshJob?.cancel()
        storageRefreshJob = scope.launch {
            delay(120L)
            _storageInfo.value = fileRepository.getStorageInfo(latestSettings.customStorageLabel)
        }
    }

    private fun startAutoStopMonitor() {
        autoStopJob?.cancel()
        val minutes = latestSettings.autoStopMinutes
        if (minutes <= 0) return
        autoStopJob = scope.launch {
            while (_serverStatus.value == ServerStatus.RUNNING) {
                delay(30_000L)
                val limitMs = latestSettings.autoStopMinutes.toLong() * 60_000L
                if (limitMs <= 0L) break
                val idleMs = System.currentTimeMillis() - sessionRegistry.getLastActivity()
                if (idleMs >= limitMs && transferTracker.activeTransfers.value.isEmpty()) {
                    stopServer()
                    break
                }
            }
        }
    }
}
