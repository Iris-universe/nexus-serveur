#!/bin/bash
# isole.sh ESSAI.py [ARGS…] : un essai de outils/ dans une boîte SANS RÉSEAU du PC d'essai (donc loin du vrai Tic), avec le jar et la liaison déjà compilés ici. BANC=1… pour en lancer plusieurs à la fois.
# Ex. nexus-banc sur dysno outils/banc-pc/isole.sh essai-tic-univers.py     (SANS_ENVOI=1 : ne renvoie pas les fichiers)
set -eo pipefail; cd "$(dirname "$0")/../.."; E=$(portable ssh-cmd); H=$(portable hote); N=$(basename "$PWD"); D=nexus-banc/isole-$N; A=$1; shift
if [ -z "$SANS_ENVOI" ]; then portable "mkdir -p $D/projets/$N/{lien,scene,mod/build} $D/nf"; rsync -a --delete -e "$E" outils "$H:$D/projets/$N/"; rsync -a --delete -e "$E" lien/dist "$H:$D/projets/$N/lien/"; rsync -a --delete -e "$E" mod/build/libs "$H:$D/projets/$N/mod/build/"; rsync -a --delete -e "$E" mod/src "$H:$D/projets/$N/mod/"
  rsync -a --delete --exclude .git -e "$E" ../univers-atelier ../univers-neant "$H:$D/projets/"; rsync -a --delete --exclude __pycache__ -e "$E" ~/idees/labo/tic-simple "$H:$D/"; rsync -a --exclude logs --exclude world --exclude crash-reports -e "$E" /tmp/nexus-inst/serveur/ "$H:$D/nf/"; if [ -d "/tmp/cargo-$N" ]; then rsync -a -e "$E" "/tmp/cargo-$N/" "$H:$D/bin/"; fi; fi
[ -z "$DEBUT" ] || exit 0
portable "docker run --rm --network none --name isole-$N-${BANC:-0} --user \$(id -u):\$(id -g) -e HOME=/tmp -e BANC=${BANC:-0} -e NF=/b/nf -e NID=/b/tic-simple -e BIN=/b/bin -e PYTHONDONTWRITEBYTECODE=1 -e PYTHONUNBUFFERED=1 -v ~/$D:/b -v ~/nexus-banc/freedoom:/prets:ro -v ~/nexus-banc/librequake:/quake:ro -w /b/projets/$N nexus-banc:latest python3 outils/$A $*"
