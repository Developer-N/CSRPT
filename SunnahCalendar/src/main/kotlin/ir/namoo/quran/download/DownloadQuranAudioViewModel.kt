package ir.namoo.quran.download

import android.app.DownloadManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ir.namoo.quran.chapters.data.ChapterEntity
import ir.namoo.quran.chapters.data.ChapterRepository
import ir.namoo.quran.db.FileDownloadEntity
import ir.namoo.quran.db.FileDownloadRepository
import ir.namoo.quran.qari.QariEntity
import ir.namoo.quran.qari.QariRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class DownloadQuranAudioViewModel(
    private val qariRepository: QariRepository,
    private val chapterRepository: ChapterRepository,
    private val quranDownloader: QuranDownloader,
    private val downloadRepository: FileDownloadRepository,
    private val downloadCoordinator: QuranAudioDownloadCoordinator,
) : ViewModel() {

    private val _qariList = mutableStateListOf<QariEntity>()
    val qariList = _qariList

    private val _isLoading = mutableStateOf(false)
    val isLoading by _isLoading

    private val _selectedQari = mutableStateOf("")
    val selectedQari by _selectedQari

    private val _chapters = mutableStateListOf<ChapterEntity>()
    val chapters = _chapters

    private val _selectedStateList = mutableStateListOf<QuranDownloadItemState>()
    val selectedStateList = _selectedStateList

    private val _batchProgress = mutableStateOf(QuranBatchProgressState())
    val batchProgress by _batchProgress

    private var progressUpdateJob: Job? = null
    private var stateScanJob: Job? = null

    init {
        startProgressMonitoring()
    }

    private fun startProgressMonitoring() {
        progressUpdateJob?.cancel()
        progressUpdateJob = viewModelScope.launch(Dispatchers.Default) {
            while (true) {
                delay(1000)
                val selectedQariId = _qariList.find { it.folderName == _selectedQari.value }?.id ?: continue
                downloadCoordinator.ensureQueueProgress(selectedQariId)
                val downloads = downloadRepository.getDownloadsByQari(selectedQariId)
                withContext(Dispatchers.Main) {
                    applyRepositoryStates(downloads)
                }
                downloads.filter {
                    it.status == QuranDownloadStatus.DOWNLOADING && it.downloadRequest > 0L
                }.forEach { inProgress ->
                    val snapshot = quranDownloader.getDownloadSnapshot(inProgress.downloadRequest)
                    withContext(Dispatchers.Main) {
                        updateProgress(inProgress, snapshot)
                    }
                }
            }
        }
    }

    fun loadData() {
        viewModelScope.launch {
            _isLoading.value = true
            val dbChapters = chapterRepository.getAllChapters()
            val dbQaries = qariRepository.getQariList()
            _chapters.clear()
            _chapters.addAll(dbChapters)
            _qariList.clear()
            _qariList.addAll(dbQaries)
            val firstQari = dbQaries.firstOrNull()
            if (firstQari != null) loadQariStates(firstQari)
            else _batchProgress.value = QuranBatchProgressState()
            _isLoading.value = false
        }
    }

    fun updateSelectedQari(qari: String) {
        viewModelScope.launch {
            val selectedQari = _qariList.find { it.folderName == qari } ?: return@launch
            _isLoading.value = true
            loadQariStates(selectedQari)
            _isLoading.value = false
        }
    }

    fun downloadFiles(sura: Int) {
        viewModelScope.launch {
            val qari = _qariList.find { it.folderName == _selectedQari.value } ?: return@launch
            val chapter = _chapters.find { it.sura == sura } ?: return@launch
            val isAlreadyDownloaded = withContext(Dispatchers.IO) {
                downloadCoordinator.syncStoredDownload(qari, chapter)
            }
            if (isAlreadyDownloaded) {
                updateState(sura) {
                    it.copy(
                        isDownloaded = true,
                        isDownloading = false,
                        isChecking = false,
                        isQueued = false,
                        isFailed = false,
                        progress = 0f,
                        totalSize = 0L,
                    )
                }
                return@launch
            }
            val downloadEntity = withContext(Dispatchers.IO) {
                downloadCoordinator.queueDownload(qari, chapter)
            }
            applyRepositoryState(downloadEntity)
        }
    }

    fun downloadAllFiles() {
        viewModelScope.launch {
            val qari = _qariList.find { it.folderName == _selectedQari.value } ?: return@launch
            withContext(Dispatchers.IO) {
                downloadCoordinator.queueAll(qari, _chapters.toList())
            }
            val downloads = withContext(Dispatchers.IO) {
                downloadRepository.getDownloadsByQari(qari.id)
            }
            applyRepositoryStates(downloads)
            startBackgroundStateScan(qari)
        }
    }

    fun cancelDownload(sura: Int) {
        viewModelScope.launch {
            val selectedQariId = _qariList.find { it.folderName == _selectedQari.value }?.id ?: -1
            withContext(Dispatchers.IO) {
                downloadCoordinator.cancelDownload(selectedQariId, sura)
            }
            val downloads = withContext(Dispatchers.IO) {
                downloadRepository.getDownloadsByQari(selectedQariId)
            }
            applyRepositoryStates(downloads)
        }
    }

    fun cancelAllDownloads() {
        viewModelScope.launch {
            val selectedQariId = _qariList.find { it.folderName == _selectedQari.value }?.id ?: return@launch
            withContext(Dispatchers.IO) {
                downloadCoordinator.cancelAllDownloads(selectedQariId)
            }
            val downloads = withContext(Dispatchers.IO) {
                downloadRepository.getDownloadsByQari(selectedQariId)
            }
            applyRepositoryStates(downloads)
        }
    }

    fun deleteFiles(sura: Int) {
        viewModelScope.launch {
            val ayaCount = _chapters.find { it.sura == sura }?.ayaCount ?: return@launch
            val folderName = _selectedQari.value
            withContext(Dispatchers.IO) {
                downloadCoordinator.deleteDownloadedFiles(folderName, sura, ayaCount)
                downloadRepository.getDownloadByQariAndSura(
                    qariId = _qariList.find { it.folderName == folderName }?.id ?: -1,
                    sura = sura,
                )?.let { downloadRepository.delete(it.id) }
            }
            updateState(sura) {
                it.copy(
                    isDownloaded = false,
                    isDownloading = false,
                    isChecking = false,
                    isQueued = false,
                    isFailed = false,
                    progress = 0f,
                    totalSize = 0L,
                )
            }
        }
    }

    private suspend fun loadQariStates(qari: QariEntity) {
        _selectedQari.value = qari.folderName
        val downloads = withContext(Dispatchers.IO) {
            downloadCoordinator.ensureQueueProgress(qari.id)
            downloadRepository.getDownloadsByQari(qari.id)
        }
        _selectedStateList.clear()
        _chapters.forEach { chapter ->
            _selectedStateList.add(initialState(chapter.sura, downloads.find { it.sura == chapter.sura }))
        }
        recalculateBatchProgress()
        startBackgroundStateScan(qari)
    }

    private fun startBackgroundStateScan(qari: QariEntity) {
        stateScanJob?.cancel()
        stateScanJob = viewModelScope.launch(Dispatchers.IO) {
            val existingDownloads = downloadRepository.getDownloadsByQari(qari.id).associateBy { it.sura }
            _chapters.forEach { chapter ->
                if (_selectedQari.value != qari.folderName) return@launch
                if (existingDownloads.containsKey(chapter.sura)) return@forEach
                val isDownloaded = downloadCoordinator.syncStoredDownload(qari, chapter)
                withContext(Dispatchers.Main) {
                    updateState(chapter.sura) {
                        it.copy(
                            isDownloaded = isDownloaded,
                            isDownloading = false,
                            isChecking = false,
                            isQueued = false,
                            isFailed = false,
                            progress = 0f,
                            totalSize = 0L,
                        )
                    }
                }
            }
        }
    }

    private fun applyRepositoryStates(downloads: List<FileDownloadEntity>) {
        val downloadsBySura = downloads.associateBy { it.sura }
        _chapters.forEach { chapter ->
            val currentState = _selectedStateList.find { it.sura == chapter.sura }
            val newState = initialState(chapter.sura, downloadsBySura[chapter.sura], currentState)
            updateState(chapter.sura, updateBatchProgress = false) { newState }
        }
        recalculateBatchProgress()
    }

    private fun applyRepositoryState(download: FileDownloadEntity) {
        updateState(download.sura) {
            initialState(download.sura, download, it)
        }
    }

    private fun initialState(
        sura: Int,
        download: FileDownloadEntity?,
        currentState: QuranDownloadItemState? = null,
    ): QuranDownloadItemState {
        val base = currentState ?: QuranDownloadItemState(sura = sura)
        return when (download?.status) {
            QuranDownloadStatus.COMPLETED -> base.copy(
                isDownloaded = true,
                isDownloading = false,
                isChecking = false,
                isQueued = false,
                isFailed = false,
                progress = 0f,
                totalSize = 0L,
            )

            QuranDownloadStatus.DOWNLOADING -> base.copy(
                isDownloaded = false,
                isDownloading = true,
                isChecking = false,
                isQueued = false,
                isFailed = false,
            )

            QuranDownloadStatus.UNZIPPING -> base.copy(
                isDownloaded = false,
                isDownloading = false,
                isChecking = true,
                isQueued = false,
                isFailed = false,
                progress = 0f,
                totalSize = 0L,
            )

            QuranDownloadStatus.QUEUED -> base.copy(
                isDownloaded = false,
                isDownloading = false,
                isChecking = false,
                isQueued = true,
                isFailed = false,
                progress = 0f,
                totalSize = 0L,
            )

            QuranDownloadStatus.FAILED -> base.copy(
                isDownloaded = false,
                isDownloading = false,
                isChecking = false,
                isQueued = false,
                isFailed = true,
                progress = 0f,
                totalSize = 0L,
            )

            else -> if (currentState == null) base.copy(
                isDownloaded = false,
                isDownloading = false,
                isChecking = true,
                isQueued = false,
                isFailed = false,
                progress = 0f,
                totalSize = 0L,
            ) else base.copy(
                isDownloaded = false,
                isDownloading = false,
                isChecking = currentState.isChecking,
                isQueued = false,
                isFailed = false,
                progress = 0f,
                totalSize = 0L,
            )
        }
    }

    private fun updateProgress(
        inProgress: FileDownloadEntity,
        snapshot: QuranDownloadSnapshot?,
    ) {
        when (snapshot?.status) {
            DownloadManager.STATUS_PENDING,
            DownloadManager.STATUS_PAUSED,
            DownloadManager.STATUS_RUNNING,
            -> {
                val totalBytes = snapshot.totalBytes.coerceAtLeast(0L)
                val progress =
                    if (totalBytes > 0) snapshot.downloadedBytes.toFloat() / totalBytes.toFloat() else 0f
                updateState(inProgress.sura) {
                    it.copy(
                        isDownloaded = false,
                        isDownloading = true,
                        isChecking = false,
                        isQueued = false,
                        isFailed = false,
                        totalSize = totalBytes,
                        progress = progress,
                    )
                }
            }

            DownloadManager.STATUS_SUCCESSFUL -> updateState(inProgress.sura) {
                it.copy(
                    isDownloaded = false,
                    isDownloading = false,
                    isChecking = true,
                    isQueued = false,
                    isFailed = false,
                    progress = 1f,
                )
            }

            DownloadManager.STATUS_FAILED -> updateState(inProgress.sura) {
                it.copy(
                    isDownloaded = false,
                    isDownloading = false,
                    isChecking = false,
                    isQueued = false,
                    isFailed = true,
                    progress = 0f,
                    totalSize = 0L,
                )
            }
        }
    }

    private fun updateState(
        sura: Int,
        updateBatchProgress: Boolean = true,
        transformer: (QuranDownloadItemState) -> QuranDownloadItemState,
    ) {
        val index = _selectedStateList.indexOfFirst { it.sura == sura }
        if (index == -1) return
        _selectedStateList[index] = transformer(_selectedStateList[index])
        if (updateBatchProgress) recalculateBatchProgress()
    }

    private fun recalculateBatchProgress() {
        val currentDownload = _selectedStateList.firstOrNull { it.isDownloading }
        _batchProgress.value = QuranBatchProgressState(
            qariId = _qariList.find { it.folderName == _selectedQari.value }?.id ?: -1,
            qariName = _qariList.find { it.folderName == _selectedQari.value }?.name.orEmpty(),
            totalSuras = _chapters.size,
            readyCount = _selectedStateList.count { it.isDownloaded },
            failedCount = _selectedStateList.count { it.isFailed },
            queuedCount = _selectedStateList.count { it.isQueued },
            downloadingCount = _selectedStateList.count { it.isDownloading },
            activeCount = _selectedStateList.count { it.isDownloading || it.isChecking },
            currentSura = currentDownload?.sura,
            currentProgress = currentDownload?.progress ?: 0f,
        )
    }

    override fun onCleared() {
        super.onCleared()
        progressUpdateJob?.cancel()
        stateScanJob?.cancel()
    }
}
