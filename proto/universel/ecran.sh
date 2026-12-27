#!/bin/bash
# ecran.sh MOD BLOC [OBJET] : l'hôte fait tourner le mod et son jumeau, le joueur n'a rien ; il ouvre l'écran d'un vrai clic. Photos MOD-ecran, MOD-anime.
cd "$(dirname "$0")"; C=~/.cache/universel; M=$1; B=$2; O=$3; N=${4:-${B%%:*}}
./banc.sh arreter >/dev/null 2>&1; ./banc.sh hote $M > /tmp/uni-h.txt 2>&1; tail -3 /tmp/uni-h.txt | cut -c1-400; grep -q 'jumeau prêt' $C/serveur.log || { ./banc.sh touche version >/dev/null; DISPLAY=:95 ffmpeg -loglevel error -y -f x11grab -video_size 1280x720 -i :95 -frames:v 1 $C/vues/$M-hote.png; exit 1; }
./banc.sh jeu | tail -3 | cut -c1-300; grep -qE 'Essai (joined|a rejoint)' $C/serveur.log || exit 1
./banc.sh ordre "gamerule doMobSpawning false" "gamerule doDaylightCycle false" "time set noon" "gamemode creative Essai" "setblock 0 -59 3 ${B/VIDE:/minecraft:air #}" "tp Essai 0.5 -60 0.5 0 0" ${O:+"item replace entity Essai weapon.mainhand with $O"}
sleep 11; ./banc.sh photo $M-devant; P=$(pgrep -f "gameDir [^ ]*universel/hote|mc-dir [^ ]*universel/hote" | tail -1); T0=$(awk '{print $14+$15}' /proc/$P/stat)
./banc.sh touche mousemove 640 361 click 3; sleep 3; ./banc.sh photo $M-ecran; for i in 1 2 3 4 5 6; do ./banc.sh touche mousemove $((420+i*60)) $((200+i*20)); sleep 0.3; ./banc.sh touche click 1; sleep 0.4; done; ./banc.sh photo $M-ecran2; sleep 4
case $B in VIDE) ;; *) ./banc.sh touche key Escape ;; esac; sleep 1; ./banc.sh ordre "uni blocs $N" "uni creatures $N" "tp Essai 0.5 -57 -2 0 -8"; sleep 6; ./banc.sh photo $M-jblocs; ./banc.sh ordre "tp Essai 0.5 -58 21 0 12"; sleep 11; ./banc.sh photo $M-jcreatures
echo "hôte : $(( ($(awk '{print $14+$15}' /proc/$P/stat) - T0) )) centièmes de s processeur sur ~32 s, $(awk '/VmRSS/{print int($2/1024)}' /proc/$P/status) Mo"
grep -hE "MESURE 10 s|WARN.*universel|ERROR.*universel" $C/serveur.log | sed 's/.*universel\/\]: //' | cut -c1-420 | uniq -c | tail -7; grep -hE "MESURE vue|dessin refus|isconnect" $C/jeu.log | sed 's/.*universel\/\]: //' | cut -c1-300 | tail -5
