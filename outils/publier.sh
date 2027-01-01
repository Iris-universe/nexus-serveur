#!/bin/bash
# publier.sh "ce qui change" : la version construite (mod/build.gradle) part partout, ou nulle part.
#   (le serveur de n'importe qui, xb serveur-mc : outils/serveur.py, joint à la version avec les sources du Linux, GPL)
#   JAR_PRET=1 : pose le jar déjà dans mod/build/libs (compilé et essayé sur le PC d'essai, VPS bridé) au lieu d'en refaire un ; SILENCIEUX=1 : patch note sans mention
#   à la fin, le site et son wiki se refont depuis ces mêmes fichiers (wiki/publier.sh)
#   essais du mod → vrai client avec tout le modpack → monde sauvegardé → serveur mis à jour (si personne ne joue) → modpack → commit + push + version GitHub
set -euo pipefail; cd "$(dirname "$0")/.."; V=$(sed -n "s/^version = '\(.*\)'/\1/p" mod/build.gradle); N=${1:?ce qui change}
[ -s "notes/$V.md" ] || { echo "écris d'abord notes/$V.md (patch note pour le joueur : titre, puis une ligne « - » par nouveauté ; image facultative notes/$V.png)"; exit 2; }
# sans nexus-lien pour les quatre systèmes, le mod marche mais le multivers est coupé ; un vieux nexus-lien n'a pas le nid de Tic
for x in linux-x64 windows-x64.exe mac-arm64 mac-x64; do [ -s "lien/dist/nexus-lien/$x" ] || M=1; done; [ "$(cat lien/dist/nexus-lien/source 2>/dev/null)" = "$(git rev-parse HEAD:lien/src)" ] || M=1
[ -z "${M:-}" ] || { echo "lien/dist/nexus-lien manque ou n'est pas à jour : copie celui de ~/projets/nexus-serveur (cp -r ~/projets/nexus-serveur/lien/dist lien/), ou refais-le (lien/construire.sh + action GitHub pour Mac), puis git rev-parse HEAD:lien/src > lien/dist/nexus-lien/source"; exit 2; }
[ -z "${JAR_PRET:-}" ] || { J=$(ls -t mod/build/libs/nexus-*.jar | head -1); [ "$(basename "$J" .jar)" = "nexus-neoforge-1.21.1-$V" ] && [ -z "$(find mod/src mod/build.gradle lien/dist -newer "$J" -type f | head -1)" ] || { echo "le jar prêt n'est pas celui des sources : recompile"; exit 2; }; }
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
python3 outils/ressources.py >/dev/null; python3 outils/licences-lien.py >/dev/null; node outils/essai-serveur-mc.mjs
[ "${SANS_ESSAIS:-}" ] || outils/essais.sh
[ "${JAR_PRET:-}" ] || (cd mod; ./gradlew --daemon --offline build -q)
[ "${SANS_ESSAIS:-}" ] || timeout 480 outils/essai-pack.sh | tee /tmp/nexus-pack.txt; [ "${SANS_ESSAIS:-}" ] || grep -q "toujours là 40 s après" /tmp/nexus-pack.txt
pkill -f nexus-client/mc || true; python3 outils/rcon.py 26391 essai stop >/dev/null 2>&1 || true
for i in $(seq 60); do nexus-mc cmd list | grep -q "There are 0 of" && break; [ "$i" = 60 ] && { echo "quelqu'un joue : pas de mise à jour maintenant"; exit 3; }; sleep 10; done
nexus-mc sauver; serveur/installer.sh
mkdir -p dist; python3 outils/pack.py mrpack "dist/nexus-$V.mrpack"; [ ! -e ~/.config/nexus-site ] || python3 outils/pack.py site "$(cat ~/.config/nexus-site)"
[ ! -e ~/.config/nexus-site ] || install -Dm644 "dist/nexus-$V.mrpack" "$(cat ~/.config/nexus-site).dl/Nexus.mrpack"  # lien fixe, épinglé sur Discord
# le Linux des ordinateurs est sous GPL : ses sources, au même endroit que le modpack
if [ -e ~/.config/nexus-site ]; then L="$(cat ~/.config/nexus-site).dl"; O=$(find ordi -type f | sort | xargs sha256sum | sha256sum | cut -c1-16); [ "$(cat "$L/.linux-sources" 2>/dev/null)" = "$O" ] || { ordi/sources.sh "$L/Nexus-linux-sources.tar" && echo "$O" > "$L/.linux-sources"; }; fi
git add -A; git commit -qm "$V : $N

Co-Authored-By: Claude Opus 5.6 <noreply@anthropic.com>" || true
python3 outils/serveur.py "$V"  # ce que xb serveur-mc installe chez n'importe qui
SRC=(); [ ! -e ~/.config/nexus-site ] || SRC=("$(cat ~/.config/nexus-site).dl/Nexus-linux-sources.tar")
git push -q; gh release create "v$V" dist/serveur/* "${SRC[@]}" -t "$V" -n "$N"
python3 outils/patch-note.py "$V" ${SILENCIEUX:+--silencieux} || echo "⚠ patch note pas posté : relance outils/patch-note.py $V"
python3 outils/patch-note.py --apercu || true  # la suivante, sous le patch note
wiki/publier.sh || echo "⚠ site pas refait (celui d'avant reste en ligne) : corrige puis wiki/publier.sh"  # https://nexus.januscraft.com
echo "✓ $V partout : dist/nexus-$V.mrpack"
