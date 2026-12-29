#!/bin/bash
# logiciel.sh ouvrir NOM DOSSIER COMMANDE… | fermer NOM : une application seule dans sa boîte, sur un écran virtuel (TAILLE=1920x1080) ; ensuite : nexus-logiciel --bureau DOSSIER
#   La boîte : aucun réseau, disque en lecture seule, un dossier à elle en mémoire (vidé à la fin), aucun droit, mémoire et processus comptés. Une fois avant : docker build -t nexus-logiciel jeux/plat
set -e; N=nexus-logiciel-$2
case "$1" in
ouvrir) D=$(realpath -m "$3"); shift 3; docker rm -f "$N" >/dev/null 2>&1 || true; mkdir -p "$D"; rm -f "$D"/x/X7 "$D"/Xvfb_screen0; mkdir -p "$D/x"; chmod 700 "$D"; chmod 1777 "$D/x"
    docker run -d --name "$N" --network none --read-only --cap-drop ALL --security-opt no-new-privileges --user "$(id -u):$(id -g)" --memory 700m --memory-swap 700m --pids-limit 200 --cpus 2 --tmpfs /tmp:size=64m,mode=1777 --tmpfs "/chez:size=128m,mode=700,uid=$(id -u),gid=$(id -g)" -e HOME=/chez -e XDG_RUNTIME_DIR=/chez -e GSETTINGS_BACKEND=memory -e LANG=C.UTF-8 -e DISPLAY=:7 -v "$D:/ecran" -v "$D/x:/tmp/.X11-unix" nexus-logiciel \
        sh -c 'Xvfb :7 -screen 0 '"${TAILLE:-1920x1080}"'x24 -fbdir /ecran -nolisten tcp -ac & i=0; while [ ! -S /tmp/.X11-unix/X7 ] && [ $i -lt 50 ]; do sleep .1; i=$((i+1)); done; hsetroot -solid "#2b3b52"; openbox & sleep .5; while true; do "$@"; sleep 1; done' sh "$@" >/dev/null
    for i in $(seq 60); do [ -S "$D/x/X7" ] && [ -f "$D/Xvfb_screen0" ] && { sleep 1; echo "prêt : $D"; exit; }; sleep .2; done; docker logs --tail 20 "$N"; exit 1;;
fermer) docker rm -f "$N";;
*) sed -n 2,3p "$0";;
esac
