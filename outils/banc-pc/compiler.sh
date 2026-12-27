#!/bin/bash
# compiler.sh [TÂCHE…] : le mod se compile sur le PC d'essai (le VPS est trop bridé), le jar revient dans mod/build/libs. Le cache de gradle y a été copié une fois (~/nexus-banc/gradle). Pas pendant une mesure.
set -eo pipefail; cd "$(dirname "$0")/../.."; E=$(portable ssh-cmd); H=$(portable hote); T=${*:-jar}; N=$(basename "$PWD"); D=src-$N   # un dossier par copie de travail : deux tâches compilent sans se mélanger
portable "mkdir -p nexus-banc/$D"
rsync -a --delete --exclude build --exclude .gradle --exclude runs --exclude .git -e "$E" mod lien "$H:nexus-banc/$D/"
portable "docker run --rm --name nexus-banc-g-$N --user \$(id -u):\$(id -g) -e HOME=/g -e ESSAIS='$ESSAIS' -e GRADLE_USER_HOME=/g/gradle -v ~/nexus-banc:/g -w /g/$D/mod eclipse-temurin:21-jdk ./gradlew --offline --console=plain $T 2>&1 | grep -vE 'warning:|^ |^Note' | tail -${LIGNES:-30}"
mkdir -p mod/build/libs; rsync -a -e "$E" "$H:nexus-banc/$D/mod/build/libs/" mod/build/libs/; ls -la mod/build/libs
