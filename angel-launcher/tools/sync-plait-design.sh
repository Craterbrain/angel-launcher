#!/usr/bin/env bash
# Refreshes plait-design/ from a checkout of the shared look (a separate project). Change it there, not here: this copy is
# in the repository so that Angel builds on its own. usage: tools/sync-plait-design.sh [--check] [path to plait-design]
set -euo pipefail
here="$(cd "$(dirname "$0")/.." && pwd)"
check=false
if [[ "${1:-}" == --check ]]; then
  check=true
  shift
fi
src="${1:-$here/../../plait-design}"
[ -d "$src/design/src/main" ] || { echo "plait-design not found at $src" >&2; exit 1; }
if "$check"; then
  diff --brief --recursive "$src/design/src/main" "$here/plait-design/src/main" || status=$?
  for file in LICENSE NOTICE; do
    diff --brief "$src/$file" "$here/plait-design/$file" || status=$?
  done
  exit "${status:-0}"
fi
mkdir -p "$here/plait-design/src"
rsync -a --delete "$src/design/src/main/" "$here/plait-design/src/main/"
cp "$src/LICENSE" "$src/NOTICE" "$here/plait-design/"
