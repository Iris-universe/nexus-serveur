#!/bin/bash
# preparer.sh [DOSSIER] : prend le moteur (doomgeneric, GPL-2.0) à une version précise, y ajoute pont.c, compile « pont » et range ses sources à côté.
# Prend aussi Freedoom (licence BSD) : les niveaux, images et sons, libres ; jamais ceux du jeu d'origine.
set -euo pipefail
ICI=$(cd "$(dirname "$0")" && pwd); D=${1:-$HOME/.cache/nexus-jeu/pret}; V=e257a09527062bfb986b6e5e0780839b6cbd5b71
FV=0.13.0; FS=3f9b264f3e3ce503b4fb7f6bdcb1f419d93c7b546f4df3e874dd878db9688f59
mkdir -p "$D"; T=$(mktemp -d); trap 'rm -rf "$T"' EXIT
if [ ! -d "$D/doomgeneric-$V" ]; then git -C "$T" init -q m; git -C "$T/m" fetch -q --depth 1 https://github.com/ozkl/doomgeneric $V; git -C "$T/m" checkout -q FETCH_HEAD; rm -rf "$T/m/.git"; mv "$T/m" "$D/doomgeneric-$V"; fi
S="$T/source"; mkdir "$S"; cp "$D/doomgeneric-$V"/doomgeneric/*.[ch] "$S"; cp "$D/doomgeneric-$V/LICENSE" "$S/COPYING"; cp "$ICI/pont.c" "$ICI/preparer.sh" "$S"
# deux retouches : un numéro à chaque chose, et le visage lisible du dehors
sed -i 's/^    struct mobj_s\*\ttracer;.*/&\n    int nexus_id;/' "$S/p_mobj.h"; sed -i 's/^static int\tst_faceindex/int st_faceindex/' "$S/st_stuff.c"; grep -q nexus_id "$S/p_mobj.h"; grep -q '^int st_faceindex' "$S/st_stuff.c"
cd "$S"; rm -f doomgeneric_*.c i_allegro*.c i_sdl*.c gusconf.c mus2mid.c icon.c i_cdmus.c.orig; W="-Wl,--wrap=S_StartSound,--wrap=P_PlayerThink,--wrap=P_DamageMobj,--wrap=P_TeleportMove"
for f in *.c; do echo "$f"; done | xargs -P 4 -I{} gcc -O2 -g0 -w -fcommon -fno-strict-aliasing -fwrapv -std=gnu11 -DNORMALUNIX -DLINUX -D_DEFAULT_SOURCE -c {}
gcc -O2 -s *.o $W -lm -o "$D/pont.neuf"; rm -f *.o; mv "$D/pont.neuf" "$D/pont"
if command -v x86_64-w64-mingw32-gcc >/dev/null; then for f in *.c; do echo "$f"; done | xargs -P 4 -I{} x86_64-w64-mingw32-gcc -O2 -g0 -w -fcommon -fno-strict-aliasing -fwrapv -std=gnu11 -c {}; x86_64-w64-mingw32-gcc -O2 -s *.o $W -static -lm -o "$D/pont.exe"; rm -f *.o; fi   # pour héberger depuis Windows
tar -C "$T" -czf "$D/pont-sources.tar.gz" source   # la GPL demande que les sources suivent le programme
if [ ! -f "$D/freedoom1.wad" ]; then curl -fsSL -o "$T/f.zip" https://github.com/freedoom/freedoom/releases/download/v$FV/freedoom-$FV.zip; echo "$FS  $T/f.zip" | sha256sum -c --quiet; python3 -I - "$T/f.zip" "$D" $FV <<'P'
import sys, zipfile
z, d, v = sys.argv[1:]; z = zipfile.ZipFile(z)
for a, b in (("freedoom1.wad", "freedoom1.wad"), ("COPYING.txt", "FREEDOOM-LICENCE.txt"), ("CREDITS.txt", "FREEDOOM-CREDITS.txt")): open(f"{d}/{b}", "wb").write(z.read(f"freedoom-{v}/{a}"))
P
fi
ls -la "$D"
