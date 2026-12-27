#!/bin/bash
# banc.sh : serveur avec un mod, vrai jeu sans ce mod.  banc.sh serveur MOD… | jeu | cmd "…" | photo NOM | touche … | arreter
# Serveur 127.0.0.1:26490 (hors ligne), rcon 26491, écran virtuel :94. Mods dans ~/.cache/universel/mods/<nom>/ (mods.py).
R="$(cd "$(dirname "$0")" && pwd)"; C=$HOME/.cache/universel; S=$C/serveur; J=$C/jeu; V=$C/vues; mkdir -p $S/mods $J/mods $V; E=94
JAR="${JAR:-$R/build/libs/universel-0.1.0.jar}"; JAVA=/usr/lib/jvm/java-21-openjdk-amd64/bin; cmd() { NEXUS_RCON=essai python3 "$R/../../outils/rcon.py" 26491 "$@"; }
case "$1" in
  serveur) shift
    [ -e $S/libraries ] || ln -s /tmp/nexus-inst/serveur/libraries $S/libraries
    rm -rf $S/mods $S/world $S/logs; mkdir -p $S/mods; for m in "$@"; do cp --update=none $C/mods/$m/*.jar $S/mods/; done; cp $JAR $S/mods/; echo eula=true > $S/eula.txt
    printf 'online-mode=false\nserver-port=26490\nserver-ip=127.0.0.1\nlevel-type=minecraft\\:flat\nspawn-protection=0\ngamemode=creative\nview-distance=5\nsimulation-distance=4\nenforce-secure-profile=false\nallow-flight=true\ngenerate-structures=false\nenable-rcon=true\nrcon.port=26491\nrcon.password=essai\nmax-tick-time=-1\n' > $S/server.properties
    cd $S; A=$(ls libraries/net/neoforged/neoforge/*/unix_args.txt | tail -1); (setsid nohup nice $JAVA/java -Xmx1500m @$A nogui > $C/serveur.log 2>&1 < /dev/null & echo $! > $C/serveur.pid)
    for i in $(seq 110); do sleep 1; grep -q 'RCON running' $C/serveur.log && break; kill -0 $(cat $C/serveur.pid) 2>/dev/null || break; done
    grep -hE 'Done \(|MESURE|Failed to start|Crash report|requires|LICENCE' $C/serveur.log | cut -c1-900 ;;
  jeu) rm -f $J/mods/*; cp $JAR $J/mods/; for m in $MODS_JEU; do cp $C/mods/$m/*.jar $J/mods/; done; shift
    printf 'tutorialStep:none\nonboardAccessibility:false\nskipMultiplayerWarning:true\njoinedFirstServer:true\nmaxFps:20\nrenderDistance:5\ngraphicsMode:0\nguiScale:2\nsoundCategory_master:0.0\nlang:fr_fr\npauseOnLostFocus:false\nrenderClouds:"false"\nmipmapLevels:0\n' > $J/options.txt
    pgrep -f "Xvfb :$E" >/dev/null || { Xvfb :$E -screen 0 1280x720x24 >/dev/null 2>&1 & sleep 1; }
    (DISPLAY=:$E LIBGL_ALWAYS_SOFTWARE=1 setsid nohup nice $HOME/outils/xp-test-venv/bin/portablemc --main-dir $HOME/.cache/nexus-client/mc start neoforge::21.1.268 --mc-dir $J --jvm-arg=-Xmx2200m $JVM_JEU --resolution 1280x720 -u Essai ${ALLER---join-server 127.0.0.1 --join-server-port 26490} > $C/jeu.log 2>&1 < /dev/null & echo $! > $C/jeu.pid)
    for i in $(seq 110); do sleep 1; grep -qE 'Essai (joined|a rejoint)' $C/serveur.log && break; grep -qE 'Crash report|[Dd]isconnect|univers refusé' $C/jeu.log && { sleep 2; break; }; done
    grep -hE 'MESURE|refus|Crash report|isconnect|Lost' $C/jeu.log | cut -c1-600 | tail -12; grep -h 'Essai joined\|a rejoint\|Essai left\|lost connection' $C/serveur.log ;;
  hote) shift; H=$C/hote; mkdir -p $H/mods $H/saves $H/config; rm -rf $H/mods/* $H/saves/plat $H/ordres.txt; cp -r $C/plat $H/saves/plat; for m in "$@"; do cp --update=none $C/mods/$m/*.jar $H/mods/; done; cp $JAR $H/mods/
    printf 'tutorialStep:none\nonboardAccessibility:false\nskipMultiplayerWarning:true\nmaxFps:20\nrenderDistance:5\nsimulationDistance:5\ngraphicsMode:0\nguiScale:2\nsoundCategory_master:0.0\nlang:fr_fr\npauseOnLostFocus:false\nmipmapLevels:0\n' > $H/options.txt; printf 'backend = "flywheel:off"\n' > $H/config/flywheel-client.toml
    pgrep -f "Xvfb :95" >/dev/null || { Xvfb :95 -screen 0 1280x720x24 >/dev/null 2>&1 & sleep 1; }
    (DISPLAY=:95 LIBGL_ALWAYS_SOFTWARE=1 setsid nohup nice $HOME/outils/xp-test-venv/bin/portablemc --main-dir $HOME/.cache/nexus-client/mc start neoforge::21.1.268 --mc-dir $H --jvm-arg=-Xmx${MEM:-1500m} --jvm-arg=-Duni.jumeau=26490 --resolution 1280x720 -u Jumeau --join-world plat > $C/serveur.log 2>&1 < /dev/null &)
    for i in $(seq 110); do sleep 1; grep -q 'jumeau prêt' $C/serveur.log && break; grep -qE 'Crash report saved' $C/serveur.log && break; [ $((i % 15)) = 0 ] && grep -q 'SoundSystem' $C/serveur.log && DISPLAY=:95 xdotool mousemove 798 309 click 1; done; grep -hE 'jumeau prêt|Crash report|MESURE' $C/serveur.log | cut -c1-500 ;;
  ordre) shift; printf '%s\n' "$@" > $C/hote/ordres.tmp; mv $C/hote/ordres.tmp $C/hote/ordres.txt; sleep 0.5 ;;
  cmd) shift; cmd "$@" ;;
  photo) ffmpeg -loglevel error -y -f x11grab -video_size 1280x720 -i :$E -frames:v 1 "$V/$2.png" ;;
  touche) shift; DISPLAY=:$E xdotool "$@" ;;
  arreter) pkill -f -- '--mc-dir.*universel/(jeu|hote)|--gameDir [^ ]*universel/(jeu|hote)'; cmd stop 2>/dev/null; for i in $(seq 15); do kill -0 $(cat $C/serveur.pid 2>/dev/null) 2>/dev/null || break; sleep 1; done; kill -9 $(cat $C/serveur.pid) 2>/dev/null; true ;;
esac
