package ir.namoo.quran.player

import androidx.media3.common.MediaItem

data class QuranPlayerUiState(
    val playingAya: Int = 0,
    val playingSura: Int = 0,
    val playingSuraName: String = "",
    val isPlaying: Boolean = false,
    val isPlayerStopped: Boolean = true,
    val currentMediaItem: MediaItem? = null,
    val currentPosition: Long = 0L,
    val duration: Long = 0L,
)

