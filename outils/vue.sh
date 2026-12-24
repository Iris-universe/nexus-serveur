#!/bin/bash
# Un vrai jeu sans écran : serveur d'essai + client, vitrine posée, captures dans /tmp/nexus-vue.  vue.sh demarrer|cmd "…"|photo NOM|viser …|touche …|arreter  (GRADLE=--no-daemon : dans un réseau coupé du monde)
cd "$(dirname "$0")/../mod" || exit 1
export JAVA_HOME=${JAVA_HOME:-/usr/lib/jvm/java-21-openjdk-amd64} DISPLAY=:93 LIBGL_ALWAYS_SOFTWARE=1
V=/tmp/nexus-vue; mkdir -p $V; R="python3 ../outils/rcon.py 26391 essai"
case "$1" in
  demarrer)
    mkdir -p runs/serveur runs/client; echo eula=true > runs/serveur/eula.txt
    printf 'online-mode=false\nserver-port=26390\nserver-ip=127.0.0.1\nlevel-type=minecraft\\:flat\nspawn-protection=0\ngamemode=creative\nview-distance=6\nsimulation-distance=5\nenforce-secure-profile=false\nallow-flight=true\ngenerate-structures='"${STRUCTURES:-false}"'\nenable-rcon=true\nrcon.port=26391\nrcon.password=essai\n' > runs/serveur/server.properties
    printf 'tutorialStep:none\nonboardAccessibility:false\nskipMultiplayerWarning:true\njoinedFirstServer:true\nmaxFps:20\nrenderDistance:6\ngraphicsMode:0\nguiScale:2\nsoundCategory_master:0.0\nlang:fr_fr\npauseOnLostFocus:false\nrenderClouds:"false"\n' > runs/client/options.txt
    Xvfb :93 -screen 0 1280x720x24 >/dev/null 2>&1 & echo $! > $V/pids
    nice ./gradlew ${GRADLE:---daemon} --offline runServer --console=plain > $V/serveur.log 2>&1 & echo $! >> $V/pids
    for i in $(seq 50); do grep -q 'Done (' $V/serveur.log && break; sleep 2; done
    sleep 1; python3 ../outils/demo.py | $R > $V/demo.log
    nice ./gradlew ${GRADLE:---daemon} --offline runClient --console=plain > $V/client.log 2>&1 & echo $! >> $V/pids ;;
  cmd) shift; $R "$@" ;;
  photo) ffmpeg -loglevel error -y -f x11grab -video_size 1280x720 -i :93 -frames:v 1 "$V/$2.png" ;;
  viser) # viser "x y z" "tx ty tz" : là, les yeux sur ce point
    $R "tp Essai $2 $(python3 -c "import sys,math;x,y,z,a,b,c=map(float,sys.argv[1:]);y+=1.62;d=(a-x,b-y,c-z);print(round(math.degrees(math.atan2(-d[0],d[2])),3),round(-math.degrees(math.atan2(d[1],math.hypot(d[0],d[2]))),3))" $2 $3)" ;;
  touche) shift; xdotool "$@" ;;
  arreter) $R stop; sleep 4; pkill -f "$PWD.*(clientRunVmArgs|serverRunVmArgs)"; xargs -r kill < $V/pids 2>/dev/null; rm -f $V/pids ;;
esac
