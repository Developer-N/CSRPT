package ir.namoo.religiousprayers.ui.intro

import android.content.Context
import android.util.Log
import androidx.core.content.edit
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.byagowi.persiancalendar.PREF_GEOCODED_CITYNAME
import com.byagowi.persiancalendar.PREF_LATITUDE
import com.byagowi.persiancalendar.PREF_LONGITUDE
import com.byagowi.persiancalendar.PREF_SELECTED_LOCATION
import com.byagowi.persiancalendar.utils.preferences
import ir.namoo.commons.PREF_FIRST_START
import ir.namoo.commons.PREF_LAST_UPDATE_PRAY_TIMES_KEY
import ir.namoo.commons.model.CityModel
import ir.namoo.commons.repository.DataState
import ir.namoo.commons.repository.PrayTimeRepository
import ir.namoo.commons.utils.appPrefsLite
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Calendar

data class IntroDownloadUiState(
    val cities: List<CityModel> = emptyList(),
    val isLoading: Boolean = false,
    val downloadingCityId: Int = -1,
)

class IntroDownloadViewModel(
    private val prayTimeRepository: PrayTimeRepository
) : ViewModel() {
    private val _addedCityList = MutableStateFlow<List<CityModel>>(emptyList())

    private val _isLoading = MutableStateFlow(false)
    val isLoading = _isLoading.asStateFlow()

    private val _downloadingCityId = MutableStateFlow(-1)

    val uiState = combine(
        _addedCityList,
        _isLoading,
        _downloadingCityId,
    ) { cities, isLoading, downloadingCityId ->
        IntroDownloadUiState(
            cities = cities,
            isLoading = isLoading,
            downloadingCityId = downloadingCityId,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), IntroDownloadUiState())

    private var hasLoaded = false
    private var loadJob: Job? = null
    private var downloadJob: Job? = null

    fun loadData() {
        if (hasLoaded || loadJob?.isActive == true) return
        loadJob = viewModelScope.launch {
            _isLoading.value = true
            when (val state = prayTimeRepository.getAddedCity().first { it !is DataState.Loading }) {
                is DataState.Error -> _isLoading.value = false
                is DataState.Success -> {
                    _addedCityList.value = state.data.sortedBy { it.name }
                    hasLoaded = true
                    _isLoading.value = false
                }

                DataState.Loading -> Unit
            }
        }
    }

    fun downloadAndStart(context: Context, cityModel: CityModel, startMainActivity: () -> Unit) {
        if (downloadJob?.isActive == true || _downloadingCityId.value != -1) return
        downloadJob = viewModelScope.launch {
            _downloadingCityId.value = cityModel.id
            when (
                val state = prayTimeRepository.getTimesForCityAndSaveToLocalDB(cityModel.id)
                    .first { it !is DataState.Loading }
            ) {
                is DataState.Error -> {
                    _downloadingCityId.value = -1
                    Log.e("IntroDownloadViewModel", "downloadAndStart: ${state.message}")
                }

                is DataState.Success -> {
                    if (state.data) {
                        context.preferences.edit {
                            putString(PREF_GEOCODED_CITYNAME, cityModel.name)
                            putString(PREF_LATITUDE, cityModel.latitude.toString())
                            putString(PREF_LONGITUDE, cityModel.longitude.toString())
                            putString(PREF_SELECTED_LOCATION, "")
                            putBoolean(PREF_FIRST_START, false)
                        }
                        context.appPrefsLite.edit {
                            putInt(
                                PREF_LAST_UPDATE_PRAY_TIMES_KEY,
                                Calendar.getInstance()[Calendar.DAY_OF_YEAR]
                            )
                        }
                        startMainActivity()
                    }
                    _downloadingCityId.value = -1
                }

                DataState.Loading -> Unit
            }
        }
    }

}//end of class IntroDownloadViewModel
