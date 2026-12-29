#!/bin/bash
# lancer.sh SORTIE SCRIPT JEU… : des jeux Unity avec le greffon, l'usine et des visiteurs, ensemble dans un conteneur sans réseau (RESEAU=bridge : avec), vraie carte graphique, écran virtuel.
#   nexus-banc prendre 30 hibou ; outils/unity/essai/lancer.sh SORTIE SCRIPT ~/.cache/nexus-jeux-unity/capture
# SCRIPT tourne dans le conteneur : unity JEU NOM "ESSAI" [options], usine PORT, visite … Un JEU est copié sur la machine d'essai, jamais modifié ici.
set -e; S=$(realpath -m "$1"); X=$(realpath "$2"); shift 2; R=$(cd "$(dirname "$0")/../../.." && pwd); D=nexus-banc/unity-$(basename "$R"); M=$(mktemp -d); mkdir -p "$S" $M/bin $M/greffon; U=$R/outils/unity
cp $U/essai/bin/{visite,vivant} $U/essai/dedans.sh $M/bin/; cp "$X" $M/bin/script.sh; cp -r ~/.cache/nexus-unity-ref/bepinex/{BepInEx,libdoorstop.so} $M/greffon/; mkdir -p $M/greffon/BepInEx/plugins; cp $U/greffon/bin/Release/NexusPortes.dll $U/essai/bin/Release/NexusEssai.dll $U/com.iris.nexus/Plugins/x86_64/libnexus_pont.so $M/greffon/BepInEx/plugins/; H=$(portable ssh-cmd); HO=$(portable hote)
portable "mkdir -p $D/bin $D/sortie $D/greffon && rm -rf $D/sortie/*"; rsync -a -e "$H" $M/bin/ $HO:$D/bin/; rsync -a --delete --exclude config --exclude cache -e "$H" $M/greffon/ $HO:$D/greffon/
for j in "$@"; do rsync -a -e "$H" "$j" $HO:$D/; done
portable "docker rm -f nxu-essai >/dev/null 2>&1; timeout ${DUREE:-60} docker run --rm --name nxu-essai --network ${RESEAU:-none} \$([ -e /dev/dri ] && echo --device /dev/dri; stat -c '--group-add %g' /dev/dri/* 2>/dev/null | sort -u | grep -v ' 0$') --security-opt seccomp=unconfined --shm-size 1g -e vblank_mode=0 -v ~/$D:/b -v ~/nexus-banc:/banc:ro nexus-banc bash /banc/outils/ecran.sh bash /b/bin/dedans.sh; docker rm -f nxu-essai >/dev/null 2>&1; docker run --rm -v ~/$D:/b nexus-banc chown -R \$(id -u):\$(id -g) /b" 2>&1 | grep -v "^$" || true
rsync -a -e "$H" $HO:$D/sortie/ "$S/"; rm -rf $M
