#!/usr/bin/env bash
# feat/ntsync-test: the "Proton: New (test)" switch's GameNative Proton (com.jrees.wowcompanion.LabWine), for TEST builds only.
#
# Source: GameNative's official release https://github.com/GameNative/proton-wine/releases/tag/proton-11.0-3-20261226
# (built from commit c5be294: userspace ntsync via ntsync-android v0.2.0).
# The download (118,642,731 B) is checked against tools/components-lab-wine-upstream.sha256 (= GitHub's asset digest), then
# trimmed of its 32-bit Windows files by tools/trim_proton_i386.py (as our own Proton) into app/src/labwine/assets/bundled_components/,
# and the result checked against tools/components-lab-wine.sha256 (77,681,823 B). The trim's zstd level-19 output was made with
# Python 3.13.3 and the zstandard module 0.25.0 (as our own trimmed Proton); another zstd build may give other bytes: then the check fails and the pin must be renewed from a
# verified run (SOURCE_PROVENANCE.md).
#
# Usage: tools/fetch_lab_wine.sh [dir holding an already downloaded proton-11.0-3-arm64ec.wcp]
set -euo pipefail

REPO_DIR="$(cd "$(dirname "$0")/.." && pwd)"
DEST="$REPO_DIR/app/src/labwine/assets/bundled_components"
NAME=proton-11.0-3-arm64ec.wcp
URL="https://github.com/GameNative/proton-wine/releases/download/proton-11.0-3-20261226/$NAME"
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT

mkdir -p "$DEST"
if [ -n "${1:-}" ] && [ -s "$1/$NAME" ]; then
    cp "$1/$NAME" "$WORK/$NAME"
    echo "copied $NAME"
else
    curl -fL --retry 3 -o "$WORK/$NAME" "$URL"
    echo "downloaded $NAME"
fi
(cd "$WORK" && sha256sum -c "$REPO_DIR/tools/components-lab-wine-upstream.sha256")

PY=python3; command -v "$PY" >/dev/null 2>&1 || PY=python
"$PY" -I "$REPO_DIR/tools/trim_proton_i386.py" "$WORK/$NAME" --out "$DEST/$NAME.part"
mv "$DEST/$NAME.part" "$DEST/$NAME"
(cd "$DEST" && sha256sum -c "$REPO_DIR/tools/components-lab-wine.sha256")
