package ir.namoo.quran.sura.data

import androidx.room.withTransaction
import ir.namoo.quran.chapters.data.ChapterEntity
import ir.namoo.quran.db.QCFV2Database
import ir.namoo.quran.db.QuranDatabaseProvider

class QuranRepository(
    private val databaseProvider: QuranDatabaseProvider,
    private val quranQCFV2Database: QCFV2Database,
) {

    suspend fun hasDatabaseContent(): Boolean {
        if (!databaseProvider.isDatabaseFilePresent()) return false
        return runCatching {
            databaseProvider.database().chapterDAO().getAllChapters().isNotEmpty()
        }.getOrDefault(false)
    }

    suspend fun fixVersePages(pageCorrections: Map<Int, Int>) {
        if (pageCorrections.isEmpty()) return
        runCatching {
            val quranDB = databaseProvider.database()
            quranDB.withTransaction {
                val quranDao = quranDB.quranDAO()
                val versesToUpdate = quranDao.getVerses(pageCorrections.keys.toList())
                    .mapNotNull { verse ->
                        val correctedPage = pageCorrections[verse.id] ?: return@mapNotNull null
                        if (verse.page == correctedPage) null else verse.copy(page = correctedPage)
                    }

                if (versesToUpdate.isNotEmpty()) {
                    quranDao.updateQuran(versesToUpdate)
                }
            }
        }
    }

    suspend fun getQuran(sura: Int): List<QuranEntity> {
        runCatching { return databaseProvider.database().quranDAO().getQuran(sura) }.onFailure { return emptyList() }
            .getOrElse { return emptyList() }
    }

    suspend fun getQuran(): List<QuranEntity> {
        runCatching { return databaseProvider.database().quranDAO().getQuran() }.onFailure { return emptyList() }
            .getOrElse { return emptyList() }
    }

    suspend fun getQuranPage(page: Int): List<QuranEntity> {
        runCatching {
            return databaseProvider.database().quranDAO().getQuranPage(page)
        }.onFailure { return emptyList() }
            .getOrElse { return emptyList() }
    }


    suspend fun getQuran(sura: Int, aya: Int): QuranEntity? {
        runCatching {
            return databaseProvider.database().quranDAO().getQuran(sura, aya)
        }.onFailure { return null }.getOrElse { return null }
    }

    suspend fun getTafsir(sura: Int): List<TafsirEntity> {
        runCatching { return databaseProvider.database().quranDAO().getTafsir(sura) }.onFailure { return emptyList() }
            .getOrElse { return emptyList() }
    }

    suspend fun getTafsirPage(page: Int): List<TafsirEntity> {
        runCatching {
            val quranDB = databaseProvider.database()
            val pageVerses = quranDB.quranDAO().getQuranPage(page)
            val tafsirs = mutableListOf<TafsirEntity>()
            pageVerses.forEach { verse ->
                tafsirs.add(quranDB.quranDAO().getTafsirVerse(verse.id))
            }
            return tafsirs
        }.onFailure { return emptyList() }
            .getOrElse { return emptyList() }
    }

    suspend fun getTafsir(): List<TafsirEntity> {
        runCatching { return databaseProvider.database().quranDAO().getTafsir() }.onFailure { return emptyList() }
            .getOrElse { return emptyList() }
    }

    suspend fun updateTafsir(tafsirEntity: TafsirEntity) =
        databaseProvider.database().quranDAO().updateTafsir(tafsirEntity)

    suspend fun getChapter(sura: Int): ChapterEntity? {
        runCatching { return databaseProvider.database().chapterDAO().getChapter(sura) }.onFailure { return null }
            .getOrElse { return null }
    }

    suspend fun updateQuran(quran: QuranEntity) {
        runCatching {
            databaseProvider.database().quranDAO().updateQuran(quran)
        }
    }

    suspend fun getVerse(id: Int): QuranEntity? {
        runCatching {
            return databaseProvider.database().quranDAO().getVerse(id)
        }.onFailure { return null }.getOrElse { return null }
    }

    suspend fun getBookmarks(): List<QuranEntity> {
        runCatching { return databaseProvider.database().quranDAO().getBookmarks() }.onFailure { return emptyList() }
            .getOrElse { return emptyList() }
    }

    suspend fun getNotes(): List<QuranEntity> {
        runCatching {
            return databaseProvider.database().quranDAO().getNotes().filterNot { it.note.isNullOrBlank() }
        }.onFailure { return emptyList() }.getOrElse { return emptyList() }
    }

    suspend fun searchInQuran(query: String): List<QuranEntity> {
        runCatching {
            return databaseProvider.database().quranDAO().searchInQuran("%$query%")
        }.onFailure { return emptyList() }.getOrElse { return emptyList() }
    }

    suspend fun searchInTafsirs(query: String): List<TafsirEntity> {
        runCatching {
            return databaseProvider.database().quranDAO().searchInTafsirs("%$query%")
        }.onFailure { return emptyList() }.getOrElse { return emptyList() }

    }

    suspend fun getQuranQCFVerses(page: Int) = quranQCFV2Database.qcfDao().getQuran(page)
}
