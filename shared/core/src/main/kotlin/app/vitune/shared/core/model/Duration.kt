package app.vitune.shared.core.model

/**
 * Parses the clock-style duration returned by music providers.
 *
 * Accepts `m:ss`, `mm:ss` and `h:mm:ss`. Returns `null` for unknown or
 * malformed values so the UI can keep displaying the original text.
 */
fun parseDurationText(text: String?): Long? {
    val parts = text
        ?.trim()
        ?.takeIf(String::isNotEmpty)
        ?.split(':')
        ?: return null

    if (parts.size !in 2..3) return null

    val values = parts.map { part ->
        part.toLongOrNull()?.takeIf { it >= 0 } ?: return null
    }

    return when (values.size) {
        2 -> values[0] * 60 + values[1]
        3 -> values[0] * 3_600 + values[1] * 60 + values[2]
        else -> null
    }
}

fun formatDuration(seconds: Long?): String {
    if (seconds == null || seconds < 0) return "--:--"

    val hours = seconds / 3_600
    val minutes = (seconds % 3_600) / 60
    val remainingSeconds = seconds % 60

    return if (hours > 0) {
        "%d:%02d:%02d".format(hours, minutes, remainingSeconds)
    } else {
        "%d:%02d".format(minutes, remainingSeconds)
    }
}
