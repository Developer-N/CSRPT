package ir.namoo.religiousprayers.ui.edit

import android.content.Context
import androidx.core.content.edit
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.byagowi.persiancalendar.entities.Clock
import com.byagowi.persiancalendar.entities.Jdn
import com.byagowi.persiancalendar.global.coordinates
import com.byagowi.persiancalendar.utils.calculatePrayTimes
import com.byagowi.persiancalendar.utils.preferences
import com.byagowi.persiancalendar.utils.toCivilDate
import io.github.persiancalendar.calendar.CivilDate
import io.github.persiancalendar.calendar.PersianDate
import ir.namoo.commons.DEFAULT_SUMMER_TIME
import ir.namoo.commons.PREF_ENABLE_EDIT
import ir.namoo.commons.PREF_SUMMER_TIME
import ir.namoo.commons.repository.PrayTimeRepository
import ir.namoo.commons.utils.fixSummerTimes
import ir.namoo.commons.utils.fixTime
import ir.namoo.commons.utils.getDayMonthForDayOfYear
import ir.namoo.commons.utils.getDayNum
import ir.namoo.religiousprayers.praytimeprovider.EditedPrayTimesEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class EditPrayTimeViewModel(private val prayTimeRepository: PrayTimeRepository) : ViewModel() {
    private companion object {
        const val DAYS_IN_YEAR = 366
        const val SUMMER_TIME_START_DAY = 2
        const val SUMMER_TIME_END_DAY = 185
    }

    private val _isLoading = MutableStateFlow(false)
    val isLoading = _isLoading.asStateFlow()

    private val _isEnabled = MutableStateFlow(false)
    val isEnabled = _isEnabled.asStateFlow()

    private val _progress = MutableStateFlow(0f)
    val progress = _progress.asStateFlow()

    private val _originalTimes = MutableStateFlow(listOf<EditedPrayTimesEntity>())
    val originalTimes = _originalTimes.asStateFlow()

    private val _editedTimes = MutableStateFlow(listOf<EditTimesState>())
    val editedTimes = _editedTimes.asStateFlow()

    private val _month = MutableStateFlow(1)
    val month = _month.asStateFlow()

    private val _day = MutableStateFlow(1)
    val day = _day.asStateFlow()

    private val _dayNumber = MutableStateFlow(1)
    val dayNumber = _dayNumber.asStateFlow()

    private var hasLoaded = false

    fun loadData(context: Context) {
        viewModelScope.launch {
            if (hasLoaded || _isLoading.value) return@launch
            _isLoading.value = true
            _isEnabled.value = context.preferences.getBoolean(PREF_ENABLE_EDIT, false)
            val original = withContext(Dispatchers.IO) {
                prayTimeRepository.getAllEditedTimes()
            }
            _originalTimes.value = original
            _editedTimes.value = original.map(EditedPrayTimesEntity::toEditTimeState)
            hasLoaded = true
            _isLoading.value = false
        }
    }

    fun updateMonth(month: Int) {
        _month.value = month
        updateDayNumber()
    }

    fun updateDay(day: Int) {
        _day.value = day
        updateDayNumber()
    }

    private fun updateDayNumber() {
        _dayNumber.value = getDayNum(month.value, day.value)
    }

    fun updateFajr(fajr: String) {
        updateEditedTime(dayNumber.value) { it.copy(fajr = fajr) }
    }

    fun updateSunrise(sunrise: String) {
        updateEditedTime(dayNumber.value) { it.copy(sunrise = sunrise) }
    }

    fun updateDhuhr(dhuhr: String) {
        updateEditedTime(dayNumber.value) { it.copy(dhuhr = dhuhr) }
    }

    fun updateAsr(asr: String) {
        updateEditedTime(dayNumber.value) { it.copy(asr = asr) }
    }

    fun updateMaghrib(maghrib: String) {
        updateEditedTime(dayNumber.value) { it.copy(maghrib = maghrib) }
    }

    fun updateIsha(isha: String) {
        updateEditedTime(dayNumber.value) { it.copy(isha = isha) }
    }

    fun updateIsEnabled(context: Context) {
        viewModelScope.launch {
            val enabled = !isEnabled.value
            _isEnabled.value = enabled
            context.preferences.edit { putBoolean(PREF_ENABLE_EDIT, enabled) }

            if (!enabled || originalTimes.value.isNotEmpty()) return@launch

            _isLoading.value = true
            _progress.value = 0f
            val newEditTimes = calculateAllTimes(context)
            if (newEditTimes.isEmpty()) {
                _isLoading.value = false
                _progress.value = 0f
                return@launch
            }

            withContext(Dispatchers.IO) {
                prayTimeRepository.insertEdit(newEditTimes)
            }
            _originalTimes.value = newEditTimes
            _editedTimes.value = newEditTimes.map(EditedPrayTimesEntity::toEditTimeState)
            _isLoading.value = false
            _progress.value = 0f
        }
    }

    private suspend fun calculateAllTimes(context: Context): List<EditedPrayTimesEntity> {
        val useSummerTime = context.preferences.getBoolean(PREF_SUMMER_TIME, DEFAULT_SUMMER_TIME)
        val currentYear = PersianDate(Jdn.today().toGregorianCalendar().toCivilDate()).year

        return withContext(Dispatchers.Default) {
            buildList {
                for (dayOfYear in 1..DAYS_IN_YEAR) {
                    val (month, day) = getDayMonthForDayOfYear(dayOfYear)
                        .split("/")
                        .map(String::toInt)
                    val persianDate = PersianDate(currentYear, month, day)
                    val date = CivilDate(persianDate.toJdn())
                    var prayTimes = coordinates?.calculatePrayTimes(Jdn(date).toGregorianCalendar())
                    if (!useSummerTime && dayOfYear in SUMMER_TIME_START_DAY..SUMMER_TIME_END_DAY) {
                        prayTimes = fixSummerTimes(prayTimes, true)
                    }

                    prayTimes?.let {
                        add(
                            EditedPrayTimesEntity(
                                dayOfYear,
                                dayOfYear,
                                Clock(it.fajr).toFormattedString(),
                                Clock(it.sunrise).toFormattedString(),
                                Clock(it.dhuhr).toFormattedString(),
                                Clock(it.asr).toFormattedString(),
                                Clock(it.maghrib).toFormattedString(),
                                Clock(it.isha).toFormattedString(),
                            ),
                        )
                    }
                    _progress.value = dayOfYear.toFloat() / DAYS_IN_YEAR
                }
            }
        }
    }

    fun saveToDB() {
        viewModelScope.launch {
            _isLoading.value = true
            val times = editedTimes.value.map(EditTimesState::toEditedPrayTimeEntity).toMutableList()
            withContext(Dispatchers.IO) {
                prayTimeRepository.updateEditedTimes(times)
            }
            _originalTimes.value = withContext(Dispatchers.IO) {
                prayTimeRepository.getAllEditedTimes()
            }
            _editedTimes.value = _originalTimes.value.map(EditedPrayTimesEntity::toEditTimeState)
            _isLoading.value = false
        }
    }

    fun clearDB(context: Context) {
        viewModelScope.launch {
            _isLoading.value = true
            withContext(Dispatchers.IO) {
                prayTimeRepository.clearEditTimes()
            }
            context.preferences.edit {
                putBoolean(PREF_ENABLE_EDIT, false)
            }
            _isEnabled.value = false
            _editedTimes.value = emptyList()
            _originalTimes.value = emptyList()
            _month.value = 1
            _day.value = 1
            updateDayNumber()
            _progress.value = 0f
            _isLoading.value = false
        }
    }

    fun groupEdit(
        athan: Int,
        fromMonth: Int,
        toMonth: Int,
        fromDay: Int,
        toDay: Int,
        minute: Int,
        isForward: Boolean
    ) {
        viewModelScope.launch {
            _isLoading.value = true
            val minuteDelta = if (isForward) minute else -minute
            val startDay = minOf(getDayNum(fromMonth, fromDay), getDayNum(toMonth, toDay))
            val endDay = maxOf(getDayNum(fromMonth, fromDay), getDayNum(toMonth, toDay))

            _editedTimes.value = editedTimes.value.map { time ->
                if (time.dayNumber !in startDay..endDay) return@map time
                when (athan) {
                    0 -> time.copy(fajr = fixTime(time.fajr, minuteDelta))
                    1 -> time.copy(sunrise = fixTime(time.sunrise, minuteDelta))
                    2 -> time.copy(dhuhr = fixTime(time.dhuhr, minuteDelta))
                    3 -> time.copy(asr = fixTime(time.asr, minuteDelta))
                    4 -> time.copy(maghrib = fixTime(time.maghrib, minuteDelta))
                    5 -> time.copy(isha = fixTime(time.isha, minuteDelta))
                    else -> time
                }
            }
            _isLoading.value = false
        }
    }

    private fun updateEditedTime(
        targetDayNumber: Int,
        transform: (EditTimesState) -> EditTimesState,
    ) {
        _editedTimes.value = editedTimes.value.map { time ->
            if (time.dayNumber == targetDayNumber) transform(time) else time
        }
    }
}
