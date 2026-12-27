#!/bin/bash
# Le vrai jeu avec le modpack complet, comme chez un joueur, sans écran (:93), vers 127.0.0.1:26390 (serveur d'essai hors ligne).
# SEUL="slug slug" (ou SEUL=1 : aucun) : le mod du nexus et seulement ces mods, pour les serveurs nus de l'essai ; PORT= un autre serveur
# JEU= un autre dossier de jeu, NOM= un autre joueur, MONDE= un monde solo de ce dossier : pour deux jeux à la fois
# JAR= un autre mod que le dernier construit
# RES= taille de la fenêtre (1280x720)
# VUE= distance de vue en chunks (5), BEAU=1 : graphismes détaillés, NUAGES=true
# SON= volume, de 0.0 à 1.0 (0.0)
# FPS= images par seconde au plus (20) ; ECRAN= un autre écran virtuel que 93
# Il faut portablemc (pip install portablemc). Journal : /tmp/nexus-vue/client.log
R="$(cd "$(dirname "$0")/.." && pwd)"; PMC=${PMC:-$HOME/outils/xp-test-venv/bin/portablemc}; M=$HOME/.cache/nexus-client; V=/tmp/nexus-vue; J=$M/jeu; [ -z "${SEUL:-}" ] || J=$M/seul; J=${JEU:-$J}; NOM=${NOM:-Essai}; ALLER=(--join-server 127.0.0.1 --join-server-port ${PORT:-26390}); [ -z "${MONDE:-}" ] || ALLER=(--join-world "$MONDE"); mkdir -p $V $J/mods
python3 - "$R" "$J/mods" "${SEUL:-}" <<'P'
import json, os, sys, urllib.request, glob, shutil
r, d, seul = sys.argv[1:]; ok = set()
for m in json.load(open(r + "/serveur/mods.lock.json")).values():
    if (m["slug"] not in seul.split() if seul else m["cote"] == "serveur"): continue
    ok.add(m["fichier"]); f = os.path.join(d, m["fichier"])
    if not os.path.exists(f): urllib.request.urlretrieve(m["url"], f)
j = os.environ.get("JAR") or max(glob.glob(r + "/mod/build/libs/nexus-*.jar"), key=os.path.getmtime); shutil.copy(j, d); ok.add(os.path.basename(j))
for f in os.listdir(d):
    if f not in ok and os.path.isfile(os.path.join(d, f)): os.remove(os.path.join(d, f))
P
[ -n "${SEUL:-}" ] || cp -r "$R/serveur/client/." "$J/"
printf "tutorialStep:none\nonboardAccessibility:false\nskipMultiplayerWarning:true\njoinedFirstServer:true\nmaxFps:${FPS:-20}\nrenderDistance:${VUE:-5}\ngraphicsMode:${BEAU:-0}\nguiScale:2\nsoundCategory_master:${SON:-0.0}\nlang:fr_fr\npauseOnLostFocus:false\nrenderClouds:\"${NUAGES:-false}\"\n" > $J/options.txt
E=${ECRAN:-93}; pgrep -f "Xvfb :$E" >/dev/null || { Xvfb :$E -screen 0 1280x720x24 >/dev/null 2>&1 & sleep 1; }
export DISPLAY=:$E LIBGL_ALWAYS_SOFTWARE=1
export PYTHONUNBUFFERED=1; exec nice "$PMC" --main-dir "$M/mc" start neoforge::21.1.268 --mc-dir "$J" --jvm-arg=${MEMOIRE:--Xmx3G} --resolution ${RES:-1280x720} -u $NOM "${ALLER[@]}" > $V/${JOURNAL:-client}.log 2>&1
