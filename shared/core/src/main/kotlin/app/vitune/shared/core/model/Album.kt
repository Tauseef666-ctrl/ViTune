package app.vitune.shared.core.model

import kotlinx.serialization.Serializable

@Serializable
data class Album(
    val id: String,
    val title: String,
    val artistsText: String? = null,
    val description: String? = null,
    val year: String? = null,
    val thumbnailUrl: String? = null,
    val shareUrl: String? = null,
    val bookmarkedAt: Long? = null
)
