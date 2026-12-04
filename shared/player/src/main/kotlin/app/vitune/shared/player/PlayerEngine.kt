package app.vitune.shared.player

import app.vitune.shared.core.model.AudioStream
import app.vitune.shared.core.model.Song
import kotlinx.coroutines.flow.StateFlow

data class PlaybackState(
    val status: Status = Status.STOPPED,
    val song: Song? = null,
    val positionMs: Long = 0,
    val durationMs: Long? = null,
    val error: String? = null
) {
    enum class Status {
        STOPPED,
        LOADING,
        PLAYING,
        PAUSED,
        ERROR
    }

    val isPlaying: Boolean get() = status == Status.PLAYING
    val isPaused: Boolean get() = status == Status.PAUSED
    val isLoading: Boolean get() = status == Status.LOADING
}

interface PlayerEngine {
    val state: StateFlow<PlaybackState>

    suspend fun play(stream: AudioStream, song: Song)
    fun pause()
    fun resume()
    fun stop()
    fun seekTo(positionMs: Long)
    fun setVolume(volume: Double)
    fun release()
}
