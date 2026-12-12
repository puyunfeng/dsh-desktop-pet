#!/usr/bin/env bash
set -euo pipefail
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
"$SCRIPT_DIR/build.sh"
open "$(cd "$SCRIPT_DIR/.." && pwd)/build/DSH Desktop Pet.app"
