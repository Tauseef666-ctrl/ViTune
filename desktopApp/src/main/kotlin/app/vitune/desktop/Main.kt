package app.vitune.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import app.vitune.desktop.mpris.MprisControls
import app.vitune.desktop.mpris.MprisService
import app.vitune.shared.core.model.Song
import app.vitune.shared.core.model.formatDuration
import app.vitune.shared.network.InnertubeMusicService
import app.vitune.shared.network.YtDlp
import app.vitune.shared.player.FfmpegPlayerEngine
import app.vitune.shared.player.PlaybackState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlin.math.absoluteValue
import kotlin.system.exitProcess

private val Accent = Color(0xFF8AB4F8)
private val Background = Color(0xFF0B0D11)
private val Panel = Color(0xFF151922)
private val PanelRaised = Color(0xFF1D2330)
private val Muted = Color(0xFF9AA4B2)

fun main(args: Array<String>) {
    args.firstOrNull { it.startsWith("--search=") }
        ?.removePrefix("--search=")
        ?.takeIf(String::isNotBlank)
        ?.let { query ->
            runCli {
                val songs = InnertubeMusicService().searchSongs(query).getOrThrow()
                println("SEARCH_OK ${songs.size}")
                songs.take(10).forEach {
                    println("${it.id}\t${it.title}\t${it.artistsText.orEmpty()}\t${it.durationText.orEmpty()}")
                }
            }
            return
        }

    args.firstOrNull { it.startsWith("--resolve=") }
        ?.removePrefix("--resolve=")
        ?.takeIf(String::isNotBlank)
        ?.let { videoId ->
            runCli {
                val stream = InnertubeMusicService().resolveAudioStream(videoId).getOrThrow()
                println("RESOLVE_OK ${stream.mimeType.orEmpty()} ${stream.bitrate ?: 0} ${stream.url.length}")
                if (args.contains("--print-url")) println(stream.url)
            }
            return
        }

    if (args.contains("--tools")) {
        val ytDlp = YtDlp()
        val player = FfmpegPlayerEngine()
        println("TOOLS ${ytDlp.diagnostics} ${player.diagnostics}")
        player.release()
        return
    }

    if (args.contains("--mpris-smoke")) {
        val holdMs = args.firstOrNull { it.startsWith("--mpris-hold=") }
            ?.removePrefix("--mpris-hold=")
            ?.toLongOrNull()
            ?: 0
        runCli {
            val player = FfmpegPlayerEngine()
            val mpris = MprisService(player)
            val ready = mpris.start().await()
            println(if (ready) "MPRIS_OK ${MprisService.BUS_NAME}" else "MPRIS_UNAVAILABLE")
            if (ready && holdMs > 0) delay(holdMs)
            mpris.close()
            player.release()
            if (!ready) exitProcess(1)
        }
        return
    }

    args.firstOrNull { it.startsWith("--ytdlp=") }
        ?.removePrefix("--ytdlp=")
        ?.takeIf(String::isNotBlank)
        ?.let { videoId ->
            runCli {
                val ytDlp = YtDlp()
                println("YTDLP ${ytDlp.diagnostics}")
                val url = ytDlp.getAudioUrl(videoId)
                println(if (url != null) "YTDLP_OK ${url.take(80)}" else "YTDLP_NULL")
            }
            return
        }

    args.firstOrNull { it.startsWith("--mpris-play=") }
        ?.removePrefix("--mpris-play=")
        ?.takeIf(String::isNotBlank)
        ?.let { query ->
            val holdMs = args.firstOrNull { it.startsWith("--mpris-hold=") }
                ?.removePrefix("--mpris-hold=")
                ?.toLongOrNull()
                ?: 20_000

            runCli {
                val service = InnertubeMusicService()
                val song = service.searchSongs(query).getOrThrow().firstOrNull()
                    ?: error("No song found for $query")
                val stream = service.resolveAudioStream(song.id).getOrThrow()
                val player = FfmpegPlayerEngine()
                val mpris = MprisService(player)

                mpris.controls = MprisControls(
                    play = player::resume,
                    pause = player::pause,
                    toggle = {
                        if (player.state.value.isPlaying) player.pause() else player.resume()
                    },
                    stop = player::stop,
                    seek = player::seekTo
                )

                val ready = mpris.start().await()
                println(if (ready) "MPRIS_OK ${MprisService.BUS_NAME}" else "MPRIS_UNAVAILABLE")
                println("MPRIS_TRACK ${song.title}")

                try {
                    player.play(stream, song)
                    delay(holdMs)
                    println("MPRIS_STATE ${player.state.value.status} ${player.state.value.positionMs}")
                } finally {
                    mpris.close()
                    player.release()
                }
            }
            return
        }

    args.firstOrNull { it.startsWith("--play=") }
        ?.removePrefix("--play=")
        ?.takeIf(String::isNotBlank)
        ?.let { query ->
            runCli {
                val service = InnertubeMusicService()
                val song = service.searchSongs(query).getOrThrow().firstOrNull()
                    ?: error("No song found for $query")

                val stream = service.resolveAudioStream(song.id).getOrThrow()
                val player = FfmpegPlayerEngine()
                println("PLAY_STREAM ${stream.url.take(60)}")

                try {
                    player.play(stream, song)

                    var lastPosition = -1L
                    repeat(24) {
                        delay(500)
                        val state = player.state.value
                        lastPosition = state.positionMs
                        println("PLAY_STATUS ${state.status} ${state.positionMs}ms ${state.error.orEmpty()}")
                    }

                    println("PLAY_OK advanced=${lastPosition > 0}")
                } finally {
                    player.release()
                }
            }
            return
        }

    val smokeTest = args.contains("--smoke-test")

    application {
        val windowState = rememberWindowState(width = 1120.dp, height = 780.dp)

        Window(
            onCloseRequest = ::exitApplication,
            state = windowState,
            title = "ViTune"
        ) {
            ViTuneApp(
                smokeTest = smokeTest,
                onExit = ::exitApplication
            )
        }
    }
}

private fun runCli(block: suspend () -> Unit) {
    try {
        runBlocking { block() }
    } catch (exception: Throwable) {
        System.err.println("CLI_ERROR ${exception.message}")
        exception.printStackTrace()
        exitProcess(1)
    }
}

private fun raiseWindow() {
    java.awt.Window.getWindows()
        .filterIsInstance<java.awt.Frame>()
        .firstOrNull { it.isVisible }
        ?.let { window ->
            window.isAlwaysOnTop = true
            window.toFront()
            window.requestFocus()
            window.isAlwaysOnTop = false
        }
}

@Composable
private fun ViTuneApp(smokeTest: Boolean, onExit: () -> Unit) {
    val service = remember { InnertubeMusicService() }
    val player = remember { FfmpegPlayerEngine() }
    val playback by player.state.collectAsState()
    val scope = rememberCoroutineScope()

    var query by remember { mutableStateOf("") }
    var songs by remember { mutableStateOf<List<Song>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var resolvingId by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var queue by remember { mutableStateOf<List<Song>>(emptyList()) }
    var queueIndex by remember { mutableStateOf(-1) }
    var mprisReady by remember { mutableStateOf(false) }

    DisposableEffect(player) {
        onDispose(player::release)
    }

    LaunchedEffect(smokeTest) {
        if (smokeTest) {
            delay(1_200)
            println("SMOKE_OK")
            onExit()
        }
    }

    fun search() {
        val trimmed = query.trim()
        if (trimmed.isEmpty() || searching) return

        searching = true
        error = null

        scope.launch {
            service.searchSongs(trimmed)
                .onSuccess { songs = it }
                .onFailure { error = it.message ?: "Search failed" }
            searching = false
        }
    }

    fun playSong(song: Song, source: List<Song> = songs) {
        if (resolvingId != null) return

        queue = source
        queueIndex = source.indexOfFirst { it.id == song.id }
        resolvingId = song.id
        error = null

        scope.launch {
            service.resolveAudioStream(song.id)
                .onSuccess { player.play(it, song) }
                .onFailure { error = it.message ?: "Could not resolve this song" }
            resolvingId = null
        }
    }

    fun playNext() {
        val next = queueIndex + 1
        if (next in queue.indices) playSong(queue[next], queue)
    }

    fun playPrevious() {
        val previous = queueIndex - 1
        if (previous in queue.indices) {
            playSong(queue[previous], queue)
        } else {
            player.seekTo(0)
        }
    }

    val mpris = remember { MprisService(player) }

    SideEffect {
        mpris.controls = MprisControls(
            canNext = queueIndex + 1 in queue.indices,
            canPrevious = queueIndex - 1 in queue.indices || playback.song != null,
            play = {
                when {
                    playback.isPaused -> player.resume()
                    playback.isPlaying -> Unit
                    playback.song != null -> playback.song?.let { playSong(it, queue) }
                }
            },
            pause = player::pause,
            toggle = {
                when {
                    playback.isPlaying -> player.pause()
                    playback.isPaused -> player.resume()
                    playback.song != null -> playback.song?.let { playSong(it, queue) }
                }
            },
            stop = player::stop,
            next = ::playNext,
            previous = ::playPrevious,
            seek = player::seekTo,
            raise = ::raiseWindow,
            quit = onExit
        )
    }

    DisposableEffect(mpris) {
        val result = mpris.start()
        val job = scope.launch { mprisReady = result.await() }
        onDispose {
            job.cancel()
            mpris.close()
        }
    }

    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Accent,
            background = Background,
            surface = Panel,
            onSurface = Color(0xFFE8EDF5)
        )
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = Background) {
            Column(modifier = Modifier.fillMaxSize()) {
                Header(mprisReady)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 28.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        label = { Text("Search YouTube Music") },
                        leadingIcon = {
                            Icon(Icons.Rounded.Search, contentDescription = null)
                        }
                    )

                    Spacer(Modifier.width(12.dp))

                    Button(
                        onClick = ::search,
                        enabled = !searching && query.isNotBlank()
                    ) {
                        Text("Search")
                    }
                }

                if (error != null) {
                    Text(
                        text = error.orEmpty(),
                        color = Color(0xFFFF8A80),
                        modifier = Modifier.padding(horizontal = 28.dp, vertical = 12.dp)
                    )
                }

                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    when {
                        searching -> Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = Accent)
                        }

                        songs.isEmpty() -> EmptyState()

                        else -> SongList(
                            songs = songs,
                            currentSongId = playback.song?.id,
                            resolvingId = resolvingId,
                            onPlay = { playSong(it) }
                        )
                    }
                }

                PlayerBar(
                    playback = playback,
                    player = player
                )
            }
        }
    }
}

@Composable
private fun Header(mprisReady: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 28.dp, vertical = 22.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Brush.linearGradient(listOf(Accent, Color(0xFFC58AF9)))),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = Color(0xFF0B0D11)
            )
        }

        Spacer(Modifier.width(12.dp))

        Column {
            Text(
                text = "ViTune",
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFFF2F5FA)
            )
            Text(
                text = "Desktop preview",
                fontSize = 12.sp,
                color = Muted
            )
        }

        Spacer(Modifier.weight(1f))

        if (mprisReady) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF81C995))
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = "MPRIS",
                color = Muted,
                fontSize = 12.sp
            )
            Spacer(Modifier.width(16.dp))
        }

        Text(
            text = "Linux  •  Windows",
            color = Muted,
            fontSize = 12.sp
        )
    }
}

@Composable
private fun EmptyState() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = null,
            tint = Accent,
            modifier = Modifier.size(54.dp)
        )

        Spacer(Modifier.height(16.dp))

        Text(
            text = "Search for something to play",
            fontSize = 20.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color(0xFFE8EDF5)
        )

        Spacer(Modifier.height(6.dp))

        Text(
            text = "Results come from YouTube Music through the existing ViTune providers.",
            color = Muted,
            fontSize = 13.sp
        )
    }
}

@Composable
private fun SongList(
    songs: List<Song>,
    currentSongId: String?,
    resolvingId: String?,
    onPlay: (Song) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 28.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(songs, key = Song::id) { song ->
            SongRow(
                song = song,
                isCurrent = song.id == currentSongId,
                isResolving = song.id == resolvingId,
                onPlay = onPlay
            )
        }
    }
}

@Composable
private fun SongRow(
    song: Song,
    isCurrent: Boolean,
    isResolving: Boolean,
    onPlay: (Song) -> Unit
) {
    val artworkColor = remember(song.id) {
        val palette = listOf(
            Color(0xFF3B4A6B),
            Color(0xFF5A3B6B),
            Color(0xFF3B6B5A),
            Color(0xFF6B513B),
            Color(0xFF3B5D6B)
        )
        palette[song.id.hashCode().absoluteValue % palette.size]
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (isCurrent) PanelRaised else Panel)
            .clickable { onPlay(song) }
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(
                    Brush.linearGradient(
                        listOf(artworkColor, artworkColor.copy(alpha = 0.45f))
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = song.title.take(1).uppercase(),
                color = Color.White,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Spacer(Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = song.title,
                color = if (isCurrent) Accent else Color(0xFFE8EDF5),
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(Modifier.height(3.dp))

            Text(
                text = listOfNotNull(song.artistsText, song.albumTitle)
                    .distinct()
                    .joinToString("  •  ")
                    .ifBlank { "Unknown artist" },
                color = Muted,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (song.explicit) {
            Text(
                text = "E",
                color = Muted,
                fontSize = 11.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(3.dp))
                    .background(PanelRaised)
                    .padding(horizontal = 4.dp, vertical = 1.dp)
            )
            Spacer(Modifier.width(10.dp))
        }

        Text(
            text = song.durationText ?: "--:--",
            color = Muted,
            fontSize = 12.sp
        )

        Spacer(Modifier.width(8.dp))

        if (isResolving) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                strokeWidth = 2.dp,
                color = Accent
            )
        } else {
            IconButton(onClick = { onPlay(song) }) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = "Play ${song.title}",
                    tint = if (isCurrent) Accent else Color(0xFFE8EDF5)
                )
            }
        }
    }
}

@Composable
private fun PlayerBar(
    playback: PlaybackState,
    player: FfmpegPlayerEngine
) {
    val song = playback.song
    val durationMs = playback.durationMs?.coerceAtLeast(1)
    var draggedPosition by remember { mutableStateOf<Float?>(null) }
    val sliderPosition = draggedPosition ?: playback.positionMs.toFloat()
    val sliderMax = (durationMs ?: 1).toFloat()

    Surface(color = Panel) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 28.dp, vertical = 14.dp)
        ) {
            Slider(
                value = sliderPosition.coerceIn(0f, sliderMax),
                onValueChange = { draggedPosition = it },
                onValueChangeFinished = {
                    draggedPosition?.let { player.seekTo(it.toLong()) }
                    draggedPosition = null
                },
                valueRange = 0f..sliderMax,
                enabled = song != null && playback.status != PlaybackState.Status.ERROR
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = song?.title ?: "Nothing playing",
                        color = Color(0xFFE8EDF5),
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = song?.artistsText
                            ?: when (playback.status) {
                                PlaybackState.Status.LOADING -> "Resolving stream…"
                                PlaybackState.Status.ERROR -> "Playback error"
                                else -> "Choose a song above"
                            },
                        color = Muted,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Text(
                    text = "${formatDuration((sliderPosition / 1_000).toLong())} / " +
                        formatDuration(durationMs?.div(1_000)),
                    color = Muted,
                    fontSize = 12.sp
                )

                Spacer(Modifier.width(16.dp))

                IconButton(
                    onClick = {
                        if (playback.isPlaying) player.pause() else player.resume()
                    },
                    enabled = playback.isPlaying || playback.isPaused
                ) {
                    Icon(
                        imageVector = if (playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (playback.isPlaying) "Pause" else "Resume",
                        tint = Accent
                    )
                }

                IconButton(
                    onClick = player::stop,
                    enabled = song != null
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Stop,
                        contentDescription = "Stop",
                        tint = Color(0xFFE8EDF5)
                    )
                }
            }

            playback.error?.let {
                Text(
                    text = it,
                    color = Color(0xFFFF8A80),
                    fontSize = 11.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
