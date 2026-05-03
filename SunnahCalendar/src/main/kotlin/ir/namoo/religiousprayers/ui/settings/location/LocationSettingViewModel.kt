package ir.namoo.religiousprayers.ui.settings.location

import android.content.Context
import android.location.Geocoder
import android.location.Location
import android.os.Build
import androidx.core.content.edit
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.byagowi.persiancalendar.PREF_GEOCODED_CITYNAME
import com.byagowi.persiancalendar.PREF_LATITUDE
import com.byagowi.persiancalendar.PREF_LONGITUDE
import com.byagowi.persiancalendar.global.language
import com.byagowi.persiancalendar.utils.friendlyName
import com.byagowi.persiancalendar.utils.logException
import com.byagowi.persiancalendar.utils.preferences
import ir.namoo.commons.locationtracker.LocationResult
import ir.namoo.commons.locationtracker.LocationTracker
import ir.namoo.commons.model.CityModel
import ir.namoo.commons.model.ProvinceModel
import ir.namoo.commons.repository.DataState
import ir.namoo.commons.repository.PrayTimeRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class LocationSettingViewModel(
    private val repository: PrayTimeRepository,
    private val locationTracker: LocationTracker
) : ViewModel() {
    private var loadJob: Job? = null
    private var locationJob: Job? = null

    private val _provinceList = MutableStateFlow(emptyList<ProvinceModel>())
    val provinceList = _provinceList.asStateFlow()

    private val _selectedProvince = MutableStateFlow<ProvinceModel?>(null)
    val selectedProvince = _selectedProvince.asStateFlow()

    private val _cityList = MutableStateFlow(emptyList<CityModel>())
    val cityList = selectedProvince.combine(_cityList) { province, cities ->
        if (province == null) emptyList()
        else cities.filter { it.provinceId == province.id }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), _cityList.value)

    private val _selectedCity = MutableStateFlow<CityModel?>(null)
    val selectedCity = _selectedCity.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading = _isLoading.asStateFlow()

    private val _cityName = MutableStateFlow("")
    val cityName = _cityName.asStateFlow()

    private val _latitude = MutableStateFlow("")
    val latitude = _latitude.asStateFlow()

    private val _longitude = MutableStateFlow("")
    val longitude = _longitude.asStateFlow()

    private val _location = MutableStateFlow<Location?>(null)
    val location = _location.asStateFlow()

    fun loadData(context: Context) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _isLoading.value = true
            _cityName.value = context.preferences.getString(PREF_GEOCODED_CITYNAME, "") ?: ""
            _latitude.value = context.preferences.getString(PREF_LATITUDE, "0.0") ?: "0.0"
            _longitude.value = context.preferences.getString(PREF_LONGITUDE, "0.0") ?: "0.0"
            _provinceList.value = repository.getLocalProvinceList()
            repository.getAndUpdateCities().collectLatest { status ->
                when (status) {
                    is DataState.Error -> {
                        applyCitySelection(repository.getLocalCityList())
                        _isLoading.value = false
                    }

                    DataState.Loading -> _isLoading.value = true
                    is DataState.Success -> {
                        applyCitySelection(status.data)
                        _isLoading.value = false
                    }
                }

            }
        }
    }

    private fun applyCitySelection(allCities: List<CityModel>) {
        val matchedCity = allCities.firstOrNull { it.name == cityName.value }
        _selectedProvince.value = provinceList.value.firstOrNull { it.id == matchedCity?.provinceId }
        _cityList.value = allCities
        _selectedCity.value = matchedCity
    }

    fun updateCityInfo(cityName: String, latitude: String, longitude: String) {
        _cityName.value = cityName
        _latitude.value = latitude
        _longitude.value = longitude
    }

    fun saveCityInfo(context: Context, onSaved: () -> Unit = {}) {
        runCatching {
            context.preferences.edit {
                putString(PREF_GEOCODED_CITYNAME, cityName.value)
                putString(PREF_LATITUDE, latitude.value)
                putString(PREF_LONGITUDE, longitude.value)
            }
            onSaved()
        }.onFailure(logException)
    }

    fun updateSelectedProvince(province: ProvinceModel?) {
        _selectedProvince.value = province
        val firstCityInProvince = province?.let { selected ->
            _cityList.value
                .filter { it.provinceId == selected.id }
                .minByOrNull { it.name }
        }
        updateSelectedCity(firstCityInProvince)
    }

    fun updateSelectedCity(city: CityModel?) {
        _selectedCity.value = city
        city?.let {
            updateCityInfo(it.name, it.latitude.toString(), it.longitude.toString())
        }
    }

    fun getCurrentLocation(context: Context) {
        locationJob?.cancel()
        locationJob = viewModelScope.launch {
            locationTracker.getCurrentLocation().collect {
                when (it) {
                    is LocationResult.Error -> {
                        _isLoading.value = false
                    }

                    LocationResult.Loading -> {
                        _isLoading.value = true
                    }

                    is LocationResult.Success -> {
                        _location.value = it.location
                        runCatching {
                            location.value?.let { l ->
                                _latitude.value = l.latitude.toString()
                                _longitude.value = l.longitude.toString()

                                val geocoder = Geocoder(context, language.asSystemLocale())

                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) geocoder.getFromLocation(
                                    l.latitude, l.longitude, 1
                                ) { address ->
                                    _cityName.value = address.first()?.friendlyName ?: ""
                                    _isLoading.value = false
                                }
                                else {
                                    @Suppress("DEPRECATION") val address =
                                        geocoder.getFromLocation(l.latitude, l.longitude, 1)
                                    _cityName.value = address?.first()?.friendlyName ?: ""
                                    _isLoading.value = false
                                }
                            }
                        }.onFailure(logException)
                    }
                }
            }
        }
    }

}//end of class LocationSettingViewModel
