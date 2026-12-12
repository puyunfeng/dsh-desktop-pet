#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
APP_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
VERSION="${DSH_WAKELAMP_VERSION:-1.1.0}"
OUT="$APP_ROOT/../dist/macos-arm64"
ARCHIVE="$OUT/DSH Wake Lamp.tar.gz"

CONFIG=release "$SCRIPT_DIR/build.sh"
mkdir -p "$OUT"
rm -f "$ARCHIVE"
tar -czf "$ARCHIVE" -C "$APP_ROOT/build" "DSH Wake Lamp.app"
SHA="$(shasum -a 256 "$ARCHIVE" | awk '{print $1}')"
printf 'version=%s\narchive=%s\nsha256=%s\n' "$VERSION" "$ARCHIVE" "$SHA"
