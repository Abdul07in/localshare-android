package com.example.server

import com.example.data.security.SecurityUtils
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

data class ResumableUploadSession(
    val uploadId: String,
    val sanitizedName: String,
    val totalBytes: Long,
    val clientIp: String,
    val peerName: String,
    val chunkSizeBytes: Long,
    val tempFile: File,
    val transferId: String,
    val cancelFlag: AtomicBoolean,
    val startedAtMs: Long,
    @Volatile var bytesReceived: Long = 0L,
    @Volatile var lastActivityMs: Long = System.currentTimeMillis(),
)

sealed interface ChunkAppendResult {
    data class Ok(val bytesReceived: Long, val completed: Boolean, val tempFile: File) : ChunkAppendResult
    data class OffsetConflict(val expectedOffset: Long) : ChunkAppendResult
    data class Error(val status: Int, val message: String) : ChunkAppendResult
}

/**
 * Manages resumable sequential chunked uploads inside a confined temp vault directory.
 */
class ResumableUploadManager(
    receivedDir: File,
    private val expiryMs: Long = DEFAULT_EXPIRY_MS,
) {
    private val chunkDir: File = File(receivedDir, ".chunks").apply { mkdirs() }
    private val sessions = ConcurrentHashMap<String, ResumableUploadSession>()

    fun initSession(
        sanitizedName: String,
        totalBytes: Long,
        clientIp: String,
        peerName: String,
        transferId: String,
        cancelFlag: AtomicBoolean,
        chunkSizeBytes: Long = HttpRange.DEFAULT_CHUNK_SIZE_BYTES,
    ): ResumableUploadSession {
        purgeExpired()
        val uploadId = UUID.randomUUID().toString()
        val tempFile = SecurityUtils.resolveConfinedFile(chunkDir, "$uploadId.part")
        if (!tempFile.exists()) {
            tempFile.createNewFile()
        }
        val now = System.currentTimeMillis()
        val session = ResumableUploadSession(
            uploadId = uploadId,
            sanitizedName = sanitizedName,
            totalBytes = totalBytes.coerceAtLeast(0L),
            clientIp = clientIp,
            peerName = peerName,
            chunkSizeBytes = chunkSizeBytes.coerceAtLeast(256L * 1024L),
            tempFile = tempFile,
            transferId = transferId,
            cancelFlag = cancelFlag,
            startedAtMs = now,
            bytesReceived = 0L,
            lastActivityMs = now,
        )
        sessions[uploadId] = session
        return session
    }

    fun getSession(uploadId: String, clientIp: String): ResumableUploadSession? {
        if (!isValidUploadId(uploadId)) return null
        val session = sessions[uploadId] ?: return null
        if (session.clientIp != clientIp) return null
        if (System.currentTimeMillis() - session.lastActivityMs > expiryMs) {
            removeAndDelete(uploadId)
            return null
        }
        return session
    }

    fun appendChunk(
        session: ResumableUploadSession,
        expectedOffset: Long,
        contentLength: Long,
        input: InputStream,
        onProgress: (Long) -> Unit,
    ): ChunkAppendResult {
        synchronized(session) {
            if (session.cancelFlag.get()) {
                return ChunkAppendResult.Error(499, "Upload cancelled.")
            }
            val actualOnDisk = if (session.tempFile.exists()) session.tempFile.length() else 0L
            session.bytesReceived = actualOnDisk

            if (expectedOffset != actualOnDisk) {
                return ChunkAppendResult.OffsetConflict(actualOnDisk)
            }
            if (contentLength < 0L || actualOnDisk + contentLength > session.totalBytes) {
                return ChunkAppendResult.Error(400, "Chunk exceeds declared total upload size.")
            }
            if (contentLength == 0L) {
                session.lastActivityMs = System.currentTimeMillis()
                return ChunkAppendResult.Ok(
                    bytesReceived = actualOnDisk,
                    completed = actualOnDisk == session.totalBytes,
                    tempFile = session.tempFile,
                )
            }

            var written = 0L
            try {
                FileOutputStream(session.tempFile, true).use { fos ->
                    val buffer = ByteArray(HttpRange.STREAM_BUFFER_SIZE)
                    var remaining = contentLength
                    while (remaining > 0L) {
                        if (session.cancelFlag.get()) {
                            return ChunkAppendResult.Error(499, "Upload cancelled.")
                        }
                        val toRead = minOf(buffer.size.toLong(), remaining).toInt()
                        val read = input.read(buffer, 0, toRead)
                        if (read == -1) break
                        fos.write(buffer, 0, read)
                        remaining -= read
                        written += read
                        onProgress(actualOnDisk + written)
                    }
                    fos.flush()
                }
            } catch (t: Throwable) {
                // Keep confirmed bytes on disk so client can query GET offset and resume cleanly!
                val safeLen = if (session.tempFile.exists()) session.tempFile.length() else 0L
                session.bytesReceived = safeLen
                session.lastActivityMs = System.currentTimeMillis()
                return ChunkAppendResult.Error(500, t.message ?: "Chunk interrupted; retry to resume.")
            }

            val updatedOffset = if (session.tempFile.exists()) session.tempFile.length() else actualOnDisk + written
            session.bytesReceived = updatedOffset
            session.lastActivityMs = System.currentTimeMillis()
            if (written < contentLength) {
                return ChunkAppendResult.Error(400, "Incomplete chunk received; resume from offset $updatedOffset.")
            }
            return ChunkAppendResult.Ok(
                bytesReceived = updatedOffset,
                completed = updatedOffset == session.totalBytes,
                tempFile = session.tempFile,
            )
        }
    }

    fun consumeSession(uploadId: String): ResumableUploadSession? = sessions.remove(uploadId)

    fun removeAndDelete(uploadId: String): Boolean {
        val removed = sessions.remove(uploadId) ?: return false
        removed.cancelFlag.set(true)
        runCatching { removed.tempFile.delete() }
        return true
    }

    fun purgeExpired(nowMs: Long = System.currentTimeMillis()) {
        val expiredIds = sessions.values
            .filter { nowMs - it.lastActivityMs > expiryMs }
            .map { it.uploadId }
        expiredIds.forEach { removeAndDelete(it) }
    }

    fun clearAll() {
        sessions.values.forEach { session ->
            session.cancelFlag.set(true)
            runCatching { session.tempFile.delete() }
        }
        sessions.clear()
        runCatching {
            chunkDir.listFiles()?.forEach { it.delete() }
        }
    }

    private fun isValidUploadId(id: String): Boolean =
        id.length in 8..64 && id.all { it.isLetterOrDigit() || it == '-' }

    companion object {
        const val DEFAULT_EXPIRY_MS: Long = 6L * 60L * 60L * 1000L // 6 hours
    }
}
