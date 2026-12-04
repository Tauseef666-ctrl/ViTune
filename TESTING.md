# Testing ViTune

This checklist covers the cross-platform fork. Run the automated checks first,
then the manual steps for the platform you are testing.

## Automated checks

```bash
# Shared models, network and player tests
./gradlew -Pvitune.desktopOnly=true \
  :shared:core:test :shared:network:test :shared:player:test :desktopApp:test

# Android debug build (requires the Android SDK)
./gradlew :app:assembleDebug
```

CI runs the same jobs on every push and pull request. See
`.github/workflows/ci.yml`.

## Desktop CLI smoke tests

These commands work with both the development build and the packaged app. From
the repository root:

```bash
# Verify that the bundled yt-dlp/FFmpeg can be found
./gradlew -Pvitune.desktopOnly=true :desktopApp:run --args='--tools'

# Live YouTube Music search
./gradlew -Pvitune.desktopOnly=true :desktopApp:run --args='--search=lofi'

# Resolve a stream through yt-dlp
./gradlew -Pvitune.desktopOnly=true :desktopApp:run --args='--ytdlp=dQw4w9WgXcQ'

# Resolve and play for twelve seconds
./gradlew -Pvitune.desktopOnly=true :desktopApp:run --args='--play=lofi'

# Export the MPRIS service on an isolated session bus
dbus-run-session -- ./gradlew -Pvitune.desktopOnly=true \
  :desktopApp:run --args='--mpris-smoke'
```

Expected output:

- `--tools` prints `TOOLS executable=... ffmpeg=...`
- `--search` prints `SEARCH_OK <count>` followed by rows
- `--ytdlp` prints `YTDLP_OK <url>` (or `YTDLP_NULL` if YouTube blocks the request)
- `--play` prints `PLAYING` states with an advancing position and finally
  `PLAY_OK advanced=true`
- `--mpris-smoke` prints `MPRIS_OK org.mpris.MediaPlayer2.vitune`

For packaged builds, replace the Gradle command with the launcher:

```bash
desktopApp/build/compose/binaries/main/app/ViTune/bin/ViTune --tools
```

Set `VITUNE_YTDLP_DEBUG=1` to print the exact yt-dlp command, exit code and
output. Use `VITUNE_COOKIES` or `~/.config/vitune/cookies.txt` if YouTube asks
for bot verification. `VITUNE_YTDLP_IPV6=1` keeps IPv6 enabled; the default is
`--force-ipv4` because broken IPv6 routing makes yt-dlp hang.

To exercise MPRIS playback and controls on a private bus, run the packaged app
with a hold time, then use `gdbus` from another shell:

```bash
dbus-run-session -- bash -c '
  desktopApp/build/compose/binaries/main/app/ViTune/bin/ViTune \
    --mpris-play=lofi --mpris-hold=30000 &
  sleep 15
  gdbus call --session --dest org.mpris.MediaPlayer2.vitune \
    --object-path /org/mpris/MediaPlayer2 \
    --method org.freedesktop.DBus.Properties.Get \
    org.mpris.MediaPlayer2.Player PlaybackStatus
  gdbus call --session --dest org.mpris.MediaPlayer2.vitune \
    --object-path /org/mpris/MediaPlayer2 \
    --method org.mpris.MediaPlayer2.Player.Pause
  wait
'
```

## Linux manual checklist

- [ ] App window opens and is resizable.
- [ ] Search returns results within a few seconds.
- [ ] Clicking a song starts playback and the position advances.
- [ ] Pause and resume work.
- [ ] The desktop media widget shows ViTune, the track title, artist and artwork.
- [ ] Play/pause and stop work from the media widget.
- [ ] Seeking from the media widget moves playback and updates the player bar.
- [ ] The volume control in the media widget changes playback volume.
- [ ] After playing a search result, next/previous move through the search results.
- [ ] Closing the window stops playback, removes the MPRIS entry and exits cleanly.
- [ ] The `.deb` installs, appears in the application menu and launches.
- [ ] The portable `.tar.gz` runs from a different directory.
- [ ] `SHA256SUMS` verifies the downloaded artifacts.

## Windows manual checklist

- [ ] The `.msi` installs and creates a Start Menu entry.
- [ ] The `.zip` runs without Java installed system-wide.
- [ ] Search and playback work.
- [ ] `%APPDATA%\ViTune\cookies.txt` is picked up when present.
- [ ] Windows Defender does not block `yt-dlp.exe`, `deno.exe` or `ffmpeg.exe`.
- [ ] Uninstalling removes the application but keeps user cookies/settings.

## Android manual checklist

- [ ] Debug APK installs on a device or emulator.
- [ ] Search, playback and background playback work.
- [ ] Existing upstream features (lyrics, playlists, downloads) still work.
- [ ] Release APK installs (only if signed with a known key).

## Release verification

After a tag build finishes:

1. Download every file from the GitHub Release.
2. Run `sha256sum -c SHA256SUMS` on Linux (or compare with
   `Get-FileHash` on Windows).
3. Install at least one artifact per platform.
4. Confirm the version shown by the app matches the tag.
