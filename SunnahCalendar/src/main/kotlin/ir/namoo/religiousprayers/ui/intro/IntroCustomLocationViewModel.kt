package ir.namoo.religiousprayers.ui.intro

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
import com.byagowi.persiancalendar.PREF_SELECTED_LOCATION
import com.byagowi.persiancalendar.global.language
import com.byagowi.persiancalendar.utils.friendlyName
import com.byagowi.persiancalendar.utils.logException
import com.byagowi.persiancalendar.utils.preferences
import ir.namoo.commons.PREF_FIRST_START
import ir.namoo.commons.locationtracker.LocationResult
import ir.namoo.commons.locationtracker.LocationTracker
import ir.namoo.commons.model.CityModel
import ir.namoo.commons.model.ProvinceModel
import ir.namoo.commons.repository.DataState
import ir.namoo.commons.repository.PrayTimeRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

data class IntroCustomLocationUiState(
    val isLoading: Boolean = false,
    val message: String = "",
    val city: String = "",
    val latitude: String = "",
    val longitude: String = "",
    val provinceList: List<ProvinceModel> = emptyList(),
    val selectedProvince: ProvinceModel? = null,
    val cityList: List<CityModel> = emptyList(),
    val selectedCity: CityModel? = null,
)

class IntroCustomLocationViewModel(
    private val locationTracker: LocationTracker,
    private val prayTimeRepository: PrayTimeRepository
) : ViewModel() {

    private val _location = MutableStateFlow<Location?>(null)
    val location = _location.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading = _isLoading.asStateFlow()

    private val _message = MutableStateFlow("")
    val message = _message.asStateFlow()

    private val _city = MutableStateFlow("")
    val city = _city.asStateFlow()

    private val _latitude = MutableStateFlow("")
    val latitude = _latitude.asStateFlow()

    private val _longitude = MutableStateFlow("")
    val longitude = _longitude.asStateFlow()

    private val _provinceList = MutableStateFlow(emptyList<ProvinceModel>())

    private val _selectedProvince = MutableStateFlow<ProvinceModel?>(null)

    private val _cityList = MutableStateFlow(emptyList<CityModel>())
    private val cityList = _selectedProvince.combine(_cityList) { province, cities ->
        if (province == null) emptyList()
        else
            cities.filter { it.provinceId == province.id }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), _cityList.value)

    private val _selectedCity = MutableStateFlow<CityModel?>(null)

    private val _uiState = MutableStateFlow(IntroCustomLocationUiState())
    val uiState = _uiState.asStateFlow()

    private var hasLoaded = false
    private var loadJob: Job? = null
    private var locationJob: Job? = null

    fun loadData() {
        if (hasLoaded || loadJob?.isActive == true) return
        loadJob = viewModelScope.launch {
            _isLoading.value = true
            _message.value = ""

            val localProvinceList = withContext(Dispatchers.IO) {
                prayTimeRepository.getLocalProvinceList().sortedBy { it.name }
            }
            val localCityList = withContext(Dispatchers.IO) {
                prayTimeRepository.getLocalCityList().sortedBy { it.name }
            }

            if (localProvinceList.isNotEmpty() && localCityList.isNotEmpty()) {
                applyLocationLists(localProvinceList, localCityList)
                hasLoaded = true
                _isLoading.value = false
                publishUiState()
                return@launch
            }

            when (val state = prayTimeRepository.getAndUpdateCities().first { it !is DataState.Loading }) {
                is DataState.Error -> {
                    _message.value = state.message
                    _isLoading.value = false
                    publishUiState()
                }

                is DataState.Success -> {
                    val provinces = withContext(Dispatchers.IO) {
                        prayTimeRepository.getLocalProvinceList().sortedBy { it.name }
                    }
                    applyLocationLists(provinces, state.data.sortedBy { it.name })
                    hasLoaded = true
                    _isLoading.value = false
                    publishUiState()
                }

                DataState.Loading -> Unit
            }
        }
    }

    fun getCurrentLocation(context: Context) {
        if (locationJob?.isActive == true) return
        locationJob = viewModelScope.launch {
            _message.value = ""
            _isLoading.value = true
            publishUiState()
            when (val result = locationTracker.getCurrentLocation().first { it !is LocationResult.Loading }) {
                is LocationResult.Error -> {
                    _message.value = result.message
                    _isLoading.value = false
                    publishUiState()
                }

                is LocationResult.Success -> {
                    val location = result.location
                    _location.value = location
                    runCatching {
                        _latitude.value = location.latitude.toString()
                        _longitude.value = location.longitude.toString()
                        _city.value = resolveCityName(context, location)
                        _message.value = ""
                    }.onFailure(logException)
                    _isLoading.value = false
                    publishUiState()
                }

                LocationResult.Loading -> Unit
            }
        }
    }

    fun saveAndContinue(context: Context, startMainActivity: () -> Unit) {
        viewModelScope.launch {
            context.preferences.edit {
                putString(PREF_GEOCODED_CITYNAME, city.value)
                putString(PREF_LATITUDE, latitude.value)
                putString(PREF_LONGITUDE, longitude.value)
                putString(PREF_SELECTED_LOCATION, "")
                putBoolean(PREF_FIRST_START, false)
            }
            startMainActivity()
        }
    }

    fun updateCity(name: String) {
        _city.value = name
        publishUiState()
    }


    fun updateSelectedProvince(provinceModel: ProvinceModel?) {
        _selectedProvince.value = provinceModel
        _selectedCity.value = provinceModel
            ?.let { province -> _cityList.value.filter { it.provinceId == province.id }.minByOrNull { it.name } }
        _selectedCity.value?.let(::applySelectedCity)
        publishUiState()
    }

    fun updateSelectedCity(cityModel: CityModel?) {
        _selectedCity.value = cityModel
        cityModel?.let(::applySelectedCity)
        publishUiState()
    }

    private fun applyLocationLists(
        provinces: List<ProvinceModel>,
        cities: List<CityModel>,
    ) {
        _provinceList.value = provinces
        _cityList.value = cities

        val fallbackProvince = provinces.firstOrNull()
        val selectedProvince = _selectedProvince.value?.let { current ->
            provinces.firstOrNull { it.id == current.id }
        } ?: fallbackProvince

        _selectedProvince.value = selectedProvince

        val filteredCities = selectedProvince
            ?.let { province -> cities.filter { it.provinceId == province.id } }
            .orEmpty()

        val selectedCity = _selectedCity.value?.let { current ->
            filteredCities.firstOrNull { it.id == current.id }
        } ?: filteredCities.minByOrNull { it.name }

        _selectedCity.value = selectedCity
        selectedCity?.let(::applySelectedCity)
        publishUiState()
    }

    private fun applySelectedCity(cityModel: CityModel) {
        _city.value = cityModel.name
        _latitude.value = cityModel.latitude.toString()
        _longitude.value = cityModel.longitude.toString()
    }

    private suspend fun resolveCityName(context: Context, location: Location): String {
        val geocoder = Geocoder(context, language.asSystemLocale())
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            suspendCancellableCoroutine { continuation ->
                geocoder.getFromLocation(location.latitude, location.longitude, 1) { addresses ->
                    if (continuation.isActive) {
                        continuation.resume(addresses.firstOrNull()?.friendlyName.orEmpty())
                    }
                }
            }
        } else {
            @Suppress("DEPRECATION")
            geocoder.getFromLocation(location.latitude, location.longitude, 1)
                ?.firstOrNull()
                ?.friendlyName
                .orEmpty()
        }
    }

    private fun publishUiState() {
        _uiState.value = IntroCustomLocationUiState(
            isLoading = _isLoading.value,
            message = _message.value,
            city = _city.value,
            latitude = _latitude.value,
            longitude = _longitude.value,
            provinceList = _provinceList.value,
            selectedProvince = _selectedProvince.value,
            cityList = cityList.value,
            selectedCity = _selectedCity.value,
        )
    }
}
