#!/bin/bash
# film-tic.sh lancer [usine|freedoom] : le VRAI jeu, un serveur, un univers et un Tic D'ESSAI, tous dans une seule boîte SANS RÉSEAU (Hibou, sa puce graphique). Reste ouvert ; ensuite :
#   film-tic.sh fais FICHIER.py    exécuté là-bas (film-tic.py : tout essai-tic-univers.py, plus tp, photo, film, route)     film-tic.sh photos DOSSIER     film-tic.sh journal     film-tic.sh arreter
# Ex. nexus-banc prendre 30 hibou ; outils/banc-pc/banc.py libre ; … ; nexus-banc rendre
set -eo pipefail; cd "$(dirname "$0")/../.."; E=$(portable ssh-cmd); H=$(portable hote); N=$(basename "$PWD"); D=nexus-banc/isole-$N; B=film-$N
case $1 in
lancer) DEBUT=1 outils/banc-pc/isole.sh ''; portable envoyer /tmp/banc-pc/pilote.jar nexus-banc/pilote-tic.jar >/dev/null; portable envoyer outils/banc-pc/ecran.sh nexus-banc/outils/ecran.sh >/dev/null
  portable "docker rm -f $B >/dev/null 2>&1; cd ~/$D; rm -rf film; mkdir film; G=\$(stat -c %g /dev/dri/* 2>/dev/null | sort -u | grep -v ^0 | sed 's/^/--group-add /' | tr '\n' ' '); docker run -d --name $B --network none --device /dev/dri \$G --security-opt seccomp=unconfined --shm-size 512m -e vblank_mode=0 -e BANC=0 -e NF=/b/nf -e NID=/b/tic-simple -e BIN=/b/bin -e PYTHONUNBUFFERED=1 -e PYTHONDONTWRITEBYTECODE=1 -v ~/$D:/b -v ~/nexus-banc:/banc -v ~/nexus-banc/freedoom:/prets:ro -w /b/projets/$N nexus-banc bash /banc/outils/ecran.sh python3 outils/film-tic.py ${2:-usine}";;
fais) portable envoyer "$2" "$D/film/o.tmp" >/dev/null; portable "cd ~/$D/film; rm -f dit.txt; mv o.tmp ordre.py; for i in \$(seq 500); do [ -f dit.txt ] && break; sleep .2; done; cat dit.txt";;
photos) mkdir -p "$2"; rsync -a -e "$E" --include '*.png' --include '*.mp4' --exclude '*' "$H:$D/film/" "$2/"; ls -la "$2";;
journal) portable "docker logs --tail ${2:-40} $B 2>&1";;
arreter) portable "docker rm -f $B";;
*) sed -n 2,4p "$0";;
esac
