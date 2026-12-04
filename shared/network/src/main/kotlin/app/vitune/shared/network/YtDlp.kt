package app.vitune.shared.network

import kotlinx.coroutines.Dispatchers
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

        val command = buildList {
            add(binary)
            add("--no-playlist")
            add("--no-warnings")
            add("--get-url")
            add("--format")
            add("bestaudio[ext=m4a]/bestaudio/best")
            cookiesFile?.let {
                add("--cookies")
                add(it)
            }
            add("https://music.youtube.com/watch?v=$videoId")
        }

        val process = try {
            ProcessBuilder(command)
                .redirectErrorStream(true)
                .also(::augmentPath)
                .start()
        } catch (_: Exception) {
            return@withContext null
        }

        try {
            // Solving the player JavaScript challenge can take several seconds,
            // especially the first time Deno caches its runtime.
            val finished = process.waitFor(120, TimeUnit.SECONDS)
            val output = process.inputStream.bufferedReader().use { it.readText() }

            if (debug) {
                System.err.println("[yt-dlp] command=${command.joinToString(" ")}")
                System.err.println("[yt-dlp] finished=$finished exit=${if (finished) process.exitValue() else "timeout"}")
                System.err.println("[yt-dlp] output=${output.take(2_000)}")
            }

            if (!finished) {
                process.destroyForcibly()
                return@withContext null
            }

            if (process.exitValue() != 0) return@withContext null

            output.lineSequence().firstOrNull {
                it.startsWith("http://") || it.startsWith("https://")
            }
        } finally {
            if (process.isAlive) process.destroyForcibly()
        }
    }

    private fun augmentPath(builder: ProcessBuilder) {
        val pathKey = builder.environment().keys.firstOrNull {
            it.equals("PATH", ignoreCase = true)
        } ?: "PATH"

        val separators = File.pathSeparator
        val existing = builder.environment()[pathKey].orEmpty()
        val workingDirectory = System.getProperty("user.dir").orEmpty()
        val userHome = System.getProperty("user.home").orEmpty()

        val extra = buildList {
            executable?.let { File(it).parentFile?.absolutePath?.let(::add) }
            add("$workingDirectory/.toolchain/bin")
            add("$workingDirectory/tools")
            add("$userHome/.local/bin")
        }

        builder.environment()[pathKey] = (extra + existing)
            .filter(String::isNotBlank)
            .distinct()
            .joinToString(separators)
    }

    companion object {
        private fun findExecutable(): String? {
            System.getenv("VITUNE_YTDLP")
                ?.takeIf(String::isNotBlank)
                ?.let(::File)
                ?.takeIf(File::canExecute)
                ?.let { return it.absolutePath }

            val executableNames = if (isWindows) {
                listOf("yt-dlp.exe", "yt-dlp")
            } else {
                listOf("yt-dlp")
            }

            executableNames.firstOrNull(::isOnPath)?.let { return it }

            val userHome = System.getProperty("user.home").orEmpty()
            val workingDirectory = System.getProperty("user.dir").orEmpty()

            val roots = buildList {
                var directory: File? = File(workingDirectory).absoluteFile

                repeat(6) {
                    val current = directory ?: return@repeat
                    add(current.absolutePath)
                    directory = current.parentFile
                }
            }

            val candidates = buildList {
                add("$userHome/.local/bin/yt-dlp")
                add("$userHome/.local/bin/yt-dlp.exe")

                roots.forEach { root ->
                    add("$root/.toolchain/bin/yt-dlp")
                    add("$root/tools/yt-dlp")
                    add("$root/tools/yt-dlp.exe")
                }
            }

            return candidates.firstOrNull { File(it).canExecute() }
        }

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

        private fun isOnPath(name: String): Boolean = try {
            val process = ProcessBuilder(name, "--version")
                .redirectErrorStream(true)
                .start()

            process.waitFor(3, TimeUnit.SECONDS) && process.exitValue() == 0
        } catch (_: Exception) {
            false
        }

        private val isWindows: Boolean
            get() = System.getProperty("os.name")
                .orEmpty()
                .lowercase()
                .contains("windows")
    }
}
