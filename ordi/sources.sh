#!/bin/bash
# sources.sh SORTIE.tar : tout ce qu'il faut pour refaire le Linux du jeu (archives d'origine, correctifs, réglages, scripts). La GPL le demande : à poser à côté du modpack.
set -euo pipefail; ICI=$(cd "$(dirname "$0")" && pwd); S=${ORDI_SRC:-$HOME/.cache/ordi/src}; T=${1:?où ?}; D=$(mktemp -d); trap 'rm -rf "$D"' EXIT
"$ICI/construire.sh" sources; mkdir "$D/nexus-linux"; cp -r "$ICI" "$D/nexus-linux/ordi"; mkdir "$D/nexus-linux/archives"; while read -r _ f _; do ln "$S/$f" "$D/nexus-linux/archives/" 2>/dev/null || cp "$S/$f" "$D/nexus-linux/archives/"; done < "$ICI/sources.txt"
printf 'Le Linux des ordinateurs du mod Nexus.\nRefaire : copier archives/* dans ~/.cache/ordi/src, puis ordi/construire.sh tout (dans un dossier qui a aussi mod/src/main/resources/ordi).\nLicences : ordi/rootfs/usr/share/licences.txt\n' > "$D/nexus-linux/LISEZMOI.txt"
tar cf "$T.p" -C "$D" --owner=0 --group=0 nexus-linux; mv "$T.p" "$T"; ls -la "$T"
