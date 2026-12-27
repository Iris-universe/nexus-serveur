#!/bin/bash
# poser.sh : installe ou met à jour le service nexus-librequake (binaire déjà compilé : BIN=…, moteur et niveaux : PRETS=…, voir moteur/preparer.sh).
# Première fois : tire le secret partagé et le pose dans /etc/nexus-librequake.env ; à recopier dans voisins.json du serveur Minecraft (voir docs/LIBREQUAKE.md).
set -euo pipefail; cd "$(dirname "$0")"; D=/usr/local/lib/nexus-librequake; PRETS=${PRETS:-$HOME/.cache/nexus-librequake/pret}; BIN=${BIN:?chemin de nexus-librequake}; LIEN=${LIEN:-../../lien/dist/nexus-lien/linux-x64}
sudo install -d $D; for f in "$BIN" "$PRETS/pont"; do sudo install -m 755 "$f" $D/; done; sudo install -m 755 "$LIEN" $D/nexus-lien
# les niveaux avec leurs licences (BSD) ; le moteur et les règles du jeu avec leurs sources (GPL)
sudo install -d $D/id1 $D/licences; sudo install -m 644 "$PRETS"/id1/*.pak $D/id1/; sudo install -m 644 "$PRETS"/licences/* $D/licences/
sudo install -m 644 "$PRETS"/{pont-sources.tar.gz,regles-sources.tar.gz} $D/
[ -s /etc/nexus-librequake.env ] || sudo sh -c 'umask 077; printf "VOISIN=%s=%s\nSALON=prive-%s\n" "'"${VOISIN_ID:-atelier}"'" "$(openssl rand -hex 32)" "$(openssl rand -hex 16)" > /etc/nexus-librequake.env'
sudo install -m 644 nexus-librequake.service /etc/systemd/system/; sudo systemctl daemon-reload; sudo systemctl enable -q nexus-librequake; sudo systemctl restart nexus-librequake; sleep 3; systemctl is-active nexus-librequake
