package ir.namoo.quran.download

import android.app.DownloadManager
import android.content.Context
import com.byagowi.persiancalendar.utils.logException
import ir.namoo.quran.chapters.data.ChapterEntity
import ir.namoo.quran.db.FileDownloadEntity
import ir.namoo.quran.db.FileDownloadRepository
import ir.namoo.quran.qari.QariEntity
import ir.namoo.quran.utils.getAyaFileName
import ir.namoo.quran.utils.getQuranDirectoryInInternal
import ir.namoo.quran.utils.getQuranDirectoryInSD
import ir.namoo.quran.utils.getSelectedQuranDirectoryPath
import ir.namoo.quran.utils.getSuraFileName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.lingala.zip4j.ZipFile
import java.io.File

class QuranAudioDownloadCoordinator(
    private val context: Context,
    private val quranDownloader: QuranDownloader,
    private val downloadRepository: FileDownloadRepository,
) {

    suspend fun queueDownload(qari: QariEntity, chapter: ChapterEntity): FileDownloadEntity =
        withContext(Dispatchers.IO) {
            val existing = downloadRepository.getDownloadByQariAndSura(qari.id, chapter.sura)
            if (existing?.status == QuranDownloadStatus.COMPLETED && isSuraDownloaded(qari, chapter)) {
                return@withContext existing
            }
            existing?.takeIf {
                it.status in activeStatuses || it.status == QuranDownloadStatus.QUEUED
            }?.let {
                return@withContext it
            }
            existing?.let { downloadRepository.delete(it.id) }

            val entity = buildEntity(qari, chapter)
            if (downloadRepository.getActiveDownload(qari.id) == null) {
                startDownload(entity)
            } else {
                val queuedEntity = entity.copy(
                    status = QuranDownloadStatus.QUEUED,
                    queueOrder = downloadRepository.getNextQueueOrder(qari.id),
                )
                downloadRepository.insert(queuedEntity)
                queuedEntity
            }
        }.also { refreshQueueNotificationService() }

    suspend fun queueAll(qari: QariEntity, chapters: List<ChapterEntity>): Int =
        withContext(Dispatchers.IO) {
            val existingDownloads = downloadRepository.getDownloadsByQari(qari.id).associateBy { it.sura }
            var hasActiveDownload = existingDownloads.values.any { it.status in activeStatuses }
            var nextQueueOrder = downloadRepository.getNextQueueOrder(qari.id)
            var queuedCount = 0

            chapters.forEach { chapter ->
                val existing = existingDownloads[chapter.sura]
                when (existing?.status) {
                    QuranDownloadStatus.COMPLETED,
                    QuranDownloadStatus.DOWNLOADING,
                    QuranDownloadStatus.UNZIPPING,
                    QuranDownloadStatus.QUEUED,
                    -> return@forEach
                }
                if (isSuraDownloaded(qari, chapter)) {
                    persistCompletedDownload(qari, chapter, existing)
                    return@forEach
                }
                existing?.let { downloadRepository.delete(it.id) }
                val entity = buildEntity(qari, chapter)
                if (!hasActiveDownload) {
                    hasActiveDownload = true
                    startDownload(entity)
                } else {
                    val queuedEntity = entity.copy(
                        status = QuranDownloadStatus.QUEUED,
                        queueOrder = nextQueueOrder++,
                    )
                    downloadRepository.insert(queuedEntity)
                }
                queuedCount++
            }
            queuedCount
        }.also { refreshQueueNotificationService() }

    suspend fun restartSingleDownload(qari: QariEntity, chapter: ChapterEntity): FileDownloadEntity =
        withContext(Dispatchers.IO) {
            downloadRepository.getDownloadByQariAndSura(qari.id, chapter.sura)?.let { existing ->
                if (existing.downloadRequest > 0L) quranDownloader.cancelDownload(existing.downloadRequest)
                downloadRepository.delete(existing.id)
            }

            val entity = buildEntity(qari, chapter)
            startDownload(entity)
        }.also { refreshQueueNotificationService() }

    suspend fun cancelDownload(qariId: Int, sura: Int): FileDownloadEntity? = withContext(Dispatchers.IO) {
        val downloadInfo = downloadRepository.getDownloadByQariAndSura(qariId, sura) ?: return@withContext null
        val shouldStartNext = downloadInfo.status == QuranDownloadStatus.DOWNLOADING
        if (downloadInfo.downloadRequest > 0) quranDownloader.cancelDownload(downloadInfo.downloadRequest)
        downloadRepository.delete(downloadInfo.id)
        deleteZipIfExists(downloadInfo.folderPath)
        if (shouldStartNext) startNextQueuedDownload(qariId)
        downloadInfo
    }.also { refreshQueueNotificationService() }

    suspend fun cancelAllDownloads(qariId: Int): Int = withContext(Dispatchers.IO) {
        val downloads = downloadRepository.getDownloadsByQari(qariId)
        var canceledCount = 0
        downloads.forEach { download ->
            when (download.status) {
                QuranDownloadStatus.DOWNLOADING,
                QuranDownloadStatus.QUEUED,
                -> {
                    if (download.downloadRequest > 0L) {
                        quranDownloader.cancelDownload(download.downloadRequest)
                    }
                    deleteZipIfExists(download.folderPath)
                    downloadRepository.delete(download.id)
                    canceledCount++
                }
            }
        }
        canceledCount
    }.also { refreshQueueNotificationService() }

    suspend fun syncStoredDownload(qari: QariEntity, chapter: ChapterEntity): Boolean =
        withContext(Dispatchers.IO) {
            val isDownloaded = isSuraDownloaded(qari, chapter)
            val existing = downloadRepository.getDownloadByQariAndSura(qari.id, chapter.sura)
            when {
                isDownloaded -> persistCompletedDownload(qari, chapter, existing)
                existing?.status == QuranDownloadStatus.COMPLETED -> downloadRepository.delete(existing.id)
            }
            isDownloaded
        }

    suspend fun processCompletedDownload(downloadId: Long) = withContext(Dispatchers.IO) {
        val downloadInfo = downloadRepository.getDownloadByRequest(downloadId) ?: return@withContext
        runCatching {
            val snapshot = quranDownloader.getDownloadSnapshot(downloadId)
            when (snapshot?.status) {
                DownloadManager.STATUS_SUCCESSFUL -> {
                    downloadRepository.insert(downloadInfo.copy(status = QuranDownloadStatus.UNZIPPING))
                    unzipDownloadedFile(downloadInfo.folderPath)
                    downloadRepository.insert(
                        downloadInfo.copy(
                            downloadRequest = -1L,
                            status = QuranDownloadStatus.COMPLETED,
                            queueOrder = 0L,
                        ),
                    )
                }

                DownloadManager.STATUS_FAILED -> {
                    deleteZipIfExists(downloadInfo.folderPath)
                    downloadRepository.insert(
                        downloadInfo.copy(
                            downloadRequest = -1L,
                            status = QuranDownloadStatus.FAILED,
                            queueOrder = 0L,
                        ),
                    )
                }

                else -> return@withContext
            }
        }.onFailure {
            deleteZipIfExists(downloadInfo.folderPath)
            downloadRepository.insert(
                downloadInfo.copy(
                    downloadRequest = -1L,
                    status = QuranDownloadStatus.FAILED,
                    queueOrder = 0L,
                ),
            )
            logException(it)
        }
        startNextQueuedDownload(downloadInfo.qariId)
    }.also { refreshQueueNotificationService() }

    suspend fun ensureQueueProgress(qariId: Int) = withContext(Dispatchers.IO) {
        if (downloadRepository.getActiveDownload(qariId) == null) {
            startNextQueuedDownload(qariId)
        }
    }

    suspend fun getBatchProgress(qariId: Int, totalSuras: Int): QuranBatchProgressState =
        withContext(Dispatchers.IO) {
            val downloads = downloadRepository.getDownloadsByQari(qariId)
            val currentDownload = downloads.firstOrNull {
                it.status == QuranDownloadStatus.DOWNLOADING && it.downloadRequest > 0L
            }
            val currentUnzipping = downloads.firstOrNull { it.status == QuranDownloadStatus.UNZIPPING }
            val snapshot = currentDownload?.let { quranDownloader.getDownloadSnapshot(it.downloadRequest) }
            val currentProgress = if (snapshot != null && snapshot.totalBytes > 0) {
                snapshot.downloadedBytes.toFloat() / snapshot.totalBytes.toFloat()
            } else 0f
            QuranBatchProgressState(
                qariId = qariId,
                qariName = downloads.firstOrNull()?.qariName.orEmpty(),
                totalSuras = totalSuras,
                readyCount = downloads.count { it.status == QuranDownloadStatus.COMPLETED },
                failedCount = downloads.count { it.status == QuranDownloadStatus.FAILED },
                queuedCount = downloads.count { it.status == QuranDownloadStatus.QUEUED },
                downloadingCount = downloads.count { it.status == QuranDownloadStatus.DOWNLOADING },
                activeCount = downloads.count {
                    it.status == QuranDownloadStatus.DOWNLOADING || it.status == QuranDownloadStatus.UNZIPPING
                },
                currentSura = currentDownload?.sura ?: currentUnzipping?.sura,
                currentChapterName = currentDownload?.chapterName ?: currentUnzipping?.chapterName.orEmpty(),
                currentProgress = currentProgress,
            )
        }

    suspend fun deleteDownloadedFiles(folderName: String, sura: Int, ayaCount: Int) =
        withContext(Dispatchers.IO) {
            for (aya in 1..ayaCount) {
                val internalFile = File(
                    getQuranDirectoryInInternal(context) + File.separator + folderName + File.separator +
                        getAyaFileName(sura, aya),
                )
                val externalFile = File(
                    getQuranDirectoryInSD(context) + File.separator + folderName + File.separator +
                        getAyaFileName(sura, aya),
                )
                if (internalFile.exists()) internalFile.delete()
                if (externalFile.exists()) externalFile.delete()
            }
        }

    private suspend fun startNextQueuedDownload(qariId: Int): FileDownloadEntity? {
        if (downloadRepository.getActiveDownload(qariId) != null) return null
        val queuedDownload = downloadRepository.getQueuedDownloads(qariId).firstOrNull() ?: return null
        return startDownload(queuedDownload)
    }

    private suspend fun startDownload(entity: FileDownloadEntity): FileDownloadEntity {
        val file = File(entity.folderPath)
        file.parentFile?.mkdirs()
        if (file.exists()) file.delete()
        val requestId = quranDownloader.downloadFile(
            url = entity.downloadFile,
            destination = file,
            chapterName = entity.chapterName,
            qari = entity.qariName,
        )
        val updatedEntity = entity.copy(
            downloadRequest = requestId,
            status = if (requestId > 0) QuranDownloadStatus.DOWNLOADING else QuranDownloadStatus.FAILED,
            queueOrder = 0L,
        )
        downloadRepository.insert(updatedEntity)
        refreshQueueNotificationService()
        return updatedEntity
    }

    private suspend fun persistCompletedDownload(
        qari: QariEntity,
        chapter: ChapterEntity,
        existing: FileDownloadEntity?,
    ) {
        downloadRepository.insert(
            buildEntity(qari, chapter).copy(
                id = existing?.id ?: 0,
                downloadRequest = -1L,
                status = QuranDownloadStatus.COMPLETED,
                queueOrder = 0L,
            ),
        )
    }

    private fun buildEntity(qari: QariEntity, chapter: ChapterEntity): FileDownloadEntity {
        val suraFileName = getSuraFileName(chapter.sura)
        val destination =
            getSelectedQuranDirectoryPath(context) + File.separator + qari.folderName + File.separator + suraFileName
        return FileDownloadEntity(
            downloadFile = qari.suraZipsBaseLink + suraFileName,
            folderPath = destination,
            sura = chapter.sura,
            qariId = qari.id,
            chapterName = chapter.nameArabic,
            qariName = qari.name,
        )
    }

    private fun unzipDownloadedFile(path: String) {
        val file = File(path)
        if (!file.exists()) error("Downloaded file not found")
        if (file.extension.equals("zip", ignoreCase = true)) {
            ZipFile(file).extractAll(file.parent)
            file.delete()
        }
    }

    private fun deleteZipIfExists(path: String) {
        val file = File(path)
        if (file.exists()) file.delete()
    }

    private fun extractZipIfExists(path: String) {
        val file = File(path)
        if (file.exists() && file.extension.equals("zip", ignoreCase = true)) {
            ZipFile(file).extractAll(file.parent)
            file.delete()
        }
    }

    private fun isSuraDownloaded(qari: QariEntity, chapter: ChapterEntity): Boolean {
        val internalZip =
            getQuranDirectoryInInternal(context) + File.separator + qari.folderName + File.separator +
                getSuraFileName(chapter.sura)
        val externalZip =
            getQuranDirectoryInSD(context) + File.separator + qari.folderName + File.separator +
                getSuraFileName(chapter.sura)
        runCatching {
            extractZipIfExists(internalZip)
            extractZipIfExists(externalZip)
        }.onFailure(logException)

        return (1..chapter.ayaCount).all { aya ->
            val internalFile = File(
                getQuranDirectoryInInternal(context) + File.separator + qari.folderName + File.separator +
                    getAyaFileName(chapter.sura, aya),
            )
            val externalFile = File(
                getQuranDirectoryInSD(context) + File.separator + qari.folderName + File.separator +
                    getAyaFileName(chapter.sura, aya),
            )
            internalFile.exists() || externalFile.exists()
        }
    }

    private companion object {
        val activeStatuses = setOf(
            QuranDownloadStatus.DOWNLOADING,
            QuranDownloadStatus.UNZIPPING,
        )
    }

    private fun refreshQueueNotificationService() {
        QuranDownloadProgressService.stop(context)
    }
}


