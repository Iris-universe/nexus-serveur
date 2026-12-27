#!/bin/bash
# cargo.sh DOSSIER ARGS… : cargo sur le PC d'essai (24 cœurs sur DYSNO, et le disque du VPS reste libre), DOSSIER = scene, lien ou jeux/freedoom. RAPPORTE="fichier…" ramène ces fichiers de target/ dans /tmp/cargo-<copie>/.
# Ex. nexus-banc sur dysno outils/banc-pc/cargo.sh lien test --profile vite
set -eo pipefail; cd "$(dirname "$0")/../.."; E=$(portable ssh-cmd); H=$(portable hote); N=$(basename "$PWD"); D=nexus-banc/src-$N; C=$1; shift
portable "mkdir -p $D nexus-banc/cibles/$N"
rsync -a --delete --exclude target --exclude .git --exclude 'dist' -e "$E" scene lien jeux "$H:$D/"
portable "export PATH=\$HOME/.cargo/bin:\$PATH CARGO_TARGET_DIR=\$HOME/nexus-banc/cibles/$N/$(basename "$C"); cd $D/$C && cargo $(printf '%q ' "$@") 2>&1 | tail -${LIGNES:-40}"
for f in $RAPPORTE; do mkdir -p "/tmp/cargo-$N"; rsync -a -e "$E" "$H:nexus-banc/cibles/$N/$(basename "$C")/$f" "/tmp/cargo-$N/"; done
