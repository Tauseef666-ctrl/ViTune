package app.vitune.desktop.mpris

import app.vitune.shared.core.model.Song
import app.vitune.shared.player.PlaybackState
import app.vitune.shared.player.PlayerEngine
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import org.freedesktop.dbus.DBusPath
import org.freedesktop.dbus.connections.impl.DBusConnection
import org.freedesktop.dbus.connections.impl.DBusConnectionBuilder
import org.freedesktop.dbus.interfaces.Properties
import org.freedesktop.dbus.types.Variant

/**
 * Exposes the desktop player through MPRIS2 so desktop shells (GNOME, KDE,
 * Cinnamon, ...) can show it in their media widget and on the lock screen.
 *
 * The service is intentionally best-effort: on Windows, in a headless session,
 * or when no D-Bus session bus is available it simply stays disabled.
 */
class MprisService(
    private val player: PlayerEngine
) : AutoCloseable {
    @Volatile
    var controls: MprisControls = MprisControls()

    @Volatile
    var volume: Double = 1.0
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var connection: DBusConnection? = null
    private var stateJob: Job? = null
    private var started = false

    // Exporting the object can fail for many reasons (no session bus, an
    // existing owner, restricted sandbox); MPRIS is optional and must never
    // take the app down with it.
    @Suppress("TooGenericExceptionCaught")
    fun start(): CompletableDeferred<Boolean> {
        val result = CompletableDeferred<Boolean>()

        if (!isLinux) {
            result.complete(false)
            return result
        }

        synchronized(this) {
            if (started) {
                result.complete(connection != null)
                return result
            }
            started = true
        }

        scope.launch {
            try {
                val newConnection = DBusConnectionBuilder.forSessionBus().build()
                newConnection.requestBusName(BUS_NAME)

                val exported = MprisObject(player, this@MprisService)
                newConnection.exportObject(OBJECT_PATH, exported)

                connection = newConnection
                stateJob = scope.launch { observeState() }
                result.complete(true)
            } catch (exception: Exception) {
                System.err.println("MPRIS unavailable: ${exception.message}")
                runCatching { connection?.close() }
                connection = null
                result.complete(false)
            }
        }

        return result
    }

    fun setVolume(volume: Double) {
        this.volume = volume.coerceIn(0.0, 1.0)
        player.setVolume(this.volume)
        emitProperty("Volume", this.volume)
    }

    fun emitSeeked(positionMs: Long) {
        val connection = connection ?: return
        runCatching {
            connection.sendMessage(
                MediaPlayer2Player.Seeked(OBJECT_PATH, positionMs.coerceAtLeast(0) * 1_000)
            )
        }
    }

    override fun close() {
        stateJob?.cancel()
        stateJob = null
        runCatching { connection?.close() }
        connection = null
        scope.cancel()
    }

    private suspend fun observeState() {
        var lastStatus: String? = null
        var lastSongId: String? = null
        var lastCanPlay: Boolean? = null
        var lastCanPause: Boolean? = null
        var lastCanSeek: Boolean? = null
        var lastCanGoNext: Boolean? = null
        var lastCanGoPrevious: Boolean? = null

        player.state.collect { state ->
            val status = statusOf(state)
            if (status != lastStatus) {
                emitProperty("PlaybackStatus", status)
                lastStatus = status
            }

            if (state.song?.id != lastSongId) {
                emitProperty("Metadata", metadataOf(state))
                lastSongId = state.song?.id
            }

            val canPlay = state.song != null
            if (canPlay != lastCanPlay) {
                emitProperty("CanPlay", canPlay)
                lastCanPlay = canPlay
            }

            val canPause = state.status == PlaybackState.Status.PLAYING ||
                state.status == PlaybackState.Status.PAUSED ||
                state.status == PlaybackState.Status.LOADING
            if (canPause != lastCanPause) {
                emitProperty("CanPause", canPause)
                lastCanPause = canPause
            }

            val canSeek = (state.durationMs ?: 0) > 0 && state.song != null
            if (canSeek != lastCanSeek) {
                emitProperty("CanSeek", canSeek)
                lastCanSeek = canSeek
            }

            if (controls.canNext != lastCanGoNext) {
                emitProperty("CanGoNext", controls.canNext)
                lastCanGoNext = controls.canNext
            }

            if (controls.canPrevious != lastCanGoPrevious) {
                emitProperty("CanGoPrevious", controls.canPrevious)
                lastCanGoPrevious = controls.canPrevious
            }
        }
    }

    private fun emitProperty(name: String, value: Any) {
        val connection = connection ?: return
        val variant = if (name == "Metadata") {
            Variant(value, "a{sv}")
        } else {
            Variant(value)
        }
        runCatching {
            connection.sendMessage(
                Properties.PropertiesChanged(
                    OBJECT_PATH,
                    PLAYER_INTERFACE,
                    mapOf(name to variant),
                    emptyList()
                )
            )
        }
    }

    private fun metadataOf(state: PlaybackState): Map<String, Variant<*>> {
        val song = state.song ?: return emptyMap()
        val durationMs = state.durationMs ?: song.durationSeconds?.times(1_000)
        val artists = song.artistNames.ifEmpty { listOfNotNull(song.artistsText) }

        return buildMap {
            put("mpris:trackid", Variant(DBusPath(trackPath(song))))
            durationMs?.takeIf { it > 0 }?.let {
                put("mpris:length", Variant(it * 1_000))
            }
            song.thumbnailUrl?.takeIf(String::isNotBlank)?.let {
                put("mpris:artUrl", Variant(it))
            }
            put("xesam:title", Variant(song.title))
            if (artists.isNotEmpty()) {
                put("xesam:artist", Variant(artists, "as"))
            }
            song.albumTitle?.takeIf(String::isNotBlank)?.let {
                put("xesam:album", Variant(it))
            }
            put("xesam:url", Variant(song.watchUrl))
        }
    }

    private fun statusOf(state: PlaybackState): String = when (state.status) {
        PlaybackState.Status.PLAYING -> "Playing"
        PlaybackState.Status.PAUSED -> "Paused"
        PlaybackState.Status.LOADING -> "Playing"
        else -> "Stopped"
    }

    @Suppress("TooManyFunctions")
    private class MprisObject(
        private val player: PlayerEngine,
        private val service: MprisService
    ) : MediaPlayer2, MediaPlayer2Player {
        private var loopStatus = "None"
        private var shuffle = false

        override fun isRemote(): Boolean = false
        override fun getObjectPath(): String = OBJECT_PATH

        override fun Raise() = service.controls.raise()
        override fun Quit() = service.controls.quit()

        override fun getIdentity(): String = "ViTune"

        // jpackage names the generated desktop file
        // "<packageName>-<launcherName>.desktop" (spaces replaced with "_").
        override fun getDesktopEntry(): String = "ViTune-ViTune"
        override fun getSupportedUriSchemes(): Array<String> = arrayOf("https")
        override fun getSupportedMimeTypes(): Array<String> = emptyArray()
        override fun getCanQuit(): Boolean = true
        override fun getCanRaise(): Boolean = true
        override fun getHasTrackList(): Boolean = false

        override fun Next() = service.controls.next()
        override fun Previous() = service.controls.previous()
        override fun Pause() = service.controls.pause()
        override fun PlayPause() = service.controls.toggle()
        override fun Stop() = service.controls.stop()
        override fun Play() = service.controls.play()
        override fun OpenUri(uri: String) = service.controls.openUri(uri)

        override fun Seek(offset: Long) {
            val state = player.state.value
            val durationUs = (state.durationMs ?: 0) * 1_000
            if (durationUs <= 0) return

            val targetUs = (state.positionMs * 1_000 + offset).coerceIn(0, durationUs)
            service.controls.seek(targetUs / 1_000)
            service.emitSeeked(targetUs / 1_000)
        }

        override fun SetPosition(trackId: DBusPath, position: Long) {
            val state = player.state.value
            val song = state.song ?: return
            if (trackId.path != MprisService.trackPath(song)) return

            val durationUs = (state.durationMs ?: 0) * 1_000
            if (durationUs <= 0) return

            val targetUs = position.coerceIn(0, durationUs)
            service.controls.seek(targetUs / 1_000)
            service.emitSeeked(targetUs / 1_000)
        }

        override fun getPlaybackStatus(): String = service.statusOf(player.state.value)
        override fun getLoopStatus(): String = loopStatus
        override fun setLoopStatus(status: String) {
            loopStatus = status
        }

        override fun getRate(): Double = 1.0
        override fun setRate(rate: Double) = Unit
        override fun getShuffle(): Boolean = shuffle
        override fun setShuffle(shuffle: Boolean) {
            this.shuffle = shuffle
        }

        override fun getMetadata(): Map<String, Variant<*>> = service.metadataOf(player.state.value)
        override fun getVolume(): Double = service.volume
        override fun setVolume(volume: Double) = service.setVolume(volume)
        override fun getPosition(): Long = player.state.value.positionMs.coerceAtLeast(0) * 1_000
        override fun getMinimumRate(): Double = 1.0
        override fun getMaximumRate(): Double = 1.0
        override fun getCanGoNext(): Boolean = service.controls.canNext
        override fun getCanGoPrevious(): Boolean = service.controls.canPrevious
        override fun getCanPlay(): Boolean = player.state.value.song != null
        override fun getCanPause(): Boolean {
            val status = player.state.value.status
            return status == PlaybackState.Status.PLAYING ||
                status == PlaybackState.Status.PAUSED ||
                status == PlaybackState.Status.LOADING
        }

        override fun getCanSeek(): Boolean =
            (player.state.value.durationMs ?: 0) > 0 && player.state.value.song != null

        override fun getCanControl(): Boolean = true
    }

    companion object {
        const val BUS_NAME = "org.mpris.MediaPlayer2.vitune"
        const val OBJECT_PATH = "/org/mpris/MediaPlayer2"
        private const val PLAYER_INTERFACE = "org.mpris.MediaPlayer2.Player"

        private val isLinux: Boolean
            get() = System.getProperty("os.name")
                .orEmpty()
                .lowercase()
                .contains("linux")

        fun trackPath(song: Song): String =
            "/app/vitune/track/v_" + song.id.replace(Regex("[^A-Za-z0-9_]"), "_")
    }
}

/**
 * Callbacks used by the exported MPRIS object. The UI replaces this object
 * whenever the queue or playback state changes.
 */
data class MprisControls(
    val canNext: Boolean = false,
    val canPrevious: Boolean = false,
    val play: () -> Unit = {},
    val pause: () -> Unit = {},
    val toggle: () -> Unit = {},
    val stop: () -> Unit = {},
    val next: () -> Unit = {},
    val previous: () -> Unit = {},
    val seek: (Long) -> Unit = {},
    val openUri: (String) -> Unit = {},
    val raise: () -> Unit = {},
    val quit: () -> Unit = {}
)
