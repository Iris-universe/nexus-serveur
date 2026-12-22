#!/bin/bash
# publier.sh "ce qui change" : la version construite (mod/build.gradle) part partout, ou nulle part.
#   essais du mod → vrai client avec tout le modpack → monde sauvegardé → serveur mis à jour (si personne ne joue) → modpack → commit + push + version GitHub
set -euo pipefail; cd "$(dirname "$0")/.."; V=$(sed -n "s/^version = '\(.*\)'/\1/p" mod/build.gradle); N=${1:?ce qui change}
[ -s "notes/$V.md" ] || { echo "écris d'abord notes/$V.md (patch note pour le joueur : titre, puis une ligne « - » par nouveauté ; image facultative notes/$V.png)"; exit 2; }
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
python3 outils/ressources.py >/dev/null
[ "${SANS_ESSAIS:-}" ] || outils/essais.sh
(cd mod; ./gradlew --daemon --offline build -q)
[ "${SANS_ESSAIS:-}" ] || timeout 480 outils/essai-pack.sh | tee /tmp/nexus-pack.txt; [ "${SANS_ESSAIS:-}" ] || grep -q "toujours là 40 s après" /tmp/nexus-pack.txt
pkill -f nexus-client/mc || true; python3 outils/rcon.py 26391 essai stop >/dev/null 2>&1 || true
for i in $(seq 60); do nexus-mc cmd list | grep -q "There are 0 of" && break; [ "$i" = 60 ] && { echo "quelqu'un joue : pas de mise à jour maintenant"; exit 3; }; sleep 10; done
nexus-mc sauver; serveur/installer.sh
mkdir -p dist; python3 outils/pack.py mrpack "dist/nexus-$V.mrpack"; [ ! -e ~/.config/nexus-site ] || python3 outils/pack.py site "$(cat ~/.config/nexus-site)"
[ ! -e ~/.config/nexus-site ] || install -Dm644 "dist/nexus-$V.mrpack" "$(cat ~/.config/nexus-site).dl/Nexus.mrpack"  # lien fixe, épinglé sur Discord
git add -A; git commit -qm "$V : $N

Co-Authored-By: Claude Opus 5.6 <noreply@anthropic.com>" || true
git push -q; gh release create "v$V" "dist/nexus-$V.mrpack" -t "$V" -n "$N"
python3 outils/patch-note.py "$V" || echo "⚠ patch note pas posté : relance outils/patch-note.py $V"
python3 outils/patch-note.py --apercu || true  # la suivante, sous le patch note
echo "✓ $V partout : dist/nexus-$V.mrpack"
