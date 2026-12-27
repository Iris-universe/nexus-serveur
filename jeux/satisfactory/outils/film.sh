#!/bin/bash
# film.sh DOSSIER SORTIE.mp4 : les images de « film » et leurs heures (temps.txt), en vidéo
set -euo pipefail; d=$1; t=$(mktemp); python3 - "$d" > "$t" <<'P'
import sys, pathlib
d = pathlib.Path(sys.argv[1]).resolve(); h = [float(x) for x in (d / "temps.txt").read_text().split()]; i = sorted(d.glob("*.png")); n = min(len(h), len(i))
for k in range(n): print(f"file '{i[k]}'\nduration {(h[k + 1] - h[k]) if k + 1 < n else .03:.4f}")
P
nice ffmpeg -loglevel error -y -f concat -safe 0 -i "$t" -r 30 -c:v libx264 -preset veryfast -crf 23 -pix_fmt yuv420p -movflags +faststart "$2"; rm "$t"; ls -l "$2"
