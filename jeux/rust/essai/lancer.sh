#!/bin/bash
# lancer.sh : un serveur Rust dédié officiel sur la machine d'essai (portable), petite carte, avec Carbon et notre greffon. Il n'écoute que sur 127.0.0.1 et garde son anti-triche.
# Une fois : l'image « rust-essai » (Dockerfile à côté), SteamCMD dans ~/rust-essai/steam (+login anonymous +app_update 258550), Carbon.Linux.Release.tar.gz déplié dans ~/rust-essai/serveur.
#   lancer.sh serveur [CLE]   le démarre (2 min) ; CLE : en banc, seul, en 127.0.0.1:26693 pour le serveur Minecraft voisin « atelier »
#   lancer.sh coeur           compile pont/ là-bas et pose la bibliothèque
#   lancer.sh greffon         fabrique et pose le greffon ; Carbon le recharge seul
#   lancer.sh dit COMMANDE    parle à sa console
#   lancer.sh journal [N] ; lancer.sh arreter
set -eo pipefail
cd "$(dirname "$0")/../../.."
S=rust-essai/serveur
D=nexus-banc/rust-$(basename "$PWD")
envoyer() { rsync -a -e "$(portable ssh-cmd)" "$@" "$(portable hote):$VERS"; }
arreter() { portable 'for c in $(docker ps -q --filter label=nexus-rust); do docker stop -t 5 $c; done'; }
case ${1:-} in
  serveur)
    VERS=rust-essai/ envoyer jeux/rust/essai/dedans.sh jeux/rust/essai/rcon.py
    E=""
    if [ -n "${2:-}" ]; then E="-e NEXUS_SEUL=1 -e NEXUS_ECOUTE=127.0.0.1:26693 -e NEXUS_VOISIN=godot=atelier=$2"; fi
    arreter
    portable "docker run -d --label nexus-rust --name rust-jeu-$(date +%s) --network host --cpuset-cpus ${FILS:-0-7} --memory 5g --memory-swap 9g --user \$(id -u):\$(id -g) -e HOME=/w -e TAILLE=${TAILLE:-1000} -e GRAINE=${GRAINE:-1337} $E -v ~/rust-essai:/w rust-essai bash /w/dedans.sh" ;;
  coeur)
    portable "mkdir -p ~/$D/src ~/$D/cible ~/$D/registre ~/$S/carbon/data/nexus"
    VERS=$D/src/ envoyer --exclude target scene lien pont
    portable "docker run --cpuset-cpus 4-11 -u \$(id -u):\$(id -g) -e HOME=/tmp -e CARGO_HOME=/r -e CARGO_INCREMENTAL=0 -e CARGO_PROFILE_VITE_STRIP=symbols -e CARGO_TARGET_DIR=/cible/linux -v ~/$D/registre:/r -v ~/$D/cible:/cible -v ~/$D/src:/src -w /src/pont nexus-rust cargo rustc --lib --crate-type cdylib --profile vite -- -C link-arg=-Wl,-soname,libnexus_pont.so 2>&1 | grep -v 'Compiling\|Download' | tail -20; cp ~/$D/cible/linux/vite/libnexus_pont.so ~/$S/carbon/data/nexus/libnexus_pont.so" ;;
  greffon)
    jeux/rust/construire.sh
    VERS=$S/carbon/plugins/ envoyer dist/NexusUnivers.cszip ;;
  dit) shift; portable "python3 ~/rust-essai/rcon.py $(printf '%q ' "$@")" ;;
  journal) portable "docker logs --tail ${2:-40} \$(docker ps -q --filter label=nexus-rust | head -1) 2>&1" | cut -c1-300 ;;
  arreter) arreter ;;
  *) sed -n 2,9p "$0" ;;
esac
