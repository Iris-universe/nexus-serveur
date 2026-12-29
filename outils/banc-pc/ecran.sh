#!/bin/bash
# Dans le conteneur, sur le PC d'essai : un écran virtuel en 1080p dessiné par la VRAIE carte graphique, sans toucher à l'écran de la machine, puis le jeu.
[ ! -f /banc/alsoft.conf ] || export ALSOFT_CONF=/banc/alsoft.conf   # les sons dans un fichier (essai-jeu.py)
export XDG_RUNTIME_DIR=/tmp/xdg; mkdir -p -m 700 $XDG_RUNTIME_DIR; mkdir -p -m 1777 /tmp/.X11-unix
weston --backend=headless --renderer=gl --width=1920 --height=1080 --xwayland --idle-time=0 --socket=wl-banc > /tmp/weston.log 2>&1 &
for i in $(seq 40); do ls /tmp/.X11-unix/X* >/dev/null 2>&1 && break; sleep .25; done
export DISPLAY=:$(ls /tmp/.X11-unix | head -1 | tr -d X); echo "$DISPLAY" > /tmp/ecran; [ $# -gt 0 ] || { glxinfo -B | grep -E "renderer string|version string|Video memory"; timeout 6 glxgears -geometry 1920x1080 2>&1 | tail -1; exit; }
exec "$@"
