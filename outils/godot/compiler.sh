#!/bin/bash
# compiler.sh [cargo ARGS…] : la bibliothèque du nexus pour Godot, sur le PC d'essai (portable), dans un conteneur Rust sur un vieux Debian : elle marche donc sur presque tous les Linux.
#   compiler.sh                libnexus_godot.so, nexus_godot.dll et les programmes d'essai → outils/godot/addons/nexus/bin, outils/godot/essai/bin (ignorés par git)
#   compiler.sh test scene     cargo test dans scene/ (ou pont/)
set -eo pipefail; cd "$(dirname "$0")/../.."; E=$(portable ssh-cmd); H=$(portable hote); D=nexus-banc/rust-$(basename "$PWD")
portable "mkdir -p $D/src $D/cible $D/registre; docker image inspect nexus-rust >/dev/null 2>&1 || printf 'FROM rust:1-slim-bullseye\nRUN echo \"deb http://archive.debian.org/debian bullseye main\" > /etc/apt/sources.list && apt-get -o Acquire::Check-Valid-Until=false update && apt-get install -y --no-install-recommends gcc-mingw-w64-x86-64 && rustup target add x86_64-pc-windows-gnu\n' | docker build -q -t nexus-rust -"
rsync -a --delete --exclude target -e "$E" scene lien pont "$H:$D/src/"; rsync -a --delete --exclude target -e "$E" outils/godot/coeur "$H:$D/src/outils/godot/" --mkpath
dans() { portable "docker run --rm -u \$(id -u):\$(id -g) -e HOME=/tmp -e CARGO_HOME=/r -e CARGO_INCREMENTAL=0 -e CARGO_PROFILE_VITE_STRIP=symbols -e CARGO_TARGET_DIR=/cible/$1 -v ~/$D/registre:/r -v ~/$D/cible:/cible -v ~/$D/src:/src -w /src/$2 nexus-rust cargo ${*:3} 2>&1 | grep -v 'Compiling\|Downloaded\|Downloading' | tail -${LIGNES:-40}; exit \${PIPESTATUS[0]}"; }
if [ "$1" = test ]; then dans test "$2" test --profile vite "${@:3}"; exit; fi
dans linux outils/godot/coeur build --profile vite & a=$!; dans dll outils/godot/coeur build --profile vite --target x86_64-pc-windows-gnu & b=$!; wait $a; wait $b; dans linux pont build --profile vite --examples
mkdir -p outils/godot/addons/nexus/bin outils/godot/essai/bin; rsync -a -e "$E" "$H:$D/cible/linux/vite/libnexus_godot.so" "$H:$D/cible/dll/x86_64-pc-windows-gnu/vite/nexus_godot.dll" outils/godot/addons/nexus/bin/; rsync -a -e "$E" "$H:$D/cible/linux/vite/examples/visite" "$H:$D/cible/linux/vite/examples/vivant" outils/godot/essai/bin/
# ce qu'on donne à qui fait un jeu : à dézipper dans son projet
mkdir -p dist; rm -f dist/nexus-godot.zip; (cd outils/godot; cp ../../docs/GODOT.md addons/nexus/LISEZ-MOI.md; python3 -m zipfile -c ../../dist/nexus-godot.zip addons; rm addons/nexus/LISEZ-MOI.md); ls -la dist/nexus-godot.zip outils/godot/addons/nexus/bin outils/godot/essai/bin
