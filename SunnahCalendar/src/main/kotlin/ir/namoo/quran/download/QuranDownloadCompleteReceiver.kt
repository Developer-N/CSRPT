package ir.namoo.quran.download

import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.compose.ui.text.intl.Locale
import androidx.compose.ui.text.toLowerCase
import com.byagowi.persiancalendar.R
import com.byagowi.persiancalendar.utils.logException
import ir.namoo.commons.utils.toastMessage
import ir.namoo.quran.db.FileDownloadRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import net.lingala.zip4j.ZipFile
import org.koin.core.component.KoinComponent
import org.koin.core.component.get
import java.io.File

class QuranDownloadCompleteReceiver : BroadcastReceiver(), KoinComponent {
    private val quranDownloadRepository: FileDownloadRepository = get()

    override fun onReceive(context: Context?, intent: Intent?) {
        runCatching {
            context ?: return
            if (intent?.action == "android.intent.action.DOWNLOAD_COMPLETE") {
                val id = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L)
                if (id != -1L) {
                    CoroutineScope(Dispatchers.IO).launch {
                        val fileDownload = quranDownloadRepository.getAllDownloads()
                            .find { it.downloadRequest == id } ?: return@launch
                        if (!File(fileDownload.folderPath).exists()) return@launch
                        launch(Dispatchers.Main) {
                            context.toastMessage(context.getString(R.string.download_completed_unzip))
                        }
                        File(fileDownload.folderPath).let {
                            if (it.exists() && it.extension.toLowerCase(Locale("en")) == "zip") {
                                ZipFile(it).extractAll(it.parent)
                                it.delete()
                            }
                        }
                        quranDownloadRepository.delete(fileDownload.id)
                        launch(Dispatchers.Main) {
                            context.toastMessage(context.getString(R.string.files_are_ready))
                        }
                    }
                }
            }
        }.onFailure(logException)
    }
}
