#!/bin/bash
# lancer.sh : des jeux Godot, l'usine et des visiteurs, ensemble dans un conteneur sans réseau d'une machine d'essai (vraie carte graphique, écran virtuel).
#   nexus-banc prendre 30 dysno ; nexus-banc sur dysno outils/godot/essai/lancer.sh SORTIE SCRIPT [JEU…]     JEU : un dossier de jeu Godot, déjà importé
# SCRIPT tourne dans le conteneur : /b/JEU, /b/sortie, /b/bin (visite, vivant, usine), et les fonctions godot (jeu, nom, essai) et usine (port).
set -e; S=$(realpath -m "$1"); X=$(realpath "$2"); shift 2; R=$(cd "$(dirname "$0")/../../.." && pwd); D=nexus-banc/godot-$(basename "$R"); T=${CARGO_TARGET_DIR:-$HOME/.cache/cargo-cibles/nexus-godot}/vite; M=$(mktemp -d); mkdir -p "$S" $M/bin
cp $T/examples/{visite,vivant} $R/outils/godot/essai/{essai.gd,dedans.sh} $M/bin/; cp "$X" $M/bin/script.sh; H=$(portable ssh-cmd | sed 's/^ssh/ssh/'); HO=$(portable hote)
portable "mkdir -p $D/bin $D/sortie && rm -rf $D/sortie/*"; rsync -a -e "$H" $M/bin/ $HO:$D/bin/; rsync -a --ignore-existing -e "$H" ~/.cache/godot/Godot_v4.8-stable_linux.x86_64 $HO:$D/bin/godot4
for j in "$@"; do n=$(basename "$j"); rsync -a --delete --exclude addons/nexus -e "$H" "$j/" $HO:$D/$n/; portable "mkdir -p $D/$n/addons/nexus/bin"; rsync -a -e "$H" $R/outils/godot/addons/nexus/ $HO:$D/$n/addons/nexus/; rsync -a -e "$H" $T/libnexus_godot.so $HO:$D/$n/addons/nexus/bin/; done
portable "docker rm -f nxg-essai >/dev/null 2>&1; timeout ${DUREE:-170} docker run --rm --name nxg-essai --network none \$([ -e /dev/dri ] && echo --device /dev/dri; stat -c '--group-add %g' /dev/dri/* 2>/dev/null | sort -u | grep -v ' 0$') --security-opt seccomp=unconfined --shm-size 1g -e vblank_mode=0 -v ~/$D:/b -v ~/nexus-banc:/banc:ro nexus-banc bash /banc/outils/ecran.sh bash /b/bin/dedans.sh; docker run --rm -v ~/$D:/b nexus-banc chown -R \$(id -u):\$(id -g) /b" 2>&1 | grep -v "^$\|godot-rust\|Godot Engine\|OpenGL API"
rsync -a -e "$H" $HO:$D/sortie/ "$S/"; rm -rf $M
