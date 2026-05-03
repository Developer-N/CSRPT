package ir.namoo.quran.db

import android.content.Context
import android.util.Log
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy.Companion.REPLACE
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import ir.namoo.quran.download.QuranDownloadStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Entity(
    indices = [
        Index(value = ["qariId", "sura"], unique = true),
        Index(value = ["downloadRequest"]),
    ],
)
data class FileDownloadEntity(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val downloadRequest: Long = -1L,
    val downloadFile: String,
    val folderPath: String,
    val sura: Int,
    val qariId: Int,
    val chapterName: String = "",
    val qariName: String = "",
    val status: String = QuranDownloadStatus.QUEUED,
    val queueOrder: Long = 0L,
    val createdAt: Long = System.currentTimeMillis(),
)

@Dao
interface FileDownloadDAO {

    @Query("SELECT * FROM FileDownloadEntity")
    suspend fun getAllDownloads(): List<FileDownloadEntity>

    @Query("SELECT * FROM FileDownloadEntity WHERE qariId = :qariId ORDER BY sura")
    suspend fun getDownloadsByQari(qariId: Int): List<FileDownloadEntity>

    @Query("SELECT * FROM FileDownloadEntity WHERE qariId = :qariId AND sura = :sura LIMIT 1")
    suspend fun getDownloadByQariAndSura(qariId: Int, sura: Int): FileDownloadEntity?

    @Query("SELECT * FROM FileDownloadEntity WHERE downloadRequest = :downloadRequest LIMIT 1")
    suspend fun getDownloadByRequest(downloadRequest: Long): FileDownloadEntity?

    @Query(
        "SELECT * FROM FileDownloadEntity WHERE qariId = :qariId AND status IN (:statuses) ORDER BY queueOrder ASC, id ASC"
    )
    suspend fun getDownloadsByStatuses(qariId: Int, statuses: List<String>): List<FileDownloadEntity>

    @Query("SELECT MAX(queueOrder) FROM FileDownloadEntity WHERE qariId = :qariId")
    suspend fun getMaxQueueOrder(qariId: Int): Long?

    @Query("SELECT DISTINCT qariId FROM FileDownloadEntity WHERE status IN (:statuses) ORDER BY qariId")
    suspend fun getTrackedQariIds(statuses: List<String>): List<Int>

    @Query("DELETE FROM FileDownloadEntity WHERE id = :id")
    suspend fun removeByFileId(id: Int)

    @Insert(onConflict = REPLACE)
    suspend fun insert(fileDownloadEntity: FileDownloadEntity)

}

@Database(version = 8, exportSchema = false, entities = [FileDownloadEntity::class])
abstract class FileDownloadDB : RoomDatabase() {
    abstract fun getFileDownloadDao(): FileDownloadDAO

    companion object {
        private var instance: FileDownloadDB? = null
        fun getInstance(context: Context): FileDownloadDB {
            return instance ?: synchronized(FileDownloadDB::class) {
                val db = Room.databaseBuilder(
                    context.applicationContext, FileDownloadDB::class.java, "fileDownload.db"
                ).fallbackToDestructiveMigration(dropAllTables = true).build()
                instance = db
                db
            }
        }
    }
}

class FileDownloadRepository(private val fileDownloadDAO: FileDownloadDAO) {
    suspend fun getAllDownloads(): List<FileDownloadEntity> {
        runCatching {
            return fileDownloadDAO.getAllDownloads()
        }.onFailure { return emptyList() }.getOrElse { return emptyList() }
    }

    suspend fun getDownloadsByQari(qariId: Int): List<FileDownloadEntity> = withContext(Dispatchers.IO) {
        runCatching {
            fileDownloadDAO.getDownloadsByQari(qariId)
        }.getOrElse { emptyList() }
    }

    suspend fun getDownloadByQariAndSura(qariId: Int, sura: Int): FileDownloadEntity? =
        withContext(Dispatchers.IO) {
            runCatching {
                fileDownloadDAO.getDownloadByQariAndSura(qariId, sura)
            }.getOrNull()
        }

    suspend fun getDownloadByRequest(downloadRequest: Long): FileDownloadEntity? =
        withContext(Dispatchers.IO) {
            runCatching {
                fileDownloadDAO.getDownloadByRequest(downloadRequest)
            }.getOrNull()
        }

    suspend fun getDownloadsByStatuses(qariId: Int, statuses: List<String>): List<FileDownloadEntity> =
        withContext(Dispatchers.IO) {
            runCatching {
                fileDownloadDAO.getDownloadsByStatuses(qariId, statuses)
            }.getOrElse { emptyList() }
        }

    suspend fun getActiveDownload(qariId: Int): FileDownloadEntity? =
        getDownloadsByStatuses(
            qariId,
            listOf(QuranDownloadStatus.DOWNLOADING, QuranDownloadStatus.UNZIPPING),
        ).firstOrNull()

    suspend fun getQueuedDownloads(qariId: Int): List<FileDownloadEntity> =
        getDownloadsByStatuses(qariId, listOf(QuranDownloadStatus.QUEUED))

    suspend fun getNextQueueOrder(qariId: Int): Long = withContext(Dispatchers.IO) {
        runCatching {
            (fileDownloadDAO.getMaxQueueOrder(qariId) ?: 0L) + 1L
        }.getOrElse { 1L }
    }

    suspend fun getTrackedQariIds(): List<Int> = withContext(Dispatchers.IO) {
        runCatching {
            fileDownloadDAO.getTrackedQariIds(
                listOf(
                    QuranDownloadStatus.QUEUED,
                    QuranDownloadStatus.DOWNLOADING,
                    QuranDownloadStatus.UNZIPPING,
                ),
            )
        }.getOrElse { emptyList() }
    }

    suspend fun delete(id: Int) = withContext(Dispatchers.IO) {
        runCatching {
            fileDownloadDAO.removeByFileId(id)
        }
    }

    suspend fun insert(fileDownloadEntity: FileDownloadEntity) = withContext(Dispatchers.IO) {
        runCatching {
            fileDownloadDAO.insert(fileDownloadEntity)
        }.onFailure { ex ->
            Log.e("FileDownloadRepository", "insert: ${ex.message}", ex)
        }
    }
}
