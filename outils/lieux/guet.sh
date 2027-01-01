#!/bin/bash
# nexus-lieux-guet [--aide] : les ploxions que leur auteur a ouverts au nexus (manifest.lieu, docs/LIEUX.md) ont leur porte. Une fois par jour (nexus-lieux-guet.timer).
#   Cherche les déclarations dans le code en ligne, ouvre vraiment chaque page, relève ses murs, et relance l'univers « ploxions » si quelque chose a changé. Aucun lieu ouvert : l'univers reste éteint.
#   IDS="a b" : ceux-là au lieu de chercher · BASE=adresse des pages · FICHES=dossier · ESSAI=1 : ne touche pas au service
set -euo pipefail; case "${1:-}" in -h|--help|--aide) sed -n '2,4p' "$0" | sed 's/^# *//'; exit;; esac
ICI=/usr/local/lib/nexus-lieux; cd "${SOURCES:-$ICI}"; F=${FICHES:-/var/lib/nexus-lieux/fiches}; LABO=${LABO:-/home/xb/xerboxion/labo}; mkdir -p "$F"
[ -n "${IDS+x}" ] || { sudo -u xb git -C "$LABO" fetch -q origin 2>/dev/null || true; IDS=$(sudo -u xb git -C "$LABO" grep -lE "\blieu: ?\{ ?v: ?1" origin/main -- 'resources/views/ploxions/*/app.blade.php' | sed -E 's|.*/ploxions/([a-z0-9-]+)/.*|\1|' | sort -u || true); }
D=$(mktemp -d /tmp/nexus-lieux.XXXXXX); trap 'rm -rf "$D"' EXIT
# les anciens sont rouverts aussi : un auteur qui retire la ligne referme sa porte
T=$( (echo $IDS | tr ' ' '\n'; find "$F" -name '*.json' -printf '%f\n' | sed 's/\.json$//') | sort -u | grep . || true); [ -n "$T" ] || { echo "aucun ploxion ouvert au nexus"; exit 0; }
DANS="$D/" PW=${PW:-$HOME/outils/digitec/node_modules/playwright-core} CHROME=${CHROME:-$(ls -d ~/.cache/ms-playwright/chromium-*/chrome-linux/chrome | tail -1)} LOGICIEL=1 DE=1 timeout 900 node outils/lieux/relever.cjs $T
python3 -I - "$D" "$F" <<'P'
import json, os, sys
d, f = sys.argv[1:]; change = []
for n in sorted(os.listdir(d)):
    if not n.endswith(".json"): continue
    r = json.load(open(f"{d}/{n}")); la = f"{f}/{n}"; avant = json.load(open(la)) if os.path.exists(la) else None
    if r.get("declare") and not r.get("non"):
        # le même lieu, à peu de chose près : on ne dérange pas ceux qui y sont
        if avant is None or any(avant.get(k) != r.get(k) for k in ("nom", "declaration")) or abs(len(avant["boites"]) - len(r["boites"])) > len(avant["boites"]) * .05 + 2:
            json.dump(r, open(la + ".tmp", "w")); os.replace(la + ".tmp", la); change.append(("" if avant else "nouveau : ") + r["id"])
    elif avant and r.get("http") in (200, 404) and not str(r.get("non", "")).startswith("erreur"):
        if not r.get("declare"): os.remove(la); change.append("refermé : " + r["id"])
        else: print(r["id"], "ne démarre pas, on garde l'ancien relevé")
print("changement : " + ", ".join(change) if change else "rien de neuf"); open(f"{d}/change", "w").write(", ".join(change))
P
[ -z "${ESSAI:-}" ] || exit 0; [ -s "$D/change" ] || exit 0; chmod -R a+rX "$F"
if [ -n "$(find "$F" -name '*.json')" ]; then sudo systemctl restart nexus-lieux; sleep 3; systemctl is-active nexus-lieux; else sudo systemctl stop nexus-lieux; fi
[ ! -d /var/lib/bilan-fait/ajouts ] || echo "Nexus, ploxions ouverts : $(cat "$D/change")" >> /var/lib/bilan-fait/ajouts/nexus-lieux.txt 2>/dev/null || true
