#!/usr/bin/env bash
# Downloads the helper binaries that the desktop app needs at runtime.
#
# Usage: scripts/fetch-tools.sh [destination-directory]
#
# The destination defaults to the current app distribution layout used by
# Compose Desktop. CI overrides it after `createDistributable` has run.
set -euo pipefail

DEST="${1:-desktopApp/build/compose/binaries/main/app/ViTune/lib/app/tools}"
YTDLP_VERSION="${YTDLP_VERSION:-2026.11.23}"
DENO_VERSION="${DENO_VERSION:-v2.9.8}"
FFMPEG_URL="${FFMPEG_URL:-https://johnvansickle.com/ffmpeg/releases/ffmpeg-release-amd64-static.tar.xz}"

mkdir -p "$DEST"
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT

echo "==> Downloading yt-dlp $YTDLP_VERSION"
curl -fL --retry 3 --retry-delay 2 \
    "https://github.com/yt-dlp/yt-dlp/releases/download/${YTDLP_VERSION}/yt-dlp" \
    -o "$DEST/yt-dlp"
chmod +x "$DEST/yt-dlp"

echo "==> Downloading Deno $DENO_VERSION"
curl -fL --retry 3 --retry-delay 2 \
    "https://github.com/denoland/deno/releases/download/${DENO_VERSION}/deno-x86_64-unknown-linux-gnu.zip" \
    -o "$TMP/deno.zip"
unzip -q -o "$TMP/deno.zip" -d "$TMP/deno"
cp "$TMP/deno/deno" "$DEST/deno"
chmod +x "$DEST/deno"

echo "==> Downloading static FFmpeg"
curl -fL --retry 3 --retry-delay 2 "$FFMPEG_URL" -o "$TMP/ffmpeg.tar.xz"
tar -xJf "$TMP/ffmpeg.tar.xz" -C "$TMP"
FFMPEG_BIN="$(find "$TMP" -type f -name ffmpeg -perm -u+x | head -n 1)"
cp "$FFMPEG_BIN" "$DEST/ffmpeg"
chmod +x "$DEST/ffmpeg"

echo "==> Providing a default cookies placeholder note"
cat > "$DEST/README-cookies.txt" <<'EOF'
ViTune uses yt-dlp to resolve YouTube Music streams. If YouTube asks you to
confirm you are not a bot, export your browser cookies in Netscape format and
place them at:

  ~/.config/vitune/cookies.txt      (Linux)
  %APPDATA%\ViTune\cookies.txt     (Windows)

or point VITUNE_COOKIES at the file.
EOF

echo "==> Versions"
"$DEST/yt-dlp" --version
"$DEST/deno" --version | head -n 1
"$DEST/ffmpeg" -version | head -n 1
echo "==> Tools written to $DEST"
