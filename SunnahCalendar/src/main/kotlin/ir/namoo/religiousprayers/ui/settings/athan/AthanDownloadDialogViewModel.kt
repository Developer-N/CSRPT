package ir.namoo.religiousprayers.ui.settings.athan

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import androidx.compose.runtime.mutableStateListOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.ktor.client.HttpClient
import io.ktor.client.engine.android.Android
import io.ktor.client.plugins.HttpTimeout
import ir.namoo.commons.downloader.DownloadResult
import ir.namoo.commons.downloader.downloadFile
import ir.namoo.commons.model.Athan
import ir.namoo.commons.model.AthanDB
import ir.namoo.commons.model.ServerAthanModelResponse
import ir.namoo.commons.repository.DataState
import ir.namoo.commons.repository.PrayTimeRepository
import ir.namoo.commons.utils.getAthansDirectoryPath
import ir.namoo.commons.utils.toastMessage
import com.byagowi.persiancalendar.R
import com.byagowi.persiancalendar.utils.logException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.io.File

class AthanDownloadDialogViewModel(
    private val prayTimeRepository: PrayTimeRepository, private val athanDB: AthanDB
) : ViewModel() {
    private data class DownloadSnapshot(
        val progress: Float = 0f,
        val downloadedBytes: Long = 0L,
        val totalSize: Long = 0L,
        val isDownloading: Boolean = false,
    )

    private val httpClient = HttpClient(Android) {
        install(HttpTimeout)
    }
    private val mediaPlayer = MediaPlayer()
    private var loadJob: Job? = null
    private var loadedType: Int? = null
    private var currentPreviewKey: String? = null
    private val activeDownloadJobs = mutableMapOf<String, Job>()
    private val downloadSnapshots = mutableMapOf<String, DownloadSnapshot>()

    private val _isLoading = MutableStateFlow(false)
    val isLoading = _isLoading.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage = _errorMessage.asStateFlow()

    private val _athansState = mutableStateListOf<AthanState>()
    val athanState = _athansState

    private val _hasActiveDownloads = MutableStateFlow(false)
    val hasActiveDownloads = _hasActiveDownloads.asStateFlow()

    private fun keyOf(type: Int, id: Int) = "$type:$id"
    private fun keyOf(athan: AthanState) = keyOf(athan.type, athan.id)

    private fun applyRuntimeState(athan: AthanState): AthanState {
        val key = keyOf(athan)
        val snapshot = downloadSnapshots[key]
        return athan.copy(
            isDownloading = snapshot?.isDownloading == true,
            progress = snapshot?.progress ?: athan.progress,
            downloadedBytes = snapshot?.downloadedBytes ?: athan.downloadedBytes,
            totalSize = snapshot?.totalSize ?: athan.totalSize,
            isPreviewLoading = currentPreviewKey == key && athan.isPreviewLoading,
            isPreviewPlaying = currentPreviewKey == key && athan.isPreviewPlaying,
        )
    }

    private fun refreshAllRuntimeStates() {
        _athansState.forEachIndexed { index, athan ->
            _athansState[index] = applyRuntimeState(athan)
        }
        _hasActiveDownloads.value = _athansState.any { it.isDownloading }
    }

    private fun clearDownloadState(key: String, isDownloaded: Boolean = false, fileSize: Long = 0L) {
        downloadSnapshots.remove(key)
        updateAthanStateByKey(key) {
            it.copy(
                isDownloading = false,
                isLoading = false,
                isDownloaded = isDownloaded,
                isPreviewLoading = false,
                isPreviewPlaying = false,
                progress = 0f,
                downloadedBytes = fileSize,
                totalSize = fileSize,
            )
        }
    }

    private fun deleteIncompleteFile(file: File) {
        runCatching {
            if (file.exists()) file.delete()
        }.onFailure(logException)
    }

    fun loadData(type: Int, context: Context) {
        if (loadedType == type && _athansState.isNotEmpty()) {
            checkAthansState(context)
            refreshAllRuntimeStates()
            return
        }
        loadedType = type
        stopPreview()
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            prayTimeRepository.getAthansOrAlarms(type).collectLatest { state ->
                when (state) {
                    is DataState.Error -> {
                        _isLoading.value = false
                        _errorMessage.value = state.message
                    }

                    DataState.Loading -> {
                        _isLoading.value = true
                        _errorMessage.value = null
                    }

                    is DataState.Success -> {
                        val response = state.data as? ServerAthanModelResponse
                        if (response == null) {
                            _isLoading.value = false
                            _errorMessage.value = context.getString(R.string.download_failed_tray_again)
                            return@collectLatest
                        }
                        val athans = response.data
                        _athansState.clear()
                        _athansState.addAll(athans.map { athan ->
                            AthanState(
                                type = type,
                                id = athan.id,
                                name = athan.name,
                                fileTitle = athan.fileTitle,
                                githubLink = athan.githubLink
                            )
                        })
                        checkAthansState(context)
                        for (athan in athans) {
                            val athanInDB = athanDB.athanDAO().getAthan(athan.name)
                            if (athanInDB == null) athanDB.athanDAO().insert(
                                Athan(
                                    name = athan.name,
                                    link = "online/${athan.fileTitle}",
                                    type = type,
                                    fileName = athan.fileTitle
                                )
                            )
                            else {
                                athanDB.athanDAO().update(
                                    athanInDB.copy(
                                        name = athan.name,
                                        link = "online/${athan.fileTitle}",
                                        type = type,
                                        fileName = athan.fileTitle
                                    )
                                )
                            }
                        }
                        _errorMessage.value = null
                        refreshAllRuntimeStates()
                        _isLoading.value = false
                    }
                }
            }
        }
    }

    private fun updateAthanState(id: Int, transform: (AthanState) -> AthanState) {
        val index = _athansState.indexOfFirst { it.id == id }
        if (index != -1) {
            _athansState[index] = transform(_athansState[index])
            _hasActiveDownloads.value = _athansState.any { it.isDownloading }
        }
    }

    private fun updateAthanStateByKey(key: String, transform: (AthanState) -> AthanState) {
        val index = _athansState.indexOfFirst { keyOf(it) == key }
        if (index != -1) {
            _athansState[index] = transform(_athansState[index])
            _hasActiveDownloads.value = _athansState.any { it.isDownloading }
        }
    }

    private fun clearPreviewFlags(exceptId: Int? = null) {
        _athansState.forEachIndexed { index, athan ->
            if (athan.id != exceptId && (athan.isPreviewLoading || athan.isPreviewPlaying)) {
                _athansState[index] = athan.copy(
                    isPreviewLoading = false,
                    isPreviewPlaying = false,
                )
            }
        }
    }

    private fun checkAthansState(context: Context) {
        _athansState.forEachIndexed { index, athan ->
            _athansState[index] = _athansState[index].copy(isLoading = true)
            val athanFile =
                File(getAthansDirectoryPath(context) + File.separator + athan.fileTitle)
            val isExist = athanFile.exists()
            _athansState[index] = applyRuntimeState(
                _athansState[index].copy(
                    isLoading = false,
                    isDownloaded = isExist,
                    totalSize = if (isExist) athanFile.length() else _athansState[index].totalSize,
                )
            )
        }
    }

    fun togglePreview(context: Context, athan: AthanState) {
        val applicationContext = context.applicationContext
        val previewKey = keyOf(athan)
        if (athan.isPreviewPlaying || currentPreviewKey == previewKey) {
            stopPreview()
            return
        }

        stopPreview()
        _errorMessage.value = null
        clearPreviewFlags(exceptId = athan.id)
        updateAthanState(athan.id) {
            it.copy(isPreviewLoading = true, isPreviewPlaying = false)
        }
        currentPreviewKey = previewKey

        val localFile = File("${getAthansDirectoryPath(applicationContext)}/${athan.fileTitle}")

        runCatching {
            mediaPlayer.reset()
            mediaPlayer.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build(),
            )
            mediaPlayer.setOnPreparedListener { player ->
                currentPreviewKey = previewKey
                clearPreviewFlags(exceptId = athan.id)
                updateAthanStateByKey(previewKey) {
                    it.copy(isPreviewLoading = false, isPreviewPlaying = true)
                }
                player.start()
            }
            mediaPlayer.setOnCompletionListener {
                val key = currentPreviewKey
                currentPreviewKey = null
                if (key != null) {
                    updateAthanStateByKey(key) {
                        it.copy(isPreviewLoading = false, isPreviewPlaying = false)
                    }
                }
            }
            mediaPlayer.setOnErrorListener { _, _, _ ->
                val key = currentPreviewKey ?: previewKey
                currentPreviewKey = null
                updateAthanStateByKey(key) {
                    it.copy(isPreviewLoading = false, isPreviewPlaying = false)
                }
                applicationContext.toastMessage(applicationContext.getString(R.string.preview_failed_message))
                true
            }
            if (localFile.exists()) mediaPlayer.setDataSource(applicationContext, Uri.fromFile(localFile))
            else mediaPlayer.setDataSource(athan.githubLink)
            mediaPlayer.prepareAsync()
        }.onFailure {
            currentPreviewKey = null
            updateAthanStateByKey(previewKey) {
                it.copy(isPreviewLoading = false, isPreviewPlaying = false)
            }
            logException(it)
            applicationContext.toastMessage(applicationContext.getString(R.string.preview_failed_message))
        }
    }

    fun stopPreview() {
        val key = currentPreviewKey
        currentPreviewKey = null
        runCatching {
            if (mediaPlayer.isPlaying) mediaPlayer.stop()
            mediaPlayer.reset()
        }.onFailure(logException)
        if (key != null) {
            updateAthanStateByKey(key) {
                it.copy(isPreviewLoading = false, isPreviewPlaying = false)
            }
        }
        clearPreviewFlags()
    }

    fun download(context: Context, athan: AthanState) {
        if (athan.isDownloaded || athan.isDownloading) return
        val applicationContext = context.applicationContext
        val key = keyOf(athan)
        if (activeDownloadJobs[key]?.isActive == true) return
        stopPreview()
        _errorMessage.value = null
        val file = File("${getAthansDirectoryPath(applicationContext)}/${athan.fileTitle}")
        val url = athan.githubLink
        downloadSnapshots[key] = DownloadSnapshot(isDownloading = true)
        updateAthanStateByKey(key) {
            it.copy(
                isDownloading = true,
                isLoading = false,
                isPreviewLoading = false,
                isPreviewPlaying = false,
                progress = 0f,
                downloadedBytes = 0L,
                totalSize = 0L,
            )
        }
        activeDownloadJobs[key] = viewModelScope.launch {
            val failure = runCatching {
                httpClient.downloadFile(file, url).collect { result ->
                    when (result) {
                        is DownloadResult.Error -> {
                            deleteIncompleteFile(file)
                            clearDownloadState(key)
                            _errorMessage.value = applicationContext.getString(R.string.download_failed_tray_again)
                            applicationContext.toastMessage(applicationContext.getString(R.string.download_failed_tray_again))
                        }

                        is DownloadResult.Progress -> {
                            val snapshot = (downloadSnapshots[key] ?: DownloadSnapshot()).copy(
                                isDownloading = true,
                                progress = result.progress / 100f,
                            )
                            downloadSnapshots[key] = snapshot
                            updateAthanStateByKey(key) {
                                it.copy(progress = snapshot.progress)
                            }
                        }

                        is DownloadResult.Success -> {
                            downloadSnapshots.remove(key)
                            updateAthanStateByKey(key) {
                                it.copy(
                                    isLoading = true,
                                    isDownloading = false,
                                    progress = 1f,
                                )
                            }
                            val athanFile =
                                File(getAthansDirectoryPath(applicationContext) + File.separator + athan.fileTitle)
                            val isExist = athanFile.exists()
                            updateAthanStateByKey(key) {
                                it.copy(
                                    isLoading = false,
                                    isDownloaded = isExist,
                                    progress = 0f,
                                    downloadedBytes = athanFile.length(),
                                    totalSize = athanFile.length(),
                                )
                            }
                            if (isExist) applicationContext.toastMessage(applicationContext.getString(R.string.downloaded))
                        }

                        is DownloadResult.TotalSize -> {
                            val snapshot = (downloadSnapshots[key] ?: DownloadSnapshot()).copy(
                                isDownloading = true,
                                totalSize = result.totalSize,
                            )
                            downloadSnapshots[key] = snapshot
                            updateAthanStateByKey(key) {
                                it.copy(totalSize = result.totalSize)
                            }
                        }

                        is DownloadResult.DownloadedByte -> {
                            val snapshot = (downloadSnapshots[key] ?: DownloadSnapshot()).copy(
                                isDownloading = true,
                                downloadedBytes = result.downloadedBytes,
                            )
                            downloadSnapshots[key] = snapshot
                            updateAthanStateByKey(key) {
                                it.copy(downloadedBytes = result.downloadedBytes)
                            }
                        }
                    }
                }
            }.exceptionOrNull()

            downloadSnapshots.remove(key)
            activeDownloadJobs.remove(key)

            if (failure is CancellationException) {
                deleteIncompleteFile(file)
                clearDownloadState(key)
                throw failure
            }
        }
    }

    fun cancelDownload(context: Context, athan: AthanState) {
        if (!athan.isDownloading) return
        val applicationContext = context.applicationContext
        val key = keyOf(athan)
        val file = File("${getAthansDirectoryPath(applicationContext)}/${athan.fileTitle}")
        activeDownloadJobs[key]?.cancel()
        deleteIncompleteFile(file)
        clearDownloadState(key)
    }

    override fun onCleared() {
        stopPreview()
        loadJob?.cancel()
        activeDownloadJobs.values.forEach { it.cancel() }
        activeDownloadJobs.clear()
        downloadSnapshots.clear()
        runCatching { mediaPlayer.release() }.onFailure(logException)
        runCatching { httpClient.close() }.onFailure(logException)
        super.onCleared()
    }
}
