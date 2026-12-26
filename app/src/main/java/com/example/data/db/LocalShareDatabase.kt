package com.example.data.db

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.data.model.FileCategory
import com.example.data.model.FileSource
import com.example.data.model.SharedFileItem
import com.example.data.model.TransferDirection
import com.example.data.model.TransferItem
import com.example.data.model.TransferStatus
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "shared_files")
data class SharedFileEntity(
    @PrimaryKey val id: String,
    val name: String,
    val extension: String,
    val mimeType: String,
    val sizeBytes: Long,
    val category: String,
    val source: String,
    val addedAt: Long,
    val relativePath: String,
    val uploadedBy: String,
    val directContentUri: String? = null,
    val isDirect: Boolean = false,
) {
    fun toDomain(): SharedFileItem = SharedFileItem(
        id = id,
        name = name,
        extension = extension,
        mimeType = mimeType,
        sizeBytes = sizeBytes,
        category = runCatching { FileCategory.valueOf(category) }.getOrDefault(FileCategory.OTHER),
        source = runCatching { FileSource.valueOf(source) }.getOrDefault(FileSource.SHARED),
        addedAt = addedAt,
        relativePath = relativePath,
        uploadedBy = uploadedBy,
        directContentUri = directContentUri,
        isDirect = isDirect,
    )

    companion object {
        fun fromDomain(item: SharedFileItem) = SharedFileEntity(
            id = item.id,
            name = item.name,
            extension = item.extension,
            mimeType = item.mimeType,
            sizeBytes = item.sizeBytes,
            category = item.category.name,
            source = item.source.name,
            addedAt = item.addedAt,
            relativePath = item.relativePath,
            uploadedBy = item.uploadedBy,
            directContentUri = item.directContentUri,
            isDirect = item.isDirect,
        )
    }
}

@Entity(tableName = "transfer_history")
data class TransferRecordEntity(
    @PrimaryKey val id: String,
    val fileId: String,
    val fileName: String,
    val fileSizeBytes: Long,
    val bytesTransferred: Long,
    val direction: String,
    val status: String,
    val progress: Float,
    val speedBytesPerSec: Long,
    val etaSeconds: Long,
    val peerName: String,
    val peerIp: String,
    val startedAt: Long,
    val finishedAt: Long?,
    val errorMessage: String?,
) {
    fun toDomain(): TransferItem = TransferItem(
        id = id,
        fileId = fileId,
        fileName = fileName,
        fileSizeBytes = fileSizeBytes,
        bytesTransferred = bytesTransferred,
        direction = runCatching { TransferDirection.valueOf(direction) }.getOrDefault(TransferDirection.UPLOAD),
        status = runCatching { TransferStatus.valueOf(status) }.getOrDefault(TransferStatus.COMPLETED),
        progress = progress,
        speedBytesPerSec = speedBytesPerSec,
        etaSeconds = etaSeconds,
        peerName = peerName,
        peerIp = peerIp,
        startedAt = startedAt,
        finishedAt = finishedAt,
        errorMessage = errorMessage,
    )

    companion object {
        fun fromDomain(item: TransferItem) = TransferRecordEntity(
            id = item.id,
            fileId = item.fileId,
            fileName = item.fileName,
            fileSizeBytes = item.fileSizeBytes,
            bytesTransferred = item.bytesTransferred,
            direction = item.direction.name,
            status = item.status.name,
            progress = item.progress,
            speedBytesPerSec = item.speedBytesPerSec,
            etaSeconds = item.etaSeconds,
            peerName = item.peerName,
            peerIp = item.peerIp,
            startedAt = item.startedAt,
            finishedAt = item.finishedAt,
            errorMessage = item.errorMessage,
        )
    }
}

@Dao
interface SharedFileDao {
    @Query("SELECT * FROM shared_files ORDER BY addedAt DESC")
    fun observeAll(): Flow<List<SharedFileEntity>>

    @Query("SELECT * FROM shared_files WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): SharedFileEntity?

    @Query("SELECT * FROM shared_files")
    suspend fun getAllOnce(): List<SharedFileEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(file: SharedFileEntity)

    @Query("DELETE FROM shared_files WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface TransferDao {
    @Query("SELECT * FROM transfer_history ORDER BY startedAt DESC LIMIT 200")
    fun observeAll(): Flow<List<TransferRecordEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(record: TransferRecordEntity)

    @Query("DELETE FROM transfer_history WHERE status != 'ACTIVE'")
    suspend fun clearHistory()
}

@Database(
    entities = [SharedFileEntity::class, TransferRecordEntity::class],
    version = 2,
    exportSchema = false,
)
abstract class LocalShareDatabase : RoomDatabase() {
    abstract fun sharedFileDao(): SharedFileDao
    abstract fun transferDao(): TransferDao

    companion object {
        @Volatile
        private var instance: LocalShareDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE shared_files ADD COLUMN directContentUri TEXT")
                db.execSQL("ALTER TABLE shared_files ADD COLUMN isDirect INTEGER NOT NULL DEFAULT 0")
            }
        }

        fun getInstance(context: Context): LocalShareDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    LocalShareDatabase::class.java,
                    "localshare.db",
                ).addMigrations(MIGRATION_1_2)
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { instance = it }
            }
    }
}
