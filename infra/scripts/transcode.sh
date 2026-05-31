#!/usr/bin/env bash
# ─────────────────────────────────────────────────────────────────────────────
#  ZYNC — DASH Transcoding Script
#
#  Usage:
#    ./transcode.sh <movieId> [mediaBasePath]
#
#  Arguments:
#    movieId       Movie ID (e.g. mov_abc123). Must match the ID in the database.
#    mediaBasePath Base path for media files. Default: ~/zync-media
#
#  Expects:
#    {mediaBasePath}/videos/{movieId}/source.mp4  ← input video
#
#  Produces:
#    {mediaBasePath}/dash/{movieId}/manifest.mpd  ← DASH manifest
#    {mediaBasePath}/dash/{movieId}/360p/         ← 640x360 @ 400k
#    {mediaBasePath}/dash/{movieId}/720p/         ← 854x480 @ 800k
#    {mediaBasePath}/dash/{movieId}/1080p/        ← 1280x720 @ 1500k
#
#  Prerequisites:
#    brew install ffmpeg
#
#  Example:
#    ./infra/scripts/transcode.sh mov_abc123
# ─────────────────────────────────────────────────────────────────────────────
set -euo pipefail

MOVIE_ID="${1:?Usage: transcode.sh <movieId> [mediaBasePath]}"
MEDIA_BASE="${2:-$HOME/zync-media}"

SOURCE_FILE="$MEDIA_BASE/videos/$MOVIE_ID/source.mp4"
OUTPUT_DIR="$MEDIA_BASE/dash/$MOVIE_ID"
MANIFEST="$OUTPUT_DIR/manifest.mpd"
LOG_FILE="$MEDIA_BASE/logs/transcode-$MOVIE_ID.log"

# ── Pre-flight checks ──────────────────────────────────────────────────────

if ! command -v ffmpeg &>/dev/null; then
    echo "ERROR: ffmpeg not found. Install with: brew install ffmpeg"
    exit 1
fi

if [ ! -f "$SOURCE_FILE" ]; then
    echo "ERROR: Source file not found: $SOURCE_FILE"
    echo "       Create directory and copy your video:"
    echo "       mkdir -p $MEDIA_BASE/videos/$MOVIE_ID"
    echo "       cp your-video.mp4 $SOURCE_FILE"
    exit 1
fi

# ── Setup output directories ───────────────────────────────────────────────

mkdir -p "$OUTPUT_DIR"
mkdir -p "$(dirname "$LOG_FILE")"

echo "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"
echo "  ZYNC Transcoding — $MOVIE_ID"
echo "  Source   : $SOURCE_FILE"
echo "  Output   : $OUTPUT_DIR"
echo "  Manifest : $MANIFEST"
echo "  Log      : $LOG_FILE"
echo "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"

# ── FFmpeg DASH transcoding ────────────────────────────────────────────────
#
#  Three video qualities + three matching audio streams.
#  Segment duration: 4 seconds (good balance for adaptive streaming).
#  Template + timeline: standard DASH approach for segment naming.
#

ffmpeg -y -i "$SOURCE_FILE" \
  -map 0:v -map 0:v -map 0:v \
  -map 0:a -map 0:a -map 0:a \
  -c:v libx264 -c:a aac \
  -b:v:0 1500k -s:v:0 1280x720 -profile:v:0 high    -b:a:0 128k \
  -b:v:1 800k  -s:v:1 854x480  -profile:v:1 main    -b:a:1 96k \
  -b:v:2 400k  -s:v:2 640x360  -profile:v:2 baseline -b:a:2 64k \
  -use_timeline 1 -use_template 1 \
  -seg_duration 4 \
  -init_seg_name 'init-$RepresentationID$.mp4' \
  -media_seg_name 'seg-$Number%05d$-$RepresentationID$.m4s' \
  -adaptation_sets "id=0,streams=v id=1,streams=a" \
  -f dash "$MANIFEST" \
  2>&1 | tee "$LOG_FILE"

EXIT_CODE=${PIPESTATUS[0]}

if [ $EXIT_CODE -eq 0 ]; then
    echo ""
    echo "✓ Transcoding complete: $MANIFEST"
    echo "  Files in output directory:"
    find "$OUTPUT_DIR" -name "*.mpd" -o -name "*.mp4" -o -name "*.m4s" | sort | head -20
else
    echo ""
    echo "✗ Transcoding FAILED (exit code $EXIT_CODE). Check log: $LOG_FILE"
    # Clean up partial output to avoid serving corrupt segments
    rm -f "$OUTPUT_DIR"/*.mpd "$OUTPUT_DIR"/*.mp4 "$OUTPUT_DIR"/*.m4s
    exit $EXIT_CODE
fi
