package ir.namoo.quran.sura

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.compose.runtime.mutableStateListOf
import androidx.core.content.edit
import androidx.core.text.HtmlCompat
import androidx.core.text.isDigitsOnly
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.util.UnstableApi
import io.ktor.client.HttpClient
import io.ktor.client.engine.android.Android
import ir.namoo.commons.PREF_AUTO_SCROLL
import ir.namoo.commons.downloader.DownloadResult
import ir.namoo.commons.downloader.downloadFile
import ir.namoo.commons.repository.DataState
import ir.namoo.quran.TawhidDB
import ir.namoo.quran.chapters.data.ChapterEntity
import ir.namoo.quran.chapters.data.ChapterRepository
import ir.namoo.quran.db.LastVisitedRepository
import ir.namoo.quran.download.QuranAudioDownloadCoordinator
import ir.namoo.quran.player.QuranPlayerCoordinator
import ir.namoo.quran.qari.QariEntity
import ir.namoo.quran.qari.QariRepository
import ir.namoo.quran.settings.data.QuranSettingRepository
import ir.namoo.quran.sura.data.QuranEntity
import ir.namoo.quran.sura.data.QuranRepository
import ir.namoo.quran.sura.data.TafsirEntity
import ir.namoo.quran.sura.data.TranslateItem
import ir.namoo.quran.sura.data.TranslateType
import ir.namoo.quran.utils.PREF_BOOKMARK_VERSE
import ir.namoo.quran.utils.PREF_FARSI_FULL_TRANSLATE
import ir.namoo.quran.utils.PREF_HIDE_TOOLBAR_ON_SCROLL
import ir.namoo.quran.utils.PREF_IS_SURA_VIEW_IS_OPEN
import ir.namoo.quran.utils.getWordsForSearch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class SuraViewModel(
    private val chapterRepository: ChapterRepository,
    private val quranRepository: QuranRepository,
    private val quranSettingRepository: QuranSettingRepository,
    private val qariRepository: QariRepository,
    private val prefs: SharedPreferences,
    private val downloadCoordinator: QuranAudioDownloadCoordinator,
    private val lastVisitedRepository: LastVisitedRepository,
    private val tawhidDB: TawhidDB
) : ViewModel() {

    private val _isSearchBarOpen = MutableStateFlow(false)
    val isSearchBarOpen = _isSearchBarOpen.asStateFlow()

    private val _hideToolbar = MutableStateFlow(false)
    val hideToolbar = _hideToolbar.asStateFlow()

    private val _query = MutableStateFlow("")
    val query = _query.asStateFlow()

    private val _resultIDs = mutableStateListOf<Int>()
    val resultIDs = _resultIDs

    private val _chapter = MutableStateFlow<ChapterEntity?>(null)
    val chapter = _chapter.asStateFlow()

    private val _quranList = mutableStateListOf<QuranEntity>()
    val quranList = _quranList

    private val _enabledTranslates = mutableStateListOf<TranslateItem>()
    val enabledTranslates = _enabledTranslates

    private val _isLoading = MutableStateFlow(true)
    val isLoading = _isLoading.asStateFlow()

    private val _tafsirs = mutableStateListOf<TafsirEntity>()

    private var lastVisitedAya = 0

    private val _currentSura = MutableStateFlow(1)
    val currentSura = _currentSura.asStateFlow()

    private val _scrollToTop = MutableStateFlow(0)
    val scrollToTop = _scrollToTop.asStateFlow()

    private val _autoScroll = MutableStateFlow(true)
    val autoScroll = _autoScroll.asStateFlow()

    private val chapters = mutableStateListOf<ChapterEntity>()

    private val playerCoordinator = QuranPlayerCoordinator(
        scope = viewModelScope,
        qariRepository = qariRepository,
        prefs = prefs,
        getChapter = { sura -> chapters.find { it.sura == sura } },
        getSuraName = { sura -> chapters.find { it.sura == sura }?.nameArabic ?: "" },
        onPlaybackEnded = { finishedSura ->
            if (finishedSura == currentSura.value && !_isSearchBarOpen.value) {
                goToNextSura()
            }
        }
    )

    private val _bookmarkedVerse = MutableStateFlow(prefs.getInt(PREF_BOOKMARK_VERSE, -1))
    val bookmarkedVerse = _bookmarkedVerse.asStateFlow()

    private var loadSuraJob: Job? = null


    init {
        viewModelScope.launch {
            chapters.clear()
            chapters.addAll(chapterRepository.getAllChapters())
            updateTawheed()
        }
    }

    fun loadDate(sura: Int, scrollToTop: Boolean = true) {
        loadSuraJob?.cancel()
        loadSuraJob = viewModelScope.launch {
            _isLoading.value = true
            _currentSura.value = sura
            _autoScroll.value = prefs.getBoolean(PREF_AUTO_SCROLL, true)
            _hideToolbar.value = prefs.getBoolean(PREF_HIDE_TOOLBAR_ON_SCROLL, false)
            when (val state = quranSettingRepository.getTranslatesSettings().first { it !is DataState.Loading }) {
                is DataState.Error -> {
                    _isLoading.value = false
                    Log.e("SettingViewModel", "loadTranslatesSettings: ${state.message}")
                }

                DataState.Loading -> _isLoading.value = true
                is DataState.Success -> {
                    val chapter = chapters.first { it.sura == sura }
                    val quranItems = quranRepository.getQuran(sura)
                    val tafsirItems = quranRepository.getTafsir(sura)
                    val enabledTranslates = state.data.filter { it.isActive }
                    val translateItems = buildList {
                        quranItems.forEachIndexed { index, quran ->
                            val tafsir = tafsirItems.getOrNull(index) ?: return@forEachIndexed
                            enabledTranslates.forEach { translate ->
                                add(
                                    TranslateItem(
                                        quran.verseID,
                                        translate.name,
                                        getTranslate(tafsir, translate.name),
                                        when (translate.name) {
                                            "فارسی نور(خرم دل)" -> TranslateType.FARSI
                                            "صحیح - انگلیسی" -> TranslateType.ENGLISH
                                            else -> TranslateType.KURDISH
                                        }
                                    )
                                )
                            }
                        }
                    }

                    _chapter.value = chapter
                    _quranList.clear()
                    _quranList.addAll(quranItems)
                    _tafsirs.clear()
                    _tafsirs.addAll(tafsirItems)

                    _resultIDs.clear()
                    quranItems.forEach {
                        if (!_resultIDs.contains(it.id)) _resultIDs.add(it.id)
                    }
                    _enabledTranslates.clear()
                    _enabledTranslates.addAll(translateItems)
                    if (scrollToTop) _scrollToTop.value++
                    _isLoading.value = false
                }
            }
        }
    }

    private fun getTranslate(tafsir: TafsirEntity, name: String): String {
        return when (name) {
            "فارسی نور(خرم دل)" -> getKhorramdel(tafsir.khorramdel)
            "صحیح - انگلیسی" -> tafsir.sahihInternational
            "ئاسان" -> tafsir.asan
            "پوختە" -> tafsir.puxta
            "هەژار" -> tafsir.hazhar
            "ڕوشن" -> tafsir.roshn
            "تەوحید" -> HtmlCompat.fromHtml(tafsir.tawhid, HtmlCompat.FROM_HTML_MODE_COMPACT)
                .toString()

            "ڕێبەر" -> HtmlCompat.fromHtml(tafsir.rebar, HtmlCompat.FROM_HTML_MODE_COMPACT)
                .toString()

            "مویەسەر" -> HtmlCompat.fromHtml(tafsir.maisar, HtmlCompat.FROM_HTML_MODE_COMPACT)
                .toString()

            "ڕامان" -> tafsir.raman
            "ژیان" -> tafsir.zhian
            else -> tafsir.sanahi
        }
    }

    private fun getKhorramdel(text: String): String {
        var result = ""
        if (!prefs.getBoolean(PREF_FARSI_FULL_TRANSLATE, false)) {
            for (c in text) {
                if (c == ']' || c == '[') break
                result += c
            }
        } else result = text
        return result
    }

    //------------------------------------------------
    fun updateBookMark(quran: QuranEntity) {
        viewModelScope.launch {
            _isLoading.value = true
            val index = _quranList.indexOf(quran)
            quranRepository.updateQuran(quran.copy(fav = if (quran.fav == 1) 0 else 1))
            _quranList[index] = _quranList[index].copy(fav = if (quran.fav == 1) 0 else 1)
            _isLoading.value = false
        }
    }

    fun updateBookmarkVerse(verseID: Int) {
        prefs.edit { putInt(PREF_BOOKMARK_VERSE, verseID) }
        _bookmarkedVerse.value = verseID
    }

    fun updateNote(quran: QuranEntity, newNote: String) {
        viewModelScope.launch {
            _isLoading.value = true
            val index = _quranList.indexOf(quran)
            quranRepository.updateQuran(quran.copy(note = newNote))
            _quranList[index] = _quranList[index].copy(note = newNote)
            _isLoading.value = false
        }
    }

    fun updateAutoScroll() {
        _autoScroll.value = !_autoScroll.value
        prefs.edit { putBoolean(PREF_AUTO_SCROLL, _autoScroll.value) }
    }

    fun onQuery(query: String) {
        viewModelScope.launch {
            _isLoading.value = true
            _query.value = query
            if (query.isNotEmpty() && query.isDigitsOnly()) {
                _isLoading.value = false
                return@launch
            }
            withContext(Dispatchers.IO) {
                _resultIDs.clear()
                if (query.getWordsForSearch().isEmpty()) _quranList.forEach {
                    if (!_resultIDs.contains(it.id)) _resultIDs.add(it.id)
                }
                else query.getWordsForSearch().forEach { word ->
                    _quranList.forEach {
                        if (!_resultIDs.contains(it.id) && it.quranClean.contains(word)) _resultIDs.add(
                            it.id
                        )
                    }
                    _enabledTranslates.forEach { translate ->
                        if (translate.text.contains(word)) {
                            val id = quranList.find { it.verseID == translate.verseID }?.id ?: -1
                            if (id > 0 && !_resultIDs.contains(id)) _resultIDs.add(id)
                        }
                    }
                }
            }
            _isLoading.value = false
        }
    }

    fun goToNextSura() {
        _currentSura.value++
        if (_currentSura.value > 114) _currentSura.value = 1
        loadDate(_currentSura.value)
    }

    fun goToPrevSura() {
        _currentSura.value--
        if (_currentSura.value < 1) _currentSura.value = 114
        loadDate(_currentSura.value)
    }

    // ====================================== Player
    val playerUiState = playerCoordinator.playerUiState

    @UnstableApi
    fun setupPlayer(context: Context) {
        playerCoordinator.setupPlayer(context) { _isLoading.value = it }
    }

    @UnstableApi
    fun onPlay(context: Context, sura: Int, aya: Int) {
        playerCoordinator.onPlay(context, sura, aya)
    }

    fun pause() {
        playerCoordinator.pause()
    }

    fun resume() {
        playerCoordinator.resume()
    }

    fun stop() {
        playerCoordinator.stop()
    }

    fun seekTo(position: Long) {
        playerCoordinator.seekTo(position)
    }

    fun next() {
        playerCoordinator.next()
    }

    fun previous() {
        playerCoordinator.previous()
    }

    fun downloadQuranFiles() {
        viewModelScope.launch {
            val qari = playerCoordinator.currentQuranQari() ?: return@launch
            downloadAudioFiles(qari)
        }
    }

    fun downloadTranslateFiles() {
        viewModelScope.launch {
            val qari = playerCoordinator.currentTranslateQari() ?: return@launch
            downloadAudioFiles(qari)
        }
    }

    private fun downloadAudioFiles(qari: QariEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            val chapter = chapter.value ?: return@launch
            downloadCoordinator.restartSingleDownload(qari, chapter)
        }
    }

    override fun onCleared() {
        playerCoordinator.release()
        super.onCleared()
    }

    fun updateLastVisited(aya: Int) {
        if (aya in 1..6236)
            lastVisitedAya = aya
    }

    fun saveLastVisited() {
        viewModelScope.launch(Dispatchers.IO) {
            if (lastVisitedAya > 0) {
                val lastVisitedList = lastVisitedRepository.getAllLastVisited().sortedBy { it.id }
                chapter.value?.let { chapter ->
                    if (lastVisitedList.find { (it.suraID == chapter.sura && it.ayaID == lastVisitedAya) } == null) {
                        lastVisitedRepository.insert(lastVisitedAya, chapter.sura)
                        if (lastVisitedList.size >= 20) lastVisitedRepository.delete(lastVisitedList.first())
                    }
                }
            }
        }
    }

    fun updateSureViewSate(isOpen: Boolean) {
        prefs.edit {
            putBoolean(PREF_IS_SURA_VIEW_IS_OPEN, isOpen)
        }
    }

    fun openSearchBar() {
        _isSearchBarOpen.value = true
    }

    fun closeSearchBar() {
        _isSearchBarOpen.value = false
    }

    @SuppressLint("SdCardPath")
    private fun updateTawheed() {
        //Update Tawhid tafseer if need, can remove in future.
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val tawhidList = quranRepository.getTafsir(112)
                //if is fresh return
                if (tawhidList[2].tawhid == "(٣) نە كەسى لێ بووە و نە لە كەسیش بووە.") return@launch
                val packageName = "ir.namoo.religiousprayers"
                val dbFile = File("/data/data/$packageName/databases/tafseeri_tawhid.db")
                if (dbFile.exists()) dbFile.delete()
                val ktor = HttpClient(Android)
                ktor.downloadFile(
                    dbFile,
                    "https://github.com/Developer-N/QuranProject/raw/refs/heads/main/AndroidDB/tafseeri_tawhid.db"
                ).collectLatest { status ->
                    when (status) {
                        is DownloadResult.Error -> {}
                        is DownloadResult.Progress -> {}
                        DownloadResult.Success -> {
                            val newTawhid = tawhidDB.tawhidDAO().getAll()
                            quranRepository.getTafsir().forEachIndexed { index, oldItem ->
                                quranRepository.updateTafsir(
                                    oldItem.copy(
                                        tawhid = newTawhid[index].text
                                    )
                                )
                            }
                            dbFile.deleteOnExit()
                        }

                        is DownloadResult.TotalSize -> {}
                        is DownloadResult.DownloadedByte -> {}
                    }
                }
            }.onFailure {}
        }
    }
}//end of class SuraViewModel
