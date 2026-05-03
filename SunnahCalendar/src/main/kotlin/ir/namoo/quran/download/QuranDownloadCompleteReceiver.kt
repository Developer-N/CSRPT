package ir.namoo.quran.download

import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.byagowi.persiancalendar.utils.logException

class QuranDownloadCompleteReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
        runCatching {
            context ?: return
            if (intent?.action == "android.intent.action.DOWNLOAD_COMPLETE") {
                val id = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L)
                if (id != -1L) {
                    val workerInputData = Data.Builder()
                        .putLong(QuranDownloadPostProcessWorker.KEY_DOWNLOAD_ID, id)
                        .build()
                    val postProcessWorker = OneTimeWorkRequestBuilder<QuranDownloadPostProcessWorker>()
                        .setInputData(workerInputData)
                        .build()
                    WorkManager.getInstance(context).beginUniqueWork(
                        "quran-download-post-process-$id",
                        ExistingWorkPolicy.REPLACE,
                        postProcessWorker,
                    ).enqueue()
                }
            }
        }.onFailure(logException)
    }
}
