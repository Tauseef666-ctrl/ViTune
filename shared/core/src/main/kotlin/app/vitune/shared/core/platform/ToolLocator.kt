package app.vitune.shared.core.platform

import java.io.File

/**
 * Locates external helper binaries (yt-dlp, Deno, FFmpeg) for both development
 * and packaged builds.
 *
 * Search order:
 *   1. explicit environment variable
 *   2. bundled `tools/` or `bin/` directories next to the running application
 *   3. the current working directory and its parents (development checkouts)
 *   4. the user's local bin directory
 *   5. the system PATH
 */
object ToolLocator {
    val isWindows: Boolean
        get() = System.getProperty("os.name")
            .orEmpty()
            .lowercase()
            .contains("windows")

    fun find(envVar: String, names: List<String>): String? {
        System.getenv(envVar)
            ?.takeIf(String::isNotBlank)
            ?.let(::File)
            ?.takeIf(File::canExecute)
            ?.let { return it.absolutePath }

        val candidates = buildList {
            roots().forEach { root ->
                names.forEach { name ->
                    add(File(root, "tools/$name"))
                    add(File(root, "bin/$name"))
                    add(File(root, name))
                }
            }
        }

        candidates.firstOrNull { it.canExecute() }?.let { return it.absolutePath }

        names.firstOrNull(::isOnPath)?.let { return it }

        return null
    }

    /**
     * Adds the directories that contain the bundled helpers to the child
     * process PATH. This is what lets yt-dlp discover Deno and FFmpeg.
     */
    fun augmentPath(builder: ProcessBuilder, additionalDirectories: List<String> = emptyList()) {
        val pathKey = builder.environment().keys.firstOrNull {
            it.equals("PATH", ignoreCase = true)
        } ?: "PATH"

        val extra = buildList {
            addAll(additionalDirectories)

            roots().forEach { root ->
                add(File(root, "tools").absolutePath)
                add(File(root, "bin").absolutePath)
            }

            System.getenv("VITUNE_TOOLS")
                ?.takeIf(String::isNotBlank)
                ?.let(::add)
        }

        val existing = builder.environment()[pathKey].orEmpty()

        builder.environment()[pathKey] = (extra + existing)
            .filter(String::isNotBlank)
            .distinct()
            .joinToString(File.pathSeparator)
    }

    private fun roots(): List<String> {
        val workingDirectory = System.getProperty("user.dir").orEmpty()
        val userHome = System.getProperty("user.home").orEmpty()

        val classPathRoots = System.getProperty("java.class.path")
            .orEmpty()
            .split(File.pathSeparator)
            .filter(String::isNotBlank)
            .map(::File)

        return buildList {
            classPathRoots.forEach { entry ->
                generateSequence(entry.absoluteFile) { it.parentFile }
                    .take(6)
                    .forEach { add(it.absolutePath) }
            }

            generateSequence(File(workingDirectory).absoluteFile) { it.parentFile }
                .take(6)
                .forEach { add(it.absolutePath) }

            add("$userHome/.local")
            add("$userHome/.local/bin")
        }.distinct()
    }

    private fun isOnPath(name: String): Boolean = try {
        val process = ProcessBuilder(name, "--version")
            .redirectErrorStream(true)
            .start()

        val finished = process.waitFor(3, java.util.concurrent.TimeUnit.SECONDS)
        if (!finished) process.destroyForcibly()
        finished && process.exitValue() == 0
    } catch (_: Exception) {
        false
    }
}
