package com.example.data.files

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.StatFs
import android.provider.OpenableColumns
import com.example.data.db.SharedFileDao
import com.example.data.db.SharedFileEntity
import com.example.data.db.TransferDao
import com.example.data.db.TransferRecordEntity
import com.example.data.model.FileSource
import com.example.data.model.SharedFileItem
import com.example.data.model.StorageInfo
import com.example.data.model.TransferItem
import com.example.data.security.SecurityUtils
import com.example.server.HttpRange
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

data class ImportResult(
    val item: SharedFileItem,
    val usedDirectMode: Boolean,
    val fellBackToCopy: Boolean = false,
)

class FileRepository(
    private val context: Context,
    private val sharedFileDao: SharedFileDao,
    private val transferDao: TransferDao,
) {
    val rootDir: File = File(context.filesDir, "LocalShare").apply { mkdirs() }
    val receivedDir: File = File(rootDir, "Received").apply { mkdirs() }
    val sharedDir: File = File(rootDir, "Shared").apply { mkdirs() }

    private val sharedFileLock = Any()
    @Volatile
    private var lastReconcileMs: Long = 0L

    val filesFlow: Flow<List<SharedFileItem>> = sharedFileDao.observeAll().map { list ->
        list.map { it.toDomain() }
    }

    val transferHistoryFlow: Flow<List<TransferItem>> = transferDao.observeAll().map { list ->
        list.map { it.toDomain() }
    }

    suspend fun getAllFilesOnce(forceReconcile: Boolean = false): List<SharedFileItem> = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        if (forceReconcile || now - lastReconcileMs >= 15_000L) {
            lastReconcileMs = now
            reconcileMissingFiles()
        }
        sharedFileDao.getAllOnce().map { it.toDomain() }.sortedByDescending { it.addedAt }
    }

    suspend fun getFileById(id: String): SharedFileItem? = withContext(Dispatchers.IO) {
        sharedFileDao.getById(id)?.toDomain()
    }

    fun resolveDiskFile(item: SharedFileItem): File {
        val baseDir = if (item.source == FileSource.RECEIVED) receivedDir else sharedDir
        return SecurityUtils.resolveConfinedFile(baseDir, item.relativePath)
    }

    fun parseSafeContentUri(item: SharedFileItem): Uri? {
        if (!item.isDirect) return null
        val raw = item.directContentUri ?: return null
        val parsed = runCatching { Uri.parse(raw) }.getOrNull() ?: return null
        return if (parsed.scheme == "content") parsed else null
    }

    fun queryDirectFileSize(uri: Uri): Long {
        val resolver = context.contentResolver
        val fromCursor = runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (idx >= 0 && !cursor.isNull(idx)) cursor.getLong(idx) else -1L
                } else -1L
            } ?: -1L
        }.getOrDefault(-1L)
        if (fromCursor > 0L) return fromCursor

        val fromAfd = runCatching {
            resolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
        }.getOrDefault(-1L)
        if (fromAfd > 0L) return fromAfd

        val fromPfd = runCatching {
            resolver.openFileDescriptor(uri, "r")?.use { it.statSize } ?: -1L
        }.getOrDefault(-1L)
        return if (fromPfd > 0L) fromPfd else fromCursor.coerceAtLeast(0L)
    }

    suspend fun registerReceivedFile(
        file: File,
        peerName: String,
    ): SharedFileItem = withContext(Dispatchers.IO) {
        val name = file.name
        val mime = SecurityUtils.detectMimeType(name)
        val item = SharedFileItem(
            id = UUID.randomUUID().toString(),
            name = name,
            extension = SecurityUtils.detectExtension(name),
            mimeType = mime,
            sizeBytes = file.length(),
            category = SecurityUtils.detectCategory(name, mime),
            source = FileSource.RECEIVED,
            addedAt = System.currentTimeMillis(),
            relativePath = name,
            uploadedBy = peerName,
            directContentUri = null,
            isDirect = false,
        )
        sharedFileDao.upsert(SharedFileEntity.fromDomain(item))
        item
    }

    /**
     * Links a user-picked SAF document URI directly (zero-copy) when [preferDirect] is true
     * and persistable read permission is granted; otherwise streams a copy into LocalShare/Shared
     * using a 256 KB buffer without loading the file into RAM.
     */
    suspend fun importDocumentUri(uri: Uri, preferDirect: Boolean = true): ImportResult? = withContext(Dispatchers.IO) {
        if (uri.scheme != "content") return@withContext null
        val resolver = context.contentResolver
        var displayName = "shared_${System.currentTimeMillis()}"
        var queriedSize = -1L

        runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                        displayName = cursor.getString(nameIdx)
                    }
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        queriedSize = cursor.getLong(sizeIdx)
                    }
                }
            }
        }
        val safeName = SecurityUtils.sanitizeFilename(displayName)
        var fellBackToCopy = false

        if (preferDirect) {
            val persisted = runCatching {
                resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                true
            }.getOrDefault(false)

            if (persisted) {
                val resolvedSize = if (queriedSize > 0L) queriedSize else queryDirectFileSize(uri)
                val mime = HttpRange.resolveStreamMimeType(resolver.getType(uri), safeName)
                val item = SharedFileItem(
                    id = UUID.randomUUID().toString(),
                    name = safeName,
                    extension = SecurityUtils.detectExtension(safeName),
                    mimeType = mime,
                    sizeBytes = resolvedSize.coerceAtLeast(0L),
                    category = SecurityUtils.detectCategory(safeName, mime),
                    source = FileSource.SHARED,
                    addedAt = System.currentTimeMillis(),
                    relativePath = "",
                    uploadedBy = "This device",
                    directContentUri = uri.toString(),
                    isDirect = true,
                )
                sharedFileDao.upsert(SharedFileEntity.fromDomain(item))
                return@withContext ImportResult(item = item, usedDirectMode = true)
            } else {
                fellBackToCopy = true
            }
        }

        val tempFile = File(sharedDir, ".importing_${UUID.randomUUID()}.tmp")
        try {
            resolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tempFile).use { output ->
                    val buffer = ByteArray(HttpRange.STREAM_BUFFER_SIZE)
                    while (true) {
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                    }
                    output.flush()
                }
            } ?: return@withContext null

            val destFile = synchronized(sharedFileLock) {
                val target = SecurityUtils.resolveUniqueFile(sharedDir, safeName)
                if (!tempFile.renameTo(target)) {
                    tempFile.copyTo(target, overwrite = true)
                    tempFile.delete()
                }
                target
            }

            val finalName = destFile.name
            val mime = HttpRange.resolveStreamMimeType(resolver.getType(uri), finalName)
            val item = SharedFileItem(
                id = UUID.randomUUID().toString(),
                name = finalName,
                extension = SecurityUtils.detectExtension(finalName),
                mimeType = mime,
                sizeBytes = destFile.length(),
                category = SecurityUtils.detectCategory(finalName, mime),
                source = FileSource.SHARED,
                addedAt = System.currentTimeMillis(),
                relativePath = finalName,
                uploadedBy = "This device",
                directContentUri = null,
                isDirect = false,
            )
            sharedFileDao.upsert(SharedFileEntity.fromDomain(item))
            ImportResult(item = item, usedDirectMode = false, fellBackToCopy = fellBackToCopy)
        } catch (t: Throwable) {
            tempFile.delete()
            throw t
        }
    }

    suspend fun deleteFile(id: String): Boolean = withContext(Dispatchers.IO) {
        val entity = sharedFileDao.getById(id) ?: return@withContext false
        val item = entity.toDomain()
        if (item.isDirect) {
            // Never delete the user's original file for Direct shares; release permission only if unused
            val rawUri = item.directContentUri
            if (rawUri != null) {
                val stillReferenced = sharedFileDao.getAllOnce().any { it.id != id && it.directContentUri == rawUri }
                if (!stillReferenced) {
                    runCatching {
                        context.contentResolver.releasePersistableUriPermission(
                            Uri.parse(rawUri),
                            Intent.FLAG_GRANT_READ_URI_PERMISSION,
                        )
                    }
                }
            }
        } else {
            runCatching {
                val diskFile = resolveDiskFile(item)
                if (diskFile.exists()) diskFile.delete()
            }
        }
        sharedFileDao.deleteById(id)
        true
    }

    suspend fun saveTransferRecord(record: TransferItem) = withContext(Dispatchers.IO) {
        transferDao.upsert(TransferRecordEntity.fromDomain(record))
    }

    suspend fun clearTransferHistory() = withContext(Dispatchers.IO) {
        transferDao.clearHistory()
    }

    suspend fun getStorageInfo(label: String): StorageInfo = withContext(Dispatchers.IO) {
        val items = sharedFileDao.getAllOnce()
        val available = runCatching {
            val stat = StatFs(rootDir.absolutePath)
            stat.availableBytes
        }.getOrDefault(0L)
        StorageInfo(
            // Count only Hub-stored bytes; Direct zero-copy links consume no extra LocalShare storage
            totalUsedBytes = items.filterNot { it.isDirect }.sumOf { it.sizeBytes },
            availableBytes = available,
            receivedCount = items.count { it.source == FileSource.RECEIVED.name },
            sharedCount = items.count { it.source == FileSource.SHARED.name },
            storagePathLabel = label,
        )
    }

    private suspend fun reconcileMissingFiles() {
        val all = sharedFileDao.getAllOnce()
        for (entity in all) {
            val item = entity.toDomain()
            val exists = if (item.isDirect) {
                val uri = parseSafeContentUri(item)
                if (uri == null) false else {
                    runCatching {
                        context.contentResolver.openFileDescriptor(uri, "r")?.use { true } ?: false
                    }.getOrDefault(false)
                }
            } else {
                runCatching { resolveDiskFile(item).exists() }.getOrDefault(false)
            }
            if (!exists) {
                sharedFileDao.deleteById(entity.id)
            }
        }
    }
}
