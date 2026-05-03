package ir.namoo.religiousprayers.ui.azkar

import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.edit
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ir.namoo.commons.DEFAULT_AZKAR_LANG
import ir.namoo.commons.PREF_AZKAR_LANG
import ir.namoo.religiousprayers.ui.azkar.data.AzkarChapter
import ir.namoo.religiousprayers.ui.azkar.data.AzkarRepository
import com.byagowi.persiancalendar.utils.logException
import kotlinx.coroutines.launch

class AzkarViewModel(
    private val azkarRepository: AzkarRepository,
    private val prefs: SharedPreferences,
) : ViewModel() {

    private val _isSearchBoxIsOpen = mutableStateOf(false)
    val isSearchBoxIsOpen by _isSearchBoxIsOpen

    private val _chapters = mutableStateListOf<AzkarChapter>()
    val chapters = _chapters

    private val _isLoading = mutableStateOf(false)
    val isLoading by _isLoading

    private var hasLoaded = false


    private val _azkarLang = mutableStateOf(DEFAULT_AZKAR_LANG)
    val azkarLang by _azkarLang


    private val _isFavShowing = mutableStateOf(false)
    val isFavShowing by _isFavShowing

    fun loadData(forceRefresh: Boolean = false) {
        if (_isLoading.value || (hasLoaded && !forceRefresh)) return
        viewModelScope.launch {
            _isLoading.value = true
            runCatching {
                _azkarLang.value = prefs.getString(PREF_AZKAR_LANG, DEFAULT_AZKAR_LANG)
                    ?: DEFAULT_AZKAR_LANG
                val chapters = azkarRepository.getAzkarChapters()
                _chapters.clear()
                _chapters.addAll(chapters)
                hasLoaded = true
            }.onFailure(logException)
            _isLoading.value = false
        }
    }

    fun showBookmarks(show: Boolean) {
        _isFavShowing.value = show
    }

    fun updateAzkarChapter(azkarChapter: AzkarChapter) {
        val index = chapters.indexOfFirst { it.id == azkarChapter.id }
        if (index == -1) return

        val updatedChapter = azkarChapter.copy(fav = if (azkarChapter.fav == 1) 0 else 1)
        _chapters[index] = updatedChapter
        viewModelScope.launch {
            runCatching {
                azkarRepository.updateAzkarChapter(updatedChapter)
            }.onFailure {
                logException(it)
                _chapters[index] = azkarChapter
            }
        }
    }

    fun setLang(lang: String) {
        prefs.edit { putString(PREF_AZKAR_LANG, lang) }
        _azkarLang.value = lang
    }

    fun openSearch() {
        _isSearchBoxIsOpen.value = true
    }

    fun closeSearch() {
        _isSearchBoxIsOpen.value = false
    }
}//end of class
