package ir.namoo.hadeeth.ui.chapter

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ir.namoo.commons.repository.DataState
import ir.namoo.hadeeth.repository.CategoryEntity
import ir.namoo.hadeeth.repository.HadeethList
import ir.namoo.hadeeth.repository.HadeethRepository
import ir.namoo.hadeeth.repository.LanguageEntity
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class HadeethChapterViewModel(private val hadeethRepository: HadeethRepository) : ViewModel() {

    private val _isLoading = mutableStateOf(false)
    val isLoading by _isLoading

    private val _languages = mutableStateListOf<LanguageEntity>()
    val languages = _languages

    private val _selectedLanguage = mutableStateOf("fa")
    val selectedLanguage by _selectedLanguage

    private val _categories = mutableStateListOf<CategoryEntity>()
    val categories = _categories

    private val _selectedParent = mutableStateListOf<String>()
    val selectedParent = _selectedParent

    private val _chapters = mutableStateOf<HadeethList?>(null)
    val chapters by _chapters

    private val _currentPage = mutableIntStateOf(1)
    val currentPage by _currentPage

    private val _perPage = mutableIntStateOf(20)
    val perPage by _perPage

    private val _lastPage = mutableIntStateOf(1)
    val lastPage by _lastPage

    private val _totalItems = mutableIntStateOf(0)
    val totalItems by _totalItems

    private val _route = mutableStateOf("")
    val route by _route

    private val _isChapterLoading = mutableStateOf(false)
    val isChapterLoading by _isChapterLoading

    private val _showRetry = mutableStateOf(false)
    val showRetry by _showRetry

    fun loadData() {
        viewModelScope.launch {
            hadeethRepository.getLanguages().collectLatest { state ->
                when (state) {
                    is DataState.Error -> {
                        _showRetry.value = true
                        _isLoading.value = false
                    }

                    DataState.Loading -> {
                        _showRetry.value = false
                        _isLoading.value = true
                    }

                    is DataState.Success -> {
                        _isLoading.value = false
                        _languages.clear()
                        _languages.addAll(state.data)
                        val settings = hadeethRepository.getSettings()
                        _selectedLanguage.value = settings.language
                        loadRootCategories(settings.language)
                    }
                }
            }
        }
    }

    private suspend fun loadRootCategories(language: String) {
        hadeethRepository.getCategories(language).collectLatest { status ->
            when (status) {
                is DataState.Error -> {
                    _isLoading.value = false
                }

                DataState.Loading -> {
                    _isLoading.value = true
                }

                is DataState.Success -> {
                    _isLoading.value = false
                    _categories.clear()
                    _categories.addAll(status.data)
                    loadChapters()
                }
            }
        }
    }

    fun onLanguageSelected(selectedLanguage: String) {
        viewModelScope.launch {
            _selectedLanguage.value = selectedLanguage
            hadeethRepository.updateLocalLanguage(selectedLanguage)
            loadData()
            loadChapters()
        }
    }

    fun addSelectedPatent(selectedParent: String) {
        viewModelScope.launch {
            _selectedParent.add(selectedParent)
            updateRoute()
            loadChapters()
        }
    }

    fun removeSelectedPatent() {
        viewModelScope.launch {
            _selectedParent.removeAt(_selectedParent.size - 1)
            updateRoute()
            loadChapters()
        }
    }

    private fun updateRoute() {
        _route.value = ""
        _perPage.intValue = 20
        _currentPage.intValue = 1
        _lastPage.intValue = 1
        _totalItems.intValue = 0
        selectedParent.forEach { parent ->
            _route.value += " / ${categories.find { it.categoryID == parent }?.title ?: "-"}"
        }
    }

    fun loadNextPage() {
        viewModelScope.launch {
            if (_currentPage.intValue < _lastPage.intValue) {
                _currentPage.intValue++
                loadChapters()
            }
        }
    }

    fun loadPreviousPage() {
        viewModelScope.launch {
            if (_currentPage.intValue > 1) {
                _currentPage.intValue--
                loadChapters()
            }
        }
    }

    fun updateCurrentPage(page: Int) {
        viewModelScope.launch {
            _currentPage.intValue = page
            loadChapters()
        }
    }

    private suspend fun loadChapters() {
        if (_selectedParent.isEmpty()) {
            _chapters.value = null
            return
        }
        hadeethRepository.getHadeethList(
            _selectedLanguage.value,
            _selectedParent.last().toInt(),
            currentPage,
            perPage,
        ).collectLatest { state ->
            when (state) {
                is DataState.Error -> {
                    println("================================================")
                    _showRetry.value = true
                    _isChapterLoading.value = false
                }

                DataState.Loading -> {
                    _showRetry.value = false
                    _isChapterLoading.value = true
                }

                is DataState.Success -> {
                    _isChapterLoading.value = false
                    _chapters.value = state.data
                    _currentPage.intValue = state.data.meta.currentPage
                    _perPage.intValue = state.data.meta.perPage
                    _lastPage.intValue = state.data.meta.lastPage
                    _totalItems.intValue = state.data.meta.totalItems
                }
            }
        }
    }

    fun clearCachedData() {
        viewModelScope.launch {
            _isLoading.value = true
            hadeethRepository.clearCachedData()
            _categories.clear()
            _languages.clear()
            _selectedParent.clear()
            _chapters.value = null
            _currentPage.intValue = 1
            _perPage.intValue = 20
            _lastPage.intValue = 1
            _totalItems.intValue = 0
            _route.value = ""
            loadData()
            _isLoading.value = false
        }
    }
}
