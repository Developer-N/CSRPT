package ir.namoo.quran.download

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.byagowi.persiancalendar.utils.logException
import ir.namoo.commons.koin.getKoinInstance

class QuranDownloadPostProcessWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    private val coordinator: QuranAudioDownloadCoordinator = getKoinInstance()

    override suspend fun doWork(): Result {
        val downloadId = inputData.getLong(KEY_DOWNLOAD_ID, -1L)
        if (downloadId <= 0) return Result.success()
        return runCatching {
            coordinator.processCompletedDownload(downloadId)
            Result.success()
        }.onFailure(logException).getOrElse { Result.retry() }
    }

    companion object {
        const val KEY_DOWNLOAD_ID = "download_id"
    }
}

