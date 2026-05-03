package ir.namoo.religiousprayers.ui.azkar.data

import android.annotation.SuppressLint
import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.byagowi.persiancalendar.utils.logException
import net.lingala.zip4j.ZipFile
import java.io.File
import java.io.FileOutputStream

@Database(
    entities = [AzkarCategory::class, AzkarChapter::class, AzkarItem::class, AzkarReference::class, Tasbih::class],
    version = 2,
    exportSchema = false
)
@SuppressLint("SdCardPath")
abstract class AzkarDB : RoomDatabase() {
    abstract fun azkarDao(): AzkarDAO

    companion object {
        private const val DATABASE_NAME = "azkarv2.db"
        private const val DATABASE_ARCHIVE_NAME = "azkarv2.zip"
        private const val DATABASE_ARCHIVE_PASSWORD = "@zKa6"

        private var instance: AzkarDB? = null

        fun getInstance(context: Context): AzkarDB {
            val appContext = context.applicationContext
            val databaseFile = appContext.getDatabasePath(DATABASE_NAME)
            if (!databaseFile.exists()) {
                copyDB(appContext)
                unzip(appContext)
            }
            return instance ?: synchronized(AzkarDB::class) {
                val db = Room.databaseBuilder(
                    appContext, AzkarDB::class.java, DATABASE_NAME
                ).addMigrations(MIGRATION_1_2).build()
                instance = db
                db
            }
        }

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("update azkar_items set ar = \"رَضِيتُ بِاللَّهِ رَبَّاً، وَبِالْإِسْلاَمِ دِيناً، وَبِمُحَمَّدٍ صلى الله عليه وسلم نَبِيّاً (ثلاث مرات)\" where id = 110")
            }

        }

        private fun copyDB(context: Context): Boolean = runCatching {
            val databasesDirectory = context.getDatabasePath(DATABASE_NAME).parentFile ?: return false
            if (!databasesDirectory.exists()) databasesDirectory.mkdirs()
            val outPutFile = File(databasesDirectory, DATABASE_ARCHIVE_NAME)
            context.assets.open(DATABASE_ARCHIVE_NAME).use { inputStream ->
                FileOutputStream(outPutFile).use { outputStream ->
                    inputStream.copyTo(outputStream)
                }
            }
            true
        }.onFailure(logException).getOrDefault(false)


        private fun unzip(context: Context): Boolean = runCatching {
            val databasesDirectory = context.getDatabasePath(DATABASE_NAME).parentFile ?: return false
            val archiveFile = File(databasesDirectory, DATABASE_ARCHIVE_NAME)
            ZipFile(archiveFile, DATABASE_ARCHIVE_PASSWORD.toCharArray())
                .extractAll(databasesDirectory.absolutePath)
            archiveFile.delete()
            true
        }.onFailure(logException).getOrDefault(false)
    }
}

@Dao
interface AzkarDAO {
    @Query("select * from azkar_categories")
    suspend fun getAzkarCategories(): List<AzkarCategory>

    @Query("select * from azkar_chapters")
    suspend fun getAzkarChapters(): List<AzkarChapter>

    @Query("select * from azkar_chapters where id=:chapterID")
    suspend fun getAzkarChapter(chapterID: Int): AzkarChapter

    @Update
    suspend fun updateAzkarChapter(azkarChapter: AzkarChapter)

    @Query("select * from azkar_items where chapter_id=:chapterID")
    suspend fun getAzkarItems(chapterID: Int): List<AzkarItem>

    @Query("select * from azkar_items where id=:itemID")
    suspend fun getAzkarItem(itemID: Int): AzkarItem?

    @Update
    suspend fun updateAzkarItem(azkarItem: AzkarItem)

    @Query("select * from azkar_references where chapter_id=:chapterID")
    suspend fun getAzkarReferences(chapterID: Int): List<AzkarReference>

    @Query("select * from tasbih")
    suspend fun getTasbihList(): List<Tasbih>

}

@Entity(tableName = "azkar_categories")
data class AzkarCategory(
    @ColumnInfo(name = "id") @PrimaryKey val id: Int,
    @ColumnInfo(name = "ckb") val kurdish: String?,
    @ColumnInfo(name = "ar") val arabic: String?,
    @ColumnInfo(name = "fa") val persian: String?,
    @ColumnInfo(name = "en") val english: String?
)

@Entity(tableName = "azkar_chapters")
data class AzkarChapter(
    @ColumnInfo(name = "id") @PrimaryKey val id: Int,
    @ColumnInfo(name = "category_id") val categoryID: Int,
    @ColumnInfo(name = "ckb") val kurdish: String?,
    @ColumnInfo(name = "ar") val arabic: String?,
    @ColumnInfo(name = "fa") val persian: String?,
    @ColumnInfo(name = "en") val english: String?,
    @ColumnInfo(name = "fav") val fav: Int
)

@Entity(tableName = "azkar_items")
data class AzkarItem(
    @ColumnInfo(name = "id") @PrimaryKey val id: Int,
    @ColumnInfo(name = "chapter_id") val chapterID: Int,
    @ColumnInfo(name = "ckb") val kurdish: String?,
    @ColumnInfo(name = "ar") val arabic: String?,
    @ColumnInfo(name = "fa") val persian: String?,
    @ColumnInfo(name = "en") val english: String?,
    @ColumnInfo(name = "sound") var sound: String?
)

@Entity(tableName = "azkar_references")
data class AzkarReference(
    @ColumnInfo(name = "id") @PrimaryKey val id: Int,
    @ColumnInfo(name = "chapter_id") val chapterID: Int,
    @ColumnInfo(name = "ckb") val kurdish: String?,
    @ColumnInfo(name = "ar") val arabic: String?,
    @ColumnInfo(name = "fa") val persian: String?,
    @ColumnInfo(name = "en") val english: String?
)

@Entity(tableName = "tasbih")
data class Tasbih(
    @ColumnInfo(name = "id") @PrimaryKey val id: Int,
    @ColumnInfo(name = "zikr") val zikr: String,
    @ColumnInfo(name = "count") val count: Int,
    @ColumnInfo(name = "time") val totalCount: Int
)
