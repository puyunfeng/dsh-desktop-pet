#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SOURCE="${1:-$ROOT/desktop/dist}"
VERSION="${DSH_WAKELAMP_VERSION:-1.3.4}"
if [[ -n "${DSH_HOME:-}" ]]; then
  BASE="$DSH_HOME"
else
  BASE="$HOME/.dsh"
fi
DEST="$BASE/dsh-wakelamp/dist"

if [[ ! -d "$SOURCE" ]]; then
  echo "No desktop artifacts at $SOURCE" >&2
  echo "Build macOS with desktop/macosApp/scripts/package.sh (and Windows on Windows), then rerun." >&2
  exit 1
fi

mkdir -p "$DEST/macos-arm64" "$DEST/windows-x64"
chmod 700 "$BASE/dsh-wakelamp" "$DEST" 2>/dev/null || true

python3 - "$SOURCE" "$DEST" "$VERSION" <<'PY'
import hashlib, json, os, shutil, sys

source, dest, version = sys.argv[1], sys.argv[2], sys.argv[3]
platforms = {}
for platform in ("macos-arm64", "windows-x64"):
    candidates = [
        os.path.join(source, platform, "DSH Wake Lamp.tar.gz"),
        os.path.join(source, platform, "DSH Wake Lamp.zip"),
    ]
    artifact = next((path for path in candidates if os.path.isfile(path)), None)
    if artifact is None:
        continue
    target_dir = os.path.join(dest, platform)
    os.makedirs(target_dir, exist_ok=True)
    target = os.path.join(target_dir, os.path.basename(artifact))
    shutil.copy2(artifact, target)
    digest = hashlib.sha256(open(target, "rb").read()).hexdigest()
    platforms[platform] = {
        "path": os.path.relpath(target, dest).replace(os.sep, "/"),
        "sha256": digest,
        "kind": "tar.gz" if artifact.endswith(".tar.gz") else "zip",
    }

if not platforms:
    sys.exit("No platform artifacts found under " + source)

manifest = {"version": version, "platforms": platforms}
with open(os.path.join(dest, "manifest.json"), "w", encoding="utf-8") as handle:
    json.dump(manifest, handle, indent=2, ensure_ascii=False)
    handle.write("\n")
os.chmod(os.path.join(dest, "manifest.json"), 0o600)
print(json.dumps(manifest, indent=2, ensure_ascii=False))
PY

echo "Published desktop artifacts to $DEST"
