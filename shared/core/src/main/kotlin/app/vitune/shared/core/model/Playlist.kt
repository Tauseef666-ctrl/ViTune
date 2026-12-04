package app.vitune.shared.core.model

import kotlinx.serialization.Serializable

@Serializable
data class Playlist(
    val id: Long = 0,
    val name: String,
    val browseId: String? = null,
    val thumbnailUrl: String? = null,
    val songCount: Int? = null,
    val isEditable: Boolean = true
)
