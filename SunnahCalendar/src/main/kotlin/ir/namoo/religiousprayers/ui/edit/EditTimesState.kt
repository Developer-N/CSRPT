package ir.namoo.religiousprayers.ui.edit

import ir.namoo.religiousprayers.praytimeprovider.EditedPrayTimesEntity

data class EditTimesState(
    val dayNumber: Int = 1,
    val fajr: String = "",
    val sunrise: String = "",
    val dhuhr: String = "",
    val asr: String = "",
    val maghrib: String = "",
    val isha: String = "",
)

fun EditedPrayTimesEntity.toEditTimeState(): EditTimesState = EditTimesState(
    dayNumber = dayNumber,
    fajr = fajr,
    sunrise = sunrise,
    dhuhr = dhuhr,
    asr = asr,
    maghrib = maghrib,
    isha = isha,
)

fun EditTimesState.toEditedPrayTimeEntity(): EditedPrayTimesEntity =
    EditedPrayTimesEntity(dayNumber, dayNumber, fajr, sunrise, dhuhr, asr, maghrib, isha)
