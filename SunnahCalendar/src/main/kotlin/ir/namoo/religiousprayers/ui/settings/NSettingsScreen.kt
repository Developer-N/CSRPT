package ir.namoo.religiousprayers.ui.settings

import android.content.SharedPreferences
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.LiveHelp
import androidx.compose.material3.ElevatedButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.byagowi.persiancalendar.PREF_ASR_HANAFI_JURISTIC
import com.byagowi.persiancalendar.PREF_GEOCODED_CITYNAME
import com.byagowi.persiancalendar.PREF_LATITUDE
import com.byagowi.persiancalendar.PREF_LONGITUDE
import com.byagowi.persiancalendar.PREF_PRAY_TIME_METHOD
import com.byagowi.persiancalendar.R
import com.byagowi.persiancalendar.global.asrMethod
import com.byagowi.persiancalendar.global.calculationMethod
import com.byagowi.persiancalendar.global.numeral
import com.byagowi.persiancalendar.ui.settings.SettingsClickable
import com.byagowi.persiancalendar.ui.settings.SettingsSingleSelect
import com.byagowi.persiancalendar.ui.settings.SettingsSwitch
import com.byagowi.persiancalendar.utils.logException
import com.byagowi.persiancalendar.utils.preferences
import com.byagowi.persiancalendar.utils.title
import com.byagowi.persiancalendar.utils.update
import io.github.persiancalendar.praytimes.AsrMethod
import io.github.persiancalendar.praytimes.CalculationMethod
import ir.namoo.commons.PREF_SHOW_SYSTEM_RINGTONES
import ir.namoo.commons.PREF_SUMMER_TIME
import ir.namoo.commons.model.AthanDB
import ir.namoo.commons.model.AthanSetting
import ir.namoo.commons.model.AthanSettingsDB
import ir.namoo.commons.utils.getAthansDirectoryPath
import ir.namoo.religiousprayers.ui.settings.athan.AthanAlarmComponent
import ir.namoo.religiousprayers.ui.settings.athan.ClearAthansComponent
import ir.namoo.religiousprayers.ui.settings.location.ShowLocationDialog
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import java.io.File

@Composable
fun NLocationSetting(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val prefs = context.preferences
    var summary by remember { mutableStateOf(buildLocationSummary(prefs)) }

    Column(modifier = modifier) {
        SettingsClickable(
            title = stringResource(id = R.string.location),
            summary = summary,
            dialog = { onDismiss ->
                ShowLocationDialog(
                    closeDialog = {
                        onDismiss()
                        summary = buildLocationSummary(prefs)
                        update(context, true)
                    },
                )
            },
        )
    }
}

@Composable
fun NAthanSettings(
    navigateToAthanSettings: (Int) -> Unit,
    modifier: Modifier = Modifier,
    athanSettings: AthanSettingsDB = koinInject(),
    athanDB: AthanDB = koinInject(),
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val prefs = context.preferences
    val coroutineScope = rememberCoroutineScope()
    val doneMessage = stringResource(id = R.string.done)
    val allAthansSetting = remember(athanSettings) {
        athanSettings.athanSettingsDAO().getAllAthanSettings().toMutableStateList()
    }
    var showHelpDialog by rememberSaveable { mutableStateOf(false) }
    var isSummerTimeEnabled by remember {
        mutableStateOf(prefs.getBoolean(PREF_SUMMER_TIME, false))
    }
    var isSystemRingtonesShown by remember {
        mutableStateOf(prefs.getBoolean(PREF_SHOW_SYSTEM_RINGTONES, false))
    }

    Column(modifier = modifier) {
        ElevatedButton(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp, horizontal = 16.dp),
            onClick = { showHelpDialog = true },
        ) {
            Text(
                text = stringResource(id = R.string.help_fix_athan_problems),
                fontWeight = FontWeight.Bold,
                fontSize = MaterialTheme.typography.bodyLarge.fontSize,
            )
            Spacer(modifier = Modifier.padding(4.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Default.LiveHelp,
                contentDescription = stringResource(id = R.string.help_fix_athan_problems),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
        AnimatedVisibility(visible = showHelpDialog) {
            HelpFixAthanProblemDialog {
                showHelpDialog = false
            }
        }

        allAthansSetting.forEachIndexed { index, setting ->
            SettingsAthanSwitch(
                title = stringResource(id = athanTitleRes(setting.id)),
                isActive = setting.state,
                onBoxClick = { navigateToAthanSettings(setting.id) },
                onSwitchClick = {
                    val previousSetting = setting
                    val updatedSetting = setting.copy(state = !setting.state)
                    allAthansSetting[index] = updatedSetting
                    coroutineScope.launch {
                        runCatching {
                            athanSettings.athanSettingsDAO().update(updatedSetting)
                        }.onFailure {
                            allAthansSetting[index] = previousSetting
                            logException(it)
                        }
                    }
                },
            )
        }

        HorizontalDivider()
        SettingsSwitch(
            key = PREF_SUMMER_TIME,
            value = isSummerTimeEnabled,
            title = stringResource(id = R.string.summer_time),
            onBeforeToggle = {
                isSummerTimeEnabled = it
                isSummerTimeEnabled
            },
        )
        SettingsSingleSelect(
            key = PREF_PRAY_TIME_METHOD,
            entries = remember(resources) {
                CalculationMethod.entries
                    .filter { !it.isJafari }
                    .map { it.title(resources) }
                    .toImmutableList()
            },
            entryValues = remember { CalculationMethod.entries.map { it.name }.toImmutableList() },
            persistedValue = calculationMethod.name,
            dialogTitleResId = R.string.pray_methods_calculation,
            title = stringResource(R.string.pray_methods),
        )
        SettingsSwitch(
            key = PREF_ASR_HANAFI_JURISTIC,
            value = asrMethod == AsrMethod.Hanafi,
            title = stringResource(R.string.asr_hanafi_juristic),
        )
        HorizontalDivider()
        SettingsSwitch(
            key = PREF_SHOW_SYSTEM_RINGTONES,
            value = isSystemRingtonesShown,
            title = stringResource(R.string.show_system_ringtones),
            summary = stringResource(R.string.show_system_ringtones_msg),
            onBeforeToggle = {
                isSystemRingtonesShown = it
                isSystemRingtonesShown
            },
        )

        SectionLabel(text = stringResource(id = R.string.add_normal_athans))
        AthanAlarmComponent(type = 1)
        SectionLabel(text = stringResource(id = R.string.add_alarm))
        AthanAlarmComponent(type = 2)
        ClearAthansComponent(
            onClear = {
                coroutineScope.launch {
                    runCatching {
                        athanDB.athanDAO().clearDB()
                        File(getAthansDirectoryPath(context)).listFiles()?.forEach { it.delete() }
                        resetAthanSelections(athanSettings, allAthansSetting)
                    }.onSuccess {
                        Toast.makeText(context, doneMessage, Toast.LENGTH_SHORT).show()
                    }.onFailure(logException)
                }
            },
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        text = text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
    )
}

private fun buildLocationSummary(prefs: SharedPreferences): String = numeral.format(
    "${prefs.getString(PREF_GEOCODED_CITYNAME, "")}: ${prefs.getString(PREF_LONGITUDE, "0.0")}-${prefs.getString(PREF_LATITUDE, "0.0")}",
)

private fun athanTitleRes(id: Int): Int = when (id) {
    1 -> R.string.fajr
    2 -> R.string.sunrise
    3 -> R.string.dhuhr
    4 -> R.string.asr
    5 -> R.string.maghrib
    else -> R.string.isha
}

private fun resetAthanSelections(
    athanSettings: AthanSettingsDB,
    localState: MutableList<AthanSetting>,
) {
    val settings = athanSettings.athanSettingsDAO().getAllAthanSettings()
    settings.forEachIndexed { index, item ->
        val resetSetting = item.copy(athanURI = "", alertURI = "")
        athanSettings.athanSettingsDAO().update(resetSetting)
        if (index in localState.indices) {
            localState[index] = localState[index].copy(athanURI = "", alertURI = "")
        }
    }
}
