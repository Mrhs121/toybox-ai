#!/bin/bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
OUTPUT_DIR="$ROOT/Sources/HuePick/Resources"
TMP_DIR="$(mktemp -d /tmp/huepick-icon.XXXXXX)"
trap 'rm -rf "$TMP_DIR"' EXIT

echo "Drawing master icon..."
CLANG_MODULE_CACHE_PATH="$TMP_DIR/clang-module-cache" \
SWIFT_MODULE_CACHE_PATH="$TMP_DIR/swift-module-cache" \
swift "$ROOT/scripts/make-icon.swift" "$TMP_DIR/master.png"

sips -z 1024 1024 "$TMP_DIR/master.png" --out "$TMP_DIR/icon-1024.png" >/dev/null

ICONSET="$TMP_DIR/AppIcon.iconset"
mkdir -p "$ICONSET"

make_size() {
    local pixels="$1"
    local name="$2"
    sips -z "$pixels" "$pixels" "$TMP_DIR/icon-1024.png" --out "$ICONSET/$name" >/dev/null
}

make_size 16   icon_16x16.png
make_size 32   icon_16x16@2x.png
make_size 32   icon_32x32.png
make_size 64   icon_32x32@2x.png
make_size 128  icon_128x128.png
make_size 256  icon_128x128@2x.png
make_size 256  icon_256x256.png
make_size 512  icon_256x256@2x.png
make_size 512  icon_512x512.png
make_size 1024 icon_512x512@2x.png

mkdir -p "$OUTPUT_DIR"
iconutil -c icns "$ICONSET" -o "$OUTPUT_DIR/AppIcon.icns"
echo "Wrote $OUTPUT_DIR/AppIcon.icns"
