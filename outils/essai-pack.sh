#!/bin/bash
# essai-pack.sh [plat] : serveur d'essai (hors ligne, 26390) + vrai client avec tout le modpack. Dit si le joueur entre, sinon pourquoi.
cd "$(dirname "$0")/.." || exit 1; S=/tmp/nexus-inst/serveur; V=/tmp/nexus-vue; mkdir -p $V
export PATH=/usr/lib/jvm/java-21-openjdk-amd64/bin:$PATH
pkill -f 'nexus-client/mc'; python3 outils/rcon.py 26391 essai stop 2>/dev/null; sleep 2
# un serveur d'essai bloqué (univers refusé au démarrage) n'écoute plus rcon et garde le monde verrouillé
for p in $(fuser $S/world/session.lock 2>/dev/null); do [ "$(readlink /proc/$p/cwd)" = "$S" ] && kill "$p" && for i in $(seq 20); do kill -0 "$p" 2>/dev/null || break; sleep .5; [ "$i" = 20 ] && kill -9 "$p"; done; done
# /tmp est vidé de temps en temps : le serveur d'essai se refait depuis celui en service (bibliothèques seulement : ni monde, ni réglages, ni secrets)
[ -x $S/run.sh ] || { mkdir -p $S/mods; sudo cp -r /srv/nexus-mc/libraries /srv/nexus-mc/run.sh $S/ && sudo chown -R "$(id -u):$(id -g)" $S && chmod +x $S/run.sh || exit 1; echo eula=true > $S/eula.txt; echo "-Xmx2500M" > $S/user_jvm_args.txt
  sed 's/@PORT@/26390/;s/@RCON@/26391/;s/@MDP@/essai/;s/^online-mode=.*/online-mode=false/;s/^white-list=.*/white-list=false/;s/^enforce-whitelist=.*/enforce-whitelist=false/' serveur/server.properties | grep -v '^server-ip=' > $S/server.properties; echo server-ip=127.0.0.1 >> $S/server.properties; }
python3 outils/pack.py serveur $S/mods >/dev/null || exit 1; rm -f $S/mods/*.retire $S/mods/nexus-*; cp "$(ls -t mod/build/libs/nexus-*.jar | head -1)" $S/mods/
U=${UNIVERS:-../univers-atelier}; [ ! -f "$U/univers.json" ] || python3 outils/univers.py poser "$U" $S || exit 1
(cd $S; setsid nohup nice ./run.sh nogui > /tmp/nexus-inst/boot.log 2>&1 < /dev/null &)
: > $V/client.log; setsid nohup outils/vrai-client.sh > $V/lance.log 2>&1 < /dev/null &
for i in $(seq 290); do
  sleep 1; grep -q 'Essai joined' /tmp/nexus-inst/boot.log && { echo "entré en $i s"; for j in $(seq 40); do sleep 1; grep -q 'Game crashed\|Crash report saved' $V/client.log && break 2; grep -q 'Essai left' /tmp/nexus-inst/boot.log && break 2; done; echo "toujours là 40 s après"; exit 0; }
  grep -qE 'pre-loading phase|MixinApplyError|Crash report saved|Failed to load' $V/client.log && { sleep 1; break; }
done
grep -hE 'pre-loading phase|Mixin apply for mod|Caused by|Crash report|disconnect' $V/client.log /tmp/nexus-inst/boot.log | cut -c1-320 | sort -u | head -12; exit 1
