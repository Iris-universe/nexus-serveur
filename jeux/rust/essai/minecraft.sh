#!/bin/bash
# minecraft.sh : un vrai Minecraft (serveur, client, joueur « Essai ») sur la machine d'essai, devant une porte vers le serveur Rust de lancer.sh. Dans un dossier à lui, sans toucher aux autres bancs.
#   minecraft.sh poser MOD.jar     copie serveur, mods et réglages dans ~/rust-essai/mc
#   minecraft.sh serveur ; minecraft.sh jeu      les démarrer (dans cet ordre)
#   minecraft.sh porte             pose la porte et met le joueur devant
#   minecraft.sh dit COMMANDE…     la console du serveur Minecraft
#   minecraft.sh route NOM < FEUILLE     le joueur suit la feuille (outils/banc-pc/src/pilote/Pilote.java), filmé
#   minecraft.sh photo NOM ; minecraft.sh arreter
set -eo pipefail; cd "$(dirname "$0")/../../.."; M=rust-essai/mc; Y=150; H=$(portable hote); E=$(portable ssh-cmd); T=${SORTIE:-/tmp/rust-regles}
un() { portable "docker ps -q --filter label=nexus-rust-$1 | head -1"; }
dit() { portable "python3 ~/rust-essai/mcrcon.py 26691 essai $(printf '%q ' "$@")"; }
dans() { portable "docker exec $(un jeu) bash -c 'export DISPLAY=\$(cat /tmp/ecran); $1'"; }
case ${1:-} in
  poser)
    portable "mkdir -p ~/$M/jeu/mods ~/$M/jeu/config ~/$M/photos ~/$M/serveur; cp -r ~/nexus-banc/serveur/. ~/$M/serveur/; cp -r ~/nexus-banc/mods-actuel/. ~/$M/jeu/mods/; mkdir -p ~/$M/cote; mv ~/$M/jeu/mods/nexus-neoforge-1.21.1-*.jar ~/$M/cote/; cp ~/nexus-banc/outils/mesure.jar ~/$M/jeu/mods/"
    rsync -a -e "$E" "$2" "$H:$M/serveur/mods/nexus-neoforge-banc.jar"; rsync -a -e "$E" "$2" "$H:$M/jeu/mods/nexus-neoforge-banc.jar"; rsync -a -e "$E" /tmp/banc-pc/pilote.jar "$H:$M/jeu/mods/"; rsync -a -e "$E" outils/rcon.py "$H:rust-essai/mcrcon.py"; rsync -a -e "$E" serveur/client/ "$H:$M/jeu/"
    printf '%s\n' tutorialStep:none onboardAccessibility:false skipMultiplayerWarning:true joinedFirstServer:true maxFps:260 enableVsync:false lang:fr_fr pauseOnLostFocus:false soundCategory_master:0.0 guiScale:3 renderDistance:8 | portable "cat > ~/$M/jeu/options.txt"
    printf '{"port": 26692, "ecoute": "127.0.0.1", "voisins": {"godot": {"url": "http://127.0.0.1:26693", "cle": "%s"}}}' "$(cat /tmp/banc-pc/godot.cle)" | portable "cat > ~/$M/serveur/voisins.json" ;;
  serveur) portable "docker run -d --label nexus-rust-mc --network host --cpuset-cpus 8-11 -v ~/$M/serveur:/s -w /s nexus-banc bash -c 'exec java -Dnexus.essai.voyage=banc-pc -Xmx1500M @\$(ls libraries/net/neoforged/neoforge/*/unix_args.txt) nogui'" ;;
  jeu) portable "docker run -d --label nexus-rust-jeu --network host --cpuset-cpus 0-7 --device /dev/dri --group-add 992 --group-add 44 --security-opt seccomp=unconfined --shm-size 512m -e vblank_mode=0 -v ~/nexus-banc:/banc -v ~/$M/jeu:/banc/jeu -v ~/$M/photos:/banc/photos nexus-banc bash /banc/outils/ecran.sh /opt/v/bin/portablemc --main-dir /banc/mc start neoforge::21.1.268 --mc-dir /banc/jeu --jvm-arg=-Xms1024M --jvm-arg=-Xmx2560M --jvm-arg=-Dmesure=/banc/jeu/mesure.txt --jvm-arg=-Dpilote=/banc/jeu/pilote.txt --resolution 1920x1080 -u Essai --join-server 127.0.0.1 --join-server-port 26690" ;;
  porte) dit "gamemode creative Essai" "clear Essai" "execute positioned 610.5 $Y 200.5 rotated 0 0 run nexus porte simple godot scene:jeu 0 0 0" "execute in minecraft:overworld run tp Essai 610.5 $Y 209 180 0" ;;
  dit) shift; dit "$@" ;;
  photo) dans "ffmpeg -loglevel error -y -f x11grab -window_id \$(xdotool search --name . | tail -1) -i \$DISPLAY -frames:v 1 /banc/photos/$2.png"; rsync -a -e "$E" "$H:$M/photos/$2.png" $T/ ;;
  route) N=$2; J="~/$M/jeu"; portable "cat > $J/p.tmp"; portable ": > $J/pilote.txt.journal"
    portable "docker exec -d $(un jeu) bash -c 'export DISPLAY=\$(cat /tmp/ecran); ffmpeg -loglevel error -y -f x11grab -framerate 30 -window_id \$(xdotool search --name . | tail -1) -i \$DISPLAY -t ${DUREE:-85} -c:v libx264 -preset ultrafast -crf 18 -pix_fmt yuv420p /banc/photos/$N.mkv'; date +%s%3N > $J/debut; cp $J/p.tmp $J/pilote.txt; for i in \$(seq 1 ${DUREE:-85}); do sleep 1; grep -q FINI $J/pilote.txt.journal && break; done; cat $J/pilote.txt.journal"
    dans "pkill -INT ffmpeg" || true; sleep 1; rsync -a -e "$E" "$H:$M/photos/$N.mkv" $T/; portable "python3 - ~/$M/jeu" <<'P'
import sys; J=sys.argv[1]; d=int(open(J+"/debut").read()); m=[]
for l in open(J+"/mesure.txt"):
    q=l.split()
    if l.startswith("S") and len(q)>8 and int(q[1])>d: m+=[float(z) for z in q[8].split(",")]
m.sort()
if m: print(f"{1000*len(m)/sum(m):.0f} images par seconde, 1 % le plus lent {1000/m[int(len(m)*.99)]:.0f}, la pire {m[-1]:.0f} ms, {len(m)} images")
P
    ;;
  arreter) portable 'for c in $(docker ps -q --filter label=nexus-rust-jeu) $(docker ps -q --filter label=nexus-rust-mc); do docker stop -t 8 $c; done' ;;
  *) sed -n 2,9p "$0" ;;
esac
