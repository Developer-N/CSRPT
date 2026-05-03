package ir.namoo.quran.mushaf

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.mutableStateListOf
import androidx.core.content.edit
import androidx.core.text.HtmlCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.util.UnstableApi
import ir.namoo.commons.PREF_AUTO_SCROLL
import ir.namoo.quran.chapters.data.ChapterEntity
import ir.namoo.quran.chapters.data.ChapterRepository
import ir.namoo.quran.db.LastVisitedRepository
import ir.namoo.quran.db.QCFChapters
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
import ir.namoo.quran.utils.DEFAULT_MUSHAF_TEXT_SIZE
import ir.namoo.quran.utils.PREF_BOOKMARK_VERSE
import ir.namoo.quran.utils.PREF_FARSI_FULL_TRANSLATE
import ir.namoo.quran.utils.PREF_HIDE_TOOLBAR_ON_SCROLL
import ir.namoo.quran.utils.PREF_IS_SURA_VIEW_IS_OPEN
import ir.namoo.quran.utils.PREF_MUSHAF_TEXT_SIZE
import ir.namoo.quran.utils.getMushafFolder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

class MushafViewModel(
    private val chapterRepository: ChapterRepository,
    private val quranRepository: QuranRepository,
    private val quranSettingRepository: QuranSettingRepository,
    private val qariRepository: QariRepository,
    private val prefs: SharedPreferences,
    private val downloadCoordinator: QuranAudioDownloadCoordinator,
    private val lastVisitedRepository: LastVisitedRepository,
) : ViewModel() {

    val pagesList = 1..604
    private val _isLoading = MutableStateFlow(false)
    val isLoading = _isLoading.asStateFlow()

    private val _hideTopBar = MutableStateFlow(false)
    val hideTopBar = _hideTopBar.asStateFlow()


    private val _currentPage = MutableStateFlow(1)
    val currentPage = _currentPage.asStateFlow()

    private val _autoScroll = MutableStateFlow(true)
    val autoScroll = _autoScroll.asStateFlow()

    private val _error = MutableStateFlow("")
    val error = _error.asStateFlow()

    private val _suraInfo = MutableStateFlow(1 to "")
    val suraInfo = _suraInfo.asStateFlow()

    private val _pages = mutableStateListOf<PageState>()
    val pages = _pages

    private val chapters = mutableStateListOf<QCFChapters>()
    private val normalChapters = mutableStateListOf<ChapterEntity>()

    private val playerCoordinator = QuranPlayerCoordinator(
        scope = viewModelScope,
        qariRepository = qariRepository,
        prefs = prefs,
        getChapter = { sura -> normalChapters.find { it.sura == sura } },
        getSuraName = ::getNormalSuraName,
        onPlaybackLocationChanged = { location -> syncPlaybackPage(location.sura, location.aya) },
    )


    private val _isPaginatingUp = MutableStateFlow(false)
    val isPaginatingUp = _isPaginatingUp.asStateFlow()

    private val _isPaginatingDown = MutableStateFlow(false)
    val isPaginatingDown = _isPaginatingDown.asStateFlow()

    private val _fontSize = MutableStateFlow(DEFAULT_MUSHAF_TEXT_SIZE)
    val fontSize = _fontSize.asStateFlow()

    private val _bookmarkedVerse = MutableStateFlow(prefs.getInt(PREF_BOOKMARK_VERSE, -1))
    val bookmarkedVerse = _bookmarkedVerse.asStateFlow()

    private var saveSettingsJob: Job? = null
    private var loadPageJob: Job? = null
    private var paginateUpJob: Job? = null
    private var paginateDownJob: Job? = null
    private var pageLoadToken = 0L
    private val pagesMutex = Mutex()

    private val _isFontsDownloaded = MutableStateFlow(false)
    val isFontsDownloaded = _isFontsDownloaded.asStateFlow()

    private var lastVisitedPage = 0

    fun init(context: Context) {
        viewModelScope.launch {
            val fontsFolder = File(getMushafFolder(context) + "/QCF2BSMLfonts")
            _isFontsDownloaded.value = fontsFolder.exists() && fontsFolder.listFiles()?.size == 607
            _fontSize.value = prefs.getFloat(PREF_MUSHAF_TEXT_SIZE, DEFAULT_MUSHAF_TEXT_SIZE)
            _hideTopBar.value = prefs.getBoolean(PREF_HIDE_TOOLBAR_ON_SCROLL, false)
            _autoScroll.value = prefs.getBoolean(PREF_AUTO_SCROLL, true)

            chapters.clear()
            chapters.addAll(chapterRepository.getQCFChapters())
            normalChapters.clear()
            normalChapters.addAll(chapterRepository.getAllChapters())
        }
    }

    fun loadPage(sura: Int, aya: Int) {
        loadPageJob?.cancel()
        paginateUpJob?.cancel()
        paginateDownJob?.cancel()
        val requestToken = ++pageLoadToken
        loadPageJob = viewModelScope.launch {
            _isLoading.value = true
            _error.value = ""
            _hideTopBar.value = prefs.getBoolean(PREF_HIDE_TOOLBAR_ON_SCROLL, false)
            _autoScroll.value = prefs.getBoolean(PREF_AUTO_SCROLL, true)

            val loadResult = runCatching {
                quranRepository.getQuran(sura, aya)?.let { quran ->
                    val pageResult = buildLoadedPageState(quran)
                    pagesMutex.withLock {
                        if (requestToken == pageLoadToken) {
                            _suraInfo.value = pageResult.sura to pageResult.chapterName
                            _pages.clear()
                            _pages.addAll(pageResult.pages)
                            _currentPage.value = pageResult.currentPage
                        }
                    }
                }
            }

            if (requestToken == pageLoadToken) _isLoading.value = false
            loadResult.exceptionOrNull()?.let(::handlePagingFailure)
        }
    }

    fun loadNextPages() {
        if (paginateDownJob?.isActive == true || _isPaginatingDown.value) return
        val requestToken = pageLoadToken
        paginateDownJob = viewModelScope.launch {
            _isPaginatingDown.value = true

            val paginationResult = runCatching {
                val snapshot = snapshotLoadedPages()
                val lastPage = snapshot.lastPage
                if (lastPage != null && lastPage < pagesList.last) {
                    val pagesToAppend = mutableListOf<PageState>()
                    for (page in lastPage + 1..(lastPage + 2).coerceAtMost(pagesList.last)) {
                        if (page !in snapshot.loadedPages) {
                            pagesToAppend.add(getPageState(page))
                        }
                    }

                    if (pagesToAppend.isNotEmpty()) {
                        pagesMutex.withLock {
                            if (requestToken == pageLoadToken) {
                                pagesToAppend.forEach { pageState ->
                                    if (_pages.none { it.page == pageState.page }) _pages.add(
                                        pageState,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            _isPaginatingDown.value = false
            paginationResult.exceptionOrNull()?.let(::handlePagingFailure)
        }
    }

    fun loadPreviousPages() {
        if (paginateUpJob?.isActive == true || _isPaginatingUp.value) return
        val requestToken = pageLoadToken
        paginateUpJob = viewModelScope.launch {
            _isPaginatingUp.value = true

            val paginationResult = runCatching {
                val snapshot = snapshotLoadedPages()
                val firstPage = snapshot.firstPage
                if (firstPage != null && firstPage > pagesList.first) {
                    val startPage = (firstPage - 2).coerceAtLeast(pagesList.first)
                    val pagesToPrepend = mutableListOf<PageState>()
                    for (page in startPage until firstPage) {
                        if (page !in snapshot.loadedPages) {
                            pagesToPrepend.add(getPageState(page))
                        }
                    }

                    if (pagesToPrepend.isNotEmpty()) {
                        pagesMutex.withLock {
                            if (requestToken == pageLoadToken) {
                                pagesToPrepend.reversed().forEach { pageState ->
                                    if (_pages.none { it.page == pageState.page }) _pages.add(
                                        0,
                                        pageState,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            _isPaginatingUp.value = false
            paginationResult.exceptionOrNull()?.let(::handlePagingFailure)
        }
    }

    private data class LoadedPageState(
        val sura: Int,
        val chapterName: String,
        val currentPage: Int,
        val pages: List<PageState>,
    )

    private data class LoadedPagesSnapshot(
        val firstPage: Int?,
        val lastPage: Int?,
        val loadedPages: Set<Int>,
    )

    private suspend fun syncPlaybackPage(sura: Int, aya: Int) {
        if (!_autoScroll.value) return
        val verse = quranRepository.getQuran(sura, aya) ?: return
        val targetPage = verse.page
        val hasTargetPage = pagesMutex.withLock { _pages.any { it.page == targetPage } }
        if (hasTargetPage) {
            if (_currentPage.value != targetPage) _currentPage.value = targetPage
        } else {
            loadPage(sura, aya)
        }
    }

    private suspend fun snapshotLoadedPages(): LoadedPagesSnapshot = pagesMutex.withLock {
        LoadedPagesSnapshot(
            firstPage = _pages.firstOrNull()?.page,
            lastPage = _pages.lastOrNull()?.page,
            loadedPages = _pages.map(PageState::page).toSet(),
        )
    }

    private suspend fun buildLoadedPageState(quran: QuranEntity): LoadedPageState {
        val currentPage = quran.page
        val chapterName = chapters.find { it.id == quran.surahID }?.text ?: ""
        val pagesToShow = buildList {
            if (currentPage in pagesList) add(getPageState(currentPage))
            if (currentPage > pagesList.first) add(getPageState(currentPage - 1))
            if (currentPage < pagesList.last) add(getPageState(currentPage + 1))
        }.distinctBy(PageState::page).sortedBy(PageState::page)

        return LoadedPageState(
            sura = quran.surahID,
            chapterName = chapterName,
            currentPage = currentPage,
            pages = pagesToShow,
        )
    }

    private fun handlePagingFailure(throwable: Throwable) {
        if (throwable is CancellationException) throw throwable
        _error.value = throwable.message ?: ""
    }

    private suspend fun getPageState(page: Int): PageState {
        val verses = mutableListOf<Verse>()
        val pageQuran = quranRepository.getQuranPage(page)
        val qcfPage = quranRepository.getQuranQCFVerses(page)
        val activeTranslates = quranSettingRepository.getActiveTranslatesSettings()
        val tafsirs = quranRepository.getTafsirPage(page)

        pageQuran.forEach { normalVerse ->
            val translates = mutableListOf<TranslateItem>()
            val tafsir = tafsirs.find { it.id == normalVerse.id }
            if (tafsir != null) {
                for (translate in activeTranslates) {
                    translates.add(
                        TranslateItem(
                            normalVerse.verseID,
                            translate.name,
                            getTranslate(tafsir, translate.name),
                            when (translate.name) {
                                "فارسی نور(خرم دل)" -> TranslateType.FARSI
                                "صحیح - انگلیسی" -> TranslateType.ENGLISH
                                else -> TranslateType.KURDISH
                            },
                        ),
                    )
                }
            }
            verses.add(
                Verse(
                    id = normalVerse.id,
                    sura = normalVerse.surahID,
                    verseNumber = normalVerse.verseID,
                    verseQCFText = qcfPage.find { it.id == normalVerse.id }?.text ?: "-",
                    verseNormalText = normalVerse.quranArabic,
                    verseCleanText = normalVerse.quranClean,
                    note = normalVerse.note ?: "",
                    fav = normalVerse.fav,
                    translates = translates,
                ),
            )
        }
        return PageState(
            page = page, verses = verses,
        )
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

    fun updateSuraName(sura: Int) {
        if (_suraInfo.value.first != sura) {
            val name = chapters.find { it.id == sura }?.text ?: "-"
            _suraInfo.value = sura to name
        }
    }

    fun getSuraName(sura: Int): String {
        return chapters.find { it.id == sura }?.text ?: "-"
    }

    fun getNormalSuraName(sura: Int): String {
        return normalChapters.find { it.sura == sura }?.nameArabic ?: "-"
    }

    fun changeFontSize(zoomChange: Float) {
        val current = _fontSize.value
        val newSize = (current * zoomChange).coerceIn(14f, 60f)
        _fontSize.value = newSize
        saveSettingsJob?.cancel()
        saveSettingsJob = viewModelScope.launch {
            delay(1000)
            prefs.edit { putFloat(PREF_MUSHAF_TEXT_SIZE, newSize) }
        }
    }

    fun updateAutoScroll() {
        _autoScroll.value = !_autoScroll.value
        prefs.edit { putBoolean(PREF_AUTO_SCROLL, _autoScroll.value) }
    }

    fun addFontSize() {
        val current = _fontSize.value
        val newSize = (current + 1).coerceIn(14f, 60f)
        _fontSize.value = newSize
        saveSettingsJob?.cancel()
        saveSettingsJob = viewModelScope.launch {
            delay(1000)
            prefs.edit { putFloat(PREF_MUSHAF_TEXT_SIZE, newSize) }
        }
    }

    fun minusFontSize() {
        val current = _fontSize.value
        val newSize = (current - 1).coerceIn(14f, 60f)
        _fontSize.value = newSize
        saveSettingsJob?.cancel()
        saveSettingsJob = viewModelScope.launch {
            delay(1000)
            prefs.edit { putFloat(PREF_MUSHAF_TEXT_SIZE, newSize) }
        }
    }

    fun toggleBookmark(verse: Verse) {
        viewModelScope.launch {
            val quranEntity = quranRepository.getVerse(verse.id) ?: return@launch
            quranRepository.updateQuran(quranEntity.copy(fav = if (quranEntity.fav == 1) 0 else 1))
            val index =
                _pages.indexOf(_pages.find { it.verses.find { v -> v.id == verse.id } != null })
            if (index != -1) {
                val verseList = mutableListOf<Verse>()
                for (v in _pages[index].verses)
                    if (v.id == verse.id)
                        verseList.add(v.copy(fav = if (v.fav == 1) 0 else 1))
                    else verseList.add(v)
                _pages[index] = _pages[index].copy(verses = verseList)
            }
        }
    }

    fun updateVerseNote(verse: Verse, note: String) {
        viewModelScope.launch {
            val quranEntity = quranRepository.getVerse(verse.id) ?: return@launch
            quranRepository.updateQuran(quranEntity.copy(note = note))
            val index =
                _pages.indexOf(_pages.find { it.verses.find { v -> v.id == verse.id } != null })
            if (index != -1) {
                val verseList = mutableListOf<Verse>()
                for (v in _pages[index].verses)
                    if (v.id == verse.id)
                        verseList.add(v.copy(note = note))
                    else verseList.add(v)
                _pages[index] = _pages[index].copy(verses = verseList)
            }
        }
    }

    fun updateBookmarkVerse(verseID: Int) {
        prefs.edit { putInt(PREF_BOOKMARK_VERSE, verseID) }
        _bookmarkedVerse.value = verseID
    }

    fun updateLastVisitedPage(page: Int) {
        lastVisitedPage = page
    }

    fun saveLastVisitedPage() {
        viewModelScope.launch(Dispatchers.IO) {
            if (lastVisitedPage > 0) {
                val lastVisitedPages = lastVisitedRepository.getAllVisitedPages().sortedBy { it.id }
                if (lastVisitedPages.find { it.page == lastVisitedPage } == null) {
                    lastVisitedRepository.insertPage(lastVisitedPage)
                    if (lastVisitedPages.size >= 20) lastVisitedRepository.delete(lastVisitedPages.first())
                }
            }
        }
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

    fun downloadQuranFiles(sura: Int) {
        viewModelScope.launch {
            val qari = playerCoordinator.currentQuranQari() ?: return@launch
            downloadAudioFiles(qari, sura)
        }
    }

    fun downloadTranslateFiles(sura: Int) {
        viewModelScope.launch {
            val qari = playerCoordinator.currentTranslateQari() ?: return@launch
            downloadAudioFiles(qari, sura)
        }
    }

    private fun downloadAudioFiles(qari: QariEntity, sura: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            val chapter = normalChapters.find { it.sura == sura } ?: return@launch
            downloadCoordinator.restartSingleDownload(qari, chapter)
        }
    }

    override fun onCleared() {
        playerCoordinator.release()
        super.onCleared()
    }

    fun updateSureViewSate(isOpen: Boolean) {
        prefs.edit {
            putBoolean(PREF_IS_SURA_VIEW_IS_OPEN, isOpen)
        }
    }

}
