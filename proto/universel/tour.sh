#!/bin/bash
# tour.sh MOD [espace de noms] : serveur avec le mod, jeu sans ; blocs et créatures posés, photos, ce qui casse. Une minute environ.
cd "$(dirname "$0")"; M=$1; N=${2:-$1}; V=~/.cache/universel/vues
./banc.sh arreter >/dev/null 2>&1; ./banc.sh serveur $M > /tmp/uni-s.txt 2>&1 & sleep 8; for i in $(seq 90); do grep -qE 'Starting minecraft server|Done \(' ~/.cache/universel/serveur.log && break; sleep 1; done; ./banc.sh jeu; wait; cut -c1-700 /tmp/uni-s.txt | grep -v LICENCE
grep -qE 'Essai (joined|a rejoint)' ~/.cache/universel/serveur.log || exit 1
./banc.sh cmd "time set noon" "gamerule doDaylightCycle false" "gamerule doMobSpawning false" "gamerule doWeatherCycle false" "uni blocs $N" "uni creatures $N" "tp Essai 0.5 -57 -2 0 -8"; sleep 7; ./banc.sh photo $M-blocs
./banc.sh cmd "tp Essai 0.5 -58 21 0 12" ; sleep 3; ./banc.sh photo $M-creatures
[ -z "${3:-}" ] || ./jouer.sh $M $3
./banc.sh cmd "uni releve"; mkdir -p ~/.cache/universel/jeu/releves ~/.cache/universel/rel; mv ~/.cache/universel/serveur/releve.uni ~/.cache/universel/rel/$M.uni
./banc.sh cmd "uni tus"; grep -h 'lost connection' ~/.cache/universel/serveur.log; grep -hE "/(ERROR|WARN)\]|Exception|Caused" ~/.cache/universel/jeu.log | sed 's/^\[[^]]*\] \[_stdout_\] \[INFO\] //; s/^\[[0-9:]*\] //' | grep -vE 'OpenAL|SoundEngine|union:|user type|Sampler' | cut -c1-230 | sort | uniq -c | sort -rn | head -${L:-14}
