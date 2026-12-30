#!/bin/bash
# installer.sh — installe ou met à jour le serveur (relançable sans risque : monde et réglages gardés). Il faut Java 21, python3, zstd.
#   Le mod doit être construit avant : cd mod && ./gradlew build
set -euo pipefail
cd "$(dirname "$0")/.."; D=/srv/nexus-mc; NF=21.1.268; PORT=${PORT:-25810}
export PATH=/usr/lib/jvm/java-21-openjdk-amd64/bin:$PATH
JAR=$(ls -t mod/build/libs/nexus-neoforge-*.jar | head -1)
id nexus-mc >/dev/null 2>&1 || sudo useradd -r -m -d $D -s /usr/sbin/nologin nexus-mc
T=$(mktemp -d); trap 'sudo rm -rf $T' EXIT
if ! sudo test -d $D/libraries/net/neoforged/neoforge/$NF; then
  curl -fsS -o $T/i.jar https://maven.neoforged.net/releases/net/neoforged/neoforge/$NF/neoforge-$NF-installer.jar
  [ "$(curl -fsS https://maven.neoforged.net/releases/net/neoforged/neoforge/$NF/neoforge-$NF-installer.jar.sha256)" = "$(sha256sum < $T/i.jar | cut -d' ' -f1)" ]
  java -jar $T/i.jar --installServer $T/s >/dev/null; sudo cp -r $T/s/. $D/
fi
mkdir $T/mods; sudo cp $D/mods/*.jar $T/mods/ 2>/dev/null || true; sudo chown -R "$(id -u)" $T/mods; rm -f $T/mods/nexus-*.jar
python3 outils/pack.py serveur $T/mods; rm -f $T/mods/*.retire; cp "$JAR" $T/mods/
sudo mkdir -p $D/mods; sudo rsync -a --delete $T/mods/ $D/mods/
# l'univers de ce serveur (un autre dépôt, voir docs/ARCHITECTURE.md) : UNIVERS=dossier, sinon ce qui est poussé pour ../univers-atelier (pas son dossier : il peut être en retard, ou en plein travail)
U=${UNIVERS:-../univers-atelier}
if [ -z "${UNIVERS:-}" ] && [ -e "$U/.git" ]; then git -C "$U" fetch -q origin; mkdir $T/pousse; git -C "$U" archive origin/main | tar x -C $T/pousse; U=$T/pousse; fi
[ ! -f "$U/univers.json" ] || { mkdir $T/u; python3 outils/univers.py poser "$U" $T/u; sudo mkdir -p $D/univers; sudo rsync -a --delete $T/u/univers/ $D/univers/; }
echo '-Xms2G -Xmx5G -XX:+UseG1GC -XX:MaxGCPauseMillis=80 -XX:+ParallelRefProcEnabled -XX:+UseStringDeduplication' | sudo tee $D/user_jvm_args.txt >/dev/null
echo eula=true | sudo tee $D/eula.txt >/dev/null
sudo test -f $D/server.properties || { sed "s/@PORT@/$PORT/;s/@RCON@/$((PORT+1))/;s/@MDP@/$(openssl rand -hex 16)/" serveur/server.properties | sudo tee $D/server.properties >/dev/null; sudo chmod 600 $D/server.properties; }
V=$(basename "$JAR" .jar); V=${V##*-}; sudo sed -i "s/^motd=.*/motd=\\\\u00A76Nexus $V\\\\u00A77 \\\\u00B7 modpack $V/" $D/server.properties
# MONDE_AVANT=« commande » : une retouche du monde, serveur arrêté (outils/remplacer-blocs.py après le retrait d'un mod)
[ -z "${MONDE_AVANT:-}" ] || { sudo systemctl stop nexus-mc; sudo sh -c "$MONDE_AVANT"; }
sudo chown -R nexus-mc: $D
sudo install -d /usr/local/lib/nexus-mc; sudo install -m644 outils/rcon.py /usr/local/lib/nexus-mc/; sudo install -m755 serveur/nexus-mc /usr/local/bin/
sudo install -m644 serveur/nexus-mc.service serveur/nexus-mc-sauve.service serveur/nexus-mc-sauve.timer /etc/systemd/system/
sudo systemctl daemon-reload; sudo systemctl enable -q nexus-mc nexus-mc-sauve.timer; sudo systemctl start nexus-mc-sauve.timer; sudo systemctl restart nexus-mc
# VPS bridé : un démarrage prend de 3 à 8 min ; un vrai plantage se voit tout de suite (systemd a dû le relancer)
F=$((SECONDS + ${PATIENCE:-900})); while [ $SECONDS -lt $F ] && [ "$(systemctl show nexus-mc -p NRestarts --value)" = 0 ] && ! systemctl is-failed -q nexus-mc; do nexus-mc cmd list 2>/dev/null && exit 0; sleep 1; done; echo "pas parti : nexus-mc journal"; exit 1
