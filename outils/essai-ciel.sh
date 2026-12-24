#!/bin/bash
# essai-ciel.sh demarrer | jeu (relance seulement le jeu) | cmd "…" … | taper "/ciel trame" | vue NOM "x y z yaw pitch" (y : sol+3 pour trois blocs au-dessus du sol) [heure] | planche NOM… | arreter : un vrai monde naturel (graine du serveur), tout le modpack, pour regarder le ciel, les minerais et les ruines.
# Prendre le banc avant (nexus-banc). Monde gardé dans /tmp/nexus-ciel, captures dans /tmp/nexus-vue. RES, VUE (12), JAR comme vrai-client.sh ; NEUF=1 : un monde neuf
cd "$(dirname "$0")/.." || exit 1; S=/tmp/nexus-ciel; V=/tmp/nexus-vue; R="python3 outils/rcon.py 26391 essai"; export PATH=/usr/lib/jvm/java-21-openjdk-amd64/bin:$PATH DISPLAY=:93
client() { pkill -f 'nexus-client/mc'; sleep 1; echo --- >> $S/boot.log; : > $V/client.log; RES=${RES:-1280x720} VUE=${VUE:-10} BEAU=1 NUAGES=true FPS=${FPS:-30} setsid nohup outils/vrai-client.sh > $V/lance.log 2>&1 < /dev/null & }
serveur() { rm -f $S/mods/nexus-*; cp "${JAR:-$(ls -t mod/build/libs/nexus-*.jar | head -1)}" $S/mods/; U=${UNIVERS:-../univers-atelier}; python3 outils/univers.py poser "$U" $S >/dev/null || exit 1; (cd $S; setsid nohup nice ./run.sh nogui > $S/boot.log 2>&1 < /dev/null &); }
attendre() { for i in $(seq 150); do sleep 1; tac $S/boot.log | sed '/^---$/q' | grep -q 'Essai joined' && { echo "entré en $i s"; $R "gamerule doDaylightCycle false" "gamerule doWeatherCycle false" "op Essai" >/dev/null; return 0; }; grep -qE 'Crash report saved|Failed to load|Connection refused|Exception in thread "main"' $V/client.log && break; done; tail -n 4 $S/boot.log | cut -c1-300; tail -n 6 $V/client.log | cut -c1-300; return 1; }
case "$1" in
  demarrer|relancer)
    $R stop >/dev/null 2>&1; sleep 2; [ -z "${NEUF:-}" ] || rm -rf $S/world
    if [ ! -d $S/libraries ]; then mkdir -p $S; cp -r /tmp/nexus-inst/serveur/{libraries,run.sh,user_jvm_args.txt,eula.txt} $S/; fi
    python3 outils/pack.py serveur $S/mods >/dev/null || exit 1
    printf 'online-mode=false\nenforce-secure-profile=false\nserver-port=26390\nserver-ip=127.0.0.1\nlevel-seed=nexus\ngamemode=creative\nforce-gamemode=true\nspawn-protection=0\nview-distance=12\nsimulation-distance=5\nallow-flight=true\nspawn-monsters=false\nenable-rcon=true\nrcon.port=26391\nrcon.password=essai\nsync-chunk-writes=false\n' > $S/server.properties
    serveur; for i in $(seq 100); do sleep 1; grep -q 'Done (' $S/boot.log && break; grep -q 'unexpected exception' $S/boot.log && { grep -m1 -A1 'unexpected exception' $S/boot.log | cut -c1-300; pkill -KILL -f "$S/" ; exit 1; }; done; client
    attendre ;;
  jeu) client; attendre ;;
  cmd) shift; $R "$@" ;;
  taper) xdotool key t; sleep 1; xdotool type --delay 40 "$2"; sleep .5; xdotool key Return; sleep 2 ;;
  vue) set -- "$1" "$2" "$(echo "$3" | sed -E 's/^([-0-9]+) sol\+([0-9]+) ([-0-9]+) (.*)/\1 0 \3 positioned over motion_blocking run tp Essai ~ ~\2 ~ \4/')" "${4:-}"; case "$3" in *over*) O=$3; X=${O%% *}; Z=$(echo "$O" | cut -d" " -f3); $R "execute in minecraft:overworld run tp Essai $X 200 $Z" >/dev/null; for i in $(seq 20); do sleep .7; $R "execute in minecraft:overworld positioned $O" | grep -q Tele && break; done ;; *) $R "execute in minecraft:overworld run tp Essai $3" >/dev/null ;; esac; [ -z "$4" ] || $R "time set $4" >/dev/null;  sleep ${ATTENDRE:-3}; ffmpeg -loglevel error -y -f x11grab -video_size ${RES:-1280x720} -i :93 -frames:v 1 "$V/$2.png" ;;
  planche) shift; n=$1; shift; python3 - "$V" "$n" "$@" <<'P'
import sys; from PIL import Image
v, n, *l = sys.argv[1:]; f = [Image.open(f"{v}/{x}.png").convert("RGB") for x in l]; c = 2 if len(f) > 1 else 1; w, h = f[0].size; o = Image.new("RGB", (w * c, h * -(-len(f) // c)))
for i, x in enumerate(f): o.paste(x, (i % c * w, i // c * h))
o.save(f"{v}/{n}.png")
P
  ;;
  arreter) $R stop; pkill -f 'nexus-client/mc'; sleep 3 ;;
  *) sed -n 2,3p "$0" ;;
esac
