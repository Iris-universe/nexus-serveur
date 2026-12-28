#!/bin/bash
# Dans le conteneur : les fonctions du script d'essai (lancer.sh).
export HOME=/tmp; cd /b
usine() { /banc/outils/usine --ecoute 127.0.0.1:$1 > /b/sortie/usine.log 2>&1 & }
# godot JEU NOM ESSAI [options] : le jeu, piloté ; son journal dans sortie/NOM.log
godot() { local j=$1 n=$2 e=$3; shift 3; printf '[autoload]\nEssai="*res://essai_nexus.gd"\n' > /b/$j/override.cfg; cp /b/bin/essai.gd /b/$j/essai_nexus.gd; mkdir -p /b/sortie/$n; NEXUS_SEUL=${SEUL-1} NEXUS_DOSSIER=/tmp/nx-$n ESSAI="$e" SORTIE=/b/sortie/$n /b/bin/godot4 --path /b/$j --rendering-method ${RENDU:-gl_compatibility} --resolution ${TAILLE:-1280x720} "$@" > /b/sortie/$n.log 2>&1; }
montrer() { grep -E "essai\]|nexus|ERROR|WARN|at:|à " /b/sortie/$1.log | cut -c1-300 | head -${2:-60}; }
source /b/bin/script.sh
