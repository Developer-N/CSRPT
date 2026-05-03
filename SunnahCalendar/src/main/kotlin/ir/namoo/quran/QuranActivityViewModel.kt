package ir.namoo.quran

import android.annotation.SuppressLint
import android.content.SharedPreferences
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ir.namoo.quran.qari.QariRepository
import ir.namoo.quran.sura.data.QuranRepository
import ir.namoo.quran.utils.DEFAULT_PAGE_TYPE
import ir.namoo.quran.utils.PREF_PAGE_TYPE
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private val QURAN_PAGE_CORRECTIONS = mapOf(
    746 to 120,
    752 to 121,
    759 to 122,
    920 to 145,
    4918 to 531,
    4919 to 531,
    4942 to 532,
    4969 to 533,
    4970 to 533,
    5287 to 564,
    5358 to 567,
    5415 to 569,
    5513 to 575,
    5728 to 583,
    5799 to 586,
    5800 to 586,
    5853 to 588,
    5854 to 588,
    5882 to 589,
    5909 to 590,
    5959 to 592,
    5960 to 592,
    5961 to 592,
    5962 to 592,
    5963 to 592,
    5990 to 593,
    5991 to 593,
    5992 to 593,
    5993 to 593,
    6016 to 594,
    6042 to 595,
    6043 to 595,
    6068 to 596,
    6069 to 596,
    6070 to 596,
    6071 to 596,
    6072 to 596,
    6093 to 597,
    6094 to 597,
    6095 to 597,
    6096 to 597,
    6097 to 597,
    6098 to 597,
    6119 to 598,
    6120 to 598,
    6121 to 598,
    6122 to 598,
    6123 to 598,
    6124 to 598,
    6125 to 598,
    6136 to 599,
    6137 to 599,
    6152 to 600,
    6153 to 600,
    6154 to 600,
    6155 to 600,
)

@SuppressLint("SdCardPath")
class QuranActivityViewModel(
    private val qariRepository: QariRepository,
    private val prefs: SharedPreferences,
    private val quranRepository: QuranRepository,
) : ViewModel() {
    private val _uiState = MutableStateFlow(QuranActivityUiState())
    val uiState = _uiState.asStateFlow()

    init {
        ensurePageCorrections()
    }

    fun refreshStartupState() {
        viewModelScope.launch {
            val pageType = prefs.getInt(PREF_PAGE_TYPE, DEFAULT_PAGE_TYPE)
            _uiState.update {
                it.copy(
                    isLoading = true,
                    pageType = pageType,
                )
            }

            val hasDatabase = quranRepository.hasDatabaseContent()
            _uiState.update {
                it.copy(
                    isLoading = false,
                    isDatabaseReady = hasDatabase,
                    pageType = pageType,
                )
            }

            if (hasDatabase) {
                ensurePageCorrections()
                warmUpQariList()
            }
        }
    }

    fun reload() {
        _uiState.update {
            it.copy(pageType = prefs.getInt(PREF_PAGE_TYPE, DEFAULT_PAGE_TYPE))
        }
    }

    private fun warmUpQariList() {
        viewModelScope.launch(Dispatchers.IO) {
            if (qariRepository.getLocalQariList().isNotEmpty()) return@launch
            qariRepository.getQariList()
        }
    }

    private fun ensurePageCorrections() {
        viewModelScope.launch(Dispatchers.IO) {
            if (!quranRepository.hasDatabaseContent()) return@launch
            if (quranRepository.getVerse(QURAN_PAGE_CORRECTIONS[746] ?: -1)?.page != 120) {
                quranRepository.fixVersePages(QURAN_PAGE_CORRECTIONS)
            }
        }
    }
}

data class QuranActivityUiState(
    val isLoading: Boolean = true,
    val isDatabaseReady: Boolean = false,
    val pageType: Int = DEFAULT_PAGE_TYPE,
)
