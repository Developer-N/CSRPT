package ir.namoo.religiousprayers.ui.athan


import android.app.KeyguardManager
import android.content.ComponentName
import android.content.ContentResolver
import android.content.Intent
import android.graphics.Color
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.telephony.TelephonyManager
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.core.content.getSystemService
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.byagowi.persiancalendar.KEY_EXTRA_PRAYER
import com.byagowi.persiancalendar.R
import com.byagowi.persiancalendar.entities.Clock
import com.byagowi.persiancalendar.entities.Jdn
import com.byagowi.persiancalendar.entities.PrayTime
import com.byagowi.persiancalendar.global.cityName
import com.byagowi.persiancalendar.global.coordinates
import com.byagowi.persiancalendar.ui.athan.AthanActivity.Companion.CANCEL_ATHAN_NOTIFICATION
import com.byagowi.persiancalendar.ui.athan.PreventPhoneCallIntervention
import com.byagowi.persiancalendar.ui.theme.AppTheme
import com.byagowi.persiancalendar.ui.utils.isLight
import com.byagowi.persiancalendar.utils.applyAppLanguage
import com.byagowi.persiancalendar.utils.calculatePrayTimes
import com.byagowi.persiancalendar.utils.logException
import com.byagowi.persiancalendar.utils.update
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import io.github.persiancalendar.praytimes.PrayTimes
import ir.namoo.commons.model.AthanSetting
import ir.namoo.commons.model.AthanSettingsDB
import ir.namoo.commons.utils.getAthanUri
import ir.namoo.commons.utils.getDefaultDOAUri
import ir.namoo.commons.utils.turnScreenOnAndKeyguardOff
import ir.namoo.religiousprayers.praytimeprovider.PrayTimeProvider
import org.koin.android.ext.android.get
import java.util.concurrent.TimeUnit
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val STOP_CHECK_INTERVAL_SECONDS = 5
private const val INITIAL_STOP_DELAY_SECONDS = 10
private const val MAX_PLAYBACK_SECONDS = 360
private const val SHORT_PLAYBACK_SECONDS = 30
private const val LOCK_SCREEN_GRACE_SECONDS = 2L
private const val MAX_BFAJR_RETRIES = 5
private const val MIN_ASCENDING_VOLUME = 1
private const val BEFORE_FAJR_KEY = "BFAJR"

class NAthanActivity : ComponentActivity() {
    private val prayTimeProvider: PrayTimeProvider = get()
    private val athanSettingsDB: AthanSettingsDB = get()
    private lateinit var setting: AthanSetting
    private val handler = Handler(Looper.getMainLooper())
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var alreadyStopped = false
    private var spentSeconds = 0
    private var originalVolume = -1
    private var targetAlarmVolume = MIN_ASCENDING_VOLUME
    private var currentVolumeSteps = MIN_ASCENDING_VOLUME
    private val preventPhoneCallIntervention = PreventPhoneCallIntervention(::stop)
    private var playDua = false
    private var prayTimeKey = ""
    private var bFajrCount = 0
    private var startTimestamp = 0L
    private val stopTask = object : Runnable {
        override fun run() {
            runCatching {
                val activeController = controller ?: run {
                    handler.postDelayed(this, STOP_CHECK_INTERVAL_SECONDS.seconds.inWholeMilliseconds)
                    return@runCatching
                }
                spentSeconds += STOP_CHECK_INTERVAL_SECONDS
                if (!activeController.isPlaying || spentSeconds > MAX_PLAYBACK_SECONDS ||
                    (stopAtHalfMinute && spentSeconds > SHORT_PLAYBACK_SECONDS)
                ) {
                    if (prayTimeKey == BEFORE_FAJR_KEY && bFajrCount < MAX_BFAJR_RETRIES && !activeController.isPlaying) {
                        activeController.play()
                        bFajrCount++
                        handler.postDelayed(this, STOP_CHECK_INTERVAL_SECONDS.seconds.inWholeMilliseconds)
                    } else finish()
                } else handler.postDelayed(this, STOP_CHECK_INTERVAL_SECONDS.seconds.inWholeMilliseconds)
            }.onFailure(logException).onFailure { finish() }
        }
    }
    private var stopAtHalfMinute = false

    private val ascendVolume = object : Runnable {
        override fun run() {
            val audioManager = getSystemService<AudioManager>() ?: return
            if (currentVolumeSteps >= targetAlarmVolume) return
            currentVolumeSteps = (currentVolumeSteps + 1).coerceAtMost(targetAlarmVolume)
            audioManager.setStreamVolume(AudioManager.STREAM_ALARM, currentVolumeSteps, 0)
            if (currentVolumeSteps < targetAlarmVolume) {
                handler.postDelayed(this, TimeUnit.SECONDS.toMillis(6))
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        applyEdgeToEdge(isBackgroundColorLight = false, isSurfaceColorLight = true)
        applyAppLanguage(this)
        super.onCreate(savedInstanceState)

        if (hasActiveCall()) {
            finish()
            return
        }

        turnScreenOnAndKeyguardOff()

        if (handleCancelAction()) return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.attributes.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }

        prayTimeKey = intent.getStringExtra(KEY_EXTRA_PRAYER).orEmpty()
        setting = findSetting(prayTimeKey) ?: run {
            finish()
            return
        }
        playDua = shouldPlayDua(prayTimeKey, setting)

        val prayTimes = loadPrayTimes() ?: run {
            finish()
            return
        }
        val title = getStringForKey(prayTimeKey)
        val subtitle = buildSubtitle(prayTimes)
        val goMute = configureAlarmVolume()

        if (!goMute) startPlayback(title, subtitle)

        setContent {
            AppTheme {
                val isBackgroundColorLight = MaterialTheme.colorScheme.background.isLight
                val isSurfaceColorLight = MaterialTheme.colorScheme.surface.isLight
                LaunchedEffect(isBackgroundColorLight, isSurfaceColorLight) {
                    applyEdgeToEdge(isBackgroundColorLight, isSurfaceColorLight)
                }
                BackHandler { stop() }

                NAthanActivityContent(
                    title = title,
                    subtitle = subtitle,
                    background = setting.backgroundUri,
                    stop = ::stop
                )
            }
        }

        startTimestamp = System.currentTimeMillis()
        handler.postDelayed(stopTask, INITIAL_STOP_DELAY_SECONDS.seconds.inWholeMilliseconds)

        if (setting.isAscending) handler.post(ascendVolume)
        preventPhoneCallIntervention.startListener(this)
    }

    override fun onPause() {
        super.onPause()
        if (isLockedAndPassed2Second()) stop()
    }

    override fun onDestroy() {
        update(this, true)
        preventPhoneCallIntervention.stopListener()
        handler.removeCallbacks(stopTask)
        handler.removeCallbacks(ascendVolume)
        restoreAlarmVolume()
        releaseController()
        super.onDestroy()
    }

    private fun handleCancelAction(): Boolean {
        if (intent?.action != CANCEL_ATHAN_NOTIFICATION) return false
        runCatching {
            stopService(Intent(this, NAthanNotification::class.java))
        }.onFailure(logException)
        finish()
        return true
    }

    @Suppress("DEPRECATION")
    private fun hasActiveCall(): Boolean = runCatching {
        getSystemService<TelephonyManager>()?.callState?.let {
            it != TelephonyManager.CALL_STATE_IDLE
        } ?: false
    }.onFailure(logException).getOrDefault(false)

    private fun findSetting(prayerKey: String): AthanSetting? =
        athanSettingsDB.athanSettingsDAO().getAllAthanSettings().find { prayerKey.contains(it.athanKey) }

    private fun shouldPlayDua(prayerKey: String, setting: AthanSetting): Boolean =
        setting.playDoa && !prayerKey.startsWith("B") &&
            !(prayerKey.startsWith("A") && prayerKey != PrayTime.ASR.name)

    private fun loadPrayTimes(): PrayTimes? = coordinates?.calculatePrayTimes()?.let {
        prayTimeProvider.replace(it, Jdn.today())
    }

    private fun buildSubtitle(prayTimes: PrayTimes): String {
        val time = when (prayTimeKey) {
            PrayTime.FAJR.name -> Clock(prayTimes.fajr).toFormattedString()
            PrayTime.SUNRISE.name -> Clock(prayTimes.sunrise).toFormattedString()
            PrayTime.DHUHR.name -> Clock(prayTimes.dhuhr).toFormattedString()
            PrayTime.ASR.name -> Clock(prayTimes.asr).toFormattedString()
            PrayTime.MAGHRIB.name -> Clock(prayTimes.maghrib).toFormattedString()
            PrayTime.ISHA.name -> Clock(prayTimes.isha).toFormattedString()
            else -> ""
        }
        return listOf(getString(R.string.in_city_time, cityName ?: "-"), time)
            .filter { it.isNotBlank() }
            .joinToString(" ")
    }

    private fun configureAlarmVolume(): Boolean {
        val audioManager = getSystemService<AudioManager>() ?: return false
        originalVolume = audioManager.getStreamVolume(AudioManager.STREAM_ALARM)
        targetAlarmVolume = setting.athanVolume.coerceIn(
            0,
            audioManager.getStreamMaxVolume(AudioManager.STREAM_ALARM),
        )
        currentVolumeSteps = if (setting.isAscending) {
            MIN_ASCENDING_VOLUME.coerceAtMost(targetAlarmVolume)
        } else targetAlarmVolume
        audioManager.setStreamVolume(AudioManager.STREAM_ALARM, currentVolumeSteps, 0)
        return originalVolume == 1 && PrayTime.fromName(prayTimeKey)?.isBypassDnd != true &&
            audioManager.ringerMode != AudioManager.RINGER_MODE_NORMAL
    }

    private fun startPlayback(title: String, subtitle: String) {
        runCatching {
            val athanUri = getAthanUri(setting, prayTimeKey, this)
            stopAtHalfMinute = isShortPlayback(athanUri)

            val future = MediaController.Builder(
                this,
                SessionToken(this, ComponentName(this, AthanPlayerService::class.java)),
            ).buildAsync()
            controllerFuture = future
            future.addListener(
                {
                    runCatching {
                        val mediaController = future.get()
                        controller = mediaController
                        mediaController.clearMediaItems()
                        mediaController.addMediaItem(createMediaItem(title, subtitle, athanUri))
                        if (playDua) {
                            mediaController.addMediaItem(
                                createMediaItem(title, subtitle, getDefaultDOAUri(this)),
                            )
                        }
                        mediaController.addListener(object : Player.Listener {
                            override fun onPlaybackStateChanged(playbackState: Int) {
                                super.onPlaybackStateChanged(playbackState)
                                if (playbackState == Player.STATE_ENDED) stop()
                            }
                        })
                        mediaController.prepare()
                        mediaController.play()
                    }.onFailure(logException).onFailure { finish() }
                },
                MoreExecutors.directExecutor(),
            )
        }.onFailure(logException)
    }

    private fun createMediaItem(title: String, subtitle: String, uri: android.net.Uri): MediaItem =
        MediaItem.Builder().setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtworkUri(appArtworkUri())
                .setArtist(subtitle)
                .build()
        ).setUri(uri).build()

    private fun appArtworkUri() = "%s://%s/%s/%s".format(
        ContentResolver.SCHEME_ANDROID_RESOURCE,
        resources.getResourcePackageName(R.drawable.adhan_background),
        resources.getResourceTypeName(R.drawable.adhan_background),
        resources.getResourceEntryName(R.drawable.adhan_background),
    ).toUri()

    private fun isShortPlayback(uri: android.net.Uri): Boolean {
        var player: MediaPlayer? = null
        return runCatching {
            player = MediaPlayer.create(this, uri)
            (player?.duration?.milliseconds ?: Duration.INFINITE) < SHORT_PLAYBACK_SECONDS.seconds
        }.onFailure(logException).getOrDefault(false).also {
            runCatching { player?.release() }.onFailure(logException)
        }
    }

    private fun restoreAlarmVolume() {
        if (originalVolume == -1) return
        getSystemService<AudioManager>()?.setStreamVolume(AudioManager.STREAM_ALARM, originalVolume, 0)
    }

    private fun releaseController() {
        controller?.let { mediaController ->
            runCatching {
                mediaController.stop()
                mediaController.clearMediaItems()
                mediaController.release()
            }.onFailure(logException)
        }
        controller = null
        controllerFuture?.let {
            runCatching { MediaController.releaseFuture(it) }.onFailure(logException)
        }
        controllerFuture = null
    }

    private fun isLockedAndPassed2Second(): Boolean {
        val keyguardManager = getSystemService<KeyguardManager>() ?: return true
        val diffInSecond = TimeUnit.MILLISECONDS.toSeconds(System.currentTimeMillis() - startTimestamp)
        return if (!keyguardManager.isKeyguardLocked) true
        else diffInSecond > LOCK_SCREEN_GRACE_SECONDS
    }

    private fun stop() {
        if (alreadyStopped) return
        alreadyStopped = true
        preventPhoneCallIntervention.stopListener()
        handler.removeCallbacks(stopTask)
        if (::setting.isInitialized && setting.isAscending) handler.removeCallbacks(ascendVolume)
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
}
