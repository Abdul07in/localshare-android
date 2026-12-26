package com.example.server

import com.example.data.files.FileRepository
import com.example.data.model.TransferDirection
import com.example.data.model.TransferItem
import com.example.data.model.TransferStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Exponential moving average (EMA) speed estimator over recent byte deltas
 * so MB/s and ETA stay smooth and accurately reflect current LAN throughput.
 */
class SpeedEstimator(private val alpha: Double = 0.35) {
    private var lastBytes: Long = 0L
    private var lastTimeMs: Long = 0L
    private var smoothedBytesPerSec: Double = 0.0
    private var initialized: Boolean = false

    @Synchronized
    fun reset(initialBytes: Long, nowMs: Long) {
        lastBytes = initialBytes.coerceAtLeast(0L)
        lastTimeMs = nowMs
        smoothedBytesPerSec = 0.0
        initialized = true
    }

    @Synchronized
    fun sample(currentBytes: Long, nowMs: Long): Long {
        if (!initialized) {
            reset(currentBytes, nowMs)
            return 0L
        }
        val dtMs = nowMs - lastTimeMs
        val deltaBytes = (currentBytes - lastBytes).coerceAtLeast(0L)
        if (dtMs <= 0L) return smoothedBytesPerSec.toLong()

        val instantBps = (deltaBytes * 1000.0) / dtMs.toDouble()
        smoothedBytesPerSec = if (smoothedBytesPerSec <= 0.0) {
            instantBps
        } else {
            alpha * instantBps + (1.0 - alpha) * smoothedBytesPerSec
        }
        lastBytes = currentBytes
        lastTimeMs = nowMs
        return smoothedBytesPerSec.toLong().coerceAtLeast(0L)
    }
}

class TransferTracker(private val fileRepository: FileRepository) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { encodeDefaults = true }

    private val activeMap = ConcurrentHashMap<String, TransferItem>()
    private val cancelFlags = ConcurrentHashMap<String, AtomicBoolean>()
    private val lastNotifyMap = ConcurrentHashMap<String, Long>()
    private val speedEstimators = ConcurrentHashMap<String, SpeedEstimator>()

    private val _activeTransfers = MutableStateFlow<List<TransferItem>>(emptyList())
    val activeTransfers: StateFlow<List<TransferItem>> = _activeTransfers.asStateFlow()

    private val _filesVersion = MutableStateFlow(1L)
    val filesVersion: StateFlow<Long> = _filesVersion.asStateFlow()

    private val _events = MutableSharedFlow<String>(
        extraBufferCapacity = 128,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val events: SharedFlow<String> = _events.asSharedFlow()

    private val _criticalEvents = MutableSharedFlow<String>(
        extraBufferCapacity = 64,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val criticalEvents: SharedFlow<String> = _criticalEvents.asSharedFlow()

    fun startTransfer(
        fileName: String,
        fileSizeBytes: Long,
        direction: TransferDirection,
        peerName: String,
        peerIp: String,
        fileId: String = "",
    ): Pair<TransferItem, AtomicBoolean> {
        val id = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val cancelFlag = AtomicBoolean(false)
        val item = TransferItem(
            id = id,
            fileId = fileId,
            fileName = fileName,
            fileSizeBytes = fileSizeBytes.coerceAtLeast(0L),
            bytesTransferred = 0L,
            direction = direction,
            status = TransferStatus.ACTIVE,
            progress = 0f,
            speedBytesPerSec = 0L,
            etaSeconds = 0L,
            peerName = peerName,
            peerIp = peerIp,
            startedAt = now,
        )
        activeMap[id] = item
        cancelFlags[id] = cancelFlag
        speedEstimators[id] = SpeedEstimator().apply { reset(0L, now) }
        publishActive()
        emitEvent("transfer_update", json.encodeToString(item))
        return item to cancelFlag
    }

    fun updateProgress(
        transferId: String,
        bytesTransferred: Long,
        totalBytes: Long,
        startedAtMs: Long,
        force: Boolean = false,
    ) {
        val now = System.currentTimeMillis()
        val last = lastNotifyMap[transferId] ?: 0L
        if (!force && now - last < 200L) return
        lastNotifyMap[transferId] = now

        val current = activeMap[transferId] ?: return
        if (current.status != TransferStatus.ACTIVE) return

        val estimator = speedEstimators.computeIfAbsent(transferId) {
            SpeedEstimator().apply { reset(bytesTransferred, startedAtMs) }
        }
        val smoothedSpeed = estimator.sample(bytesTransferred, now)
        val effectiveTotal = totalBytes.coerceAtLeast(bytesTransferred)
        val progress = if (effectiveTotal > 0L) {
            (bytesTransferred.toFloat() / effectiveTotal.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
        val eta = if (smoothedSpeed > 0L && effectiveTotal > bytesTransferred) {
            (effectiveTotal - bytesTransferred) / smoothedSpeed
        } else {
            0L
        }

        val updated = current.copy(
            fileSizeBytes = effectiveTotal,
            bytesTransferred = bytesTransferred,
            progress = progress,
            speedBytesPerSec = smoothedSpeed,
            etaSeconds = eta,
        )
        activeMap[transferId] = updated
        publishActive()
        emitEvent("transfer_update", json.encodeToString(updated))
    }

    fun completeTransfer(transferId: String, finalBytes: Long, fileId: String = "") {
        val current = activeMap.remove(transferId) ?: return
        cancelFlags.remove(transferId)
        lastNotifyMap.remove(transferId)
        speedEstimators.remove(transferId)
        val completed = current.copy(
            fileId = fileId.ifEmpty { current.fileId },
            fileSizeBytes = finalBytes.coerceAtLeast(current.fileSizeBytes),
            bytesTransferred = finalBytes,
            progress = 1f,
            status = TransferStatus.COMPLETED,
            speedBytesPerSec = 0L,
            etaSeconds = 0L,
            finishedAt = System.currentTimeMillis(),
        )
        publishActive()
        emitEvent("transfer_update", json.encodeToString(completed))
        scope.launch { fileRepository.saveTransferRecord(completed) }
    }

    fun failTransfer(transferId: String, reason: String) {
        val current = activeMap.remove(transferId) ?: return
        cancelFlags.remove(transferId)
        lastNotifyMap.remove(transferId)
        speedEstimators.remove(transferId)
        val failed = current.copy(
            status = TransferStatus.FAILED,
            speedBytesPerSec = 0L,
            etaSeconds = 0L,
            finishedAt = System.currentTimeMillis(),
            errorMessage = reason,
        )
        publishActive()
        emitEvent("transfer_update", json.encodeToString(failed))
        scope.launch { fileRepository.saveTransferRecord(failed) }
    }

    fun cancelTransfer(transferId: String): Boolean {
        val flag = cancelFlags[transferId] ?: return false
        flag.set(true)
        val current = activeMap.remove(transferId) ?: return true
        cancelFlags.remove(transferId)
        lastNotifyMap.remove(transferId)
        speedEstimators.remove(transferId)
        val cancelled = current.copy(
            status = TransferStatus.CANCELLED,
            speedBytesPerSec = 0L,
            etaSeconds = 0L,
            finishedAt = System.currentTimeMillis(),
            errorMessage = "Cancelled by user",
        )
        publishActive()
        emitEvent("transfer_update", json.encodeToString(cancelled))
        scope.launch { fileRepository.saveTransferRecord(cancelled) }
        return true
    }

    fun notifyFilesChanged() {
        val version = _filesVersion.value + 1L
        _filesVersion.value = version
        emitCriticalEvent("files_changed", """{"version":$version}""")
    }

    fun notifyDevicesChanged() {
        emitCriticalEvent("devices_changed", "{}")
    }

    fun notifyNotesChanged() {
        emitCriticalEvent("notes_changed", "{}")
    }

    fun notifyWatchPartyChanged(payloadJson: String) {
        emitCriticalEvent("watch_party_changed", payloadJson)
    }

    private fun publishActive() {
        _activeTransfers.value = activeMap.values.sortedByDescending { it.startedAt }
    }

    private fun emitEvent(type: String, payloadJson: String) {
        _events.tryEmit("""{"type":"$type","data":$payloadJson}""")
    }

    private fun emitCriticalEvent(type: String, payloadJson: String) {
        _criticalEvents.tryEmit("""{"type":"$type","data":$payloadJson}""")
    }
}
