package app.vitune.shared.player

import app.vitune.shared.core.model.AudioStream
import app.vitune.shared.core.model.Song
import app.vitune.shared.core.platform.ToolLocator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.DataLine
import javax.sound.sampled.FloatControl
import javax.sound.sampled.SourceDataLine

/**
 * Desktop player that decodes any URL FFmpeg understands to raw PCM and feeds
 * it to Java Sound. This keeps the first desktop milestone dependency-free
 * while still supporting the formats returned by YouTube.
 */
class FfmpegPlayerEngine(
    private val ffmpegExecutable: String = findFfmpeg()
) : PlayerEngine {
    val diagnostics: String
        get() = "ffmpeg=$ffmpegExecutable"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutableState = MutableStateFlow(PlaybackState())
    override val state: StateFlow<PlaybackState> = mutableState.asStateFlow()

    private var process: Process? = null
    private var line: SourceDataLine? = null
    private var playbackJob: Job? = null
    private var positionJob: Job? = null

    private var currentStream: AudioStream? = null
    private var currentSong: Song? = null
    private var durationMs: Long? = null
    private var basePositionMs: Long = 0

    @Volatile
    private var volume: Double = 1.0

    override suspend fun play(stream: AudioStream, song: Song) = withContext(Dispatchers.IO) {
        startPlayback(stream, startMs = 0, song = song)
    }

    override fun pause() {
        val line = line ?: return
        if (mutableState.value.status != PlaybackState.Status.PLAYING) return

        line.stop()
        mutableState.update {
            it.copy(
                status = PlaybackState.Status.PAUSED,
                positionMs = currentPositionMs()
            )
        }
    }

    override fun resume() {
        val line = line ?: return
        if (mutableState.value.status != PlaybackState.Status.PAUSED) return

        line.start()
        mutableState.update { it.copy(status = PlaybackState.Status.PLAYING) }
    }

    override fun stop() {
        stopInternal(clearMetadata = true)
    }

    override fun seekTo(positionMs: Long) {
        val stream = currentStream ?: return
        val song = currentSong ?: return
        val maxPosition = durationMs?.minus(1_000)?.coerceAtLeast(0) ?: Long.MAX_VALUE
        val target = positionMs.coerceIn(0, maxPosition)

        scope.launch { startPlayback(stream, target, song) }
    }

    override fun setVolume(volume: Double) {
        this.volume = volume.coerceIn(0.0, 1.0)
        line?.let(::applyVolume)
    }

    override fun release() {
        stopInternal(clearMetadata = true)
        scope.cancel()
    }

    private fun startPlayback(stream: AudioStream, startMs: Long, song: Song) {
        stopInternal(clearMetadata = false)

        currentStream = stream
        currentSong = song
        durationMs = stream.durationMs ?: song.durationSeconds?.times(1_000)
        basePositionMs = startMs.coerceAtLeast(0)
        mutableState.value = PlaybackState(
            status = PlaybackState.Status.LOADING,
            song = song,
            positionMs = basePositionMs,
            durationMs = durationMs
        )

        val command = buildList {
            add(ffmpegExecutable)
            add("-hide_banner")
            add("-loglevel")
            add("error")

            if (basePositionMs > 0) {
                add("-ss")
                add("%.3f".format(basePositionMs / 1_000.0))
            }

            add("-i")
            add(stream.url)
            add("-vn")
            add("-f")
            add("s16le")
            add("-acodec")
            add("pcm_s16le")
            add("-ar")
            add(SAMPLE_RATE.toString())
            add("-ac")
            add("2")
            add("pipe:1")
        }

        val newProcess = try {
            ProcessBuilder(command)
                .also { builder ->
                    ToolLocator.augmentPath(
                        builder,
                        additionalDirectories = File(ffmpegExecutable).parentFile
                            ?.absolutePath
                            ?.let(::listOf)
                            .orEmpty()
                    )
                }
                .start()
        } catch (exception: Exception) {
            failStart(exception)
            return
        }

        process = newProcess

        val newLine = try {
            val format = AudioFormat(SAMPLE_RATE.toFloat(), 16, 2, true, false)
            val info = DataLine.Info(SourceDataLine::class.java, format)
            (AudioSystem.getLine(info) as SourceDataLine).also {
                it.open(format)
                applyVolume(it)
                it.start()
            }
        } catch (exception: Exception) {
            newProcess.destroyForcibly()
            process = null
            failStart(exception)
            return
        }

        line = newLine
        mutableState.update { it.copy(status = PlaybackState.Status.PLAYING) }

        playbackJob = scope.launch { pump(newProcess, newLine) }
        positionJob = scope.launch {
            while (isActive) {
                updatePosition()
                delay(250)
            }
        }
    }

    private suspend fun pump(process: Process, line: SourceDataLine) {
        val stderr = StringBuilder()
        val stderrJob = scope.launch {
            process.errorStream.bufferedReader().useLines { lines ->
                lines.forEach { lineText ->
                    if (stderr.length < MAX_ERROR_LENGTH) stderr.appendLine(lineText)
                }
            }
        }

        var failure: Throwable? = null

        try {
            process.inputStream.use { input ->
                val buffer = ByteArray(32 * 1024)

                while (currentCoroutineContext().isActive) {
                    val read = input.read(buffer)
                    if (read < 0) break

                    line.write(buffer, 0, read)
                }
            }
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Throwable) {
            failure = exception
        }

        val exitCode = runCatching { process.waitFor() }.getOrDefault(-1)
        stderrJob.join()

        if (this.process !== process) return

        when {
            failure != null -> fail(failure)
            exitCode == 0 -> finish()
            else -> fail(
                IllegalStateException(
                    "ffmpeg exited with code $exitCode" +
                        stderr.toString().takeIf(String::isNotBlank)?.let { ": $it" }.orEmpty()
                )
            )
        }
    }

    private fun finish() {
        val position = durationMs ?: currentPositionMs()
        positionJob?.cancel()
        positionJob = null
        closeLine()
        process = null

        mutableState.update {
            it.copy(
                status = PlaybackState.Status.STOPPED,
                positionMs = position,
                error = null
            )
        }
    }

    private fun fail(error: Throwable) {
        positionJob?.cancel()
        positionJob = null
        closeLine()
        process = null

        mutableState.update {
            it.copy(
                status = PlaybackState.Status.ERROR,
                positionMs = currentPositionMs(),
                error = error.message ?: error::class.simpleName
            )
        }
    }

    private fun failStart(error: Throwable) {
        mutableState.value = PlaybackState(
            status = PlaybackState.Status.ERROR,
            song = currentSong,
            positionMs = basePositionMs,
            durationMs = durationMs,
            error = error.message ?: error::class.simpleName
        )
    }

    private fun stopInternal(clearMetadata: Boolean) {
        playbackJob?.cancel()
        playbackJob = null
        positionJob?.cancel()
        positionJob = null

        val oldProcess = process
        process = null
        oldProcess?.destroyForcibly()
        closeLine()

        if (clearMetadata) {
            currentStream = null
            currentSong = null
            durationMs = null
            basePositionMs = 0
            mutableState.value = PlaybackState()
        } else {
            mutableState.value = PlaybackState(
                status = PlaybackState.Status.STOPPED,
                song = currentSong,
                positionMs = basePositionMs,
                durationMs = durationMs
            )
        }
    }

    private fun closeLine() {
        val oldLine = line
        line = null

        oldLine?.let {
            runCatching { it.stop() }
            runCatching { it.flush() }
            runCatching { it.close() }
        }
    }

    private fun applyVolume(target: SourceDataLine) {
        runCatching {
            val control = target.getControl(FloatControl.Type.MASTER_GAIN) as FloatControl
            val gain = if (volume <= 0.0) {
                control.minimum
            } else {
                (20.0 * kotlin.math.log10(volume)).toFloat()
            }
            control.value = gain.coerceIn(control.minimum, control.maximum)
        }
    }

    private fun updatePosition() {
        val current = mutableState.value
        if (
            current.status != PlaybackState.Status.PLAYING &&
            current.status != PlaybackState.Status.PAUSED
        ) {
            return
        }

        mutableState.update { it.copy(positionMs = currentPositionMs()) }
    }

    private fun currentPositionMs(): Long {
        val line = line ?: return basePositionMs
        val frames = line.longFramePosition.coerceAtLeast(0)
        return basePositionMs + frames * 1_000 / SAMPLE_RATE
    }

    private companion object {
        const val SAMPLE_RATE = 48_000
        const val MAX_ERROR_LENGTH = 8_000

        fun findFfmpeg(): String = ToolLocator.find(
            envVar = "VITUNE_FFMPEG",
            names = if (ToolLocator.isWindows) {
                listOf("ffmpeg.exe", "ffmpeg")
            } else {
                listOf("ffmpeg")
            }
        ) ?: "ffmpeg"
    }
}
