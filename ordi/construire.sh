#!/bin/bash
# construire.sh [noyau|racine|tout] : refait le Linux des ordinateurs du jeu depuis les sources officielles.
#   → mod/src/main/resources/ordi/{amorce.gz,noyau.gz,disque.gz}, et `sources.txt` : d'où vient chaque logiciel, son empreinte, sa licence.
#   Il faut : gcc-riscv64-linux-gnu flex bison bc e2fsprogs fakeroot. Travail dans ~/.cache/ordi/src (2 Go), qu'on peut effacer ensuite.
set -euo pipefail; ICI=$(cd "$(dirname "$0")" && pwd); S=${ORDI_SRC:-$HOME/.cache/ordi/src}; R=$ICI/../mod/src/main/resources/ordi; mkdir -p "$S" "$R"; J=${J:-3}; X=riscv64-linux-gnu-
prendre() { # fichier adresse : télécharge une fois, vérifie l'empreinte notée dans sources.txt
  [ -s "$S/$1" ] || { curl -fL --retry 3 -so "$S/$1.p" "$2"; mv "$S/$1.p" "$S/$1"; }
  local e; e=$(sha256sum "$S/$1" | cut -d' ' -f1); grep -q "$e" "$ICI/sources.txt" || { echo "empreinte inconnue : $1 $e"; [ "${NOTER:-}" ] || exit 1; echo "$e  $1  $2" >> "$ICI/sources.txt"; }; }
ouvrir() { [ -d "$S/$2" ] || { mkdir -p "$S/$2.p"; tar xf "$S/$1" -C "$S/$2.p" --strip-components=1; mv "$S/$2.p" "$S/$2"; [ -z "${3:-}" ] || for c in $3; do (cd "$S/$2"; patch -sp1 < "$ICI/correctifs/$c"); done; }; }
LINUX=6.6.166 SBI=1.5.1 MUSL=1.2.5 BB=1.36.1 LUA=5.4.7 NC=6.5 NANO=8.3 MPY=1.24.1
sources() {
  prendre linux.tar.xz https://cdn.kernel.org/pub/linux/kernel/v6.x/linux-$LINUX.tar.xz & prendre opensbi.tar.gz https://github.com/riscv-software-src/opensbi/archive/refs/tags/v$SBI.tar.gz & prendre musl.tar.gz https://musl.libc.org/releases/musl-$MUSL.tar.gz &
  prendre busybox.tar.bz2 https://busybox.net/downloads/busybox-$BB.tar.bz2 & prendre lua.tar.gz https://www.lua.org/ftp/lua-$LUA.tar.gz & prendre ncurses.tar.gz https://ftp.gnu.org/gnu/ncurses/ncurses-$NC.tar.gz & prendre nano.tar.xz https://www.nano-editor.org/dist/v8/nano-$NANO.tar.xz & prendre micropython.tar.xz https://micropython.org/resources/source/micropython-$MPY.tar.xz &
  local k=0; for p in $(jobs -p); do wait $p || k=1; done; return $k; }
noyau() {
  ouvrir linux.tar.xz linux "linux-sedna-syscon.patch linux-purgatory.patch"; ouvrir opensbi.tar.gz opensbi
  # l'arbre matériel est posé juste après le noyau : une barrette de 16 Mo suffit
  sed -i 's/0x2200000/0x800000/' "$S/opensbi/platform/generic/objects.mk"
  (cd "$S/linux"; export ARCH=riscv CROSS_COMPILE=$X KBUILD_BUILD_USER=nexus KBUILD_BUILD_HOST=nexus; make -s tinyconfig; scripts/kconfig/merge_config.sh -m .config "$ICI/noyau.config" >/dev/null; make -s olddefconfig; nice make -s -j$J Image)
  (cd "$S/opensbi"; nice make -s -j$J PLATFORM=generic CROSS_COMPILE=$X FW_PAYLOAD=n FW_DYNAMIC=n)
  gzip -9nc "$S/linux/arch/riscv/boot/Image" > "$R/noyau.gz"; gzip -9nc "$S/opensbi/build/platform/generic/firmware/fw_jump.bin" > "$R/amorce.gz"; ls -la "$R" "$S/linux/arch/riscv/boot/Image"; }
. "$ICI/racine.sh"
case ${1:-tout} in sources) sources;; noyau) sources; noyau;; racine) sources; racine;; tout) sources; noyau; racine;; *) sed -n 2,4p "$0";; esac
