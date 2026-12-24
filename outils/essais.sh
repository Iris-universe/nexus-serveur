#!/bin/bash
# Les vérifications du mod, sur un serveur sans écran (2 à 3 min). essais.sh MOT : seulement celles de cette classe, ou dont le nom contient ce mot (moins d'une minute).
cd "$(dirname "$0")/../mod" || exit 1
export JAVA_HOME=${JAVA_HOME:-/usr/lib/jvm/java-21-openjdk-amd64}
export ESSAIS=$1; mkdir -p run; echo eula=true > run/eula.txt
nice timeout 600 ./gradlew --daemon --offline runEssais > /tmp/nexus-essais.log 2>&1; c=$?
grep -E 'failed at|required tests|nexus\]|error:|code' /tmp/nexus-essais.log | cut -c1-250
exit $c
