package app.vitune.shared.network

import app.vitune.shared.core.platform.ToolLocator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Small sidecar wrapper around yt-dlp.
 *
 * YouTube changes its player response regularly and often requires a PO token
 * for direct streaming. In practice, yt-dlp (plus a JavaScript runtime such as
 * Deno for signature challenges) is the reliable way to obtain a URL that the
 * server will actually stream.
 *
 * Cookies are optional but strongly recommended: without them YouTube may
 * answer with "Sign in to confirm you're not a bot". Provide a Netscape
 * `cookies.txt` via `VITUNE_COOKIES`, or place it at
 * `~/.config/vitune/cookies.txt`.
 */
class YtDlp(
    private val executable: String? = findExecutable(),
    private val cookiesFile: String? = findCookiesFile()
) {
    private val debug: Boolean = !System.getenv("VITUNE_YTDLP_DEBUG").isNullOrBlank()

    val isAvailable: Boolean
        get() = executable != null

    val diagnostics: String
        get() = "executable=${executable ?: "none"} cookies=${cookiesFile ?: "none"}"

    suspend fun getAudioUrl(videoId: String): String? = withContext(Dispatchers.IO) {
        val binary = executable ?: return@withContext null
        val output = run(commandFor(binary, videoId)) ?: return@withContext null

        output.lineSequence().firstOrNull {
            it.startsWith("http://") || it.startsWith("https://")
        }
    }

    private suspend fun run(command: List<String>): String? {
        val process = try {
            ProcessBuilder(command)
                .redirectErrorStream(true)
                .also { builder ->
                    ToolLocator.augmentPath(
                        builder,
                        additionalDirectories = executable?.let {
                            File(it).parentFile?.absolutePath
                        }?.let(::listOf).orEmpty()
                    )
                }
                .start()
        } catch (_: Exception) {
            return null
        }

        return try {
            val (finished, output) = readOutput(process)

            if (debug) {
                System.err.println("[yt-dlp] command=${command.joinToString(" ")}")
                System.err.println(
                    "[yt-dlp] finished=$finished exit=${if (finished) process.exitValue() else "timeout"}"
                )
                System.err.println("[yt-dlp] output=${output.take(2_000)}")
            }

            if (!finished || process.exitValue() != 0) null else output
        } finally {
            if (process.isAlive) process.destroyForcibly()
        }
    }

    private suspend fun readOutput(process: Process): Pair<Boolean, String> = coroutineScope {
        // Consume stdout while the process runs. Waiting first with stdout
        // still unread can deadlock if yt-dlp writes more than the pipe
        // buffer, and it also blocks forever after a timeout.
        val outputDeferred = async(Dispatchers.IO) {
            process.inputStream.bufferedReader().use { it.readText() }
        }

        // Solving the player JavaScript challenge can take several seconds,
        // especially the first time Deno caches its runtime.
        val finished = process.waitFor(120, TimeUnit.SECONDS)
        if (!finished) process.destroyForcibly()

        // Killing the process can close the pipe mid-read, so treat a
        // failed read as empty output instead of failing the resolve.
        val output = try {
            outputDeferred.await()
        } catch (exception: CancellationException) {
            throw exception
        } catch (_: Exception) {
            ""
        }

        finished to output
    }

    private fun commandFor(binary: String, videoId: String): List<String> = buildList {
        add(binary)
        add("--no-playlist")
        add("--no-warnings")

        // Many dual-stack networks advertise IPv6 but cannot actually reach
        // YouTube over it, which makes yt-dlp hang while fetching the watch
        // page. IPv4 is universally available; set VITUNE_YTDLP_IPV6=1 to
        // keep IPv6 for IPv6-only setups.
        if (System.getenv("VITUNE_YTDLP_IPV6").isNullOrBlank()) {
            add("--force-ipv4")
        }

        add("--get-url")
        add("--format")
        add("bestaudio[ext=m4a]/bestaudio/best")
        cookiesFile?.let {
            add("--cookies")
            add(it)
        }
        add("https://music.youtube.com/watch?v=$videoId")
    }

    companion object {
        private fun findExecutable(): String? = ToolLocator.find(
            envVar = "VITUNE_YTDLP",
            names = if (ToolLocator.isWindows) {
                listOf("yt-dlp.exe", "yt-dlp")
            } else {
                listOf("yt-dlp")
            }
        )

        fun findCookiesFile(): String? {
            System.getenv("VITUNE_COOKIES")
                ?.takeIf(String::isNotBlank)
                ?.let(::File)
                ?.takeIf(File::canRead)
                ?.let { return it.absolutePath }

            val userHome = System.getProperty("user.home").orEmpty()
            val appData = System.getenv("APPDATA").orEmpty()
            val xdgConfig = System.getenv("XDG_CONFIG_HOME").orEmpty()

            val candidates = listOf(
                "$xdgConfig/vitune/cookies.txt",
                if (xdgConfig.isBlank()) "$userHome/.config/vitune/cookies.txt" else "",
                "$userHome/.config/ViTune/cookies.txt",
                "$appData/ViTune/cookies.txt",
                "$appData/vitune/cookies.txt"
            )

            return candidates
                .filter(String::isNotBlank)
                .firstOrNull { File(it).canRead() }
        }
    }
}
