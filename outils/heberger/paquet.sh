#!/bin/bash
# paquet.sh [DOSSIER] : de quoi ouvrir un univers chez soi, pour Windows et Linux : un zip chacun, rien à installer. Ne publie rien.
# Il faut lien/construire.sh et jeux/freedoom/moteur/preparer.sh déjà passés, et les cibles rustup x86_64-unknown-linux-musl et x86_64-pc-windows-gnu.
set -euo pipefail; cd "$(dirname "$0")/../.."; D=${1:-/tmp/univers-chez-soi}; PRETS=${PRETS:-$HOME/.cache/nexus-jeu/pret}; C=${CARGO_TARGET_DIR:-$HOME/.cache/cargo-cibles/nexus-paquet}; mkdir -p "$D"
for c in x86_64-unknown-linux-musl x86_64-pc-windows-gnu; do
  CARGO_TARGET_DIR=$C cargo build -q --profile vite --target $c --manifest-path scene/Cargo.toml & CARGO_TARGET_DIR=$C-jeu cargo build -q --profile vite --target $c --manifest-path jeux/freedoom/Cargo.toml & wait -n; wait
  case $c in *windows*) N=windows; X=.exe; L=lien/dist/nexus-lien/windows-x64.exe ;; *) N=linux; X=; L=lien/dist/nexus-lien/linux-x64 ;; esac
  P="$D/univers-chez-soi-$N"; rm -rf "$P" "$P.zip"; mkdir "$P"; for f in usine univers; do cp $C/$c/vite/$f$X "$P/"; done; cp $C-jeu/$c/vite/nexus-freedoom$X "$P/freedoom$X"; cp $L "$P/nexus-lien$X"; cp "$PRETS/pont$X" "$PRETS"/{freedoom1.wad,FREEDOOM-CREDITS.txt,FREEDOOM-LICENCE.txt,pont-sources.tar.gz} outils/heberger/LISEZMOI.txt LICENSE "$P/"
  if [ $N = windows ]; then x86_64-w64-mingw32-strip "$P"/{usine,univers,freedoom}.exe; sed -i 's/$/\r/' "$P/LISEZMOI.txt"; else strip "$P"/{usine,univers,freedoom}; fi; chmod 755 "$P"/{usine,univers,freedoom,nexus-lien,pont}$X
  python3 -c "import shutil,sys; shutil.make_archive(sys.argv[1], 'zip', sys.argv[2], sys.argv[3])" "$P" "$D" "$(basename "$P")"
done; ls -la "$D"/*.zip
