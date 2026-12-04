<div align="center">
    <img src="./app/src/main/ic_launcher-playstore.png" width="128" height="128" style="display: block; margin: 0 auto"/>
    <h1>ViTune</h1>
    <p>A cross-platform YouTube Music client for Android, Linux and Windows</p>
</div>

---

This repository is a fork of [bartoostveen/ViTune](https://github.com/bartoostveen/ViTune)
(which itself descends from [25huizengek1/ViTune](https://github.com/25huizengek1/ViTune)).
The upstream Android app stays intact; this fork adds a shared Kotlin layer and a
Compose Desktop application so the same music library can be used on a computer.

## Platform status

| Platform | Artifact | Status |
| --- | --- | --- |
| Android | APK (arm64-v8a, x86_64) | Working, same feature set as upstream |
| Linux x86_64 | `.tar.gz` and `.deb` | Early port: search, playback, bundled tools |
| Windows x86_64 | `.zip` and `.msi` | Early port: builds in CI, needs manual testing |
| Web / WASM | — | Planned |

The desktop app is an early port. Android remains the most complete client.
The current desktop build supports:

- YouTube Music search
- Stream resolution through yt-dlp (with Deno for JavaScript challenges)
- Playback through FFmpeg and Java Sound
- Optional cookies for age-restricted or bot-checked requests
- MPRIS2 media controls on Linux: play, pause, stop, next/previous, seek,
  volume and track metadata in the desktop media widget and lock screen
- Search results form the play queue, so MPRIS next/previous work while the
  window is in the background

Queue management, playlists, lyrics, offline cache, Windows media keys and
settings are still on the [roadmap](./todo.txt).

## Installation

Download the latest artifacts from the
[releases page](https://github.com/Tauseef666-ctrl/ViTune/releases).

### Android

Install the universal APK:

- `vitune-<version>-android-universal.apk` — contains both arm64-v8a and x86_64
  native libraries and works on phones, tablets and emulators

Release APKs are signed when the repository signing secrets are configured.
Otherwise CI publishes unsigned APKs that Android will refuse to install until
you sign them yourself.

### Linux

Use the `.deb` on Debian/Ubuntu:

```bash
sudo apt install ./vitune-<version>-linux-x86_64.deb
```

Or unpack the portable archive anywhere:

```bash
tar -xzf vitune-<version>-linux-x86_64.tar.gz
./ViTune/bin/ViTune
```

The archive and the `.deb` bundle `yt-dlp`, Deno and a static FFmpeg, so no
system packages are required beyond a desktop environment and Java Sound
support (`libasound2`).

On Linux, ViTune registers `org.mpris.MediaPlayer2.vitune` on the session bus.
Desktop shells such as GNOME, KDE, Cinnamon and Xfce show it in their media
widgets automatically. If the widget does not appear, make sure the app is
running inside a normal desktop session with a D-Bus session bus.

### Windows

Use the `.msi` installer or unpack the `.zip` and run `ViTune\ViTune.exe`.
The bundled `tools` directory contains `yt-dlp.exe`, `deno.exe` and
`ffmpeg.exe`.

Windows builds are produced by CI but have not been manually tested on a
physical Windows machine yet. Please report issues.

## YouTube cookies (desktop)

YouTube increasingly asks automated clients to prove they are not a bot.
yt-dlp works best with cookies exported from a browser you are signed in with.
Export them in Netscape format and place the file at:

- Linux: `~/.config/vitune/cookies.txt`
- Windows: `%APPDATA%\ViTune\cookies.txt`

Or point `VITUNE_COOKIES` at the file. Cookies stay on your machine and are
never uploaded.

On networks with broken IPv6 routing, yt-dlp can hang while fetching the watch
page. ViTune passes `--force-ipv4` by default; set `VITUNE_YTDLP_IPV6=1` to
keep IPv6 for IPv6-only machines.

## Build from source

### Prerequisites

- JDK 25
- Android SDK with platform 37.2, build-tools 37.0.0, NDK 30.0.16248370 and
  CMake 4.1.2 (only for the Android app)

The Gradle wrapper downloads Gradle itself.

### Desktop (Linux / Windows)

```bash
./gradlew -Pvitune.desktopOnly=true :desktopApp:run
```

`-Pvitune.desktopOnly=true` skips the Android-only modules, so no Android SDK is
needed. During development the app looks for `yt-dlp`, `deno` and `ffmpeg` in
`tools/`, `.toolchain/bin/`, the working directory and `PATH`. You can also set
`VITUNE_YTDLP`, `VITUNE_FFMPEG` and `VITUNE_TOOLS` explicitly.

Build a distributable and add the helper binaries:

```bash
./gradlew -Pvitune.desktopOnly=true :desktopApp:createDistributable
scripts/fetch-tools.sh          # Linux
# scripts/fetch-tools.ps1       # Windows (PowerShell)
```

The result is in `desktopApp/build/compose/binaries/main/app/ViTune`.

For Linux packages:

```bash
./gradlew -Pvitune.desktopOnly=true :desktopApp:packageDeb
```

For Windows, install [WiX Toolset 3](https://wixtoolset.org/) and run:

```powershell
./gradlew -Pvitune.desktopOnly=true :desktopApp:packageMsi
```

### Android

```bash
./gradlew :app:assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/`.

## Release process

Push a tag such as `v1.2.7`. The
[release workflow](./.github/workflows/release.yml) builds all platforms and
publishes a GitHub Release containing:

- Android APKs (universal, arm64-v8a + x86_64)
- Linux `.tar.gz` and `.deb`
- Windows `.zip` and `.msi`
- `SHA256SUMS`

Optional Android signing secrets:

- `ANDROID_KEYSTORE_BASE64` — base64 of the keystore file
- `ANDROID_KEYSTORE_PASSWORD`
- `ANDROID_KEYSTORE_ALIAS`

Version handling: tags drive the version name (`v1.2.7` becomes `1.2.7`).
`ANDROID_VERSION_CODE` defaults to the GitHub run number.

## Testing

See [TESTING.md](./TESTING.md) for the manual checklist and the CLI smoke
tests. CI covers shared unit tests, the Android debug APK, and a Linux desktop
bundle smoke test.

## Project layout

```text
app/                 Android application (upstream)
core/, compose/, providers/   upstream Android/shared modules
shared/core/         cross-platform models and utilities
shared/network/      search and stream resolution
shared/player/       playback engine abstraction + FFmpeg engine
desktopApp/          Compose Desktop application
scripts/             helper-binary download scripts
```

See [todo.txt](./todo.txt) for the full port plan and current progress.

## Acknowledgments

- [**bartoostveen/ViTune**](https://github.com/bartoostveen/ViTune) and
  [**25huizengek1/ViTune**](https://github.com/25huizengek1/ViTune) — the
  upstream Android application.
- [**YouTube-Internal-Clients**](https://github.com/zerodytrash/YouTube-Internal-Clients):
  A Python script that discovers hidden YouTube API clients. Just a research project.
- [**ionicons**](https://github.com/ionic-team/ionicons): Premium hand-crafted icons built by Ionic,
  for Ionic apps and web apps everywhere.
- [**Flaticon: Ilham Fitrotul Hayat**](https://www.flaticon.com/authors/ilham-fitrotul-hayat): the
  app's logo uses a music note icon.
- [**yt-dlp**](https://github.com/yt-dlp/yt-dlp), [**Deno**](https://deno.com/) and
  [**FFmpeg**](https://ffmpeg.org/) for making desktop playback possible.

## License

GPL-3.0. See [LICENSE](./LICENSE). All upstream copyright notices remain in
place; this fork is distributed under the same license.

## Disclaimer

This project and its contents are not affiliated with, funded, authorized, endorsed by, or in any
way associated with YouTube, Google LLC or any of its affiliates and subsidiaries.

Any trademark, service mark, trade name, or other intellectual property rights used in this project
are owned by the respective owners.
