#!/bin/bash
# preparer.sh [DOSSIER] : prend le moteur (QuakeSpasm, GPL-2.0 ou suivante) à une version précise, y ajoute pont.c, compile « pont » et range ses sources à côté.
# Prend aussi LibreQuake (images, sons, niveaux : BSD ; règles du jeu : GPL-2.0), jamais les fichiers du jeu du commerce.
set -euo pipefail
ICI=$(cd "$(dirname "$0")" && pwd); D=${1:-$HOME/.cache/nexus-librequake/pret}; V=45ceb518f0f87c7c3bf141e5c6fb8d22d8251f9f
LV=v0.09-beta; LS=623e463b35811216244f9ba15e0c45abc1765288650b5e3d36a899b35e4bcf3d
mkdir -p "$D"; T=$(mktemp -d); trap 'rm -rf "$T"' EXIT
if [ ! -d "$D/quakespasm-$V" ]; then git -C "$T" init -q m; git -C "$T/m" fetch -q --depth 1 https://github.com/sezero/quakespasm $V; git -C "$T/m" checkout -q FETCH_HEAD; rm -rf "$T/m/.git"; mv "$T/m" "$D/quakespasm-$V"; fi
S="$T/source"; mkdir "$S"; cp "$D/quakespasm-$V"/Quake/*.[ch] "$D/quakespasm-$V/Quake/progdefs.q1" "$S"; cp "$D/quakespasm-$V/LICENSE.txt" "$S/COPYING"; cp -r "$ICI/pont.c" "$ICI/vide.c" "$ICI/muet.c" "$ICI/preparer.sh" "$ICI/faux" "$S"; cd "$S"
# cinq retouches : la marche et l'ordre des tours sont dans pont.c ; ce qui ne bouge jamais, les bruits de fond et le niveau suivant se disent dehors ; pas de niveau au démarrage
sed -i 's/^void SV_Physics_Client (edict_t/void SV_Physics_Client_origine (edict_t/; s/^void SV_Physics (void)/void SV_Physics_Client (edict_t *ent, int num);\nvoid SV_Physics_origine (void)/; s/^static void \(SV_Physics_[A-Z]\)/void \1/' sv_phys.c
sed -i 's/^static void PF_makestatic (void)/void nexus_fixe (edict_t *); void nexus_suite (const char *);\n&/; /static void PF_makestatic (void)/,/^}/s/^\tent = G_EDICT(OFS_PARM0);/&\n\tnexus_fixe (ent);/; s/^static void PF_ambientsound (void)/void nexus_ambiance (const float *, const char *, float, float);\n&/; /static void PF_ambientsound (void)/,/^}/s/^\tattenuation = G_FLOAT(OFS_PARM3);/&\n\tnexus_ambiance (pos, samp, vol, attenuation);/; s/^\tCbuf_AddText (va("changelevel %s\\n",s));/\tnexus_suite (s);/' pr_cmds.c
sed -i 's/^\t\t\tCbuf_AddText ("map start\\n");/\t\t\t;/' host.c; sed -i '/^static size_t mz_zip_file_read_func/i #if 0' common.c; python3 -I - common.c <<'P'
import re, sys
s = open(sys.argv[1]).read(); i = s.index('LOC_LoadFile\n=='); j = s.index('void LOC_LoadFile (const char *file)\n{'); k = s.index('\n}\n', j) + 3   # les traductions lisent un fichier par SDL : on s'en passe
open(sys.argv[1], 'w').write(s[:j] + '#endif\nvoid LOC_LoadFile (const char *file) { (void) file; }\n' + s[k:])
P
[ "$(grep -c nexus_ pr_cmds.c)" = 5 ]; grep -q SV_Physics_origine sv_phys.c; ! grep -q '"map start' host.c
F="cmd common crc cvar host host_cmd mathlib pr_cmds pr_edict pr_exec sv_main sv_move sv_phys sv_user world zone gl_model wad miniz strlcat strlcpy pont vide muet"; O="-O2 -g0 -w -I. -Ifaux -DUSE_SDL2 -std=gnu11 -fno-strict-aliasing -fwrapv -fcommon"; W="-Wl,--wrap=SV_StartSound,--wrap=SV_StartParticle,--wrap=SV_SpawnServer"
faire() { for f in $F; do echo $f; done | xargs -P 4 -I{} $1 $O -c {}.c; $1 -O2 -s $(printf '%s.o ' $F) $W $3 -lm -o "$2"; rm -f ./*.o; }
faire gcc "$D/pont.neuf" ""; mv "$D/pont.neuf" "$D/pont"; if [ -n "${WINDOWS:-}" ] && command -v x86_64-w64-mingw32-gcc >/dev/null; then faire x86_64-w64-mingw32-gcc "$D/pont.exe" -static; fi   # pour héberger depuis Windows
tar -C "$T" -czf "$D/pont-sources.tar.gz" source   # la GPL demande que les sources suivent le programme
if [ ! -f "$D/id1/pak1.pak" ]; then Z=${LIBREQUAKE_ZIP:-$T/l.zip}; [ -f "$Z" ] || curl -fsSL -o "$Z" https://github.com/lavenderdotpet/LibreQuake/releases/download/$LV/full.zip; echo "$LS  $Z" | sha256sum -c --quiet; mkdir -p "$D/id1" "$D/licences"; python3 -I - "$Z" "$D" <<'P'
import sys, zipfile
z = zipfile.ZipFile(sys.argv[1]); d = sys.argv[2]
for n in z.namelist():
    if n.endswith('.pak') and n.count('/') == 2: open(f"{d}/id1/{n.split('/')[-1]}", 'wb').write(z.read(n))
    if '/docs/' in n and any(k in n for k in ('COPYING', 'CREDITS', 'LICENCE', 'LibreProgs')): open(f"{d}/licences/{n.split('/docs/')[1].replace('/', '-')}", 'wb').write(z.read(n))
P
# les règles du jeu (progs.dat) sont GPL : leurs sources aussi sont rangées à côté
git -C "$T" clone -q --depth 1 -b $LV https://github.com/lavenderdotpet/LibreQuake lq 2>/dev/null && tar -C "$T/lq" -czf "$D/regles-sources.tar.gz" qcsrc; fi
ls -la "$D"
