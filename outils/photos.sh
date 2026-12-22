#!/bin/bash
# photos.sh : attend que le jeu soit là, prend les vues de la vitrine → /tmp/nexus-vue/planche.png
cd "$(dirname "$0")" || exit 1; V=/tmp/nexus-vue; L=""
for i in $(seq 40); do grep -q "Essai joined" $V/serveur.log /tmp/nexus-inst/boot.log 2>/dev/null && break; sleep 1; done
vue() { ./vue.sh cmd "tp Essai $2" >/dev/null; sleep 1.5; ./vue.sh photo "$1"; L="$L -i $V/$1.png"; }
./vue.sh cmd "item replace entity Essai weapon.mainhand with nexus:bion_gyro"; sleep 1
vue a "1.5 -59.6 -2.8 0 12"; vue b "6.5 -59.6 -2.4 0 15"; vue c "2.5 -57.5 -1 0 15"; vue d "-1.6 -58.6 -1.2 -55 30"
ffmpeg -loglevel error -y $L -filter_complex "xstack=inputs=4:layout=0_0|w0_0|0_h0|w0_h0" $V/planche.png
