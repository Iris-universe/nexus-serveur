#!/bin/bash
# prendre.sh [DOSSIER] : recopie ici, tels quels, les quatre fichiers du cœur du ploxion espace-temps qui lisent les rectangles 4D. Ils se corrigent là-bas, jamais ici.
set -eu; D=${1:-/home/xb/labo-espace-temps/tools/espace-temps}; cd "$(dirname "$0")"
for f in b4 ciel socle trajet; do cp "$D/src/$f.rs" src/; done; sha256sum src/{b4,ciel,socle,trajet}.rs > pris.txt; echo pris
