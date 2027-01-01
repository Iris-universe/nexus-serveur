#!/bin/bash
# poser.sh : installe ou met à jour l'univers des ploxions et son guet (BIN= : scene/…/release/lieux). Première fois : tire le secret dans /etc/nexus-lieux.env,
# à recopier dans voisins.json du serveur Minecraft : "ploxions": {"url": "http://127.0.0.1:26790", "cle": …, "discret": true}
set -euo pipefail; cd "$(dirname "$0")/../.."; D=/usr/local/lib/nexus-lieux; BIN=${BIN:?chemin du programme lieux}; LIEN=${LIEN:-lien/dist/nexus-lien/linux-x64}; P=mod/src/main/resources/assets/nexus/pages
sudo install -d $D/outils/lieux/lieux $D/$P; sudo install -m 755 "$BIN" $D/lieux; sudo install -m 755 "$LIEN" $D/nexus-lien; sudo install -m 644 outils/lieux/{relever.cjs,murs.js} $D/outils/lieux/; sudo install -m 644 $P/{ploxion,noyau}.js $D/$P/
sudo install -m 755 outils/lieux/guet.sh /usr/local/bin/nexus-lieux-guet; sudo install -d -o "$USER" /var/lib/nexus-lieux /var/lib/nexus-lieux/fiches
[ -s /etc/nexus-lieux.env ] || sudo sh -c 'umask 077; printf "VOISIN=%s=%s\n" "'"${VOISIN_ID:-atelier}"'" "$(openssl rand -hex 32)" > /etc/nexus-lieux.env'
sudo install -m 644 outils/lieux/nexus-lieux{,-guet}.service outils/lieux/nexus-lieux-guet.timer /etc/systemd/system/; sudo systemctl daemon-reload; sudo systemctl enable -q nexus-lieux; sudo systemctl enable -q --now nexus-lieux-guet.timer
[ -z "$(find /var/lib/nexus-lieux/fiches -name '*.json')" ] || sudo systemctl restart nexus-lieux; systemctl list-timers nexus-lieux-guet.timer --no-pager | sed -n 2p
