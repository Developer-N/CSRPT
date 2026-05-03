package ir.namoo.religiousprayers.ui.intro

import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.lifecycle.lifecycleScope
import com.byagowi.persiancalendar.LAST_CHOSEN_BUTTON_KEY
import com.byagowi.persiancalendar.PREF_APP_LANGUAGE
import com.byagowi.persiancalendar.PREF_ASR_HANAFI_JURISTIC
import com.byagowi.persiancalendar.PREF_GEOCODED_CITYNAME
import com.byagowi.persiancalendar.PREF_LATITUDE
import com.byagowi.persiancalendar.PREF_LONGITUDE
import com.byagowi.persiancalendar.PREF_PRAY_TIME_METHOD
import com.byagowi.persiancalendar.PREF_SHOW_WEEK_OF_YEAR_NUMBER
import com.byagowi.persiancalendar.PREF_WIDGET_IN_24
import com.byagowi.persiancalendar.R
import com.byagowi.persiancalendar.entities.Language
import com.byagowi.persiancalendar.ui.MainActivity
import com.byagowi.persiancalendar.ui.theme.AppTheme
import com.byagowi.persiancalendar.ui.utils.isLight
import com.byagowi.persiancalendar.utils.applyAppLanguage
import com.byagowi.persiancalendar.utils.preferences
import io.github.persiancalendar.praytimes.CalculationMethod
import ir.namoo.commons.DEFAULT_JUMMA_SILENT_MINUTE
import ir.namoo.commons.PREF_FIRST_START
import ir.namoo.commons.PREF_JUMMA_SILENT
import ir.namoo.commons.PREF_JUMMA_SILENT_MINUTE
import ir.namoo.commons.repository.PrayTimeRepository
import ir.namoo.commons.utils.appPrefsLite
import ir.namoo.commons.utils.getAthansDirectoryPath
import kotlinx.coroutines.launch
import org.koin.android.ext.android.get
import java.io.File

class IntroActivity : ComponentActivity() {
    private val prayTimeRepository: PrayTimeRepository = get()

    override fun onCreate(savedInstanceState: Bundle?) {
        // Just to make sure we have an initial transparent system bars
        // System bars are tweaked later with project's with real values
        applyEdgeToEdge(isBackgroundColorLight = false, isSurfaceColorLight = true)

        setTheme(R.style.BaseTheme)
        applyAppLanguage(this)
        super.onCreate(savedInstanceState)
        if (preferences.contains(PREF_JUMMA_SILENT)) {
            appPrefsLite.edit {
                putBoolean(PREF_JUMMA_SILENT, preferences.getBoolean(PREF_JUMMA_SILENT, false))
            }
        }
        if (preferences.contains(PREF_JUMMA_SILENT_MINUTE)) {
            appPrefsLite.edit {
                putInt(
                    PREF_JUMMA_SILENT_MINUTE,
                    preferences.getInt(PREF_JUMMA_SILENT_MINUTE, DEFAULT_JUMMA_SILENT_MINUTE),
                )
            }
        }
        lifecycleScope.launch {
            if (shouldShowIntro()) {
                initializeIntroDefaults()
                applyAppLanguage(this@IntroActivity)
                showIntroContent()
                ensureAthansDirectoryExists()
            } else {
                launchMainActivity()
            }
        }
    }//end of onCreate

    private suspend fun shouldShowIntro(): Boolean =
        preferences.getBoolean(PREF_FIRST_START, true) ||
                preferences.getString(PREF_GEOCODED_CITYNAME, "").isNullOrEmpty() ||
                preferences.getString(PREF_LATITUDE, "0.0") == "0.0" ||
                preferences.getString(PREF_LONGITUDE, "0.0") == "0.0" ||
                prayTimeRepository.getLocalCityList().isEmpty()

    private fun initializeIntroDefaults() {
        preferences.edit {
            putString(PREF_APP_LANGUAGE, Language.FA.code)
            putString(PREF_PRAY_TIME_METHOD, CalculationMethod.Karachi.name)
            putBoolean(PREF_ASR_HANAFI_JURISTIC, false)
            putBoolean(PREF_SHOW_WEEK_OF_YEAR_NUMBER, true)
            putBoolean(PREF_WIDGET_IN_24, true)
            putInt(LAST_CHOSEN_BUTTON_KEY, 2)
        }
    }

    private fun showIntroContent() {
        setContent {
            AppTheme {
                val isBackgroundColorLight = MaterialTheme.colorScheme.background.isLight
                val isSurfaceColorLight = MaterialTheme.colorScheme.surface.isLight
                LaunchedEffect(isBackgroundColorLight, isSurfaceColorLight) {
                    applyEdgeToEdge(isBackgroundColorLight, isSurfaceColorLight)
                }
                IntroHomeScreen(
                    startMainActivity = { launchMainActivity() },
                    modifier = Modifier.padding(0.dp),
                )
            }
        }
    }

    private fun ensureAthansDirectoryExists() {
        val athansDirectory = File(getAthansDirectoryPath(this))
        if (!athansDirectory.exists()) athansDirectory.mkdirs()
    }

    private fun launchMainActivity() {
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }

    private fun applyEdgeToEdge(isBackgroundColorLight: Boolean, isSurfaceColorLight: Boolean) {
        val statusBarStyle =
            if (isBackgroundColorLight) SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
            else SystemBarStyle.dark(Color.TRANSPARENT)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) enableEdgeToEdge(
            statusBarStyle,
            if (isSurfaceColorLight) SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
            else SystemBarStyle.dark(Color.TRANSPARENT),
        ) else enableEdgeToEdge(
            statusBarStyle,
            // Just don't tweak navigation bar in older Android versions, leave it to default
        )
    }
}//end of class IntroActivity
