package app.vitune.shared.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Small sidecar wrapper around yt-dlp.
 *
 * YouTube changes its player response regularly. Keeping yt-dlp as an optional
 * fallback means the desktop app can still resolve audio when the Innertube
 * response only contains a signature cipher.
 */
class YtDlp(
    private val executable: String? = findExecutable()
) {
    val isAvailable: Boolean
        get() = executable != null

    suspend fun getAudioUrl(videoId: String): String? = withContext(Dispatchers.IO) {
        val binary = executable ?: return@withContext null

        val process = try {
            ProcessBuilder(
                binary,
                "--no-playlist",
                "--no-warnings",
                "--get-url",
                "--format",
                "bestaudio[ext=m4a]/bestaudio",
                "https://music.youtube.com/watch?v=$videoId"
            )
                .redirectErrorStream(true)
                .start()
        } catch (_: Exception) {
            return@withContext null
        }

        try {
            if (!process.waitFor(45, TimeUnit.SECONDS)) {
                process.destroyForcibly()
                return@withContext null
            }

            if (process.exitValue() != 0) return@withContext null

            process.inputStream
                .bufferedReader()
                .useLines { lines ->
                    lines.firstOrNull { it.startsWith("http://") || it.startsWith("https://") }
                }
        } finally {
            if (process.isAlive) process.destroyForcibly()
        }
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

            val candidates = listOf(
                "$userHome/.local/bin/yt-dlp",
                "$workingDirectory/.toolchain/bin/yt-dlp",
                "$workingDirectory/tools/yt-dlp"
            )

            return candidates.firstOrNull { File(it).canExecute() }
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
