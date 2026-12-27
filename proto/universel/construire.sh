#!/bin/bash
# construire.sh : javac direct (10 s) ; repasse par Gradle si les accès du jeu ou la recette ont changé
cd "$(dirname "$0")"; export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64; AT=src/main/resources/META-INF/accesstransformer.cfg
[ build/chemins.txt -nt $AT ] && [ build/chemins.txt -nt build.gradle ] || nice ./gradlew --offline chemins --console=plain 2>&1 | grep -E "BUILD|What went|ERROR"
rm -rf build/direct; mkdir -p build/direct build/libs; nice $JAVA_HOME/bin/javac -proc:none -nowarn -encoding UTF-8 --release 21 -cp "$(cat build/chemins.txt)" -d build/direct $(find src/main/java -name '*.java') 2>&1 | grep -A2 "error:" | head -${L:-24}
[ -f build/direct/uni/client/Jumeau.class ] && cp -r src/main/resources/. build/direct/ && $JAVA_HOME/bin/jar cf build/libs/universel-0.1.0.jar -C build/direct . && echo construit
