#!/bin/bash
# Pose (ou retire) le mod NexusPortes dans le Satisfactory d'un PC joint par une commande `tour` ou `pc`.
#   poser-tour.sh verifier|installer|retirer [paquet.zip]        (PC=pc pour l'autre machine)
# Refuse si le jeu est ouvert. Copie les sauvegardes et vérifie la copie AVANT de poser. Ne touche à aucun autre mod.
set -euo pipefail
quoi=${1:-}; zip=${2:-$HOME/projets/nexus-paquets/NexusPortes-0.2.0.zip}; PC=${PC:-tour}
case "$quoi" in verifier|installer|retirer) ;; *) sed -n '2,4s/^# \{0,1\}//p' "$0"; exit 2;; esac
sha=-
if [ "$quoi" = installer ]; then
  sha=$(sha256sum "$zip" | cut -d' ' -f1)
  "$PC" 'New-Item -ItemType Directory -Force C:\ProgramData\IrisPC\satisfactory | Out-Null'
  "$PC" envoyer "$zip" C:/ProgramData/IrisPC/satisfactory/NexusPortes.zip
  # les univers de ce serveur (nexus-invite@…) au menu du jeu : leurs codes vont dans un fichier à côté des portes, jamais dans git ni à l'écran
  t=$(mktemp); trap 'rm -f "$t"' EXIT; for u in $(systemctl list-units --no-legend --plain 'nexus-invite@*' | awk '{print $1}'); do sudo journalctl -u "$u" -o cat --no-pager | grep -oE 'nexus-[0-9a-f]{64}-[0-9a-f]+' | tail -1 || true; done > "$t"
  if command -v nexus-monde >/dev/null; then nexus-monde invitation >> "$t" || true; fi   # et le petit monde Minecraft moddé (docs/MONDES.md)
  "$PC" envoyer "$t" C:/ProgramData/IrisPC/satisfactory/invitations.txt
fi
corps=$(cat <<'E'
$ErrorActionPreference='Stop'; $ProgressPreference='SilentlyContinue'
$jeu='C:\Program Files (x86)\Steam\steamapps\common\Satisfactory'; $mods="$jeu\FactoryGame\Mods"; $mod="$mods\NexusPortes"
$z='C:\ProgramData\IrisPC\satisfactory\NexusPortes.zip'
if(Get-Process | ? {$_.Name -match '^FactoryGame'}){'JEU OUVERT : rien fait';exit 3}
if(!(Test-Path "$mods\SML\SML.uplugin")){'SML absent : rien fait';exit 4}
function Etat { gci $mods -Directory | % { "$($_.Name) $((gc "$($_.FullName)\$($_.Name).uplugin" -Raw | ConvertFrom-Json).SemVersion), $((gci $_.FullName -Recurse -File).Count) fichiers" } }
if($quoi -eq 'verifier'){Etat;exit 0}
if($quoi -eq 'retirer'){ if(Test-Path $mod){Remove-Item -LiteralPath $mod -Recurse -Force}; 'NexusPortes retire'; Etat; exit 0 }
if((Get-FileHash $z).Hash -ne $sha){'paquet abime en route : rien fait';exit 5}
$src=@(gci 'C:\Users\*\AppData\Local\FactoryGame\Saved\SaveGames' -Directory | % { $_.Parent } | sort FullName -Unique | % { $_.FullName })
$d="C:\ProgramData\IrisPC\sauvegardes-satisfactory\$(Get-Date -f yyyy-MM-dd_HHmmss)"; $i=0
foreach($s in $src){ $i++; $c="$d\$i"; New-Item -ItemType Directory -Force $c | Out-Null
  Copy-Item "$s\SaveGames" $c -Recurse
  $a=@(gci "$s\SaveGames" -Recurse -File); $n=0
  foreach($f in $a){ $g="$c\SaveGames"+$f.FullName.Substring("$s\SaveGames".Length); if(!(Test-Path -LiteralPath $g) -or (Get-FileHash -LiteralPath $g).Hash -ne (Get-FileHash -LiteralPath $f.FullName).Hash){"copie fausse : $g ; rien pose";exit 6}; $n++ }
  "$n fichiers de sauvegarde copies et verifies dans $c" }
if($i -eq 0){'aucune sauvegarde trouvee : rien pose';exit 7}
$t="$mods\..\NexusPortes.neuf"; if(Test-Path $t){Remove-Item $t -Recurse -Force}
Expand-Archive $z $t
foreach($f in 'NexusPortes.uplugin','Binaries\Win64','Content\Paks'){ if(!(Test-Path "$t\$f")){"il manque $f : rien pose";Remove-Item $t -Recurse -Force;exit 8} }
if(Test-Path $mod){Remove-Item -LiteralPath $mod -Recurse -Force}
Move-Item $t $mod
$inv='C:\ProgramData\IrisPC\satisfactory\invitations.txt'
if((Test-Path $inv) -and $src.Count -eq 1){ $c="$($src[0])\NexusPortes"; New-Item -ItemType Directory -Force $c | Out-Null; Copy-Item $inv "$c\invitations.txt" -Force; "$(@(gc $inv | ? {$_}).Count) univers invites" }; Remove-Item $inv -Force -ErrorAction SilentlyContinue
Etat; 'FINI'; exit 0
E
)
Z=$(printf '$quoi=%s;$sha=%s\n%s' "'$quoi'" "'$sha'" "$corps" | gzip -9c | base64 -w0)   # ligne de commande Windows : 8191 caractères au plus
"$PC" "\$r=New-Object IO.StreamReader(([IO.Compression.GZipStream]::new([IO.MemoryStream]::new([Convert]::FromBase64String('$Z')),[IO.Compression.CompressionMode]::Decompress)),[Text.Encoding]::UTF8); & ([scriptblock]::Create(\$r.ReadToEnd()))"
