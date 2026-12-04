# Downloads the helper binaries that the desktop app needs at runtime.
#
# Usage: powershell -ExecutionPolicy Bypass -File scripts/fetch-tools.ps1 [-Destination <dir>]

param(
    [string]$Destination = "desktopApp/build/compose/binaries/main/app/ViTune/lib/app/tools",
    [string]$YtDlpVersion = "2026.11.23",
    [string]$DenoVersion = "v2.9.8",
    [string]$FfmpegUrl = "https://www.gyan.dev/ffmpeg/builds/ffmpeg-release-essentials.zip"
)

$ErrorActionPreference = "Stop"

New-Item -ItemType Directory -Force -Path $Destination | Out-Null
$tmp = Join-Path $env:TEMP ("vitune-tools-" + [guid]::NewGuid().ToString("N"))
New-Item -ItemType Directory -Force -Path $tmp | Out-Null

try {
    Write-Host "==> Downloading yt-dlp $YtDlpVersion"
    $ytDlp = Join-Path $Destination "yt-dlp.exe"
    Invoke-WebRequest -Uri "https://github.com/yt-dlp/yt-dlp/releases/download/$YtDlpVersion/yt-dlp.exe" -OutFile $ytDlp

    Write-Host "==> Downloading Deno $DenoVersion"
    $denoZip = Join-Path $tmp "deno.zip"
    Invoke-WebRequest -Uri "https://github.com/denoland/deno/releases/download/$DenoVersion/deno-x86_64-pc-windows-msvc.zip" -OutFile $denoZip
    Expand-Archive -Path $denoZip -DestinationPath (Join-Path $tmp "deno") -Force
    Copy-Item (Join-Path $tmp "deno\deno.exe") (Join-Path $Destination "deno.exe") -Force

    Write-Host "==> Downloading FFmpeg"
    $ffmpegZip = Join-Path $tmp "ffmpeg.zip"
    Invoke-WebRequest -Uri $FfmpegUrl -OutFile $ffmpegZip
    Expand-Archive -Path $ffmpegZip -DestinationPath (Join-Path $tmp "ffmpeg") -Force
    $ffmpeg = Get-ChildItem -Path (Join-Path $tmp "ffmpeg") -Filter "ffmpeg.exe" -Recurse | Select-Object -First 1
    Copy-Item $ffmpeg.FullName (Join-Path $Destination "ffmpeg.exe") -Force

    Write-Host "==> Versions"
    & $ytDlp --version
    & (Join-Path $Destination "deno.exe") --version | Select-Object -First 1
    & (Join-Path $Destination "ffmpeg.exe") -version | Select-Object -First 1
    Write-Host "==> Tools written to $Destination"
} finally {
    Remove-Item -Recurse -Force $tmp -ErrorAction SilentlyContinue
}
