package ir.namoo.quran.chapters

import android.annotation.SuppressLint
import android.content.SharedPreferences
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ir.namoo.quran.chapters.data.ChapterEntity
import ir.namoo.quran.chapters.data.ChapterRepository
import ir.namoo.quran.db.LastVisitedEntity
import ir.namoo.quran.db.LastVisitedPageEntity
import ir.namoo.quran.db.LastVisitedRepository
import ir.namoo.quran.db.QCFChapters
import ir.namoo.quran.home.Screen
import ir.namoo.quran.sura.data.QuranEntity
import ir.namoo.quran.utils.DEFAULT_PAGE_TYPE
import ir.namoo.quran.utils.PREF_BOOKMARK_VERSE
import ir.namoo.quran.utils.PREF_PAGE_TYPE
import ir.namoo.quran.utils.chapterException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@SuppressLint("SdCardPath")
class ChapterViewModel(
    private val chapterRepository: ChapterRepository,
    private val lastVisitedRepository: LastVisitedRepository,
    private val prefs: SharedPreferences,
) : ViewModel() {
    private val _uiState = MutableStateFlow(ChapterUiState())
    val uiState = _uiState.asStateFlow()

    fun loadData() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, loadError = null) }

            val pageType = prefs.getInt(PREF_PAGE_TYPE, DEFAULT_PAGE_TYPE)
            val bookmarkId = prefs.getInt(PREF_BOOKMARK_VERSE, -1)
            val state = withContext(Dispatchers.IO) {
                val chapters = chapterRepository.getAllChapters()
                ChapterUiState(
                    isLoading = false,
                    isFavShowing = _uiState.value.isFavShowing,
                    lastVisitedList = lastVisitedRepository.getAllLastVisited().reversed(),
                    lastVisitedPages = lastVisitedRepository.getAllVisitedPages().reversed(),
                    pageType = pageType,
                    chapterList = chapters,
                    qcfChapters = chapterRepository.getQCFChapters(),
                    bookmarkedVerse = bookmarkId.takeIf { it > 0 }?.let { chapterRepository.getVerse(it) },
                    loadError = if (chapters.isEmpty()) chapterException else null,
                )
            }
            _uiState.value = state
        }
    }

    fun updateFav(chapter: ChapterEntity) {
        viewModelScope.launch {
            val updatedChapter = chapter.copy(fav = if (chapter.fav == 1) 0 else 1)
            _uiState.update { state ->
                state.copy(
                    isLoading = true,
                    chapterList = state.chapterList.map {
                        if (it.sura == chapter.sura) updatedChapter else it
                    },
                )
            }
            withContext(Dispatchers.IO) {
                chapterRepository.updateChapter(updatedChapter)
            }
            _uiState.update { it.copy(isLoading = false) }
        }
    }

    fun showFav(show: Boolean) {
        _uiState.update { it.copy(isFavShowing = show) }
    }

    fun navigateToPage(page: Int, navigateToSura: (Screen.Sura) -> Unit) {
        viewModelScope.launch {
            val pageEntity = withContext(Dispatchers.IO) { chapterRepository.getPage(page) }
            navigateToSura(Screen.Sura(pageEntity.sura, pageEntity.aya))
        }
    }

    fun navigateToJuz(juz: Int, navigateToSura: (Screen.Sura) -> Unit) {
        viewModelScope.launch {
            val juzEntity = withContext(Dispatchers.IO) { chapterRepository.getJuz(juz) }
            navigateToSura(Screen.Sura(juzEntity.sura, juzEntity.aya))
        }
    }

    fun navigateToHizb(hizb: Int, navigateToSura: (Screen.Sura) -> Unit) {
        viewModelScope.launch {
            val hizbEntity = withContext(Dispatchers.IO) { chapterRepository.getHizb(hizb) }
            navigateToSura(Screen.Sura(hizbEntity.sura, hizbEntity.aya))
        }
    }
}

data class ChapterUiState(
    val isLoading: Boolean = true,
    val isFavShowing: Boolean = false,
    val lastVisitedList: List<LastVisitedEntity> = emptyList(),
    val lastVisitedPages: List<LastVisitedPageEntity> = emptyList(),
    val pageType: Int = DEFAULT_PAGE_TYPE,
    val chapterList: List<ChapterEntity> = emptyList(),
    val qcfChapters: List<QCFChapters> = emptyList(),
    val bookmarkedVerse: QuranEntity? = null,
    val loadError: Throwable? = null,
)

