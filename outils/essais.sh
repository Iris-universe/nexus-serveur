#!/bin/bash
# Les vérifications du mod, sur un serveur sans écran (environ 1 min).
cd "$(dirname "$0")/../mod" || exit 1
export JAVA_HOME=${JAVA_HOME:-/usr/lib/jvm/java-21-openjdk-amd64}
mkdir -p run; echo eula=true > run/eula.txt
nice timeout 600 ./gradlew --daemon --offline runEssais > /tmp/nexus-essais.log 2>&1; c=$?
grep -E 'failed at|required tests|nexus\]|error:|code' /tmp/nexus-essais.log | cut -c1-250
exit $c
