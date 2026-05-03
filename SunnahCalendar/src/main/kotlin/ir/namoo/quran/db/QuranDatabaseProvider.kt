package ir.namoo.quran.db

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import net.lingala.zip4j.ZipFile
import java.io.File

class QuranDatabaseProvider(
    context: Context,
) {
    private val appContext = context.applicationContext
    private val databaseMutex = Mutex()

    @Volatile
    private var instance: QuranDB? = null

    fun database(): QuranDB {
        instance?.let { return it }
        return synchronized(this) {
            instance ?: QuranDB.build(appContext).also { instance = it }
        }
    }

    fun databaseFile(): File = appContext.getDatabasePath(QuranDB.DATABASE_NAME)

    fun isDatabaseFilePresent(): Boolean = databaseFile().exists()


    suspend fun installFromArchive(archive: File, password: CharArray): Boolean =
        databaseMutex.withLock {
            withContext(Dispatchers.IO) {
                runCatching {
                    val databaseDirectory = databaseFile().parentFile
                        ?: error("Quran database directory is not available")
                    if (!databaseDirectory.exists()) databaseDirectory.mkdirs()

                    synchronized(this@QuranDatabaseProvider) {
                        instance?.close()
                        instance = null
                    }

                    appContext.deleteDatabase(QuranDB.DATABASE_NAME)
                    File(databaseDirectory, "${QuranDB.DATABASE_NAME}-shm").delete()
                    File(databaseDirectory, "${QuranDB.DATABASE_NAME}-wal").delete()
                    File(databaseDirectory, "${QuranDB.DATABASE_NAME}-journal").delete()

                    val zipInDatabasesDir = File(databaseDirectory, archive.name)
                    archive.copyTo(zipInDatabasesDir, overwrite = true)
                    ZipFile(zipInDatabasesDir, password).extractAll(databaseDirectory.absolutePath)
                    zipInDatabasesDir.delete()
                }.isSuccess
            }
        }
}

