#!/bin/bash
# nxp.sh ETAPE… — travailler sur le mod depuis le VPS, le moteur étant sur DYSNO (C:\IrisBuild) :
#   envoyer | compiler | contenu   les sources, l'éditeur avec le mod, les matières (rapportées ici)
#   essai NOM…                     essais/NOM.txt joués dans le moteur, sans écran ni son ; photos dans /tmp/$X-photos/NOM
#   NXP_PROJET=SML-mondes NXP_DOSSIER=nxp-mondes : une autre copie du projet, pour ne pas se gêner à deux
#   paquet                         le zip du jeu, rapporté dans /tmp/NexusPortes-paquet.zip
set -euo pipefail
D=$(cd "$(dirname "$(readlink -f "$0")")/.." && pwd); B='C:\IrisBuild'; P=${NXP_PROJET:-SML}; X=${NXP_DOSSIER:-nxp}; M="$B\\$P\\Mods\\NexusPortes"
pc "\$null = New-Item -ItemType Directory -Force $B\\$X" >/dev/null
etape() {
  case "$1" in
  envoyer) t=$(mktemp -d); s=$(sha256sum "$D"/Mods/NexusPortes/Source/ThirdParty/NexusPont/*.lib | sha256sum | cut -c1-16); x=(); [ "$(pc "Get-Content $B\\$X\\lib.txt -ErrorAction SilentlyContinue" | tr -d '\r')" = "$s" ] && x=(--exclude='*.lib')
    tar -C "$D/Mods" "${x[@]}" -czf "$t/m.tgz" NexusPortes; pc envoyer "$t/m.tgz" C:/IrisBuild/$X/m.tgz >/dev/null; pc envoyer "$D/outils/construire.ps1" C:/IrisBuild/$X/construire.ps1 >/dev/null
    pc "Remove-Item $M\\Source\\NexusPortes -Recurse -Force -ErrorAction SilentlyContinue; tar -xmzf $B\\$X\\m.tgz -C $B\\$P\\Mods; if(\$LASTEXITCODE){exit 1}; Set-Content $B\\$X\\lib.txt $s; 'envoye'"; rm -r "$t";;
  compiler) pc "powershell -ExecutionPolicy Bypass -File $B\\$X\\construire.ps1 -Etape editeur -Projet $P -Nxp $X";;
  contenu) pc envoyer "$D/outils/materiaux.py" C:/IrisBuild/$X/materiaux.py >/dev/null
    pc "Remove-Item $M\\Content\\*.uasset -ErrorAction SilentlyContinue; & $B\\UE-CSS\\Engine\\Binaries\\Win64\\UnrealEditor-Cmd.exe $B\\$P\\FactoryGame.uproject -run=pythonscript '-script=$B\\$X\\materiaux.py' -unattended -nosplash '-abslog=$B\\$X\\materiaux.log' *> \$null; Select-String $B\\$X\\materiaux.log -Pattern 'Python: Error|Traceback|[Ff]ailed to compile' | select -exp Line; tar -czf $B\\$X\\contenu.tgz -C $M Content"
    pc recevoir C:/IrisBuild/$X/contenu.tgz /tmp/$X-contenu.tgz >/dev/null; tar -C "$D/Mods/NexusPortes" -xzf /tmp/$X-contenu.tgz; ls "$D/Mods/NexusPortes/Content" | wc -l;;
  paquet) pc "powershell -ExecutionPolicy Bypass -File $B\\$X\\construire.ps1 -Etape paquet -Projet $P -Nxp $X"; f=$(pc "(gci $B\\$P\\Saved\\ArchivedPlugins\\NexusPortes\\*Windows*.zip | sort LastWriteTime | select -last 1).FullName" | tr -d '\r' | tail -1); pc recevoir "${f//\\//}" /tmp/NexusPortes-paquet.zip >/dev/null; ls -l /tmp/NexusPortes-paquet.zip;;
  *) sed -n '2,6p' "$0"; exit 2;;
  esac
}
essai() {
  # -m à l'envoi : des sources datées d'ici sembleraient plus vieilles que la dernière DLL, et rien ne serait recompilé
  # @USINE@, @FREEDOOM@ : les codes d'invitation de nos deux hôtes d'essai (essais/hotes.sh)
  sed "s/@ACCUEIL@/$(cat /tmp/nxs/code-accueil 2>/dev/null)/; s/@MINECRAFT@/$(cat /tmp/nxs/code-minecraft 2>/dev/null)/; s/@USINE@/$(cat /tmp/nxs/code-usine 2>/dev/null)/; s/@FREEDOOM@/$(cat /tmp/nxs/code-freedoom 2>/dev/null)/" "$D/essais/$1.txt" > "/tmp/$X-$1.txt"; pc envoyer "/tmp/$X-$1.txt" "C:/IrisBuild/$X/$1.txt" >/dev/null; pc envoyer "$D/essais/essai.ps1" C:/IrisBuild/$X/essai.ps1 >/dev/null
  if [ "$1" = invitations ]; then pc envoyer /tmp/nxs/invitations C:/IrisBuild/$X/invitations-invitations.txt >/dev/null; fi
  pc "powershell -ExecutionPolicy Bypass -File $B\\$X\\essai.ps1 -Nom $1 -Projet $P -Nxp $X"; rm -rf "/tmp/$X-photos/$1"; mkdir -p "/tmp/$X-photos/$1"
  pc recevoir "C:/IrisBuild/$X/$1.tgz" "/tmp/$X-photos/$1.tgz" >/dev/null 2>&1 && tar -C "/tmp/$X-photos/$1" -xzf "/tmp/$X-photos/$1.tgz" && ls "/tmp/$X-photos/$1/photos" | head -30
}
[ $# -gt 0 ] || { sed -n '2,6p' "$0"; exit 2; }
while [ $# -gt 0 ]; do if [ "$1" = essai ]; then shift; for n in "$@"; do essai "$n" > "/tmp/$X-essai-$n.log" 2>&1 & done; wait; for n in "$@"; do echo "== $n"; cat "/tmp/$X-essai-$n.log"; done; exit 0; else etape "$1"; shift; fi; done
