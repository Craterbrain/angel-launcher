#!/usr/bin/env bash
# Refreshes plait-design/ from a checkout of the shared look (a separate project). Change it there, not here: this copy is
# in the repository so that Angel builds on its own. usage: tools/sync-plait-design.sh [path to plait-design]
set -euo pipefail
here="$(cd "$(dirname "$0")/.." && pwd)"
src="${1:-$here/../../plait-design}"
[ -d "$src/design/src/main" ] || { echo "plait-design not found at $src" >&2; exit 1; }
mkdir -p "$here/plait-design/src"
rsync -a --delete "$src/design/src/main/" "$here/plait-design/src/main/"
cp "$src/LICENSE" "$src/NOTICE" "$here/plait-design/"
