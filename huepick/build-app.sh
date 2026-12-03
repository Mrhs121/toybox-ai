#!/bin/bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"
cd "$ROOT"

APP_NAME="HuePick"
APP_BUNDLE=".build/$APP_NAME.app"
CONTENTS="$APP_BUNDLE/Contents"
MACOS_DIR="$CONTENTS/MacOS"
RESOURCES_DIR="$CONTENTS/Resources"

echo "Building $APP_NAME..."
BUILD_ARGS=(-c release --product "$APP_NAME")
if [[ "${HUEPICK_DISABLE_SWIFTPM_SANDBOX:-0}" == "1" ]]; then
    BUILD_ARGS+=(--disable-sandbox)
fi

if [[ "${HUEPICK_UNIVERSAL:-0}" == "1" ]]; then
    echo "Building universal binary (arm64 + x86_64)..."
    swift build "${BUILD_ARGS[@]}" \
        --triple arm64-apple-macosx14.0 \
        --scratch-path .build/arm64
    swift build "${BUILD_ARGS[@]}" \
        --triple x86_64-apple-macosx14.0 \
        --scratch-path .build/x86_64

    ARM_DIR="$(swift build "${BUILD_ARGS[@]}" \
        --triple arm64-apple-macosx14.0 \
        --scratch-path .build/arm64 \
        --show-bin-path)"
    X86_DIR="$(swift build "${BUILD_ARGS[@]}" \
        --triple x86_64-apple-macosx14.0 \
        --scratch-path .build/x86_64 \
        --show-bin-path)"

    mkdir -p .build/universal
    xcrun lipo -create \
        "$ARM_DIR/$APP_NAME" \
        "$X86_DIR/$APP_NAME" \
        -output ".build/universal/$APP_NAME"
    BINARY_PATH=".build/universal/$APP_NAME"
    xcrun lipo -info "$BINARY_PATH"
else
    swift build "${BUILD_ARGS[@]}"
    BIN_DIR="$(swift build "${BUILD_ARGS[@]}" --show-bin-path)"
    BINARY_PATH="$BIN_DIR/$APP_NAME"
fi

if [[ ! -f "Sources/HuePick/Resources/AppIcon.icns" ]]; then
    echo "AppIcon.icns is missing, generating it..."
    bash scripts/make-icon.sh
fi

echo "Creating app bundle..."
rm -rf "$APP_BUNDLE"
mkdir -p "$MACOS_DIR" "$RESOURCES_DIR"

cp "$BINARY_PATH" "$MACOS_DIR/$APP_NAME"
cp "Sources/HuePick/Resources/AppIcon.icns" "$RESOURCES_DIR/AppIcon.icns"
cp "Support/Info.plist" "$CONTENTS/Info.plist"
chmod 755 "$MACOS_DIR/$APP_NAME"
chmod 644 "$CONTENTS/Info.plist" "$RESOURCES_DIR/AppIcon.icns"

echo "Signing ad-hoc..."
codesign --force --sign - --timestamp=none "$APP_BUNDLE"

echo
echo "App bundle created at: $APP_BUNDLE"
echo "To run:     open $APP_BUNDLE"
echo "To install: cp -R $APP_BUNDLE /Applications/"
