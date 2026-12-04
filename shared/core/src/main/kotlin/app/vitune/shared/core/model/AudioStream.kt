package app.vitune.shared.core.model

import kotlinx.serialization.Serializable

@Serializable
data class AudioStream(
    val url: String,
    val mimeType: String? = null,
    val bitrate: Long? = null,
    val contentLength: Long? = null,
    val durationMs: Long? = null
)
