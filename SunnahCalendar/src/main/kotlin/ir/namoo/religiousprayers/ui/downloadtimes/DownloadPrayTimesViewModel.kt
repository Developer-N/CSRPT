package ir.namoo.religiousprayers.ui.downloadtimes

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.edit
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.byagowi.persiancalendar.PREF_GEOCODED_CITYNAME
import com.byagowi.persiancalendar.PREF_LATITUDE
import com.byagowi.persiancalendar.PREF_LONGITUDE
import com.byagowi.persiancalendar.PREF_SELECTED_LOCATION
import com.byagowi.persiancalendar.utils.logException
import com.byagowi.persiancalendar.utils.preferences
import ir.namoo.commons.PREF_LAST_UPDATE_PRAY_TIMES_KEY
import ir.namoo.commons.model.LocationsDB
import ir.namoo.commons.repository.DataState
import ir.namoo.commons.repository.PrayTimeRepository
import ir.namoo.commons.utils.appPrefsLite
import ir.namoo.religiousprayers.praytimeprovider.DownloadedPrayTimesDAO
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.util.Calendar

class DownloadPrayTimesViewModel(
    private val prayTimesRepository: PrayTimeRepository,
    private val downloadedPrayTimesDAO: DownloadedPrayTimesDAO,
    private val locationsDB: LocationsDB,
) : ViewModel() {
    private var loadJob: Job? = null

    private val _isLoading = mutableStateOf(false)
    val isLoading by _isLoading

    private val _isSearchBoxIsOpen = mutableStateOf(false)
    val isSearchBoxIsOpen by _isSearchBoxIsOpen

    private val _cityItemState = mutableStateListOf<CityItemState>()
    val cityItemState = _cityItemState

    private fun updateCityState(cityId: Int, transform: (CityItemState) -> CityItemState) {
        val index = _cityItemState.indexOfFirst { it.id == cityId }
        if (index != -1) _cityItemState[index] = transform(_cityItemState[index])
    }

    private fun syncCities(
        context: Context,
        cities: List<ir.namoo.commons.model.CityModel>,
        downloadedIds: List<Int>,
    ) {
        val selectedCity = context.preferences.getString(PREF_GEOCODED_CITYNAME, "") ?: ""
        _cityItemState.clear()
        _cityItemState.addAll(
            cities.sortedBy { city -> city.name }.map {
                CityItemState(
                    id = it.id,
                    name = it.name,
                    latitude = it.latitude,
                    longitude = it.longitude,
                    lastUpdate = it.lastUpdate,
                    isDownloading = false,
                    isDownloaded = downloadedIds.contains(it.id),
                    isSelected = it.name == selectedCity,
                )
            },
        )
    }

    fun loadData(context: Context) {
        if (_cityItemState.isNotEmpty() || _isLoading.value) return
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            val downloadedIDs = downloadedPrayTimesDAO.getDownloadedCitiesID()
            prayTimesRepository.getAddedCity().collectLatest { state ->
                when (state) {
                    is DataState.Error -> {
                        _isLoading.value = false
                    }

                    DataState.Loading -> {
                        _isLoading.value = true
                    }

                    is DataState.Success -> {
                        syncCities(context, state.data, downloadedIDs)
                        _isLoading.value = false
                    }
                }
            }
        }
    }

    fun download(city: CityItemState, context: Context) {
        if (city.isDownloading) return
        viewModelScope.launch {
            val cityId = city.id
            if (locationsDB.cityDAO().getAllCity().find { it.id == city.id } == null) {
                prayTimesRepository.getAndUpdateCities().collectLatest { state ->
                    when (state) {
                        is DataState.Error -> {
                            updateCityState(cityId) { it.copy(isDownloading = false) }
                        }

                        DataState.Loading -> {
                            updateCityState(cityId) { it.copy(isDownloading = true) }
                        }

                        is DataState.Success -> {
                            getTimes(city, context)
                        }
                    }
                }
            } else {
                getTimes(city, context)
            }
        }
    }

    private suspend fun getTimes(city: CityItemState, context: Context) {
        prayTimesRepository.getTimesForCityAndSaveToLocalDB(city.id)
            .collectLatest { pState ->
                when (pState) {
                    is DataState.Error -> {
                        logException(IllegalStateException(pState.message))
                        updateCityState(city.id) {
                            it.copy(
                            isDownloading = false,
                            isDownloaded = false,
                        )
                        }
                    }

                    DataState.Loading -> {
                        updateCityState(city.id) { it.copy(isDownloading = true) }
                    }

                    is DataState.Success -> {
                        val oldSelected = cityItemState.indexOfFirst { it.isSelected }
                        if (oldSelected != -1) {
                            _cityItemState[oldSelected] =
                                _cityItemState[oldSelected].copy(isSelected = false)
                        }
                        context.preferences.edit {
                            putString(PREF_GEOCODED_CITYNAME, city.name)
                            putString(PREF_LATITUDE, city.latitude.toString())
                            putString(PREF_LONGITUDE, city.longitude.toString())
                            putString(PREF_SELECTED_LOCATION, "")
                        }
                        context.appPrefsLite.edit {
                            putInt(
                                PREF_LAST_UPDATE_PRAY_TIMES_KEY,
                                Calendar.getInstance()[Calendar.DAY_OF_YEAR],
                            )
                        }
                        updateCityState(city.id) {
                            it.copy(
                            isDownloading = false,
                            isDownloaded = true,
                            isSelected = true,
                        )
                        }
                    }
                }
            }
    }

    fun openSearch() {
        _isSearchBoxIsOpen.value = true
    }

    fun closeSearch() {
        _isSearchBoxIsOpen.value = false
    }
}//end of class
