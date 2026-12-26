package com.example.server

import android.content.Context
import android.os.StatFs
import com.example.data.files.FileRepository
import com.example.data.model.AppSettings
import com.example.data.model.FileSortOption
import com.example.data.model.NetworkState
import com.example.data.model.ServerStatus
import com.example.data.model.SessionInfo
import com.example.data.model.SharedFileItem
import com.example.data.model.TransferDirection
import com.example.data.model.WatchPartyState
import com.example.data.security.SecurityUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Base64
import java.util.Locale
import java.util.UUID
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Semaphore
import java.util.concurrent.atomic.AtomicBoolean

class LocalShareHttpServer(
    private val context: Context,
    private val fileRepository: FileRepository,
    private val sessionRegistry: SessionRegistry,
    private val transferTracker: TransferTracker,
    private val noteStore: NoteStore,
    private val watchPartyManager: WatchPartyManager,
    private val settingsProvider: () -> AppSettings,
    private val networkProvider: () -> NetworkState,
    private val onStopRequested: () -> Unit = {},
) {
    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }
    private val running = AtomicBoolean(false)
    private val receivedFileLock = Any()
    private val resumableUploads = ResumableUploadManager(fileRepository.receivedDir)
    private var serverSocket: ServerSocket? = null
    private var acceptExecutor: ExecutorService? = null
    private var clientExecutor: ExecutorService? = null
    private var wsBroadcastJob: Job? = null
    private var criticalBroadcastJob: Job? = null
    private var wsHeartbeatJob: Job? = null
    private class RealtimeStream(
        val ip: String,
        val output: OutputStream,
        val isWebSocket: Boolean,
        val closed: AtomicBoolean = AtomicBoolean(false),
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val realtimeStreams = CopyOnWriteArraySet<RealtimeStream>()
    private var startedAt: Long = 0L

    @Volatile
    private var cachedWebAppBytes: ByteArray? = null

    @Volatile
    private var uploadSemaphore = Semaphore(4, true)

    fun isRunning(): Boolean = running.get()

    fun start(port: Int) {
        if (running.get()) return
        val settings = settingsProvider()
        uploadSemaphore = Semaphore(settings.maxConcurrentTransfers.coerceIn(1, 10), true)

        val socket = ServerSocket()
        socket.reuseAddress = true
        socket.bind(InetSocketAddress("0.0.0.0", port))
        serverSocket = socket
        startedAt = System.currentTimeMillis()
        running.set(true)

        acceptExecutor = Executors.newSingleThreadExecutor()
        clientExecutor = Executors.newCachedThreadPool()

        wsBroadcastJob = scope.launch {
            transferTracker.events.collect { payload ->
                broadcastWebSocket(payload)
                broadcastSse(payload)
            }
        }
        criticalBroadcastJob = scope.launch {
            transferTracker.criticalEvents.collect { payload ->
                broadcastWebSocket(payload)
                broadcastSse(payload)
            }
        }
        wsHeartbeatJob = scope.launch {
            while (running.get()) {
                delay(20_000L)
                if (!running.get()) break
                sendRealtimeHeartbeat()
            }
        }

        acceptExecutor?.execute {
            while (running.get()) {
                try {
                    val client = socket.accept()
                    client.soTimeout = 120_000
                    runCatching { client.tcpNoDelay = true }
                    runCatching { client.sendBufferSize = HttpRange.STREAM_BUFFER_SIZE }
                    runCatching { client.receiveBufferSize = HttpRange.STREAM_BUFFER_SIZE }
                    clientExecutor?.execute { handleClient(client) }
                } catch (_: Throwable) {
                    if (!running.get()) break
                }
            }
        }
    }

    fun stop() {
        running.set(false)
        wsBroadcastJob?.cancel()
        wsBroadcastJob = null
        criticalBroadcastJob?.cancel()
        criticalBroadcastJob = null
        wsHeartbeatJob?.cancel()
        wsHeartbeatJob = null
        resumableUploads.clearAll()
        realtimeStreams.forEach { stream ->
            stream.closed.set(true)
            runCatching { stream.output.close() }
        }
        realtimeStreams.clear()
        runCatching { serverSocket?.close() }
        serverSocket = null
        acceptExecutor?.shutdownNow()
        acceptExecutor = null
        clientExecutor?.shutdownNow()
        clientExecutor = null
    }

    fun disconnectClientIp(ip: String) {
        realtimeStreams.filter { it.ip == ip }.forEach { removeStream(it) }
    }

    private fun handleClient(socket: Socket) {
        val clientIp = socket.inetAddress?.hostAddress ?: "unknown"
        var keepOpen = false
        try {
            val input = BufferedInputStream(socket.getInputStream(), HttpRange.GENERAL_IO_BUFFER_SIZE)
            val output = BufferedOutputStream(socket.getOutputStream(), HttpRange.GENERAL_IO_BUFFER_SIZE)

            val requestLine = readAsciiLine(input) ?: return
            val parts = requestLine.split(" ")
            if (parts.size < 2) return
            val method = parts[0].uppercase(Locale.ROOT)
            val rawTarget = parts[1]
            val path = rawTarget.substringBefore('?')
            val queryParams = parseQuery(rawTarget.substringAfter('?', ""))

            val headers = mutableMapOf<String, String>()
            while (true) {
                val line = readAsciiLine(input) ?: break
                if (line.isEmpty()) break
                val colon = line.indexOf(':')
                if (colon > 0) {
                    headers[line.substring(0, colon).trim().lowercase(Locale.ROOT)] =
                        line.substring(colon + 1).trim()
                }
            }

            // Revoked devices get immediate 403 except for loopback control
            val isLoopback = clientIp == "127.0.0.1" || clientIp == "::1"
            if (!isLoopback && sessionRegistry.isIpRevoked(clientIp)) {
                sendJson(output, 403, """{"error":"Access has been revoked by the host device."}""")
                return
            }

            // Handle WebSocket upgrade for live transfer updates
            if (method == "GET" && path == "/ws/transfers" &&
                headers["upgrade"]?.equals("websocket", ignoreCase = true) == true
            ) {
                keepOpen = handleWebSocketUpgrade(socket, input, output, headers, clientIp, queryParams)
                return
            }

            // Handle SSE live stream fallback
            if (method == "GET" && path == "/api/events") {
                keepOpen = handleSseStream(output, headers, clientIp, queryParams)
                return
            }

            when {
                method == "GET" && (path == "/" || path == "/index.html") -> {
                    if (!isLoopback && sessionRegistry.registerPassiveBrowser(clientIp, headers["user-agent"].orEmpty())) {
                        transferTracker.notifyDevicesChanged()
                    }
                    serveWebApp(output)
                }
                method == "GET" && (path == "/api/session" || path == "/api/session/status") -> {
                    val settings = settingsProvider()
                    val net = networkProvider()
                    val info = SessionInfo(
                        deviceName = settings.deviceName,
                        serverStatus = if (running.get()) ServerStatus.RUNNING else ServerStatus.STOPPED,
                        networkMode = net.mode,
                        ipAddress = net.ipAddress,
                        port = settings.port,
                        serverUrl = net.ipAddress?.let { "http://$it:${settings.port}" },
                        pinRequired = settings.pinRequired,
                        allowDelete = settings.allowDeleteByPeers,
                        connectedDeviceCount = sessionRegistry.activeDeviceCount(),
                        maxUploadSizeBytes = if (settings.maxUploadSizeMb <= 0) 0L else settings.maxUploadSizeMb.toLong() * 1024L * 1024L,
                        availableStorageBytes = availableDiskBytes(),
                        startedAt = startedAt,
                    )
                    sendJson(output, 200, json.encodeToString(info))
                }
                method == "POST" && path == "/api/auth/pair" -> {
                    handlePair(input, output, headers, clientIp)
                }
                method == "GET" && path == "/api/files" -> {
                    if (!isAuthorized(headers, queryParams, clientIp)) {
                        sendJson(output, 401, """{"error":"PIN pairing required."}""")
                        return
                    }
                    handleListFiles(output, queryParams)
                }
                method == "POST" && path == "/api/upload/init" -> {
                    if (!isAuthorized(headers, queryParams, clientIp)) {
                        sendJson(output, 401, """{"error":"PIN pairing required."}""")
                        return
                    }
                    handleUploadInit(input, output, headers, clientIp)
                }
                method == "GET" && path.startsWith("/api/upload/") -> {
                    if (!isAuthorized(headers, queryParams, clientIp)) {
                        sendJson(output, 401, """{"error":"PIN pairing required."}""")
                        return
                    }
                    val uploadId = safeDecodePathSegment(path.removePrefix("/api/upload/"))
                    if (uploadId == null) {
                        sendJson(output, 400, """{"error":"Invalid upload ID."}""")
                        return
                    }
                    handleUploadStatus(output, clientIp, uploadId)
                }
                method == "PUT" && path.startsWith("/api/upload/") -> {
                    if (!isAuthorized(headers, queryParams, clientIp)) {
                        sendJson(output, 401, """{"error":"PIN pairing required."}""")
                        return
                    }
                    val uploadId = safeDecodePathSegment(path.removePrefix("/api/upload/"))
                    if (uploadId == null) {
                        sendJson(output, 400, """{"error":"Invalid upload ID."}""")
                        return
                    }
                    handleUploadChunk(input, output, headers, clientIp, uploadId)
                }
                method == "DELETE" && path.startsWith("/api/upload/") -> {
                    if (!isAuthorized(headers, queryParams, clientIp)) {
                        sendJson(output, 401, """{"error":"PIN pairing required."}""")
                        return
                    }
                    val uploadId = safeDecodePathSegment(path.removePrefix("/api/upload/"))
                    if (uploadId == null) {
                        sendJson(output, 400, """{"error":"Invalid upload ID."}""")
                        return
                    }
                    handleUploadCancel(output, clientIp, uploadId)
                }
                method == "POST" && path == "/api/upload" -> {
                    if (!isAuthorized(headers, queryParams, clientIp)) {
                        sendJson(output, 401, """{"error":"PIN pairing required."}""")
                        return
                    }
                    handleUpload(input, output, headers, clientIp)
                }
                (method == "GET" || method == "HEAD") && path.startsWith("/api/files/") -> {
                    if (!isAuthorized(headers, queryParams, clientIp)) {
                        sendJson(output, 401, """{"error":"PIN pairing required."}""")
                        return
                    }
                    val fileId = safeDecodePathSegment(path.removePrefix("/api/files/"))
                    if (fileId == null) {
                        sendJson(output, 400, """{"error":"Invalid file ID."}""")
                        return
                    }
                    val inlineRequested = queryParams["inline"] == "1" || queryParams["inline"] == "true"
                    handleDownloadFile(
                        output = output,
                        headers = headers,
                        clientIp = clientIp,
                        fileId = fileId,
                        headOnly = method == "HEAD",
                        inlineRequested = inlineRequested,
                    )
                }
                method == "DELETE" && path.startsWith("/api/files/") -> {
                    if (!isAuthorized(headers, queryParams, clientIp)) {
                        sendJson(output, 401, """{"error":"PIN pairing required."}""")
                        return
                    }
                    val settings = settingsProvider()
                    if (!settings.allowDeleteByPeers && !isLoopback) {
                        sendJson(output, 403, """{"error":"File deletion by connected devices is disabled."}""")
                        return
                    }
                    val fileId = safeDecodePathSegment(path.removePrefix("/api/files/"))
                    if (fileId == null) {
                        sendJson(output, 400, """{"error":"Invalid file ID."}""")
                        return
                    }
                    val deleted = runBlocking { fileRepository.deleteFile(fileId) }
                    if (deleted) {
                        watchPartyManager.onFileDeleted(fileId)
                        transferTracker.notifyFilesChanged()
                        sendJson(output, 200, """{"deleted":true}""")
                    } else {
                        sendJson(output, 404, """{"error":"File not found."}""")
                    }
                }
                method == "GET" && path == "/api/notes" -> {
                    if (!isAuthorized(headers, queryParams, clientIp)) {
                        sendJson(output, 401, """{"error":"PIN pairing required."}""")
                        return
                    }
                    sendJson(output, 200, json.encodeToString(noteStore.getSnapshot()))
                }
                method == "POST" && path == "/api/notes" -> {
                    if (!isAuthorized(headers, queryParams, clientIp)) {
                        sendJson(output, 401, """{"error":"PIN pairing required."}""")
                        return
                    }
                    handleCreateNote(input, output, headers, clientIp)
                }
                method == "DELETE" && path == "/api/notes" -> {
                    if (!isAuthorized(headers, queryParams, clientIp)) {
                        sendJson(output, 401, """{"error":"PIN pairing required."}""")
                        return
                    }
                    val settings = settingsProvider()
                    if (!settings.allowDeleteByPeers && !isLoopback) {
                        sendJson(output, 403, """{"error":"Clearing notes by connected devices is disabled."}""")
                        return
                    }
                    noteStore.clear()
                    transferTracker.notifyNotesChanged()
                    sendJson(output, 200, """{"cleared":true}""")
                }
                method == "DELETE" && path.startsWith("/api/notes/") -> {
                    if (!isAuthorized(headers, queryParams, clientIp)) {
                        sendJson(output, 401, """{"error":"PIN pairing required."}""")
                        return
                    }
                    val settings = settingsProvider()
                    if (!settings.allowDeleteByPeers && !isLoopback) {
                        sendJson(output, 403, """{"error":"Deleting notes by connected devices is disabled."}""")
                        return
                    }
                    val noteId = safeDecodePathSegment(path.removePrefix("/api/notes/"))
                    if (noteId == null) {
                        sendJson(output, 400, """{"error":"Invalid note ID."}""")
                        return
                    }
                    val deleted = noteStore.deleteNote(noteId)
                    if (deleted) {
                        transferTracker.notifyNotesChanged()
                        sendJson(output, 200, """{"deleted":true}""")
                    } else {
                        sendJson(output, 404, """{"error":"Note not found."}""")
                    }
                }
                method == "GET" && path == "/api/devices" -> {
                    if (!isAuthorized(headers, queryParams, clientIp)) {
                        sendJson(output, 401, """{"error":"PIN pairing required."}""")
                        return
                    }
                    sendJson(output, 200, json.encodeToString(sessionRegistry.devices.value))
                }
                method == "GET" && path == "/api/transfers" -> {
                    if (!isAuthorized(headers, queryParams, clientIp)) {
                        sendJson(output, 401, """{"error":"PIN pairing required."}""")
                        return
                    }
                    sendJson(output, 200, json.encodeToString(transferTracker.activeTransfers.value))
                }
                method == "GET" && path == "/api/watch-party" -> {
                    if (!isAuthorized(headers, queryParams, clientIp)) {
                        sendJson(output, 401, """{"error":"PIN pairing required."}""")
                        return
                    }
                    sendJson(output, 200, json.encodeToString(watchPartyManager.snapshot()))
                }
                method == "POST" && path == "/api/watch-party/control" -> {
                    if (!isLoopback) {
                        sendJson(output, 403, """{"error":"Only the host device can control watch party playback."}""")
                        return
                    }
                    handleWatchPartyControl(input, output, headers)
                }
                method == "POST" && path.startsWith("/api/transfers/") && path.endsWith("/cancel") -> {
                    if (!isAuthorized(headers, queryParams, clientIp)) {
                        sendJson(output, 401, """{"error":"PIN pairing required."}""")
                        return
                    }
                    val tid = path.removePrefix("/api/transfers/").removeSuffix("/cancel")
                    val cancelled = transferTracker.cancelTransfer(tid)
                    sendJson(output, if (cancelled) 200 else 404, """{"cancelled":$cancelled}""")
                }
                method == "POST" && path == "/api/sharing/stop" -> {
                    if (!isLoopback) {
                        sendJson(output, 403, """{"error":"Only the host device can stop sharing."}""")
                        return
                    }
                    sendJson(output, 200, """{"status":"stopping"}""")
                    scope.launch { onStopRequested() }
                }
                method == "POST" && path == "/api/sharing/start" -> {
                    if (!isLoopback) {
                        sendJson(output, 403, """{"error":"Only the host device can start sharing."}""")
                        return
                    }
                    sendJson(output, 200, """{"status":"running"}""")
                }
                else -> {
                    sendJson(output, 404, """{"error":"Not found"}""")
                }
            }
        } catch (_: Throwable) {
            // Connection dropped or timed out cleanly
        } finally {
            if (!keepOpen) {
                runCatching { socket.close() }
            }
        }
    }

    private fun isAuthorized(
        headers: Map<String, String>,
        queryParams: Map<String, String>,
        clientIp: String,
    ): Boolean {
        val settings = settingsProvider()
        if (!settings.pinRequired) return true
        val bearer = headers["authorization"]
            ?.takeIf { it.startsWith("Bearer ", ignoreCase = true) }
            ?.substring(7)
            ?.trim()
        val token = bearer ?: headers["x-session-token"] ?: queryParams["token"]
        return sessionRegistry.validateToken(token, clientIp) != null
    }

    private fun handlePair(
        input: InputStream,
        output: OutputStream,
        headers: Map<String, String>,
        clientIp: String,
    ) {
        val length = headers["content-length"]?.toIntOrNull()?.coerceIn(0, 8192) ?: 0
        val bodyBytes = readExactBytes(input, length)
        val bodyStr = String(bodyBytes, StandardCharsets.UTF_8)
        val parsed = runCatching { json.decodeFromString<JsonObject>(bodyStr) }.getOrNull()
        val pin = parsed?.get("pin")?.jsonPrimitive?.content.orEmpty()
        val customName = parsed?.get("deviceName")?.jsonPrimitive?.content
        val settings = settingsProvider()

        val (session, err) = sessionRegistry.pairDevice(
            providedPin = pin,
            expectedPin = settings.sessionPin,
            pinRequired = settings.pinRequired,
            clientIp = clientIp,
            userAgent = headers["user-agent"].orEmpty(),
            customName = customName,
            expireMinutes = settings.sessionExpireMinutes,
        )

        if (session == null) {
            val status = if (err?.contains("Too many", ignoreCase = true) == true) 429 else 401
            val payload = buildJsonObject { put("error", err ?: "Unauthorized") }
            sendJson(output, status, payload.toString())
            return
        }
        if (!SessionRegistry.isLoopbackIp(clientIp)) {
            transferTracker.notifyDevicesChanged()
        }
        val payload = buildJsonObject {
            put("token", session.token)
            put("deviceId", session.deviceId)
            put("deviceName", session.deviceName)
            put("expiresAt", session.expiresAt)
        }
        sendJson(output, 200, payload.toString())
    }

    private fun handleListFiles(output: OutputStream, queryParams: Map<String, String>) {
        val q = queryParams["q"]?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val sortParam = queryParams["sort"]?.lowercase(Locale.ROOT) ?: "date"
        val sortOption = when (sortParam) {
            "name" -> FileSortOption.NAME_ASC
            "size" -> FileSortOption.SIZE_DESC
            else -> FileSortOption.DATE_DESC
        }
        val allFiles = runBlocking { fileRepository.getAllFilesOnce() }.map { item ->
            val resolvedMime = HttpRange.resolveStreamMimeType(item.mimeType, item.name)
            if (resolvedMime != item.mimeType) item.copy(mimeType = resolvedMime) else item
        }
        val filtered = if (q.isEmpty()) allFiles else {
            allFiles.filter {
                it.name.lowercase(Locale.ROOT).contains(q) ||
                    it.extension.lowercase(Locale.ROOT).contains(q)
            }
        }
        val sorted: List<SharedFileItem> = when (sortOption) {
            FileSortOption.NAME_ASC -> filtered.sortedBy { it.name.lowercase(Locale.ROOT) }
            FileSortOption.SIZE_DESC -> filtered.sortedByDescending { it.sizeBytes }
            FileSortOption.DATE_DESC -> filtered.sortedByDescending { it.addedAt }
        }
        sendJson(output, 200, json.encodeToString(sorted))
    }

    private fun handleUpload(
        input: BufferedInputStream,
        output: OutputStream,
        headers: Map<String, String>,
        clientIp: String,
    ) {
        if (!sessionRegistry.uploadRateLimiter.allow(clientIp)) {
            sendJson(output, 429, """{"error":"Upload rate limit reached. Try again shortly."}""")
            return
        }
        val settings = settingsProvider()
        val rawLength = headers["content-length"]?.toLongOrNull()
        val isChunked = headers["transfer-encoding"]?.contains("chunked", ignoreCase = true) == true
        if (isChunked || (rawLength == null || rawLength < 0L)) {
            sendJson(output, 411, """{"error":"Content-Length header is required for uploads."}""")
            return
        }
        val contentLength = rawLength
        val avail = availableDiskBytes()
        HttpRange.checkUploadAllowed(contentLength, settings.maxUploadSizeMb, avail)?.let { (code, err) ->
            val payload = buildJsonObject { put("error", err) }
            sendJson(output, code, payload.toString())
            return
        }
        if (!uploadSemaphore.tryAcquire()) {
            sendJson(output, 429, """{"error":"Too many simultaneous transfers. Wait for one to finish."}""")
            return
        }

        val rawNameHeader = headers["x-file-name"]
            ?.let { safeDecodeFilenameHeader(it) }
            ?: "upload_${System.currentTimeMillis()}"
        val sanitizedName = SecurityUtils.sanitizeFilename(rawNameHeader)
        val peerName = sessionRegistry.getDisplayName(clientIp, headers["user-agent"].orEmpty())

        val tempFile = File(fileRepository.receivedDir, ".upload_${UUID.randomUUID()}.tmp")
        val (transfer, cancelFlag) = transferTracker.startTransfer(
            fileName = sanitizedName,
            fileSizeBytes = contentLength.coerceAtLeast(0L),
            direction = TransferDirection.UPLOAD,
            peerName = peerName,
            peerIp = clientIp,
        )

        try {
            val contentType = headers["content-type"].orEmpty()
            var bytesWritten = 0L
            if (contentType.startsWith("multipart/form-data", ignoreCase = true)) {
                sendJson(
                    output,
                    415,
                    """{"error":"Use raw binary streaming upload with X-File-Name header."}""",
                )
                transferTracker.failTransfer(transfer.id, "Unsupported upload format")
                return
            }

            val maxBytesLimit = if (settings.maxUploadSizeMb > 0) {
                settings.maxUploadSizeMb.toLong() * 1024L * 1024L
            } else {
                Long.MAX_VALUE
            }

            FileOutputStream(tempFile).use { fos ->
                val buffer = ByteArray(HttpRange.STREAM_BUFFER_SIZE)
                var remaining = contentLength
                while (remaining != 0L) {
                    if (cancelFlag.get()) {
                        throw InterruptedException("Cancelled")
                    }
                    val toRead = if (remaining > 0L) {
                        minOf(buffer.size.toLong(), remaining).toInt()
                    } else {
                        buffer.size
                    }
                    val read = input.read(buffer, 0, toRead)
                    if (read == -1) break
                    bytesWritten += read
                    if (bytesWritten > maxBytesLimit) {
                        throw IllegalStateException("File exceeded max upload size limit")
                    }
                    fos.write(buffer, 0, read)
                    if (remaining > 0L) remaining -= read
                    transferTracker.updateProgress(
                        transferId = transfer.id,
                        bytesTransferred = bytesWritten,
                        totalBytes = if (contentLength > 0L) contentLength else bytesWritten,
                        startedAtMs = transfer.startedAt,
                    )
                }
                fos.flush()
            }

            if (cancelFlag.get()) {
                tempFile.delete()
                return
            }

            val finalFile = synchronized(receivedFileLock) {
                val target = SecurityUtils.resolveUniqueFile(fileRepository.receivedDir, sanitizedName)
                if (!tempFile.renameTo(target)) {
                    tempFile.copyTo(target, overwrite = true)
                    tempFile.delete()
                }
                target
            }

            val savedItem = runBlocking {
                fileRepository.registerReceivedFile(finalFile, peerName)
            }
            if (sessionRegistry.recordTransfer(clientIp, bytesWritten, headers["user-agent"].orEmpty())) {
                transferTracker.notifyDevicesChanged()
            }
            transferTracker.completeTransfer(transfer.id, bytesWritten, savedItem.id)
            transferTracker.notifyFilesChanged()
            sendJson(output, 201, json.encodeToString(savedItem))
        } catch (_: InterruptedException) {
            tempFile.delete()
        } catch (t: Throwable) {
            tempFile.delete()
            transferTracker.failTransfer(transfer.id, t.message ?: "Upload failed")
            runCatching {
                val errPayload = buildJsonObject { put("error", t.message ?: "Upload failed") }
                sendJson(output, 500, errPayload.toString())
            }
        } finally {
            uploadSemaphore.release()
        }
    }

    private fun handleUploadInit(
        input: InputStream,
        output: OutputStream,
        headers: Map<String, String>,
        clientIp: String,
    ) {
        if (!sessionRegistry.uploadRateLimiter.allow(clientIp)) {
            sendJson(output, 429, """{"error":"Upload rate limit reached. Try again shortly."}""")
            return
        }
        val length = headers["content-length"]?.toIntOrNull()?.coerceIn(0, 8192) ?: 0
        val bodyStr = String(readExactBytes(input, length), StandardCharsets.UTF_8)
        val parsed = runCatching { json.decodeFromString<JsonObject>(bodyStr) }.getOrNull()
        val rawName = parsed?.get("fileName")?.jsonPrimitive?.content.orEmpty()
        val totalBytes = parsed?.get("totalBytes")?.jsonPrimitive?.content?.toLongOrNull() ?: -1L
        if (rawName.isBlank() || totalBytes < 0L) {
            sendJson(output, 400, """{"error":"fileName and totalBytes are required."}""")
            return
        }

        val settings = settingsProvider()
        val avail = availableDiskBytes()
        HttpRange.checkUploadAllowed(totalBytes, settings.maxUploadSizeMb, avail)?.let { (code, err) ->
            val payload = buildJsonObject { put("error", err) }
            sendJson(output, code, payload.toString())
            return
        }

        val sanitizedName = SecurityUtils.sanitizeFilename(rawName)
        val peerName = sessionRegistry.getDisplayName(clientIp, headers["user-agent"].orEmpty())
        val (transfer, cancelFlag) = transferTracker.startTransfer(
            fileName = sanitizedName,
            fileSizeBytes = totalBytes,
            direction = TransferDirection.UPLOAD,
            peerName = peerName,
            peerIp = clientIp,
        )
        val session = resumableUploads.initSession(
            sanitizedName = sanitizedName,
            totalBytes = totalBytes,
            clientIp = clientIp,
            peerName = peerName,
            transferId = transfer.id,
            cancelFlag = cancelFlag,
        )
        val payload = buildJsonObject {
            put("uploadId", session.uploadId)
            put("offset", 0L)
            put("chunkSize", session.chunkSizeBytes)
            put("totalBytes", session.totalBytes)
            put("fileName", session.sanitizedName)
        }
        sendJson(output, 201, payload.toString())
    }

    private fun handleUploadStatus(output: OutputStream, clientIp: String, uploadId: String) {
        val session = resumableUploads.getSession(uploadId, clientIp)
        if (session == null) {
            sendJson(output, 404, """{"error":"Upload session not found or expired."}""")
            return
        }
        val currentOffset = if (session.tempFile.exists()) session.tempFile.length() else 0L
        session.bytesReceived = currentOffset
        val payload = buildJsonObject {
            put("uploadId", session.uploadId)
            put("offset", currentOffset)
            put("chunkSize", session.chunkSizeBytes)
            put("totalBytes", session.totalBytes)
            put("completed", currentOffset == session.totalBytes)
        }
        sendJson(output, 200, payload.toString())
    }

    private fun handleUploadChunk(
        input: BufferedInputStream,
        output: OutputStream,
        headers: Map<String, String>,
        clientIp: String,
        uploadId: String,
    ) {
        val session = resumableUploads.getSession(uploadId, clientIp)
        if (session == null) {
            sendJson(output, 404, """{"error":"Upload session not found or expired."}""")
            return
        }
        val rawLength = headers["content-length"]?.toLongOrNull()
        val isChunked = headers["transfer-encoding"]?.contains("chunked", ignoreCase = true) == true
        if (isChunked || rawLength == null || rawLength < 0L) {
            sendJson(output, 411, """{"error":"Content-Length header is required for chunk uploads."}""")
            return
        }
        val offset = headers["upload-offset"]?.toLongOrNull()
        if (offset == null || offset < 0L) {
            sendJson(output, 400, """{"error":"Upload-Offset header is required."}""")
            return
        }
        if (!uploadSemaphore.tryAcquire()) {
            sendJson(output, 429, """{"error":"Too many simultaneous transfers. Wait for one to finish."}""")
            return
        }
        try {
            val result = resumableUploads.appendChunk(
                session = session,
                expectedOffset = offset,
                contentLength = rawLength,
                input = input,
                onProgress = { totalSoFar ->
                    transferTracker.updateProgress(
                        transferId = session.transferId,
                        bytesTransferred = totalSoFar,
                        totalBytes = session.totalBytes,
                        startedAtMs = session.startedAtMs,
                    )
                },
            )
            when (result) {
                is ChunkAppendResult.OffsetConflict -> {
                    val payload = buildJsonObject {
                        put("error", "Upload offset mismatch.")
                        put("offset", result.expectedOffset)
                    }
                    sendJson(output, 409, payload.toString())
                }
                is ChunkAppendResult.Error -> {
                    if (result.status == 499) {
                        resumableUploads.removeAndDelete(uploadId)
                    }
                    val payload = buildJsonObject { put("error", result.message) }
                    sendJson(output, result.status, payload.toString())
                }
                is ChunkAppendResult.Ok -> {
                    if (!result.completed) {
                        transferTracker.updateProgress(
                            transferId = session.transferId,
                            bytesTransferred = result.bytesReceived,
                            totalBytes = session.totalBytes,
                            startedAtMs = session.startedAtMs,
                            force = true,
                        )
                        val payload = buildJsonObject {
                            put("uploadId", session.uploadId)
                            put("offset", result.bytesReceived)
                            put("completed", false)
                        }
                        sendJson(output, 200, payload.toString())
                    } else {
                        resumableUploads.consumeSession(uploadId)
                        val finalFile = synchronized(receivedFileLock) {
                            val target = SecurityUtils.resolveUniqueFile(fileRepository.receivedDir, session.sanitizedName)
                            if (!result.tempFile.renameTo(target)) {
                                result.tempFile.copyTo(target, overwrite = true)
                                result.tempFile.delete()
                            }
                            target
                        }
                        val savedItem = runBlocking {
                            fileRepository.registerReceivedFile(finalFile, session.peerName)
                        }
                        if (sessionRegistry.recordTransfer(clientIp, result.bytesReceived, headers["user-agent"].orEmpty())) {
                            transferTracker.notifyDevicesChanged()
                        }
                        transferTracker.completeTransfer(session.transferId, result.bytesReceived, savedItem.id)
                        transferTracker.notifyFilesChanged()
                        val payload = buildJsonObject {
                            put("uploadId", session.uploadId)
                            put("offset", result.bytesReceived)
                            put("completed", true)
                            put("fileId", savedItem.id)
                            put("fileName", savedItem.name)
                        }
                        sendJson(output, 201, payload.toString())
                    }
                }
            }
        } finally {
            uploadSemaphore.release()
        }
    }

    private fun handleUploadCancel(output: OutputStream, clientIp: String, uploadId: String) {
        val session = resumableUploads.getSession(uploadId, clientIp)
        if (session == null) {
            sendJson(output, 404, """{"error":"Upload session not found."}""")
            return
        }
        transferTracker.cancelTransfer(session.transferId)
        resumableUploads.removeAndDelete(uploadId)
        sendJson(output, 200, """{"cancelled":true}""")
    }

    private fun handleDownloadFile(
        output: OutputStream,
        headers: Map<String, String>,
        clientIp: String,
        fileId: String,
        headOnly: Boolean = false,
        inlineRequested: Boolean = false,
    ) {
        val item = runBlocking { fileRepository.getFileById(fileId) }
        if (item == null) {
            sendJson(output, 404, """{"error":"File not found."}""")
            return
        }

        val directUri = fileRepository.parseSafeContentUri(item)
        val diskFile = if (directUri == null) {
            runCatching { fileRepository.resolveDiskFile(item) }.getOrNull()
        } else null

        if (directUri == null && (diskFile == null || !diskFile.exists())) {
            sendJson(output, 404, """{"error":"File missing from storage."}""")
            return
        }

        // Open Direct AssetFileDescriptor before writing headers so revoked/missing URIs fail cleanly
        val afd = if (directUri != null) {
            runCatching { context.contentResolver.openAssetFileDescriptor(directUri, "r") }.getOrNull()
        } else null
        val fallbackDirectStream = if (directUri != null && afd == null) {
            runCatching { context.contentResolver.openInputStream(directUri) }.getOrNull()
        } else null

        if (directUri != null && afd == null && fallbackDirectStream == null) {
            sendJson(output, 404, """{"error":"Original file is no longer accessible."}""")
            return
        }

        try {
            val totalSize: Long = if (directUri != null) {
                val fromAfd = afd?.length?.takeIf { it > 0L }
                val fromStat = afd?.parcelFileDescriptor?.statSize?.takeIf { it > 0L }
                fromAfd
                    ?: fromStat
                    ?: fileRepository.queryDirectFileSize(directUri).takeIf { it > 0L }
                    ?: item.sizeBytes.takeIf { it > 0L }
                    ?: -1L
            } else {
                diskFile!!.length()
            }

            val isUnknownSize = directUri != null && totalSize < 0L
            val rangeHeader = headers["range"]
            val rangeResult = if (isUnknownSize) {
                ByteRangeResult.Full
            } else {
                HttpRange.parseSingleByteRange(rangeHeader, totalSize)
            }

            if (rangeResult is ByteRangeResult.Unsatisfiable) {
                val header416 = buildString {
                    append("HTTP/1.1 416 Range Not Satisfiable\r\n")
                    append("Content-Range: bytes */$totalSize\r\n")
                    append("Accept-Ranges: bytes\r\n")
                    append("Content-Length: 0\r\n")
                    append("Connection: close\r\n\r\n")
                }
                output.write(header416.toByteArray(StandardCharsets.ISO_8859_1))
                output.flush()
                return
            }

            val startByte = when (rangeResult) {
                is ByteRangeResult.Partial -> rangeResult.start
                ByteRangeResult.Full -> 0L
                ByteRangeResult.Unsatisfiable -> 0L
            }
            val endByte = when (rangeResult) {
                is ByteRangeResult.Partial -> rangeResult.end
                ByteRangeResult.Full -> if (isUnknownSize) -1L else (totalSize - 1L).coerceAtLeast(0L)
                ByteRangeResult.Unsatisfiable -> 0L
            }
            val responseLength = when (rangeResult) {
                is ByteRangeResult.Partial -> rangeResult.length
                ByteRangeResult.Full -> if (isUnknownSize) -1L else totalSize
                ByteRangeResult.Unsatisfiable -> 0L
            }
            val isPartial = rangeResult is ByteRangeResult.Partial

            val resolvedMime = HttpRange.resolveStreamMimeType(item.mimeType, item.name)
            val safeMime = sanitizeHeaderValue(resolvedMime).ifEmpty { "application/octet-stream" }
            val safeDownloadName = sanitizeHeaderValue(SecurityUtils.sanitizeFilename(item.name)).replace("\"", "")
            val encodedUtf8Name = URLEncoder.encode(item.name, "UTF-8").replace("+", "%20")
            val isInlineMedia = inlineRequested && HttpRange.isSafeInlineMediaMime(safeMime)
            val disposition = if (isInlineMedia) "inline" else "attachment"
            val cacheControl = if (isInlineMedia) "private, max-age=3600" else "no-store"

            val header = buildString {
                append(if (isPartial) "HTTP/1.1 206 Partial Content\r\n" else "HTTP/1.1 200 OK\r\n")
                append("Content-Type: $safeMime\r\n")
                append(if (isUnknownSize) "Accept-Ranges: none\r\n" else "Accept-Ranges: bytes\r\n")
                if (!isUnknownSize) {
                    append("Content-Length: $responseLength\r\n")
                }
                if (isPartial) {
                    append("Content-Range: bytes $startByte-$endByte/$totalSize\r\n")
                }
                append("Content-Disposition: $disposition; filename=\"$safeDownloadName\"; filename*=UTF-8''$encodedUtf8Name\r\n")
                append("X-Content-Type-Options: nosniff\r\n")
                append("Cache-Control: $cacheControl\r\n")
                append("Connection: close\r\n\r\n")
            }

            if (headOnly) {
                output.write(header.toByteArray(StandardCharsets.ISO_8859_1))
                output.flush()
                return
            }

            // Skip noisy transfer rows for tiny browser media metadata probes
            val shouldTrackTransfer = !isInlineMedia || isUnknownSize || responseLength > 256L * 1024L
            val peerName = sessionRegistry.getDisplayName(clientIp, headers["user-agent"].orEmpty())
            val tracked = if (shouldTrackTransfer) {
                transferTracker.startTransfer(
                    fileName = item.name,
                    fileSizeBytes = if (isUnknownSize) 0L else responseLength,
                    direction = TransferDirection.DOWNLOAD,
                    peerName = peerName,
                    peerIp = clientIp,
                    fileId = item.id,
                )
            } else null
            val transfer = tracked?.first
            val cancelFlag = tracked?.second ?: AtomicBoolean(false)
            val bufferSize = if (isInlineMedia) HttpRange.INLINE_STREAM_BUFFER_SIZE else HttpRange.STREAM_BUFFER_SIZE
            val maxToSend = if (isUnknownSize) -1L else responseLength
            val streamedSoFar = java.util.concurrent.atomic.AtomicLong(0L)

            try {
                // Flush HTTP headers immediately so video/audio players don't stall waiting on buffered headers
                output.write(header.toByteArray(StandardCharsets.ISO_8859_1))
                output.flush()

                var sent = 0L
                val onProgress: (Long) -> Unit = { bytesSoFar ->
                    streamedSoFar.set(bytesSoFar)
                    if (transfer != null) {
                        transferTracker.updateProgress(
                            transferId = transfer.id,
                            bytesTransferred = bytesSoFar,
                            totalBytes = if (isUnknownSize) bytesSoFar else responseLength,
                            startedAtMs = transfer.startedAt,
                        )
                    }
                }

                if (directUri != null) {
                    if (afd != null) {
                        val startOffset = afd.startOffset.coerceAtLeast(0L)
                        var streamCompleted = false
                        FileInputStream(afd.fileDescriptor).use { fis ->
                            val targetPos = startOffset + startByte
                            val positioned = if (targetPos > 0L) {
                                runCatching {
                                    fis.channel.position(targetPos)
                                    fis.channel.position() == targetPos
                                }.getOrDefault(false)
                            } else true
                            if (positioned) {
                                sent = streamRangeToOutput(
                                    input = fis,
                                    output = output,
                                    length = maxToSend,
                                    bufferSize = bufferSize,
                                    flushPerChunk = isInlineMedia,
                                    cancelFlag = cancelFlag,
                                    onProgress = onProgress,
                                )
                                streamCompleted = true
                            }
                        }
                        if (!streamCompleted) {
                            // Non-seekable descriptor fallback: reopen stream from offset 0 and skip to startByte
                            val reopened = context.contentResolver.openInputStream(directUri)
                                ?: throw IllegalStateException("Original file is no longer accessible.")
                            reopened.use { inputStream ->
                                if (startByte > 0L) skipFully(inputStream, startByte)
                                sent = streamRangeToOutput(
                                    input = inputStream,
                                    output = output,
                                    length = maxToSend,
                                    bufferSize = bufferSize,
                                    flushPerChunk = isInlineMedia,
                                    cancelFlag = cancelFlag,
                                    onProgress = onProgress,
                                )
                            }
                        }
                    } else {
                        val rawStream = fallbackDirectStream!!
                        rawStream.use { inputStream ->
                            if (startByte > 0L) skipFully(inputStream, startByte)
                            sent = streamRangeToOutput(
                                input = inputStream,
                                output = output,
                                length = maxToSend,
                                bufferSize = bufferSize,
                                flushPerChunk = isInlineMedia,
                                cancelFlag = cancelFlag,
                                onProgress = onProgress,
                            )
                        }
                    }
                } else {
                    FileInputStream(diskFile!!).use { fis ->
                        if (startByte > 0L) {
                            fis.channel.position(startByte)
                        }
                        sent = streamRangeToOutput(
                            input = fis,
                            output = output,
                            length = maxToSend,
                            bufferSize = bufferSize,
                            flushPerChunk = isInlineMedia,
                            cancelFlag = cancelFlag,
                            onProgress = onProgress,
                        )
                    }
                }

                output.flush()
                if (sent > 0L && sessionRegistry.recordTransfer(clientIp, sent, headers["user-agent"].orEmpty())) {
                    transferTracker.notifyDevicesChanged()
                }
                if (transfer != null) {
                    transferTracker.completeTransfer(transfer.id, sent, item.id)
                }
            } catch (_: InterruptedException) {
                // Cancelled cleanly
            } catch (t: Throwable) {
                if (isInlineMedia && isClientDisconnect(t)) {
                    // Normal when a browser aborts a Range probe or scrubs the timeline
                    if (transfer != null) {
                        transferTracker.completeTransfer(transfer.id, streamedSoFar.get(), item.id)
                    }
                } else if (transfer != null) {
                    transferTracker.failTransfer(transfer.id, t.message ?: "Download interrupted")
                }
            }
        } finally {
            runCatching { afd?.close() }
            runCatching { fallbackDirectStream?.close() }
        }
    }

    private fun isClientDisconnect(t: Throwable): Boolean {
        val msg = t.message?.lowercase(Locale.ROOT).orEmpty()
        return t is java.net.SocketException ||
            msg.contains("broken pipe") ||
            msg.contains("connection reset") ||
            msg.contains("socket closed") ||
            msg.contains("epipe") ||
            msg.contains("econnreset")
    }

    private fun streamRangeToOutput(
        input: InputStream,
        output: OutputStream,
        length: Long,
        bufferSize: Int = HttpRange.STREAM_BUFFER_SIZE,
        flushPerChunk: Boolean = false,
        cancelFlag: AtomicBoolean,
        onProgress: (Long) -> Unit,
    ): Long {
        val buffer = ByteArray(bufferSize)
        val unbounded = length < 0L
        var remaining = length
        var sent = 0L
        while (unbounded || remaining > 0L) {
            if (cancelFlag.get()) throw InterruptedException("Cancelled")
            val toRead = if (unbounded) buffer.size else minOf(buffer.size.toLong(), remaining).toInt()
            val read = input.read(buffer, 0, toRead)
            if (read == -1) break
            output.write(buffer, 0, read)
            if (flushPerChunk) output.flush()
            sent += read
            if (!unbounded) remaining -= read
            onProgress(sent)
        }
        return sent
    }

    private fun skipFully(input: InputStream, count: Long) {
        var remaining = count
        val trash = ByteArray(minOf(remaining, 64L * 1024L).toInt())
        while (remaining > 0L) {
            val skipped = input.skip(remaining)
            if (skipped > 0L) {
                remaining -= skipped
            } else {
                val read = input.read(trash, 0, minOf(remaining, trash.size.toLong()).toInt())
                if (read == -1) break
                remaining -= read
            }
        }
    }

    private fun handleWebSocketUpgrade(
        socket: Socket,
        input: InputStream,
        output: OutputStream,
        headers: Map<String, String>,
        clientIp: String,
        queryParams: Map<String, String>,
    ): Boolean {
        if (!isAuthorized(headers, queryParams, clientIp)) {
            sendJson(output, 401, """{"error":"Unauthorized"}""")
            return false
        }
        val key = headers["sec-websocket-key"] ?: return false
        val acceptRaw = key + "258EAFA5-E914-47DA-95CA-C5AB0DC5B5B1"
        val sha1 = MessageDigest.getInstance("SHA-1").digest(acceptRaw.toByteArray(StandardCharsets.ISO_8859_1))
        val acceptKey = Base64.getEncoder().encodeToString(sha1)

        val response = buildString {
            append("HTTP/1.1 101 Switching Protocols\r\n")
            append("Upgrade: websocket\r\n")
            append("Connection: Upgrade\r\n")
            append("Sec-WebSocket-Accept: $acceptKey\r\n\r\n")
        }
        output.write(response.toByteArray(StandardCharsets.ISO_8859_1))
        output.flush()

        val stream = RealtimeStream(ip = clientIp, output = output, isWebSocket = true)
        realtimeStreams.add(stream)
        if (sessionRegistry.onRealtimeClientConnected(clientIp, headers["user-agent"].orEmpty())) {
            transferTracker.notifyDevicesChanged()
        }
        scope.launch {
            try {
                socket.soTimeout = 0
                val headerBuf = ByteArray(2)
                while (running.get() && !stream.closed.get()) {
                    val b0 = input.read()
                    if (b0 == -1) break
                    val b1 = input.read()
                    if (b1 == -1) break
                    val opcode = b0 and 0x0F
                    if (opcode == 0x8) break // close frame
                    val masked = (b1 and 0x80) != 0
                    var len = (b1 and 0x7F).toLong()
                    if (len == 126L) {
                        val l1 = input.read()
                        val l2 = input.read()
                        if (l1 == -1 || l2 == -1) break
                        len = ((l1 shl 8) or l2).toLong()
                    } else if (len == 127L) {
                        var ext = 0L
                        repeat(8) {
                            val bx = input.read()
                            if (bx == -1) return@launch
                            ext = (ext shl 8) or bx.toLong()
                        }
                        len = ext
                    }
                    if (masked) skipBytes(input, 4)
                    if (len in 0..65536) skipBytes(input, len.toInt())
                    if (opcode == 0x9) {
                        // Ping -> Pong
                        synchronized(output) {
                            output.write(byteArrayOf(0x8A.toByte(), 0x00))
                            output.flush()
                        }
                    }
                    headerBuf[0] = b0.toByte()
                }
            } catch (_: Throwable) {
            } finally {
                removeStream(stream)
                runCatching { socket.close() }
            }
        }
        return true
    }

    private fun handleSseStream(
        output: OutputStream,
        headers: Map<String, String>,
        clientIp: String,
        queryParams: Map<String, String>,
    ): Boolean {
        if (!isAuthorized(headers, queryParams, clientIp)) {
            sendJson(output, 401, """{"error":"Unauthorized"}""")
            return false
        }
        val header = buildString {
            append("HTTP/1.1 200 OK\r\n")
            append("Content-Type: text/event-stream\r\n")
            append("Cache-Control: no-cache\r\n")
            append("Connection: keep-alive\r\n\r\n")
            append(": connected\n\n")
        }
        output.write(header.toByteArray(StandardCharsets.UTF_8))
        output.flush()
        val stream = RealtimeStream(ip = clientIp, output = output, isWebSocket = false)
        realtimeStreams.add(stream)
        if (sessionRegistry.onRealtimeClientConnected(clientIp, headers["user-agent"].orEmpty())) {
            transferTracker.notifyDevicesChanged()
        }
        return true
    }

    private fun removeStream(stream: RealtimeStream) {
        if (!stream.closed.compareAndSet(false, true)) return
        realtimeStreams.remove(stream)
        runCatching { stream.output.close() }
        if (sessionRegistry.onRealtimeClientDisconnected(stream.ip)) {
            transferTracker.notifyDevicesChanged()
        }
    }

    private fun broadcastWebSocket(text: String) {
        val wsStreams = realtimeStreams.filter { it.isWebSocket }
        if (wsStreams.isEmpty()) return
        val payload = text.toByteArray(StandardCharsets.UTF_8)
        val frame = ByteArrayOutputStream(payload.size + 10)
        frame.write(0x81) // FIN + text frame
        when {
            payload.size <= 125 -> frame.write(payload.size)
            payload.size <= 65535 -> {
                frame.write(126)
                frame.write((payload.size shr 8) and 0xFF)
                frame.write(payload.size and 0xFF)
            }
            else -> {
                frame.write(127)
                val len = payload.size.toLong()
                for (i in 7 downTo 0) {
                    frame.write(((len shr (8 * i)) and 0xFF).toInt())
                }
            }
        }
        frame.write(payload)
        val bytes = frame.toByteArray()
        for (stream in wsStreams) {
            try {
                synchronized(stream.output) {
                    stream.output.write(bytes)
                    stream.output.flush()
                }
            } catch (_: Throwable) {
                removeStream(stream)
            }
        }
    }

    private fun broadcastSse(text: String) {
        val sseStreams = realtimeStreams.filter { !it.isWebSocket }
        if (sseStreams.isEmpty()) return
        val data = "data: $text\n\n".toByteArray(StandardCharsets.UTF_8)
        for (stream in sseStreams) {
            try {
                synchronized(stream.output) {
                    stream.output.write(data)
                    stream.output.flush()
                }
            } catch (_: Throwable) {
                removeStream(stream)
            }
        }
    }

    private fun sendRealtimeHeartbeat() {
        val pingFrame = byteArrayOf(0x89.toByte(), 0x00)
        val sseComment = ": keepalive\n\n".toByteArray(StandardCharsets.UTF_8)
        for (stream in realtimeStreams) {
            try {
                synchronized(stream.output) {
                    if (stream.isWebSocket) {
                        stream.output.write(pingFrame)
                    } else {
                        stream.output.write(sseComment)
                    }
                    stream.output.flush()
                }
            } catch (_: Throwable) {
                removeStream(stream)
            }
        }
    }

    private fun handleWatchPartyControl(
        input: InputStream,
        output: OutputStream,
        headers: Map<String, String>,
    ) {
        val length = headers["content-length"]?.toIntOrNull()
        if (length == null || length <= 0 || length > 8_192) {
            sendJson(output, 400, """{"error":"Invalid control payload."}""")
            return
        }
        val bodyStr = String(readExactBytes(input, length), StandardCharsets.UTF_8)
        val parsed = runCatching { json.decodeFromString<JsonObject>(bodyStr) }.getOrNull()
        val action = parsed?.get("action")?.jsonPrimitive?.content?.lowercase(Locale.ROOT).orEmpty()
        val positionMs = parsed?.get("positionMs")?.jsonPrimitive?.content?.toLongOrNull()
        val durationMs = parsed?.get("durationMs")?.jsonPrimitive?.content?.toLongOrNull()

        val next: WatchPartyState = when (action) {
            "play" -> watchPartyManager.updatePlayback(isPlaying = true, positionMs = positionMs, durationMs = durationMs)
            "pause" -> watchPartyManager.updatePlayback(isPlaying = false, positionMs = positionMs, durationMs = durationMs)
            "seek" -> watchPartyManager.updatePlayback(positionMs = positionMs, durationMs = durationMs)
            "stop" -> watchPartyManager.stopParty()
            else -> {
                sendJson(output, 400, """{"error":"Unknown watch party action."}""")
                return
            }
        }
        sendJson(output, 200, json.encodeToString(next))
    }

    private fun handleCreateNote(
        input: InputStream,
        output: OutputStream,
        headers: Map<String, String>,
        clientIp: String,
    ) {
        if (!noteStore.rateLimiter.allow(clientIp)) {
            sendJson(output, 429, """{"error":"Too many notes sent. Try again shortly."}""")
            return
        }
        val length = headers["content-length"]?.toIntOrNull()
        if (length == null || length <= 0 || length > 65_536) {
            sendJson(output, 400, """{"error":"Note payload must be between 1 byte and 64 KB."}""")
            return
        }
        val bodyBytes = readExactBytes(input, length)
        val bodyStr = String(bodyBytes, StandardCharsets.UTF_8)
        val parsed = runCatching { json.decodeFromString<JsonObject>(bodyStr) }.getOrNull()
        val rawText = parsed?.get("text")?.jsonPrimitive?.content.orEmpty()
        val customAuthor = parsed?.get("authorName")?.jsonPrimitive?.content
        val authorName = customAuthor?.takeIf { it.isNotBlank() }
            ?: sessionRegistry.getDisplayName(clientIp, headers["user-agent"].orEmpty())

        val saved = noteStore.addNote(
            rawText = rawText,
            authorName = authorName,
            authorIp = clientIp,
        )
        if (saved == null) {
            sendJson(output, 400, """{"error":"Note text cannot be empty."}""")
            return
        }
        if (sessionRegistry.touchDevice(clientIp, headers["user-agent"].orEmpty())) {
            transferTracker.notifyDevicesChanged()
        }
        sessionRegistry.touchGlobalActivity()
        transferTracker.notifyNotesChanged()
        sendJson(output, 201, json.encodeToString(saved))
    }

    private fun safeDecodePathSegment(raw: String): String? {
        return runCatching {
            URLDecoder.decode(raw.replace("+", "%2B"), "UTF-8")
        }.getOrNull()?.takeIf { it.isNotBlank() && it.length <= 128 }
    }

    private fun safeDecodeFilenameHeader(raw: String): String {
        return runCatching {
            URLDecoder.decode(raw.replace("+", "%2B"), "UTF-8")
        }.getOrDefault(raw)
    }

    private fun sanitizeHeaderValue(raw: String): String {
        return raw.replace(Regex("[\\r\\n\\u0000]"), "").trim()
    }

    private fun serveWebApp(output: OutputStream) {
        val htmlBytes = cachedWebAppBytes ?: runCatching {
            context.assets.open("web/index.html").use { it.readBytes() }.also { cachedWebAppBytes = it }
        }.getOrElse {
            "<html><body><h1>LocalShare</h1><p>Web interface asset missing.</p></body></html>"
                .toByteArray(StandardCharsets.UTF_8)
        }
        val header = buildString {
            append("HTTP/1.1 200 OK\r\n")
            append("Content-Type: text/html; charset=utf-8\r\n")
            append("Content-Length: ${htmlBytes.size}\r\n")
            append("Cache-Control: no-store\r\n")
            append("X-Content-Type-Options: nosniff\r\n")
            append("Referrer-Policy: no-referrer\r\n")
            append("Connection: close\r\n\r\n")
        }
        output.write(header.toByteArray(StandardCharsets.ISO_8859_1))
        output.write(htmlBytes)
        output.flush()
    }

    private fun sendJson(output: OutputStream, status: Int, body: String) {
        val reason = when (status) {
            200 -> "OK"
            201 -> "Created"
            400 -> "Bad Request"
            401 -> "Unauthorized"
            403 -> "Forbidden"
            404 -> "Not Found"
            409 -> "Conflict"
            411 -> "Length Required"
            413 -> "Payload Too Large"
            415 -> "Unsupported Media Type"
            416 -> "Range Not Satisfiable"
            429 -> "Too Many Requests"
            499 -> "Client Closed Request"
            507 -> "Insufficient Storage"
            else -> "Internal Server Error"
        }
        val bytes = body.toByteArray(StandardCharsets.UTF_8)
        val header = buildString {
            append("HTTP/1.1 $status $reason\r\n")
            append("Content-Type: application/json; charset=utf-8\r\n")
            append("Content-Length: ${bytes.size}\r\n")
            append("Cache-Control: no-store\r\n")
            append("X-Content-Type-Options: nosniff\r\n")
            append("Connection: close\r\n\r\n")
        }
        output.write(header.toByteArray(StandardCharsets.ISO_8859_1))
        output.write(bytes)
        output.flush()
    }

    private fun availableDiskBytes(): Long = runCatching {
        StatFs(fileRepository.rootDir.absolutePath).availableBytes
    }.getOrDefault(0L)

    private fun readAsciiLine(input: InputStream): String? {
        val sb = StringBuilder()
        while (true) {
            val c = input.read()
            if (c == -1) return if (sb.isEmpty()) null else sb.toString()
            if (c == '\n'.code) break
            if (c != '\r'.code) sb.append(c.toChar())
            if (sb.length > 16384) break
        }
        return sb.toString()
    }

    private fun readExactBytes(input: InputStream, count: Int): ByteArray {
        val out = ByteArray(count)
        var offset = 0
        while (offset < count) {
            val read = input.read(out, offset, count - offset)
            if (read == -1) break
            offset += read
        }
        return if (offset == count) out else out.copyOf(offset)
    }

    private fun skipBytes(input: InputStream, count: Int) {
        var remaining = count
        val trash = ByteArray(minOf(remaining, 1024))
        while (remaining > 0) {
            val read = input.read(trash, 0, minOf(remaining, trash.size))
            if (read == -1) break
            remaining -= read
        }
    }

    private fun parseQuery(query: String): Map<String, String> {
        if (query.isBlank()) return emptyMap()
        val map = mutableMapOf<String, String>()
        for (pair in query.split('&')) {
            val idx = pair.indexOf('=')
            if (idx > 0) {
                val k = runCatching { URLDecoder.decode(pair.substring(0, idx), "UTF-8") }.getOrDefault(pair.substring(0, idx))
                val v = runCatching { URLDecoder.decode(pair.substring(idx + 1), "UTF-8") }.getOrDefault(pair.substring(idx + 1))
                map[k] = v
            }
        }
        return map
    }
}
