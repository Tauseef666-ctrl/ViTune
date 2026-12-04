package app.vitune.shared.core.model

import kotlinx.serialization.Serializable

/**
 * Platform-neutral song metadata used by every ViTune target.
 *
 * The Android app's Room entity can be mapped to/from this model without
 * leaking Android or Media3 types into shared code.
 */
@Serializable
data class Song(
    val id: String,
    val title: String,
    val artistsText: String? = null,
    val albumTitle: String? = null,
    val durationText: String? = null,
    val durationSeconds: Long? = null,
    val thumbnailUrl: String? = null,
    val explicit: Boolean = false,
    val likedAt: Long? = null,
    val totalPlayTimeMs: Long = 0,
    val loudnessBoost: Float? = null
) {
    val artistNames: List<String>
        get() = artistsText
            ?.split(',', '&', ';')
            ?.map(String::trim)
            ?.filter(String::isNotEmpty)
            .orEmpty()

    val watchUrl: String
        get() = "https://music.youtube.com/watch?v=$id"

    fun toggleLike(now: Long = System.currentTimeMillis()): Song = copy(
        likedAt = if (likedAt == null) now else null
    )
}
