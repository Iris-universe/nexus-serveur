#!/bin/bash
# poser.sh : installe ou met à jour le service nexus-espace-temps (binaire compilé en --release : BIN=…, lieux du ploxion : DONNEES=…).
# Première fois : tire le secret partagé et le pose dans /etc/nexus-espace-temps.env ; à recopier dans voisins.json du serveur Minecraft, sous le nom « espace-temps ».
set -euo pipefail; cd "$(dirname "$0")"; D=/usr/local/lib/nexus-espace-temps; BIN=${BIN:?chemin de nexus-espace-temps}; DONNEES=${DONNEES:?dossier des lieux}; LIEN=${LIEN:-../../lien/dist/nexus-lien/linux-x64}
"$BIN" --donnees "$DONNEES" --sonde >/dev/null
sudo install -d $D/donnees/socle; sudo install -m 755 "$BIN" $D/nexus-espace-temps; sudo install -m 755 "$LIEN" $D/nexus-lien
sudo install -m 644 "$DONNEES"/*.b4 $D/donnees/; sudo install -m 644 "$DONNEES"/socle/*.s4 $D/donnees/socle/
[ ! -d "$DONNEES/station" ] || { sudo install -d $D/donnees/station; sudo install -m 644 "$DONNEES"/station/* $D/donnees/station/; }
[ -s /etc/nexus-espace-temps.env ] || sudo sh -c 'umask 077; printf "VOISIN=%s=%s\n" "'"${VOISIN_ID:-atelier}"'" "$(openssl rand -hex 32)" > /etc/nexus-espace-temps.env'
sudo install -m 644 nexus-espace-temps.service /etc/systemd/system/; sudo systemctl daemon-reload; sudo systemctl enable -q nexus-espace-temps; sudo systemctl restart nexus-espace-temps; sleep 3; systemctl is-active nexus-espace-temps
