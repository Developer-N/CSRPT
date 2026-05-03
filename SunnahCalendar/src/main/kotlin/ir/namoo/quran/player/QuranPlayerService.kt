package ir.namoo.quran.player

import android.app.PendingIntent
import android.content.Intent
import android.widget.Toast
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.byagowi.persiancalendar.R
import com.byagowi.persiancalendar.utils.applyAppLanguage
import ir.namoo.commons.utils.appPrefsLite
import ir.namoo.quran.QuranActivity
import ir.namoo.quran.qari.QariRepository
import ir.namoo.quran.sura.data.QuranRepository
import ir.namoo.quran.utils.DEFAULT_PLAY_NEXT_SURA
import ir.namoo.quran.utils.EXTRA_AYA
import ir.namoo.quran.utils.EXTRA_SURA
import ir.namoo.quran.utils.PREF_PLAY_NEXT_SURA
import ir.namoo.quran.utils.getAyaFileName
import ir.namoo.quran.utils.playerSpeed
import ir.namoo.quran.utils.quranVolume
import ir.namoo.quran.utils.translateVolume
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject

@UnstableApi
class QuranPlayerService : MediaSessionService(), MediaSession.Callback, Player.Listener {
    private var session: MediaSession? = null
    private var currentSura = -1
    private var currentAya = -1

    private val qariRepository: QariRepository by inject()
    private val quranRepository: QuranRepository by inject()

    private val serviceScope = CoroutineScope(Dispatchers.Main)
    private lateinit var player: Player

    override fun onCreate() {
        applyAppLanguage(this)
        super.onCreate()
        player = ExoPlayer.Builder(this).setAudioAttributes(AudioAttributes.DEFAULT, true)
            .setHandleAudioBecomingNoisy(true).setWakeMode(C.WAKE_MODE_LOCAL).build()

        player.addListener(this)

        session = MediaSession.Builder(this, player).setId("QuranPlayer").build()
        serviceScope.launch {
            playerSpeed.collect { speed ->
                session?.player?.setPlaybackSpeed(speed)
            }
        }
        serviceScope.launch {
            quranVolume.collect { newVolume ->
                val currentItem = session?.player?.currentMediaItem
                val isTranslate = currentItem?.mediaMetadata?.artist?.startsWith("تفسیر") == true
                if (!isTranslate) {
                    session?.player?.volume = newVolume
                }
            }
        }

        serviceScope.launch {
            translateVolume.collect { newVolume ->
                val currentItem = session?.player?.currentMediaItem
                val isTranslate = currentItem?.mediaMetadata?.artist?.startsWith("تفسیر") == true
                if (isTranslate) {
                    session?.player?.volume = newVolume
                }
            }
        }
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        super.onMediaItemTransition(mediaItem, reason)
        mediaItem?.let {
            val isTranslate = it.mediaMetadata.artist?.startsWith("تفسیر") == true
            player.volume = if (isTranslate) {
                translateVolume.value
            } else {
                quranVolume.value
            }
            it.toQuranPlaybackLocationOrNull()?.let { location ->
                currentSura = location.sura
                currentAya = location.aya
            }
            session?.setSessionActivity(
                PendingIntent.getActivity(
                    this,
                    0,
                    Intent(this, QuranActivity::class.java).apply {
                        putExtra(EXTRA_SURA, currentSura)
                        putExtra(EXTRA_AYA, currentAya)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    },
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
        }
    }


    override fun onPlaybackStateChanged(playbackState: Int) {
        super.onPlaybackStateChanged(playbackState)
        if (playbackState != Player.STATE_ENDED) return
        if (!appPrefsLite.getBoolean(PREF_PLAY_NEXT_SURA, DEFAULT_PLAY_NEXT_SURA)) {
            session?.player?.stop()
            return
        }

        val sura = if (currentSura == 114) 1 else currentSura + 1
        if (!isQuranDownloaded(this, sura)) {
            session?.player?.stop()
            Toast.makeText(this, R.string.audio_files_error, Toast.LENGTH_SHORT).show()
            return
        }
        if (!isTranslateDownloaded(this, sura)) {
            session?.player?.stop()
            Toast.makeText(this, R.string.audio_translate_files_error, Toast.LENGTH_SHORT).show()
            return
        }

        serviceScope.launch {
            val folders = resolveQuranAudioFolders(this@QuranPlayerService, getAyaFileName(sura, 1))
            session?.player?.clearMediaItems()
            session?.player?.addMediaItems(
                getPlayList(
                    this@QuranPlayerService,
                    sura,
                    1,
                    folders.quranFolder,
                    folders.translateFolder,
                    qariRepository.getQariList(),
                    quranRepository.getChapter(sura)
                )
            )
            session?.player?.prepare()
            session?.player?.play()
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onDestroy() {
        session?.run {
            player.stop()
            player.release()
            release()
            session = null
        }
        super.onDestroy()
    }
}
