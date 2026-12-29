#!/bin/bash
# Dans le conteneur : les fonctions du script d'essai (lancer.sh).
export HOME=/tmp; cd /b
usine() { /banc/outils/usine --ecoute 127.0.0.1:$1 > /b/sortie/usine.log 2>&1 & USINE=$!; }
# unity JEU NOM ESSAI [options] : le jeu, avec BepInEx et le greffon, piloté ; son journal dans sortie/NOM.log
unity() { local j=$1 n=$2 e=$3; shift 3; local d; d=$(dirname "$(find /b/$j -name UnityPlayer.so | head -1)"); cp -r /b/greffon/. "$d/"; local x; x=$(find "$d" -maxdepth 1 \( -name '*.x86_64' -o -name Team-Capture \) | head -1); chmod +x "$x"; mkdir -p /b/sortie/$n
  mkdir -p "$d/BepInEx/config"; printf '[Logging.Console]\nEnabled = true\n[Preloader.Entrypoint]\nType = %s\n' "${ENTREE:-Application}" > "$d/BepInEx/config/BepInEx.cfg"
  (cd "$d"; NEXUS_SEUL=${SEUL-1} NEXUS_DOSSIER=/tmp/nx-$n ESSAI="$e" SORTIE=/b/sortie/$n DOORSTOP_ENABLED=1 DOORSTOP_MONO_DLL_SEARCH_PATH_OVERRIDE="$([ -d "$d/entiers" ] && echo "$d/entiers")" DOORSTOP_TARGET_ASSEMBLY="$d/BepInEx/core/BepInEx.Preloader.dll" LD_LIBRARY_PATH="$d" LD_PRELOAD=libdoorstop.so "$x" -screen-width ${L:-1280} -screen-height ${H:-720} -screen-fullscreen 0 -logFile - "$@" > /b/sortie/$n.log 2>&1); }
attendre() { local p; for p in $(jobs -rp); do [ "$p" = "$USINE" ] || wait $p; done; }
# le journal utile
montrer() { grep -av "Console\]\|Unity Log\]\|FMOD" /b/sortie/$1.log | grep -aE "essai\]|nexus|Nexus|Exception|^  at |Error" | cut -c1-330 | head -${2:-60}; }
source /b/bin/script.sh
