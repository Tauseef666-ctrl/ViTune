# Architecture

ViTune is split into the original Android application and a new shared layer
that can also run on the JVM (Linux and Windows desktop).

```text
┌──────────────────────────────┐   ┌──────────────────────────────┐
│ app (Android)                │   │ desktopApp (Compose Desktop) │
│ - upstream UI                │   │ - search screen              │
│ - Media3 PlayerService       │   │ - song list + player bar     │
│ - Room, WorkManager, Auto    │   │ - MPRIS2 service (Linux)     │
│                              │   │ - CLI smoke-test modes       │
└──────────────┬───────────────┘   └──────────────┬───────────────┘
               │                                  │
               │        ┌─────────────────────────┴──────────┐
               │        │ shared/player                      │
               │        │ PlayerEngine, PlaybackState        │
               │        │ FfmpegPlayerEngine (JVM)           │
               │        └─────────────────────────┬──────────┘
               │                                  │
               │        ┌─────────────────────────┴──────────┐
               │        │ shared/network                     │
               │        │ InnertubeMusicService              │
               │        │ YtDlp stream resolver              │
               │        └──────────────┬─────────────────────┘
               │                       │
               │        ┌──────────────┴─────────────────────┐
               │        │ shared/core                        │
               │        │ Song, Album, Artist, Playlist,     │
               │        │ AudioStream, ToolLocator           │
               │        └──────────────┬─────────────────────┘
               │                       │
               │        ┌──────────────┴─────────────────────┐
               └────────┤ providers/* (Kotlin/JVM)           │
                        │ innertube, lrclib, piped, ...      │
                        └────────────────────────────────────┘
```

## Modules

### `shared/core`

Pure Kotlin models and helpers that do not depend on Android:

- `Song`, `Album`, `Artist`, `Playlist`, `AudioStream`
- duration parsing and formatting
- `ToolLocator`, which finds bundled `yt-dlp`, Deno and FFmpeg binaries

### `shared/network`

- `MusicService` / `InnertubeMusicService` — search and stream resolution using
  the upstream Innertube providers.
- `YtDlp` — sidecar resolver. Preferred for playback because YouTube's direct
  URLs are often PO-token or range limited. Supports optional Netscape cookies
  and adds the bundled tool directory to the child process `PATH` so Deno can
  solve JavaScript challenges. Output is drained concurrently and the process is
  killed on timeout, so a stuck yt-dlp can never block the UI. IPv4 is forced by
  default to avoid hangs on broken dual-stack networks.

### `shared/player`

- `PlayerEngine` — platform-independent playback contract.
- `PlaybackState` — status, position, duration and error.
- `FfmpegPlayerEngine` — JVM implementation: FFmpeg decodes to 48 kHz s16le
  stereo PCM, which is written to a Java Sound `SourceDataLine`.

Android keeps Media3/ExoPlayer. A `Media3PlayerEngine` adapter is planned so the
desktop UI and Android can share queue logic later.

### `desktopApp`

Compose Desktop application. It owns the window, search state and player bar,
and exposes CLI entry points used by tests and CI:

- `--search=<query>`
- `--resolve=<videoId>`
- `--ytdlp=<videoId>`
- `--play=<query>`
- `--mpris-smoke` / `--mpris-play=<query>`
- `--tools`
- `--smoke-test`

### `desktopApp/mpris`

Linux media integration is implemented directly on dbus-java, without a native
library:

- `MprisInterfaces` declares `org.mpris.MediaPlayer2` and
  `org.mpris.MediaPlayer2.Player` with their properties and methods.
- `MprisService` connects to the session bus, exports the object at
  `/org/mpris/MediaPlayer2` under `org.mpris.MediaPlayer2.vitune`, and mirrors
  player state through `PropertiesChanged` and `Seeked` signals.
- `MprisControls` is a callback record owned by the UI. Play/pause/stop and seek
  go straight to the player engine; next/previous move through the search-result
  queue.
- jpackage runtime images include `jdk.security.auth`, because dbus-java uses
  the JDK's EXTERNAL SASL implementation.
- On non-Linux systems, or when no session bus is available, the service simply
  stays disabled and the app continues normally.

## Android compatibility

The Android app is intentionally untouched. New modules are additive and are
built only when the `vitune.desktopOnly` property is absent. This keeps the
upstream Android build green while the shared layer grows.

## Runtime tools

Desktop streaming depends on three external binaries:

| Tool | Purpose |
| --- | --- |
| `yt-dlp` | Resolve a playable audio URL |
| `deno` | Solve YouTube's JavaScript player challenge for yt-dlp |
| `ffmpeg` | Decode audio into PCM for Java Sound |

`ToolLocator` looks in `VITUNE_*` environment variables, then bundled `tools/`
and `bin/` directories, then development directories, then `PATH`. Release
archives and installers put the binaries in the application's `lib/app/tools`
directory.

## Data flow for playback

```text
user clicks a song
        │
        ▼
InnertubeMusicService.searchSongs / resolveAudioStream
        │  (fallback: direct Innertube URL)
        ▼
YtDlp.getAudioUrl  ──► YouTube
        │
        ▼
FfmpegPlayerEngine.play(url)
        │
        ├─► ffmpeg -f s16le -ar 48000 -ac 2 pipe:1
        │
        └─► Java Sound SourceDataLine ──► speakers
```

Playback position is tracked by counting the PCM bytes written to the audio
line, so it advances without relying on FFmpeg progress output.
