package com.byagowi.persiancalendar.ui.calendar.times

import android.content.Context
import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import com.byagowi.persiancalendar.EXPANDED_TIME_STATE_KEY
import com.byagowi.persiancalendar.PREF_ATHAN_ALARM
import com.byagowi.persiancalendar.PREF_NOTIFICATION_ATHAN
import com.byagowi.persiancalendar.R
import com.byagowi.persiancalendar.SHARED_CONTENT_KEY_MOON
import com.byagowi.persiancalendar.entities.Calendar
import com.byagowi.persiancalendar.entities.Clock
import com.byagowi.persiancalendar.entities.Jdn
import com.byagowi.persiancalendar.entities.PrayTime
import com.byagowi.persiancalendar.global.cityName
import com.byagowi.persiancalendar.global.coordinates
import com.byagowi.persiancalendar.global.language
import com.byagowi.persiancalendar.global.mainCalendar
import com.byagowi.persiancalendar.global.spacedColon
import com.byagowi.persiancalendar.ui.calendar.TabEditButton
import com.byagowi.persiancalendar.ui.common.MoonView
import com.byagowi.persiancalendar.ui.theme.appSunViewColors
import com.byagowi.persiancalendar.ui.theme.resolveAndroidCustomTypeface
import com.byagowi.persiancalendar.ui.utils.appBoundsTransform
import com.byagowi.persiancalendar.utils.calculatePrayTimes
import com.byagowi.persiancalendar.utils.dayTitleSummary
import com.byagowi.persiancalendar.utils.formatDate
import com.byagowi.persiancalendar.utils.preferences
import com.byagowi.persiancalendar.utils.startAthan
import io.github.persiancalendar.praytimes.Coordinates
import io.github.persiancalendar.praytimes.PrayTimes
import ir.namoo.commons.APP_LINK
import ir.namoo.religiousprayers.praytimeprovider.PrayTimeProvider
import ir.namoo.religiousprayers.praytimeprovider.prayTimesFrom
import ir.namoo.religiousprayers.ui.calendar.NTimes
import ir.namoo.religiousprayers.ui.settings.location.ShowLocationDialog
import org.koin.compose.koinInject

@Composable
fun SharedTransitionScope.TimesTab(
    selectedDay: Jdn,
    navigateToSettingsLocationTab: () -> Unit,
    navigateToSettingsLocationTabSetAthanAlarm: () -> Unit,
    navigateToAstronomy: (Jdn) -> Unit,
    coordinates: Coordinates,
    now: Long,
    today: Jdn,
    navigateToAthanSetting: (Int) -> Unit,
    navigateToDownload: () -> Unit,
    navigateToEditTimes: () -> Unit,
    modifier: Modifier = Modifier,
    prayTimeProvider: PrayTimeProvider = koinInject(),
) {
    val context = LocalContext.current
    var showLocationDialog by remember { mutableStateOf(false) }
    var isExpanded by remember {
        mutableStateOf(context.preferences.getBoolean(EXPANDED_TIME_STATE_KEY, false))
    }
    LaunchedEffect(isExpanded) {
        context.preferences.edit { putBoolean(EXPANDED_TIME_STATE_KEY, isExpanded) }
    }

    var prayTimes = coordinates.calculatePrayTimes(selectedDay.toGregorianCalendar())
    prayTimes = prayTimeProvider.replace(prayTimes, jdn = selectedDay)
    Box(modifier) {
        Column(
            Modifier
                .fillMaxWidth()
                .clickable(
                    onClickLabel = stringResource(R.string.more),
                    onClick = { isExpanded = !isExpanded },
                )
                .padding(vertical = 12.dp),
        ) {
            val isToday = selectedDay == today
            AstronomicalOverview(
                selectedDay = selectedDay,
                prayTimes = prayTimes,
                now = now,
                isToday = isToday,
                navigateToAstronomy = navigateToAstronomy,
            )
            Spacer(Modifier.height(4.dp))
//            Times(isExpanded, prayTimes, now, isToday)

            NTimes(
                prayTimes = prayTimes,
                navigateToAthanSetting = navigateToAthanSetting,
                navigateToDownload = navigateToDownload,
                isToday = selectedDay == today,
            )

            Spacer(Modifier.height(4.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .align(Alignment.CenterHorizontally),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (cityName != null) Text(
                    modifier = Modifier
                        .clip(shape = MaterialTheme.shapes.extraLarge)
                        .combinedClickable(
                            onClick = { showLocationDialog = true },
                            onLongClick = {
                                //val alarms = listOf("BFAJR", "AFAJR", "BDHUHR", "ADHUHR", "BASR", "AASR", "BMAGHRIB", "AMAGHRIB", "BISHA", "AISHA")
                                val alarms = PrayTime.athans
                                startAthan(context, alarms.random().name, null)
                            },
                        )
                        .padding(horizontal = 4.dp),
                    text = "$cityName ( ${
                        when (prayTimesFrom) {
                            0 -> stringResource(R.string.calculated_time)
                            1 -> stringResource(R.string.exact_time)
                            2 -> stringResource(R.string.edited_time)
                            else -> stringResource(R.string.calculated_asr)
                        }
                    })",
                    fontWeight = FontWeight.SemiBold,
                    color = when (prayTimesFrom) {
                        2 -> MaterialTheme.colorScheme.secondary
                        0 -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.primary
                    },
                )

                IconButton(onClick = navigateToEditTimes) {
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = stringResource(id = R.string.edit_times),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                IconButton(
                    onClick = {
                        shareOwghat(
                            selectedDay,
                            context,
                            prayTimeProvider,
                        )
                    },
                ) {
                    Icon(
                        imageVector = Icons.Default.Share,
                        contentDescription = stringResource(id = R.string.share),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
//        if (showEnableAthanForPersianUsers()) EncourageActionLayout(
//            header = "مایلید برنامه اذان پخش کند؟",
//            discardAction = { context.preferences.edit { putString(PREF_ATHAN_ALARM, "") } },
//            acceptAction = navigateToSettingsLocationTabSetAthanAlarm,
//        )
        }

        TabEditButton(
            action = navigateToSettingsLocationTab,
            title = stringResource(R.string.settings),
            visible = isExpanded,
        )
    }
    AnimatedVisibility(visible = showLocationDialog) {
        ShowLocationDialog(closeDialog = { showLocationDialog = false })
    }
}

@Composable
private fun showEnableAthanForPersianUsers(): Boolean {
    // As the message is only translated in Persian
    if (!language.isPersianOrDari) return false
    val context = LocalContext.current
    return PREF_ATHAN_ALARM !in context.preferences && PREF_NOTIFICATION_ATHAN !in context.preferences
}

@Composable
private fun SharedTransitionScope.AstronomicalOverview(
    selectedDay: Jdn,
    prayTimes: PrayTimes,
    now: Long,
    isToday: Boolean,
    modifier: Modifier = Modifier,
    navigateToAstronomy: (Jdn) -> Unit,
) {
    Crossfade(
        targetState = isToday,
        modifier = modifier
            .fillMaxWidth()
            .height(100.dp),
    ) { state ->
        val sunViewColors = appSunViewColors()
        val typeface = resolveAndroidCustomTypeface()
        if (state) SunView(
            prayTimes = prayTimes,
            sunViewColors = sunViewColors,
            now = now,
            typeface = typeface,
        ) else Box(Modifier.fillMaxSize()) {
            MoonView(
                jdn = selectedDay,
                modifier = Modifier
                    .size(70.dp)
                    .align(Alignment.Center)
                    .semantics { this.hideFromAccessibility() }
                    .sharedBounds(
                        sharedContentState = rememberSharedContentState(
                            key = SHARED_CONTENT_KEY_MOON,
                        ),
                        animatedVisibilityScope = LocalNavAnimatedContentScope.current,
                        boundsTransform = appBoundsTransform,
                    )
                    .clickable(
                        indication = ripple(bounded = false),
                        interactionSource = null,
                    ) { navigateToAstronomy(selectedDay) },
            )
        }
    }
}

private fun shareOwghat(selectedDay: Jdn, context: Context, prayTimeProvider: PrayTimeProvider) {
    var prayTimes = coordinates?.calculatePrayTimes(selectedDay.toGregorianCalendar()) ?: return
    prayTimes = prayTimeProvider.replace(prayTimes, selectedDay)
    val cityName = cityName
    val dayLength = Clock(prayTimes.maghrib - prayTimes.fajr)
    val text =
        "\uD83D\uDD4C ${context.getString(R.string.owghat)} $cityName  \uD83D\uDD4C \r\n" + "\uD83D\uDDD3 ${
            dayTitleSummary(selectedDay, selectedDay on mainCalendar)
        } \r\n\uD83D\uDDD3 ${
            formatDate(selectedDay on Calendar.ISLAMIC)
        }" + "\r\n" + "${context.getString(R.string.fajr)} : ${
            Clock(prayTimes.fajr).toFormattedString()
        }\r\n" + "${context.getString(R.string.sunrise)} : ${
            Clock(prayTimes.sunrise).toFormattedString()
        }\r\n" + "${context.getString(R.string.dhuhr)} : ${
            Clock(prayTimes.dhuhr).toFormattedString()
        }\r\n" + "${context.getString(R.string.asr)} : ${
            Clock(prayTimes.asr).toFormattedString()
        }\r\n" + "${context.getString(R.string.maghrib)} : ${
            Clock(prayTimes.maghrib).toFormattedString()
        }\r\n" + "${context.getString(R.string.isha)} : ${
            Clock(prayTimes.isha).toFormattedString()
        }\r\n" + "${
            context.getString(R.string.length_of_day) + spacedColon + dayLength.asRemainingTime(
                context.resources, short = false,
            )
        } \r\n\r\n" + APP_LINK

    val intent = Intent(Intent.ACTION_SEND)
    intent.type = "text/plain"
    intent.putExtra(Intent.EXTRA_TEXT, text)
    context.startActivity(Intent.createChooser(intent, context.getString(R.string.share)))
}//end of shareOwghat
