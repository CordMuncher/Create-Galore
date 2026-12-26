#!/usr/bin/env bash
# A film of what moves, at its real speed: clip.sh OUT.mp4 [SECONDS, default 5] [WIDTH, default 960]
# Go to the view first, with a copy of the pack that sync.sh made with STEP=24 loaded (rig.py do "pack NAME"): each
# frame the rig draws then counts as a 24th of a second to the pack, and this saves them one after the other. (The
# game itself goes on at its own pace, so mobs, smoke and the clouds, which follow the game's clock, run fast.)
set -euo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"
OUT="$(realpath -m "$1")"
N=$(( ${2:-5} * 24 ))
TMP="$(mktemp -d)"
orders=("hud off")
for i in $(seq -w 1 "$N"); do orders+=("shot $TMP/$i.png" "chunks 1"); done
python3 "$HERE/rig.py" do "${orders[@]}" > /dev/null
ffmpeg -loglevel error -y -framerate 24 -pattern_type glob -i "$TMP/*.png" -vf "scale=${3:-960}:-2:flags=area" -c:v libx264 -crf 20 -pix_fmt yuv420p "$OUT"
rm -r "$TMP"
echo "$OUT"
