package app.vitune.shared.network

import app.vitune.providers.innertube.Innertube
import app.vitune.providers.innertube.models.bodies.PlayerBody
import app.vitune.providers.innertube.models.bodies.SearchBody
import app.vitune.providers.innertube.requests.player
import app.vitune.providers.innertube.requests.searchPage
import app.vitune.providers.innertube.utils.from
import app.vitune.shared.core.model.AudioStream
import app.vitune.shared.core.model.Song
import app.vitune.shared.core.model.parseDurationText
import kotlinx.coroutines.CancellationException

interface MusicService {
    suspend fun searchSongs(query: String, limit: Int = 30): Result<List<Song>>
    suspend fun resolveAudioStream(videoId: String): Result<AudioStream>
}

class InnertubeMusicService(
    private val ytDlp: YtDlp = YtDlp()
) : MusicService {
    override suspend fun searchSongs(query: String, limit: Int): Result<List<Song>> = resultOf {
        require(query.isNotBlank()) { "Search query must not be blank" }

        val page = Innertube
            .searchPage(
                body = SearchBody(
                    query = query,
                    params = Innertube.SearchFilter.Song.value
                ),
                fromMusicShelfRendererContent = Innertube.SongItem.Companion::from
            )
            ?.getOrThrow()
            ?: error("The search provider returned no response")

        page.items
            .orEmpty()
            .map { it.toSharedSong() }
            .take(limit)
    }

    override suspend fun resolveAudioStream(videoId: String): Result<AudioStream> = resultOf {
        require(videoId.isNotBlank()) { "Video id must not be blank" }

        val response = Innertube
            .player(PlayerBody(videoId = videoId))
            ?.getOrNull()
            ?: Innertube.player(
                body = PlayerBody(videoId = videoId),
                checkIsValid = false
            )?.getOrNull()

        val formats = response
            ?.streamingData
            ?.adaptiveFormats
            .orEmpty()

        val directFormat = formats
            .asSequence()
            .filter { it.url != null }
            .filter { it.mimeType.startsWith("audio/") }
            .maxByOrNull { it.bitrate ?: it.averageBitrate ?: 0 }

        val directUrl = directFormat?.url
            ?: response?.streamingData?.highestQualityFormat?.url

        val url = directUrl ?: ytDlp.getAudioUrl(videoId)
            ?: error(
                "No playable audio URL returned by YouTube. " +
                    "Install yt-dlp or set VITUNE_YTDLP to enable the fallback resolver."
            )

        AudioStream(
            url = url,
            mimeType = directFormat?.mimeType,
            bitrate = directFormat?.bitrate ?: directFormat?.averageBitrate,
            contentLength = directFormat?.contentLength,
            durationMs = directFormat?.approxDurationMs
        )
    }

    private fun Innertube.SongItem.toSharedSong() = Song(
        id = key,
        title = info?.name.orEmpty(),
        artistsText = authors
            ?.mapNotNull { it.name }
            ?.joinToString(", ")
            ?.takeIf(String::isNotBlank),
        albumTitle = album?.name,
        durationText = durationText,
        durationSeconds = parseDurationText(durationText),
        thumbnailUrl = thumbnail?.url,
        explicit = explicit
    )
}

private inline fun <T> resultOf(block: () -> T): Result<T> = try {
    Result.success(block())
} catch (exception: CancellationException) {
    throw exception
} catch (exception: Throwable) {
    Result.failure(exception)
}
