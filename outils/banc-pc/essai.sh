#!/bin/bash
# essai.sh ESSAI.py [ARGUMENTS…] : un essai avec un vrai jeu (outils/essai-*.py), entièrement sur Hibou, dans un conteneur. À prendre quand quelqu'un joue sur nexus-mc : ici, l'essai ralentirait son serveur.
#   nexus-banc prendre 30 hibou ; outils/banc-pc/compiler.sh ; outils/banc-pc/banc.py libre ; outils/banc-pc/essai.sh essai-commun.py passe ; outils/banc-pc/banc.py rendre ; nexus-banc rendre
# Il emporte le dernier jar, les univers, et l'usine déjà compilée. Les photos reviennent dans /tmp/nexus-vue. COEURS=0-9
set -eo pipefail; cd "$(dirname "$0")/../.."; [ -n "${1:-}" ] && [ -f "outils/$1" ] || { sed -n 2,4p "$0"; exit 2; }
E=$(portable ssh-cmd); H=$(portable hote); D=nexus-banc/essai; T=${CARGO_TARGET_DIR:-$HOME/.cache/cargo-cibles/nexus-scene}; U=$(ls -t $T/{release,vite}/usine 2>/dev/null | head -1 || true); C=nexus-essai-x
portable "mkdir -p $D/{projets/nexus/mod/build/libs,cible/release,nf,vue,home/.cache/nexus-client}; docker image inspect nexus-essai >/dev/null 2>&1 || printf 'FROM nexus-banc\nUSER root\nRUN apt-get update && apt-get install -y --no-install-recommends xvfb && rm -rf /var/lib/apt/lists/*\nUSER jeu\n' | docker build -q -t nexus-essai -"
rsync -a --delete -e "$E" outils serveur "$H:$D/projets/nexus/"; rsync -a --delete -e "$E" "$(ls -t mod/build/libs/nexus-*.jar | head -1)" "$H:$D/projets/nexus/mod/build/libs/"; rsync -a --delete --exclude .git -e "$E" ../univers-atelier ../univers-neant "$H:$D/projets/"
rsync -a -e "$E" /tmp/nexus-inst/serveur/libraries "$H:$D/nf/"; [ -z "$U" ] || rsync -a -e "$E" "$U" "$H:$D/cible/release/usine"
trap 'portable "docker rm -f $C" >/dev/null 2>&1 || true' EXIT INT TERM
c=0; portable "docker rm -f $C >/dev/null 2>&1; docker run --rm --init --name $C --cpuset-cpus ${COEURS:-0-9} --shm-size 512m -e HOME=/e/home -e NF=/e/nf -e PMC=/opt/v/bin/portablemc -e CARGO_TARGET_DIR=/e/cible -e PYTHONUNBUFFERED=1 -v ~/$D:/e -v ~/nexus-banc/mc:/e/home/.cache/nexus-client/mc -v ~/$D/vue:/tmp/nexus-vue nexus-essai python3 /e/projets/nexus/outils/$*" || c=$?
mkdir -p /tmp/nexus-vue; rsync -a -e "$E" "$H:$D/vue/" /tmp/nexus-vue/ || true; exit $c
