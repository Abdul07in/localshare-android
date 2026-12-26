package com.example.data.model

import kotlinx.serialization.Serializable

@Serializable
enum class NetworkMode {
    WIFI,
    HOTSPOT,
    DISCONNECTED,
}

@Serializable
enum class ServerStatus {
    STOPPED,
    STARTING,
    RUNNING,
    ERROR,
}

@Serializable
enum class FileCategory {
    IMAGE,
    VIDEO,
    AUDIO,
    DOCUMENT,
    ARCHIVE,
    OTHER,
}

@Serializable
enum class FileSource {
    SHARED,
    RECEIVED,
}

@Serializable
enum class TransferDirection {
    UPLOAD,
    DOWNLOAD,
}

@Serializable
enum class TransferStatus {
    ACTIVE,
    COMPLETED,
    FAILED,
    CANCELLED,
}

@Serializable
enum class ThemePreference {
    SYSTEM,
    LIGHT,
    DARK,
}

@Serializable
enum class FileSortOption {
    DATE_DESC,
    NAME_ASC,
    SIZE_DESC,
}

@Serializable
enum class FileFilter {
    ALL,
    IMAGES,
    DOCS,
    MEDIA,
    ARCHIVES,
}

@Serializable
enum class TransferTab {
    ALL,
    UPLOADING,
    DOWNLOADING,
    COMPLETED,
    FAILED,
}

@Serializable
data class SharedFileItem(
    val id: String,
    val name: String,
    val extension: String,
    val mimeType: String,
    val sizeBytes: Long,
    val category: FileCategory,
    val source: FileSource,
    val addedAt: Long,
    val relativePath: String,
    val uploadedBy: String = "This device",
    val directContentUri: String? = null,
    val isDirect: Boolean = false,
)

@Serializable
data class TransferItem(
    val id: String,
    val fileId: String = "",
    val fileName: String,
    val fileSizeBytes: Long,
    val bytesTransferred: Long,
    val direction: TransferDirection,
    val status: TransferStatus,
    val progress: Float,
    val speedBytesPerSec: Long,
    val etaSeconds: Long,
    val peerName: String,
    val peerIp: String,
    val startedAt: Long,
    val finishedAt: Long? = null,
    val errorMessage: String? = null,
)

@Serializable
data class ConnectedDevice(
    val id: String,
    val name: String,
    val ipAddress: String,
    val userAgent: String = "",
    val connectedAt: Long,
    val lastActivityAt: Long,
    val transferCount: Int = 0,
    val bytesTransferred: Long = 0L,
    val isRevoked: Boolean = false,
    val isPaired: Boolean = false,
    val activeConnectionCount: Int = 0,
)

@Serializable
data class SessionInfo(
    val deviceName: String,
    val serverStatus: ServerStatus,
    val networkMode: NetworkMode,
    val ipAddress: String?,
    val port: Int,
    val serverUrl: String?,
    val pinRequired: Boolean,
    val allowDelete: Boolean,
    val connectedDeviceCount: Int,
    val maxUploadSizeBytes: Long,
    val availableStorageBytes: Long,
    val startedAt: Long? = null,
)

@Serializable
data class NetworkState(
    val mode: NetworkMode = NetworkMode.DISCONNECTED,
    val ipAddress: String? = null,
    val interfaceName: String? = null,
    val ssidHint: String? = null,
)

data class AppSettings(
    val deviceName: String,
    val port: Int = 8080,
    val pinRequired: Boolean = true,
    val sessionPin: String = "482910",
    val allowDeleteByPeers: Boolean = true,
    val maxConcurrentTransfers: Int = 4,
    val maxUploadSizeMb: Int = 0, // 0 = Unlimited (bounded by free device storage minus safety reserve)
    val directTransferEnabled: Boolean = true,
    val autoStopMinutes: Int = 0,
    val sessionExpireMinutes: Int = 120,
    val themePreference: ThemePreference = ThemePreference.SYSTEM,
    val customStorageLabel: String = "LocalShare/Received",
)

data class StorageInfo(
    val totalUsedBytes: Long = 0L,
    val availableBytes: Long = 0L,
    val receivedCount: Int = 0,
    val sharedCount: Int = 0,
    val storagePathLabel: String = "LocalShare/Received",
)

@Serializable
data class SharedNote(
    val id: String,
    val text: String,
    val authorName: String,
    val authorIp: String,
    val createdAt: Long,
)

@Serializable
enum class WatchPartyMediaType {
    VIDEO,
    AUDIO,
}

@Serializable
data class WatchPartyState(
    val active: Boolean = false,
    val fileId: String? = null,
    val fileName: String = "",
    val mimeType: String = "",
    val mediaType: WatchPartyMediaType = WatchPartyMediaType.VIDEO,
    val durationMs: Long = 0L,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val updatedAtEpochMs: Long = 0L,
    val revision: Long = 0L,
    val serverNowMs: Long = 0L,
    val hostOnlyControl: Boolean = true,
)

