package ir.namoo.quran.chapters.data

import android.util.Log
import ir.namoo.quran.db.QCFChapters
import ir.namoo.quran.db.QCFV2Database
import ir.namoo.quran.db.QuranDatabaseProvider
import ir.namoo.quran.utils.chapterException


class ChapterRepository(
    private val databaseProvider: QuranDatabaseProvider,
    private val QCFV2Database: QCFV2Database,
) {


    suspend fun getAllChapters(): List<ChapterEntity> {
        runCatching {
            return databaseProvider.database().chapterDAO().getAllChapters()
        }.onFailure { ex ->
            chapterException = ex
            return emptyList()
        }.getOrElse { return emptyList() }
    }

    suspend fun updateChapter(chapterEntity: ChapterEntity) =
        databaseProvider.database().chapterDAO().update(chapterEntity)

    suspend fun getPage(page: Int) = databaseProvider.database().pjhDAO().getPage(page)
    suspend fun getJuz(juz: Int) = databaseProvider.database().pjhDAO().getJuz(juz)
    suspend fun getHizb(hizb: Int) = databaseProvider.database().pjhDAO().getHizb(hizb)
    suspend fun getVerse(id: Int) = databaseProvider.database().quranDAO().getVerse(id)
    suspend fun getQCFChapters(): List<QCFChapters> {
        runCatching {
            return QCFV2Database.qcfDao().getChapters()
        }.onFailure { ex ->
            Log.e("TAG", "getQCFChapters:${ex.message} ", ex)
            return emptyList()
        }.getOrElse { return emptyList() }
    }
}


