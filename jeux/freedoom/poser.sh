#!/bin/bash
# poser.sh : installe ou met à jour le service nexus-freedoom (binaire déjà compilé : BIN=…, moteur et niveaux : PRETS=…, voir moteur/preparer.sh).
# Première fois : tire le secret partagé et le pose dans /etc/nexus-freedoom.env ; à recopier dans voisins.json du serveur Minecraft (voir docs/JEU.md).
set -euo pipefail; cd "$(dirname "$0")"; D=/usr/local/lib/nexus-freedoom; PRETS=${PRETS:-$HOME/.cache/nexus-jeu/pret}; BIN=${BIN:?chemin de nexus-freedoom}; LIEN=${LIEN:-../../lien/dist/nexus-lien/linux-x64}
sudo install -d $D; for f in "$BIN" "$PRETS/pont"; do sudo install -m 755 "$f" $D/; done; sudo install -m 755 "$LIEN" $D/nexus-lien
# les niveaux avec leur licence ; le moteur avec ses sources (GPL)
sudo install -m 644 "$PRETS"/{freedoom1.wad,FREEDOOM-CREDITS.txt,FREEDOOM-LICENCE.txt,pont-sources.tar.gz} moteur/COPYING $D/
[ -s /etc/nexus-freedoom.env ] || sudo sh -c 'umask 077; printf "VOISIN=%s=%s\nSALON=prive-%s\n" "'"${VOISIN_ID:-atelier}"'" "$(openssl rand -hex 32)" "$(openssl rand -hex 16)" > /etc/nexus-freedoom.env'
sudo install -m 644 nexus-freedoom.service /etc/systemd/system/; sudo systemctl daemon-reload; sudo systemctl enable -q nexus-freedoom; sudo systemctl restart nexus-freedoom; sleep 3; systemctl is-active nexus-freedoom
