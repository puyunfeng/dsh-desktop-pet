#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
APP_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"          # desktop/macosApp
DESKTOP_ROOT="$(cd "$APP_ROOT/.." && pwd)"        # desktop
WORKSPACE_ROOT="$(cd "$DESKTOP_ROOT/.." && pwd)"  # dsh-kmp

CONFIG="${CONFIG:-debug}"
if [[ "$CONFIG" == "release" ]]; then
  GRADLE_TASK=":shared:linkReleaseFrameworkMacosArm64"
  SWIFT_CONFIG="release"
  FRAMEWORK_DIR="$DESKTOP_ROOT/shared/build/bin/macosArm64/releaseFramework"
  SWIFT_BIN="$APP_ROOT/.build/release/DesktopPet"
else
  GRADLE_TASK=":shared:linkDebugFrameworkMacosArm64"
  SWIFT_CONFIG="debug"
  FRAMEWORK_DIR="$DESKTOP_ROOT/shared/build/bin/macosArm64/debugFramework"
  SWIFT_BIN="$APP_ROOT/.build/debug/DesktopPet"
fi

if [[ -d "/Applications/Xcode.app/Contents/Developer" ]]; then
  export DEVELOPER_DIR="${DEVELOPER_DIR:-/Applications/Xcode.app/Contents/Developer}"
fi
export GRADLE_USER_HOME="${GRADLE_USER_HOME:-$WORKSPACE_ROOT/.gradle-home}"

echo "[build] Kotlin framework: $GRADLE_TASK"
(cd "$DESKTOP_ROOT" && ./gradlew "$GRADLE_TASK" --console=plain)

if [[ ! -d "$FRAMEWORK_DIR/DesktopPetShared.framework" ]]; then
  echo "[build] Missing framework at $FRAMEWORK_DIR" >&2
  exit 1
fi

echo "[build] Swift app ($SWIFT_CONFIG)"
(cd "$APP_ROOT" && swift build -c "$SWIFT_CONFIG" \
  -Xswiftc -F -Xswiftc "$FRAMEWORK_DIR" \
  -Xlinker -F"$FRAMEWORK_DIR" \
  -Xlinker -framework -Xlinker DesktopPetShared \
  -Xlinker -rpath -Xlinker "@executable_path/../Frameworks")

if [[ ! -x "$SWIFT_BIN" ]]; then
  echo "[build] Missing Swift binary at $SWIFT_BIN" >&2
  exit 1
fi

APP="$APP_ROOT/build/DSH Desktop Pet.app"
rm -rf "$APP"
mkdir -p "$APP/Contents/MacOS" "$APP/Contents/Frameworks" "$APP/Contents/Resources"
cp "$SWIFT_BIN" "$APP/Contents/MacOS/DSH Desktop Pet"
cp -R "$FRAMEWORK_DIR/DesktopPetShared.framework" "$APP/Contents/Frameworks/"
cp "$APP_ROOT/Resources/Info.plist" "$APP/Contents/Info.plist"
xattr -dr com.apple.quarantine "$APP" 2>/dev/null || true
codesign --force --deep --sign - "$APP" >/dev/null 2>&1 || true

echo "[build] App: $APP"
