package ir.namoo.quran.download

object QuranDownloadStatus {
    const val QUEUED = "queued"
    const val DOWNLOADING = "downloading"
    const val UNZIPPING = "unzipping"
    const val COMPLETED = "completed"
    const val FAILED = "failed"
}

data class QuranDownloadSnapshot(
    val status: Int,
    val totalBytes: Long,
    val downloadedBytes: Long,
    val reason: Int,
)

data class QuranBatchProgressState(
    val qariId: Int = -1,
    val qariName: String = "",
    val totalSuras: Int = 0,
    val readyCount: Int = 0,
    val failedCount: Int = 0,
    val queuedCount: Int = 0,
    val downloadingCount: Int = 0,
    val activeCount: Int = 0,
    val currentSura: Int? = null,
    val currentChapterName: String = "",
    val currentProgress: Float = 0f,
) {
    val processedCount: Int get() = readyCount + failedCount
    val hasActiveWork: Boolean get() = queuedCount > 0 || activeCount > 0
    val canCancelAll: Boolean get() = queuedCount > 0 || downloadingCount > 0
    val overallProgress: Float
        get() = when {
            totalSuras <= 0 -> 0f
            currentSura != null && activeCount > 0 ->
                ((readyCount.toFloat() + currentProgress.coerceIn(0f, 1f)) / totalSuras).coerceIn(0f, 1f)

            else -> (readyCount.toFloat() / totalSuras).coerceIn(0f, 1f)
        }
}

