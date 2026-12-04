package app.vitune.shared.core.model

import kotlinx.serialization.Serializable

@Serializable
data class Artist(
    val id: String,
    val name: String,
    val thumbnailUrl: String? = null,
    val subscribersText: String? = null,
    val bookmarkedAt: Long? = null
)
