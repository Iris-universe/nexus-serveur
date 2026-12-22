#!/bin/bash
# photos.sh NOM "x y z yaw pitch" [touche maintenue] … : place le joueur, prend la vue → /tmp/nexus-vue/planche.png
cd "$(dirname "$0")" || exit 1; V=/tmp/nexus-vue; L=(); export DISPLAY=:93
while [ $# -ge 2 ]; do
  n=$1; ./vue.sh cmd "tp Essai $2" >/dev/null; shift 2; t=; case "${1:-}" in +*) t=${1#+}; shift ;; esac
  sleep .6; [ -n "$t" ] && xdotool keydown "$t"; sleep 1.2; ./vue.sh photo "$n"; [ -n "$t" ] && xdotool keyup "$t"; L+=("$V/$n.png")
done
python3 - "$V/planche.png" "${L[@]}" <<'P'
import sys; from PIL import Image
f = [Image.open(x) for x in sys.argv[2:]]; c = 2 if len(f) > 1 else 1; w, h = f[0].size; o = Image.new("RGB", (w * c, h * -(-len(f) // c)))
for i, x in enumerate(f): o.paste(x, (i % c * w, i // c * h))
o.save(sys.argv[1])
P
