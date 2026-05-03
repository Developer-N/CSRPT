package ir.namoo.religiousprayers.ui.athan

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.telephony.TelephonyManager
import android.view.View
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import androidx.core.content.getSystemService
import com.byagowi.persiancalendar.BuildConfig
import com.byagowi.persiancalendar.KEY_EXTRA_PRAYER
import com.byagowi.persiancalendar.R
import com.byagowi.persiancalendar.entities.Clock
import com.byagowi.persiancalendar.entities.Jdn
import com.byagowi.persiancalendar.entities.PrayTime
import com.byagowi.persiancalendar.entities.PrayTime.Companion.get
import com.byagowi.persiancalendar.global.cityName
import com.byagowi.persiancalendar.global.coordinates
import com.byagowi.persiancalendar.global.spacedComma
import com.byagowi.persiancalendar.ui.athan.PreventPhoneCallIntervention
import com.byagowi.persiancalendar.utils.applyAppLanguage
import com.byagowi.persiancalendar.utils.calculatePrayTimes
import com.byagowi.persiancalendar.utils.logException
import com.byagowi.persiancalendar.utils.setDirection
import com.byagowi.persiancalendar.utils.update
import ir.namoo.commons.model.AthanSetting
import ir.namoo.commons.model.AthanSettingsDB
import ir.namoo.commons.utils.getAthanUri
import ir.namoo.commons.utils.getDefaultDOAUri
import ir.namoo.religiousprayers.praytimeprovider.PrayTimeProvider
import io.github.persiancalendar.praytimes.PrayTimes
import org.koin.android.ext.android.get
import java.util.concurrent.TimeUnit
import kotlin.random.Random
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val ACTION_STOP = "ir.namoo.religiousprayers.ACTION_STOP"
private const val STOP_CHECK_INTERVAL_SECONDS = 5
private const val INITIAL_STOP_DELAY_SECONDS = 10
private const val MAX_PLAYBACK_SECONDS = 360
private const val SHORT_PLAYBACK_SECONDS = 30
private const val MAX_BFAJR_RETRIES = 5
private const val MIN_ASCENDING_VOLUME = 1
private const val BEFORE_FAJR_KEY = "BFAJR"

class NAthanNotification : Service() {
    private val prayTimeProvider: PrayTimeProvider = get()
    private val athanSettingsDB: AthanSettingsDB = get()
    private val notificationId = if (BuildConfig.DEVELOPMENT) Random.nextInt(2000, 4000) else 3000
    private var notificationManager: NotificationManager? = null
    private var setting: AthanSetting? = null
    private val handler = Handler(Looper.getMainLooper())
    private var ringtone: Ringtone? = null
    private var alreadyStopped = false
    private var spentSeconds = 0
    private var originalVolume = -1
    private var shouldPlayDua = false
    private var hasPlayedDua = false
    private var doaPlayer: MediaPlayer? = null
    private var stopAtHalfMinute = false
    private var prayerKey = ""
    private var targetAlarmVolume = MIN_ASCENDING_VOLUME
    private var currentVolumeSteps = MIN_ASCENDING_VOLUME
    private val preventPhoneCallIntervention = PreventPhoneCallIntervention(::stopSelf)
    private var bFajrCount = 0
    private val stopTask = object : Runnable {
        override fun run() = runCatching {
            spentSeconds += STOP_CHECK_INTERVAL_SECONDS
            val currentRingtone = ringtone
            val ringtoneStopped = currentRingtone == null || currentRingtone.isPlaying == false
            if (ringtoneStopped || spentSeconds > MAX_PLAYBACK_SECONDS ||
                (stopAtHalfMinute && spentSeconds > SHORT_PLAYBACK_SECONDS)
            ) {
                if (prayerKey == BEFORE_FAJR_KEY && bFajrCount < MAX_BFAJR_RETRIES && currentRingtone?.isPlaying == false) {
                    currentRingtone.play()
                    bFajrCount++
                    handler.postDelayed(this, STOP_CHECK_INTERVAL_SECONDS.seconds.inWholeMilliseconds)
                } else if (shouldPlayDua && !hasPlayedDua) playDoa()
                else stopSelf()
            } else {
                handler.postDelayed(this, STOP_CHECK_INTERVAL_SECONDS.seconds.inWholeMilliseconds)
            }
        }.onFailure(logException).let {}
    }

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

    override fun onBind(intent: Intent): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        intent ?: return START_NOT_STICKY
        applyAppLanguage(this)

        if (intent.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }

        if (hasActiveCall()) {
            stopSelf()
            return START_NOT_STICKY
        }

        resetForNewStart()

        prayerKey = intent.getStringExtra(KEY_EXTRA_PRAYER).orEmpty()
        val currentSetting = findSetting(prayerKey) ?: run {
            stopSelf()
            return START_NOT_STICKY
        }
        setting = currentSetting
        shouldPlayDua = shouldPlayDuaFor(prayerKey, currentSetting)
        notificationManager = getSystemService()

        val soundUri = getAthanUri(currentSetting, prayerKey, applicationContext)
        grantNotificationSoundPermission(soundUri)
        val notificationChannelId = ensureNotificationChannel()

        val prayTimes = loadPrayTimes() ?: run {
            stopSelf()
            return START_NOT_STICKY
        }
        val title = buildTitle()
        val subtitle = buildSubtitle(prayTimes)
        showNotification(notificationChannelId, title, subtitle, currentSetting.playType)

        preventPhoneCallIntervention.startListener(this)
        if (currentSetting.playType == 1) startAthanPlayback(currentSetting)

        return START_STICKY
    }

    override fun onDestroy() {
        notificationManager?.cancel(notificationId)
        if (alreadyStopped) {
            super.onDestroy()
            return
        }
        alreadyStopped = true
        preventPhoneCallIntervention.stopListener()
        handler.removeCallbacks(stopTask)
        handler.removeCallbacks(ascendVolume)
        restoreAlarmVolume()
        stopRingtone()
        releaseDoaPlayer()
        update(this, true)
        super.onDestroy()
    }

    private fun playDoa() {
        if (!shouldPlayDua || hasPlayedDua) {
            stopSelf()
            return
        }
        hasPlayedDua = true
        releaseDoaPlayer()
        doaPlayer = MediaPlayer().apply {
            setOnCompletionListener { stopSelf() }
            setOnErrorListener { _, _, _ ->
                stopSelf()
                true
            }
            runCatching {
                setDataSource(this@NAthanNotification, getDefaultDOAUri(this@NAthanNotification))
                setAudioAttributes(
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
                )
                prepare()
                start()
            }.onFailure(logException).onFailure { stopSelf() }
        }
    }

    private fun resetForNewStart() {
        alreadyStopped = false
        spentSeconds = 0
        bFajrCount = 0
        shouldPlayDua = false
        hasPlayedDua = false
        stopAtHalfMinute = false
        targetAlarmVolume = MIN_ASCENDING_VOLUME
        currentVolumeSteps = MIN_ASCENDING_VOLUME
        handler.removeCallbacks(stopTask)
        handler.removeCallbacks(ascendVolume)
        preventPhoneCallIntervention.stopListener()
        stopRingtone()
        releaseDoaPlayer()
        restoreAlarmVolume()
    }

    @Suppress("DEPRECATION")
    private fun hasActiveCall(): Boolean = runCatching {
        getSystemService<TelephonyManager>()?.callState?.let {
            it != TelephonyManager.CALL_STATE_IDLE
        } ?: false
    }.onFailure(logException).getOrDefault(false)

    private fun findSetting(prayerKey: String): AthanSetting? =
        athanSettingsDB.athanSettingsDAO().getAllAthanSettings().find { prayerKey.contains(it.athanKey) }

    private fun shouldPlayDuaFor(prayerKey: String, setting: AthanSetting): Boolean =
        setting.playDoa && !prayerKey.startsWith("B") &&
            !(prayerKey.startsWith("A") && prayerKey != PrayTime.ASR.name)

    private fun grantNotificationSoundPermission(soundUri: Uri) {
        runCatching {
            grantUriPermission(
                "com.android.systemui",
                soundUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }.onFailure(logException)
    }

    private fun ensureNotificationChannel(): String {
        val notificationChannelId = notificationId.toString()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val notificationChannel = NotificationChannel(
                notificationChannelId,
                getString(R.string.athan),
                NotificationManager.IMPORTANCE_HIGH,
            ).also {
                it.description = getString(R.string.athan)
                it.enableLights(true)
                it.lightColor = Color.GREEN
                it.vibrationPattern = LongArray(2) { 500 }
                it.enableVibration(true)
                it.setBypassDnd(prayerKey == PrayTime.FAJR.name || prayerKey == BEFORE_FAJR_KEY)
            }
            notificationManager?.createNotificationChannel(notificationChannel)
        }
        return notificationChannelId
    }

    private fun loadPrayTimes(): PrayTimes? = coordinates?.calculatePrayTimes()?.let {
        prayTimeProvider.replace(it, Jdn.today())
    }

    private fun buildTitle(): String {
        val prayTimeName = getStringForKey(prayerKey).ifBlank { "-" }
        return cityName?.let { "$prayTimeName$spacedComma${getString(R.string.in_city_time, it)}" }
            ?: prayTimeName
    }

    private fun buildSubtitle(prayTimes: PrayTimes): String = upcomingTimesFor(prayerKey).joinToString(" - ") {
        "${getString(it.stringRes)}: ${Clock(prayTimes[it].value).toFormattedString()}"
    }

    private fun upcomingTimesFor(prayerKey: String): List<PrayTime> = when (prayerKey) {
        PrayTime.FAJR.name -> listOf(PrayTime.SUNRISE, PrayTime.DHUHR)
        PrayTime.DHUHR.name -> listOf(PrayTime.ASR, PrayTime.MAGHRIB)
        PrayTime.ASR.name -> listOf(PrayTime.MAGHRIB, PrayTime.ISHA)
        PrayTime.MAGHRIB.name -> listOf(PrayTime.ISHA)
        else -> emptyList()
    }

    private fun showNotification(
        notificationChannelId: String,
        title: String,
        subtitle: String,
        playType: Int,
    ) {
        val stopIntent = Intent(this, NAthanNotification::class.java).apply {
            action = ACTION_STOP
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            0,
            stopIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val notificationBuilder = NotificationCompat.Builder(this, notificationChannelId)
            .setOngoing(true)
            .setAutoCancel(true)
            .setWhen(System.currentTimeMillis())
            .setSilent(playType != 2)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(R.drawable.ic_stop, getString(R.string.close), stopPendingIntent)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            val contentView = RemoteViews(applicationContext.packageName, R.layout.custom_notification)
            contentView.setDirection(R.id.custom_notification_root, resources)
            contentView.setTextViewText(R.id.title, title)
            if (subtitle.isEmpty()) {
                contentView.setViewVisibility(R.id.body, View.GONE)
            } else {
                contentView.setTextViewText(R.id.body, subtitle)
            }
            notificationBuilder.setCustomContentView(contentView)
                .setStyle(NotificationCompat.DecoratedCustomViewStyle())
        }

        notificationManager?.notify(notificationId, notificationBuilder.build())
    }

    private fun startAthanPlayback(currentSetting: AthanSetting) {
        val audioManager = getSystemService<AudioManager>()
        val goMute = audioManager?.let { manager ->
            originalVolume = manager.getStreamVolume(AudioManager.STREAM_ALARM)
            targetAlarmVolume = currentSetting.athanVolume.coerceIn(
                0,
                manager.getStreamMaxVolume(AudioManager.STREAM_ALARM),
            )
            currentVolumeSteps = if (currentSetting.isAscending) {
                MIN_ASCENDING_VOLUME.coerceAtMost(targetAlarmVolume)
            } else targetAlarmVolume
            manager.setStreamVolume(AudioManager.STREAM_ALARM, currentVolumeSteps, 0)
            originalVolume == 1 && prayerKey != PrayTime.FAJR.name &&
                manager.ringerMode != AudioManager.RINGER_MODE_NORMAL
        } ?: false

        if (!goMute) {
            runCatching {
                val athanUri = getAthanUri(currentSetting, prayerKey, this)
                stopAtHalfMinute = isShortPlayback(athanUri)
                ringtone = RingtoneManager.getRingtone(this, athanUri)?.also {
                    it.audioAttributes = AudioAttributes.Builder()
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .build()
                    it.play()
                }
            }.onFailure(logException)
        }

        handler.postDelayed(stopTask, INITIAL_STOP_DELAY_SECONDS.seconds.inWholeMilliseconds)
        if (currentSetting.isAscending) handler.post(ascendVolume)
    }

    private fun isShortPlayback(uri: Uri): Boolean {
        var player: MediaPlayer? = null
        return runCatching {
            player = MediaPlayer.create(this, uri)
            (player?.duration?.milliseconds ?: Duration.INFINITE) < SHORT_PLAYBACK_SECONDS.seconds
        }.onFailure(logException).getOrDefault(false).also {
            runCatching { player?.release() }.onFailure(logException)
        }
    }

    private fun stopRingtone() {
        runCatching { ringtone?.stop() }.onFailure(logException)
        ringtone = null
    }

    private fun releaseDoaPlayer() {
        runCatching {
            doaPlayer?.stop()
        }.onFailure(logException)
        runCatching {
            doaPlayer?.release()
        }.onFailure(logException)
        doaPlayer = null
    }

    private fun restoreAlarmVolume() {
        if (originalVolume == -1) return
        getSystemService<AudioManager>()?.setStreamVolume(AudioManager.STREAM_ALARM, originalVolume, 0)
        originalVolume = -1
    }

}//end of class NAthanNotification
