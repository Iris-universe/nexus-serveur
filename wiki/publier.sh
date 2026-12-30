#!/bin/bash
# publier.sh : refait https://nexus.januscraft.com depuis dist/serveur (ce que les joueurs reçoivent) et l'échange d'un coup. Lancé par outils/publier.sh à chaque version ; à la main après un changement de texte ou de scène.
#   Si une image manque, si un lien est mort ou si quelque chose de privé fuit, le site en ligne reste celui d'avant.
#   SERVEUR=… un autre dossier que dist/serveur
set -euo pipefail; cd "$(dirname "$0")/.."; O=/srv/nexus-wiki; [ -d "$O" ] || { echo "pas de site ici ($O)"; exit 0; }
S=(); [ ! -e ~/.config/nexus-site ] || S=(--sources "$(cat ~/.config/nexus-site).dl/Nexus-linux-sources.tar"); L=(); ! command -v lourd >/dev/null || L=(lourd)
exec "${L[@]}" nice python3 wiki/fabriquer.py "$O/site" --serveur "${SERVEUR:-dist/serveur}" "${S[@]}"
