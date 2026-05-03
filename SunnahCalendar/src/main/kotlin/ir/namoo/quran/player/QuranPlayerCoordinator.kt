package ir.namoo.quran.player

import android.content.ComponentName
import android.content.Context
import android.content.SharedPreferences
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import ir.namoo.quran.chapters.data.ChapterEntity
import ir.namoo.quran.qari.QariEntity
import ir.namoo.quran.qari.QariRepository
import ir.namoo.quran.utils.DEFAULT_PLAY_NEXT_SURA
import ir.namoo.quran.utils.PREF_PLAY_NEXT_SURA
import ir.namoo.quran.utils.getAyaFileName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class QuranPlayerCoordinator(
    private val scope: CoroutineScope,
    private val qariRepository: QariRepository,
    private val prefs: SharedPreferences,
    private val getChapter: (Int) -> ChapterEntity?,
    private val getSuraName: (Int) -> String,
    private val onPlaybackLocationChanged: suspend (QuranPlaybackLocation) -> Unit = {},
    private val onPlaybackEnded: suspend (Int) -> Unit = {},
) {
    private data class PendingPlayRequest(
        val context: Context,
        val sura: Int,
        val aya: Int,
    )

    private lateinit var mediaController: ListenableFuture<MediaController>
    private lateinit var controller: MediaController
    private lateinit var folderName: String
    private lateinit var translateFolderName: String
    private val qariList = mutableListOf<QariEntity>()

    private val _playerUiState = MutableStateFlow(QuranPlayerUiState())
    val playerUiState = _playerUiState.asStateFlow()

    private var playerTimerJob: Job? = null
    private var controllerListener: Player.Listener? = null
    private var isPlayerSetupStarted = false
    private var lastPlaybackLocation: QuranPlaybackLocation? = null
    private var pendingPlayRequest: PendingPlayRequest? = null

    @UnstableApi
    fun setupPlayer(context: Context, setLoading: (Boolean) -> Unit = {}) {
        if (::controller.isInitialized) {
            syncPlayerStateFromController()
            return
        }
        if (isPlayerSetupStarted) return
        isPlayerSetupStarted = true
        scope.launch {
            setLoading(true)
            runCatching {
                val sessionToken = SessionToken(
                    context,
                    ComponentName(context, QuranPlayerService::class.java),
                )
                mediaController = MediaController.Builder(context, sessionToken).buildAsync()
                mediaController.addListener(
                    {
                        runCatching {
                            controller = mediaController.get()
                            initController()
                            syncPlayerStateFromController()
                            pendingPlayRequest?.also { request ->
                                pendingPlayRequest = null
                                playInternal(request.context, request.sura, request.aya)
                            }
                            isPlayerSetupStarted = false
                        }.onFailure {
                            isPlayerSetupStarted = false
                        }
                    },
                    MoreExecutors.directExecutor(),
                )

                loadFolders(context, getAyaFileName(1, 1))
                qariList.clear()
                qariList.addAll(qariRepository.getQariList())
            }.onFailure {
                isPlayerSetupStarted = false
            }
            setLoading(false)
        }
    }

    @UnstableApi
    fun onPlay(context: Context, sura: Int, aya: Int) {
        scope.launch {
            val normalizedAya = aya.coerceAtLeast(1)
            if (!::controller.isInitialized) {
                pendingPlayRequest =
                    PendingPlayRequest(context.applicationContext, sura, normalizedAya)
                setupPlayer(context)
                return@launch
            }
            playInternal(context, sura, normalizedAya)
        }
    }

    fun pause() {
        if (!::controller.isInitialized) return
        controller.pause()
        stopTimer()
        updatePlayerUiState { copy(isPlaying = false) }
    }

    fun resume() {
        if (!::controller.isInitialized || controller.mediaItemCount == 0) return
        controller.play()
        startTimer()
        updatePlayerUiState { copy(isPlaying = true) }
    }

    fun stop() {
        if (!::controller.isInitialized) return
        controller.stop()
        if (controller.mediaItemCount > 0) controller.clearMediaItems()
        markPlayerStopped()
    }

    fun seekTo(position: Long) {
        if (!::controller.isInitialized) return
        controller.seekTo(position)
        updatePlayerUiState { copy(currentPosition = position) }
    }

    fun next() {
        if (!::controller.isInitialized) return
        controller.seekToNext()
    }

    fun previous() {
        if (!::controller.isInitialized) return
        controller.seekToPrevious()
    }

    fun currentQuranQari(): QariEntity? =
        if (::folderName.isInitialized) qariList.find { folderName.contains(it.folderName) } else null

    fun currentTranslateQari(): QariEntity? =
        if (::translateFolderName.isInitialized) qariList.find { translateFolderName.contains(it.folderName) } else null

    fun release() {
        stopTimer()
        controllerListener?.let {
            if (::controller.isInitialized) controller.removeListener(it)
        }
        controllerListener = null
        pendingPlayRequest = null
        isPlayerSetupStarted = false
        if (::mediaController.isInitialized) MediaController.releaseFuture(mediaController)
    }

    private fun loadFolders(context: Context, fileName: String) {
        val folders = resolveQuranAudioFolders(context, fileName)
        folderName = folders.quranFolder
        translateFolderName = folders.translateFolder
    }

    private fun playInternal(context: Context, sura: Int, aya: Int) {
        if (!::controller.isInitialized) return
        loadFolders(context, getAyaFileName(sura, aya))
        if (_playerUiState.value.playingAya == aya && _playerUiState.value.playingSura == sura) {
            stop()
            return
        }
        updatePlayerUiState {
            copy(
                playingAya = aya,
                playingSura = sura,
                playingSuraName = getSuraName(sura),
                isPlaying = true,
                isPlayerStopped = false,
            )
        }
        if (controller.isPlaying) controller.stop()
        if (controller.mediaItemCount > 0) controller.clearMediaItems()
        controller.addMediaItems(
            getPlayList(
                context,
                sura,
                aya,
                folderName,
                translateFolderName,
                qariList,
                getChapter(sura),
            ),
        )
        controller.prepare()
        controller.play()
        startTimer()
    }

    private fun startTimer() {
        if (!::controller.isInitialized) return
        playerTimerJob?.cancel()
        playerTimerJob = scope.launch {
            while (isActive && ::controller.isInitialized) {
                updatePlayerUiState {
                    copy(
                        currentPosition = controller.currentPosition,
                        duration = controller.duration.takeIf { it > 0 } ?: 0L,
                    )
                }
                delay(50)
            }
        }
    }

    private fun stopTimer() {
        playerTimerJob?.cancel()
        playerTimerJob = null
    }

    private fun syncPlayerStateFromController() {
        if (!::controller.isInitialized) return
        val currentMediaItem = controller.currentMediaItem
        val currentPosition = controller.currentPosition
        val duration = controller.duration.takeIf { it > 0 } ?: 0L
        val isPlaying = controller.isPlaying
        val isPlayerStopped = currentMediaItem == null || controller.mediaItemCount == 0
        val location = currentMediaItem.toQuranPlaybackLocationOrNull()
        if (location != null) {
            if (lastPlaybackLocation != location) {
                lastPlaybackLocation = location
                scope.launch {
                    onPlaybackLocationChanged(location)
                }
            }
        } else if (isPlayerStopped) {
            lastPlaybackLocation = null
        }

        updatePlayerUiState {
            copy(
                playingAya = location?.aya ?: if (isPlayerStopped) 0 else playingAya,
                playingSura = location?.sura ?: if (isPlayerStopped) 0 else playingSura,
                playingSuraName = location?.let { getSuraName(it.sura) }
                    ?: if (isPlayerStopped) "" else playingSuraName,
                isPlaying = isPlaying,
                isPlayerStopped = isPlayerStopped,
                currentMediaItem = currentMediaItem,
                currentPosition = currentPosition,
                duration = duration,
            )
        }
        if (isPlaying) startTimer() else stopTimer()
    }

    private fun markPlayerStopped() {
        stopTimer()
        lastPlaybackLocation = null
        updatePlayerUiState {
            copy(
                playingAya = 0,
                playingSura = 0,
                playingSuraName = "",
                isPlaying = false,
                isPlayerStopped = true,
                currentMediaItem = null,
                currentPosition = 0L,
                duration = 0L,
            )
        }
    }

    private inline fun updatePlayerUiState(transform: QuranPlayerUiState.() -> QuranPlayerUiState) {
        _playerUiState.update { current -> current.transform() }
    }

    private fun initController() {
        if (controllerListener != null) return
        controllerListener = object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                super.onMediaItemTransition(mediaItem, reason)
                syncPlayerStateFromController()
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                super.onIsPlayingChanged(isPlaying)
                syncPlayerStateFromController()
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                super.onPlaybackStateChanged(playbackState)
                scope.launch {
                    if (playbackState == Player.STATE_ENDED) {
                        val finishedSura = _playerUiState.value.playingSura
                        updatePlayerUiState { copy(playingAya = 0) }
                        if (prefs.getBoolean(PREF_PLAY_NEXT_SURA, DEFAULT_PLAY_NEXT_SURA)) {
                            onPlaybackEnded(finishedSura)
                        } else {
                            markPlayerStopped()
                        }
                    } else if (playbackState == Player.STATE_IDLE && controller.mediaItemCount == 0) {
                        markPlayerStopped()
                    } else {
                        syncPlayerStateFromController()
                    }
                }
            }

            override fun onEvents(player: Player, events: Player.Events) {
                super.onEvents(player, events)
                updatePlayerUiState { copy(duration = player.duration.takeIf { it > 0 } ?: 0L) }
            }
        }
        controllerListener?.let(controller::addListener)
    }
}

