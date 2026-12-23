#!/bin/bash
# Jouer comme un joueur qui découvre : monde normal, survie, modpack complet, sans écran.  essai-survie.sh [neuf] (neuf : monde effacé) ; puis vue.sh cmd|photo|touche|viser
# Le serveur reste dans /tmp/survie : on peut l'arrêter et reprendre sa partie. Avant : nexus-banc prendre.
cd "$(dirname "$0")/.." || exit 1; D=/tmp/survie; S=$D/serveur; V=/tmp/nexus-vue; mkdir -p $D $V
export PATH=/usr/lib/jvm/java-21-openjdk-amd64/bin:$PATH
[ -d $S ] || rsync -a --exclude world --exclude logs --exclude crash-reports --exclude univers.avant --exclude nexus /tmp/nexus-inst/serveur/ $S/ || exit 1
sed -i 's/^level-type=.*/level-type=minecraft\\:normal/; s/^level-seed=.*/level-seed=nexus/; s/^gamemode=.*/gamemode=survival/; s/^view-distance=.*/view-distance=6/; s/^enforce-secure-profile=.*/enforce-secure-profile=false/' $S/server.properties
pkill -f 'nexus-client/mc'; python3 outils/rcon.py 26391 essai stop 2>/dev/null; for i in $(seq 20); do ss -ltn | grep -q ':26390 ' || break; sleep 1; done
[ "${1:-}" != neuf ] || rm -rf $S/world $S/nexus
python3 outils/pack.py serveur $S/mods >/dev/null || exit 1; rm -f $S/mods/*.retire $S/mods/nexus-*; cp "$(ls -t mod/build/libs/nexus-*.jar | head -1)" $S/mods/
python3 outils/univers.py poser "${UNIVERS:-../univers-atelier}" $S || exit 1
(cd $S; setsid nohup nice ./run.sh nogui > $D/boot.log 2>&1 < /dev/null &)
: > $V/client.log; setsid nohup outils/vrai-client.sh > $V/lance.log 2>&1 < /dev/null &
for i in $(seq 100); do sleep 1; grep -q 'Essai joined' $D/boot.log && { echo "entré en $i s"; exit 0; }; grep -qE 'pre-loading phase|MixinApplyError|Crash report saved|Failed to load' $V/client.log $D/boot.log && break; done
echo "pas encore entré : $(tail -1 $V/client.log | cut -c1-200)"; exit 1
