#!/bin/bash
# poser.sh : installe ou met à jour le service nexus-briques (BIN=… : le programme compilé). La sauvegarde reste ; retirer : systemctl disable --now nexus-briques
set -euo pipefail; cd "$(dirname "$0")"; D=/usr/local/lib/nexus-briques; BIN=${BIN:-$HOME/.cache/cargo-cibles/nexus-briques/vite/nexus-briques}
sudo install -d $D; sudo install -m 755 "$BIN" $D/; sudo install -m 644 hote.js univers.js $D/; sudo install -m 644 nexus-briques.service /etc/systemd/system/
sudo systemctl daemon-reload; sudo systemctl enable -q nexus-briques; sudo systemctl restart nexus-briques; sleep 5; systemctl is-active nexus-briques; sudo journalctl -u nexus-briques -n 3 -o cat --no-pager
