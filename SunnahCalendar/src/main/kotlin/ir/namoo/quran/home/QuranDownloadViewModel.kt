package ir.namoo.quran.home

import android.annotation.SuppressLint
import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.byagowi.persiancalendar.R
import com.byagowi.persiancalendar.utils.logException
import io.ktor.client.HttpClient
import io.ktor.client.engine.android.Android
import ir.namoo.commons.downloader.DownloadResult
import ir.namoo.commons.downloader.downloadFile
import ir.namoo.quran.db.QuranDatabaseProvider
import ir.namoo.quran.qari.QariRepository
import ir.namoo.quran.sura.data.QuranRepository
import ir.namoo.quran.utils.DB_LINK
import ir.namoo.quran.utils.getQuranDBDownloadFolder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class QuranDownloadViewModel(
    private val qariRepository: QariRepository,
    private val databaseProvider: QuranDatabaseProvider,
    private val quranRepository: QuranRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(QuranDownloadUiState())
    val uiState = _uiState.asStateFlow()

    @SuppressLint("SdCardPath")
    fun download(context: Context, onDatabaseReady: () -> Unit) {
        if (_uiState.value.isRunning) return

        viewModelScope.launch {
            _uiState.value = QuranDownloadUiState(
                isRunning = true,
                stage = QuranDownloadStage.Preparing,
                message = context.getString(R.string.downloading),
            )

            runCatching {
                syncQariList()

                val downloadDirectory = File(getQuranDBDownloadFolder(context)).apply { mkdirs() }
                val downloadedFile = File(downloadDirectory, "quran_v3.zip")
                if (downloadedFile.exists()) downloadedFile.delete()

                val ktor = HttpClient(Android)
                runCatching {
                    ktor.downloadFile(downloadedFile, DB_LINK).collect { result ->
                        when (result) {
                            is DownloadResult.Success -> installDatabase(
                                context = context,
                                archive = downloadedFile,
                                onDatabaseReady = onDatabaseReady,
                            )

                            is DownloadResult.Error -> {
                                _uiState.update {
                                    it.copy(
                                        isRunning = false,
                                        stage = QuranDownloadStage.Error,
                                        progress = 0f,
                                        errorMessage = result.message.ifBlank {
                                            context.getString(R.string.download_failed_tray_again)
                                        },
                                        message = context.getString(R.string.download_failed_tray_again),
                                    )
                                }
                            }

                            is DownloadResult.Progress -> {
                                _uiState.update {
                                    it.copy(
                                        stage = QuranDownloadStage.Downloading,
                                        progress = result.progress / 100f,
                                        message = context.getString(R.string.downloading),
                                        errorMessage = null,
                                    )
                                }
                            }

                            is DownloadResult.TotalSize -> {
                                _uiState.update { it.copy(totalSize = result.totalSize) }
                            }

                            is DownloadResult.DownloadedByte -> Unit
                        }
                    }
                }.also {
                    ktor.close()
                }
            }.onFailure {
                logException(it)
                _uiState.value = QuranDownloadUiState(
                    stage = QuranDownloadStage.Error,
                    message = context.getString(R.string.download_failed_tray_again),
                    errorMessage = it.message ?: context.getString(R.string.download_failed_tray_again),
                )
            }
        }
    }

    private suspend fun syncQariList() {
        withContext(Dispatchers.IO) {
            runCatching { qariRepository.getQariList() }
        }
    }

    private suspend fun installDatabase(
        context: Context,
        archive: File,
        onDatabaseReady: () -> Unit,
    ) {
        _uiState.update {
            it.copy(
                stage = QuranDownloadStage.Installing,
                message = context.getString(R.string.download_completed_unzip),
                progress = 0f,
            )
        }

        val isInstalled = runCatching {
            databaseProvider.installFromArchive(archive, "quran".toCharArray())
        }.onFailure(logException).getOrDefault(false)
        archive.delete()

        if (!isInstalled || !quranRepository.hasDatabaseContent()) {
            _uiState.value = QuranDownloadUiState(
                stage = QuranDownloadStage.Error,
                message = context.getString(R.string.download_failed_tray_again),
                errorMessage = context.getString(R.string.download_failed_tray_again),
            )
            return
        }

        _uiState.value = QuranDownloadUiState(
            stage = QuranDownloadStage.Completed,
            message = context.getString(R.string.downloaded),
        )
        onDatabaseReady()
    }

    fun clearErrorMessage() {
        _uiState.update { it.copy(errorMessage = null, message = "") }
    }

}

data class QuranDownloadUiState(
    val isRunning: Boolean = false,
    val stage: QuranDownloadStage = QuranDownloadStage.Idle,
    val progress: Float = 0f,
    val totalSize: Long = 0L,
    val message: String = "",
    val errorMessage: String? = null,
)

enum class QuranDownloadStage {
    Idle,
    Preparing,
    Downloading,
    Installing,
    Completed,
    Error,
}
