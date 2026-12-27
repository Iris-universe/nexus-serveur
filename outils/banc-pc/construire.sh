#!/bin/bash
# construire.sh : le mod de mesure → /tmp/banc-pc/mesure.jar (10 s). Il emprunte les chemins du prototype (proto/universel/construire.sh une fois avant)
cd "$(dirname "$0")"; J=${JAVA_HOME:-/usr/lib/jvm/java-21-openjdk-amd64}/bin; O=/tmp/banc-pc/classes; rm -rf $O; mkdir -p $O
$J/javac -proc:none -nowarn -encoding UTF-8 --release 21 -cp "$(cat ../../proto/universel/build/chemins.txt)" -d $O src/mesure/Mesure.java && cp -r res/. $O/ && $J/jar cf /tmp/banc-pc/mesure.jar -C $O . && echo construit
