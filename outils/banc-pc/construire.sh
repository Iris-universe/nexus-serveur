#!/bin/bash
# construire.sh : le mod de mesure → /tmp/banc-pc/mesure.jar (10 s). Il emprunte les chemins du prototype (proto/universel/construire.sh une fois avant)
cd "$(dirname "$0")"; J=${JAVA_HOME:-/usr/lib/jvm/java-21-openjdk-amd64}/bin; T=${BANC_T:-/tmp/banc-pc}; O=$T/classes; rm -rf $O; mkdir -p $O
$J/javac -implicit:none -proc:none -nowarn -encoding UTF-8 --release 21 -cp "$(cat ../../proto/universel/build/chemins.txt)" -d $O src/mesure/Mesure.java && cp -r res/. $O/ && $J/jar cf $T/mesure.jar -C $O . && echo construit
# le pilote (un joueur de banc, pour essai-jeu.py) : il lui faut le mod compilé
N=$(ls -t ../../mod/build/libs/nexus-*.jar 2>/dev/null | head -1); [ -z "$N" ] || { P=$T/classes-pilote; rm -rf $P; mkdir -p $P; $J/javac -implicit:none -proc:none -nowarn -encoding UTF-8 --release 21 -cp "$N:$(cat ../../proto/universel/build/chemins.txt)" -d $P src/pilote/Pilote.java && cp -r res-pilote/. $P/ && $J/jar cf $T/pilote.jar -C $P . && echo pilote construit; }
