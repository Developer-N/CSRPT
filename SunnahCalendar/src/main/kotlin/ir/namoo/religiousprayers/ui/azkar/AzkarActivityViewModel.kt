package ir.namoo.religiousprayers.ui.azkar

import android.content.Context
import android.content.SharedPreferences
import android.media.MediaPlayer
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.edit
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.byagowi.persiancalendar.R
import com.byagowi.persiancalendar.entities.Language
import com.byagowi.persiancalendar.utils.logException
import io.ktor.client.HttpClient
import io.ktor.client.engine.android.Android
import ir.namoo.commons.APP_LINK
import ir.namoo.commons.DEFAULT_AZKAR_LANG
import ir.namoo.commons.PREF_AZKAR_LANG
import ir.namoo.commons.PREF_PLAY_ALL_AZKAR
import ir.namoo.commons.downloader.DownloadResult
import ir.namoo.commons.downloader.downloadFile
import ir.namoo.commons.utils.toastMessage
import ir.namoo.religiousprayers.ui.azkar.data.AzkarChapter
import ir.namoo.religiousprayers.ui.azkar.data.AzkarItem
import ir.namoo.religiousprayers.ui.azkar.data.AzkarReference
import ir.namoo.religiousprayers.ui.azkar.data.AzkarRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class AzkarActivityViewModel(
    private val azkarRepository: AzkarRepository,
    private val prefs: SharedPreferences,
) : ViewModel() {

    var description = "\uD83E\uDD32\uD83C\uDFFB"

    private var azkarDirectory: String? = null

    private val _isLoading = mutableStateOf(true)
    val isLoading by _isLoading

    private val _error = mutableStateOf("")
    val error by _error

    private val _azkarItems = mutableStateListOf<AzkarItem>()
    val azkarItems = _azkarItems

    private val _azkarReferences = mutableStateListOf<AzkarReference>()
    val azkarReferences = _azkarReferences

    private val _chapter = mutableStateOf<AzkarChapter?>(null)
    val chapter by _chapter

    private val _azkarLang = mutableStateOf(DEFAULT_AZKAR_LANG)
    val azkarLang by _azkarLang

    private val _itemsState = mutableStateListOf<AzkarItemState>()
    val itemsState = _itemsState

    private val _isPlaying = mutableStateOf(false)
    val isPlaying by _isPlaying

    private val _currentPlayingItem = mutableIntStateOf(-1)
    val currentPlayingItem by _currentPlayingItem

    private val _totalDuration = mutableIntStateOf(0)
    val totalDuration by _totalDuration

    private val _currentPosition = mutableIntStateOf(0)
    val currentPosition by _currentPosition

    private var mediaPlayer: MediaPlayer? = null
    private val handler = Handler(Looper.getMainLooper())

    private val _playAll = mutableStateOf(false)
    val playAll by _playAll

    private val progressUpdateTask = object : Runnable {
        override fun run() {
            val player = mediaPlayer ?: return
            if (player.isPlaying) {
                _currentPosition.intValue = player.currentPosition
                handler.postDelayed(this, 100)
            }
        }
    }


    fun loadItems(chapterID: Int, directory: String) {
        viewModelScope.launch {
            _isLoading.value = true
            _error.value = ""
            azkarDirectory = directory
            stop()
            runCatching {
                _playAll.value = prefs.getBoolean(PREF_PLAY_ALL_AZKAR, false)
                _azkarLang.value =
                    prefs.getString(PREF_AZKAR_LANG, DEFAULT_AZKAR_LANG) ?: DEFAULT_AZKAR_LANG

                val items = azkarRepository.getAzkarItem(chapterID)
                val references = azkarRepository.getAzkarReferences(chapterID)
                val chapter = azkarRepository.getAzkarChapter(chapterID)

                _azkarItems.clear()
                _azkarItems.addAll(items)
                _azkarReferences.clear()
                _azkarReferences.addAll(references)
                _chapter.value = chapter

                _itemsState.clear()
                _itemsState.addAll(
                    items.map { item ->
                        AzkarItemState(
                            isFileExist = resolveAudioFile(item.id)?.exists() == true,
                        )
                    },
                )
                description = buildDescription()
            }.onFailure {
                _error.value = it.message.orEmpty()
                logException(it)
            }
            _isLoading.value = false
        }
    }

    fun updatePlayAll(playAll: Boolean) {
        prefs.edit { putBoolean(PREF_PLAY_ALL_AZKAR, playAll) }
        _playAll.value = playAll
    }

    private fun buildDescription(): String = buildString {
        append("\uD83E\uDD32\uD83C\uDFFB")
        chapter?.let { chapter ->
            val title = chapter.localizedText(azkarLang)
            if (title.isNotBlank()) {
                append(title)
                append("\n\n")
            }
        }
        azkarItems.forEachIndexed { index, zikr ->
            append(zikr.arabic.orEmpty())
            append("\n\n")

            val localizedZikr = when (azkarLang) {
                Language.FA.code -> zikr.persian
                Language.CKB.code -> zikr.kurdish
                else -> null
            }.orEmpty()
            if (localizedZikr.isNotBlank()) {
                append(localizedZikr)
                append("\n\n")
            }

            val localizedReference = azkarReferences.getOrNull(index)?.localizedText(azkarLang).orEmpty()
            if (localizedReference.isNotBlank()) {
                append(localizedReference)
                append('\n')
            }
            append("------------------\n")
        }
        append(APP_LINK)
    }

    fun play(context: Context, item: AzkarItem) {
        runCatching {
            if (mediaPlayer?.isPlaying == true && currentPlayingItem == item.id) {
                stop()
            } else {
                val mp3File = resolveAudioFile(item.id)
                if (mp3File?.exists() != true) {
                    context.toastMessage(context.getString(R.string.audio_file_not_downloaded))
                    stop()
                    return
                }
                releasePlayer()
                mediaPlayer = MediaPlayer().apply {
                    setOnPreparedListener { player ->
                        _currentPlayingItem.intValue = item.id
                        _currentPosition.intValue = 0
                        _totalDuration.intValue = player.duration
                        _isPlaying.value = true
                        player.start()
                        startTimer()
                    }
                    setOnCompletionListener {
                        val index = _azkarItems.indexOfFirst { it.id == item.id }
                        releasePlayer()
                        if (playAll && index in 0 until _azkarItems.lastIndex) {
                            play(context, _azkarItems[index + 1])
                        }
                    }
                    setOnErrorListener { _, _, _ ->
                        releasePlayer()
                        true
                    }
                    setDataSource(context, Uri.fromFile(mp3File))
                    prepareAsync()
                }
            }
        }.onFailure(logException)
    }

    private fun startTimer() {
        handler.removeCallbacks(progressUpdateTask)
        handler.post(progressUpdateTask)
    }

    fun stop() {
        releasePlayer()
    }

    fun pause() {
        mediaPlayer?.takeIf { it.isPlaying }?.pause()
        handler.removeCallbacks(progressUpdateTask)
        _isPlaying.value = false
    }

    fun resume() {
        mediaPlayer?.let {
            it.start()
            _isPlaying.value = true
            _totalDuration.intValue = it.duration
            startTimer()
        }
    }

    fun seekTo(position: Float) {
        mediaPlayer?.let {
            val newPosition = position.toInt().coerceIn(0, it.duration)
            it.seekTo(newPosition)
            _currentPosition.intValue = newPosition
        }
    }

    fun addReadCount(item: AzkarItem) {
        val index = azkarItems.indexOfFirst { it.id == item.id }
        if (index == -1) return
        _itemsState[index] = _itemsState[index].copy(readCount = _itemsState[index].readCount + 1)
    }

    fun resetReadCount(item: AzkarItem) {
        val index = azkarItems.indexOfFirst { it.id == item.id }
        if (index == -1) return
        _itemsState[index] = _itemsState[index].copy(readCount = 0)
    }

    fun delete(item: AzkarItem) {
        val index = azkarItems.indexOfFirst { it.id == item.id }
        if (index == -1) return
        viewModelScope.launch {
            val deleted = withContext(Dispatchers.IO) {
                resolveAudioFile(item.id)?.delete() == true
            }
            if (deleted) {
                _itemsState[index] = _itemsState[index].copy(
                    isFileExist = false,
                    isDownloading = false,
                    progress = 0f,
                    downloadError = "",
                )
            }
        }
    }

    fun downloadSound(item: AzkarItem) {
        val index = azkarItems.indexOfFirst { it.id == item.id }
        if (index == -1) return
        if (_itemsState[index].isDownloading) return
        val outputFile = resolveAudioFile(item.id) ?: return

        viewModelScope.launch {
            val itemId = getIdString(item.id)
            val url =
                "https://raw.githubusercontent.com/Developer-N/Azkar/main/azkar-audio/$itemId.mp3"
            val ktor = HttpClient(Android)
            _itemsState[index] = _itemsState[index].copy(
                isDownloading = true,
                progress = 0f,
                totalSize = 0L,
                downloadError = "",
            )

            try {
                ktor.downloadFile(outputFile, url).collect { downloadResult ->
                    when (downloadResult) {
                        is DownloadResult.Error -> {
                            _itemsState[index] = _itemsState[index].copy(
                                isDownloading = false,
                                downloadError = downloadResult.message,
                            )
                        }

                        is DownloadResult.Progress -> {
                            _itemsState[index] = _itemsState[index].copy(
                                progress = downloadResult.progress.toFloat(),
                            )
                        }

                        DownloadResult.Success -> {
                            _itemsState[index] = _itemsState[index].copy(
                                isDownloading = false,
                                isFileExist = true,
                                progress = 100f,
                                downloadError = "",
                            )
                        }

                        is DownloadResult.TotalSize -> {
                            _itemsState[index] = _itemsState[index].copy(
                                totalSize = downloadResult.totalSize,
                            )
                        }

                        is DownloadResult.DownloadedByte -> {}
                    }
                }
            } catch (t: Throwable) {
                logException(t)
                _itemsState[index] = _itemsState[index].copy(
                    isDownloading = false,
                    downloadError = t.message.orEmpty(),
                )
            } finally {
                ktor.close()
            }
        }
    }

    private fun resolveAudioFile(itemId: Int): File? =
        azkarDirectory?.let { directory -> File(directory, "${getIdString(itemId)}.mp3") }

    private fun releasePlayer() {
        handler.removeCallbacks(progressUpdateTask)
        val player = mediaPlayer
        mediaPlayer = null
        runCatching { player?.stop() }.onFailure(logException)
        runCatching { player?.reset() }.onFailure(logException)
        runCatching { player?.release() }.onFailure(logException)
        _currentPlayingItem.intValue = -1
        _isPlaying.value = false
        _currentPosition.intValue = 0
        _totalDuration.intValue = 0
    }

    private fun AzkarChapter.localizedText(language: String): String = when (language) {
        Language.FA.code -> persian
        Language.CKB.code -> kurdish
        else -> arabic
    }.orEmpty()

    private fun AzkarReference.localizedText(language: String): String = when (language) {
        Language.FA.code -> persian
        Language.CKB.code -> kurdish
        else -> arabic
    }.orEmpty()

    private fun getIdString(id: Int): String {
        return if (id < 10) "00${id}"
        else if (id < 100) "0${id}"
        else id.toString()
    }

    override fun onCleared() {
        super.onCleared()
        stop()
    }
}
