#!/bin/bash
# banc.sh : le moteur de scène sans Minecraft (il lui faut l'usine qui tourne à partir de « photo »)
#   pas                      le déplacement en Java = celui en Rust
#   mechants                 des formes piégées : lues ou refusées, jamais un plantage
#   salles                   pareil pour un niveau de jeu, pris dans le cache après une partie
#   lieux                    une image animée gardée d'un niveau à l'autre
#   cache                    six portes prennent les mêmes fichiers en même temps
#   photo PREFIXE QUALITE x,y,z,lacet,tangage[,porte]…     images dans PREFIXE0.png…
#   faille ADR_A PORTE_A ADR_B PORTE_B PREFIXE GRAINE FERME t…|film T   une faille de A vers B, à ces secondes (docs/FAILLES.md)
#   ver                      les rayons d'un trou de ver, face aux valeurs connues
#   ver ADR_A PORTE_A ADR_B PORTE_B PREFIXE RAYON t,distance,tour,côté,haut…   ses images (docs/TROU-DE-VER.md)
#   latence [ms…]            le même trajet avec 0, 40, 80, 150 ms d'aller-retour, avec et sans prédiction (tous à la fois)
#   jeu SORTIE VISITEUR PORTE gestes…   jouer pour de vrai et prendre des photos (gestes : voir Banc.java)
#   tir [ms…]                le tir avec 0, 40, 80, 150 ms d'aller-retour
#   charge QUALITE|toutes N… combien de machines tient cette carte graphique
# ADRESSE=127.0.0.1:26500 ; LIBS=dossier des bibliothèques du jeu
cd "$(dirname "$0")/../.."; J=${JAVA_HOME:-/usr/lib/jvm/java-21-openjdk-amd64}/bin; L=${LIBS:-$HOME/.cache/nexus-client/mc/libraries}; C=${CLS:-/tmp/scene-cls-$(basename "$PWD")}; A=${ADRESSE:-127.0.0.1:26500}
CP=$(ls $L/org/lwjgl/{lwjgl,lwjgl-glfw,lwjgl-opengl,lwjgl-stb,lwjgl-openal}/3.3.3/*.jar $L/org/joml/joml/1.10.5/*.jar $L/com/google/code/gson/gson/2.10.1/*.jar | grep -v -- '-arm' | tr '\n' ':'); mkdir -p $C
T=${CARGO_TARGET_DIR:-$HOME/.cache/cargo-cibles/nexus-scene}; U=$(ls -t $T/{release,vite}/usine 2>/dev/null | head -1)
[ -n "$(find mod/src/main/java/nexus/scene outils/scene -name '*.java' -newer $C/Banc.class 2>/dev/null)" ] || [ ! -f $C/Banc.class ] && { $J/javac -nowarn -cp "$CP" -d $C mod/src/main/java/nexus/scene/*.java outils/scene/*.java || exit 1; }
lancer() { nice $J/java $JVM -XX:+UseSerialGC -Xmx${MEM:-900m} -cp "$C:$CP" Banc "$@"; }
ecran() { [ -n "${DISPLAY:-}" ] || { export DISPLAY=:94; pgrep -f 'Xvfb :94' >/dev/null || { Xvfb :94 -screen 0 1280x720x24 >/dev/null 2>&1 & sleep 1; }; }; }
case ${1:-} in
  pas) lancer pas scene/essais/pas.json scene/essais/plan.json scene/essais/arbre.json scene/essais/flotte.json ;;
  mechants) D=$(mktemp -d); $U --ecrire $D && lancer mechants $D/four.glb; rm -rf $D ;;
  salles) lancer salles ${2:-/tmp/nexus-scene-cache} ;;
  lieux) ecran; lancer lieux ;;
  cache) lancer cache ;;
  photo) ecran; lancer photo $A "${@:2}" ;;
  faille) ecran; lancer faille "${@:2}" ;;
  ver) if [ $# -gt 1 ]; then ecran; lancer ver "${@:2}"; else $J/java -cp "$C:$CP" EssaisVer && { ecran; lancer mire; }; fi ;;
  latence) ecran; P=(); K=26510; for m in ${2:-0 40 80 150}; do for d in oui non; do K=$((K+1)); $U --retard 127.0.0.1:$K $A $m & P+=($!); done; done; sleep .5; K=26510; E=(); for m in ${2:-0 40 80 150}; do for d in oui non; do K=$((K+1)); MEM=300m lancer latence 127.0.0.1:$K x $d | grep -v prête & E+=($!); done; done; wait "${E[@]}"; kill "${P[@]}" ;;
  jeu) ecran; lancer jeu $A "${@:2}" ;;
  tir) ecran; P=(); K=26530; E=(); for m in ${2:-0 40 80 150}; do K=$((K+1)); $U --retard 127.0.0.1:$K $A $m & P+=($!); done; sleep .5; K=26530; for m in ${2:-0 40 80 150}; do K=$((K+1)); MEM=300m lancer tir 127.0.0.1:$K $(printf "$K" | sha256sum | cut -c1-64) seul | grep -v prête & E+=($!); done; wait "${E[@]}"; kill "${P[@]}" ;;
  apparition) ecran; lancer apparition $A "${@:2}" ;;
  charge) ecran; lancer charge $A "${@:2}" ;;
  *) sed -n 2,14p "$0" ;;
esac
