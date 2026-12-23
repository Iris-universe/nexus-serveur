#!/usr/bin/env python3
"""L'établi à bions : un tapis de coupe de 256 mm, écrit dans un univers avec sa recette et la façon dont les bions de 64 s'y montent.
  piece-etabli.py DOSSIER_UNIVERS
Une forme à l'échelle, sans vrai plan derrière : « idée ». Repère : mm depuis le coin, Y en haut, nord = z 0."""
import json, sys
from pathlib import Path
if len(sys.argv) != 2: raise SystemExit(__doc__)
U = Path(sys.argv[1]); ID = json.loads((U / "univers.json").read_text())["id"]
def b(x, y, z, l, h, p, c, vif=0): return [round(v, 1) for v in (x, y, z, x + l, y + h, z + p)] + [c] + ([1] if vif else [])
TAPIS, LIGNE, FORTE, BORD, CLAIR, ORANGE, CYAN, NUIT = "#1d3a5c", "#2f5680", "#6f9fd0", "#1e212c", "#dfe4f0", "#e07a2c", "#40d0e2", "#12141c"
l = [b(1, 1, 1, 254, 11, 254, BORD), b(6, 12, 6, 244, 3, 244, TAPIS)]
for i in range(1, 15):
    k = 16 * i; c, e = (FORTE, 1.4) if i % 4 == 0 else (LIGNE, .8); h = .6 if i % 4 == 0 else .4
    l += [b(k - e / 2, 15, 16, e, h, 224, c), b(16, 15, k - e / 2, 224, h + .1, e, c)]
# la place du prototype : un carré de 128, coins marqués
for x in (64, 192):
    for z in (64, 192): sx, sz = (1 if x < 128 else -1), (1 if z < 128 else -1); l += [b(min(x, x + 18 * sx), 15, z - 1.2, 18, .9, 2.4, ORANGE), b(x - 1.2, 15, min(z, z + 18 * sz), 2.4, .95, 18, ORANGE)]
for x in (0, 246):
    for z in (0, 246): l.append(b(x, 0, z, 10, 15.6, 10, NUIT))
l += [b(96, 3, -0 + .0, 64, 6, 1, CYAN, 1), b(20 + 0, 12, 1, 60, 2, 4, CLAIR)] + [b(22 + 5 * i, 14, 1, .8, .4, 4 if i % 2 == 0 else 2, BORD) for i in range(12)]
for e in l:   # rien ne dépasse, rien n'est plat
    for i in range(6): e[i] = min(max(e[i], 0), (256, 16, 256)[i % 3])
montage = {}; bion = U / "pieces/bion-64.json"
if bion.exists(): d = json.loads(bion.read_text()); montage["64"] = {k: d[k] for k in ("accroches", "prises") if k in d}
(U / "pieces/etabli.json").write_text(json.dumps({"nom": "Établi à bions", "etat": "idee", "mm": [256, 16, 256], "effet": "Clic droit : dessine ton bion, essaie-le dessus, fabrique-le.", "machine": {"etabli": {"montage": montage}}, "boites": l}, ensure_ascii=False, separators=(",", ":")) + "\n")
r = U / f"data/{ID}/recipe/etabli.json"; r.parent.mkdir(parents=True, exist_ok=True)
r.write_text(json.dumps({"type": "minecraft:crafting_shapeless", "category": "misc", "ingredients": [{"item": i} for i in ("nexus:coque", "nexus:coque", "minecraft:copper_ingot", "minecraft:redstone", "minecraft:paper")], "result": {"id": "nexus:piece", "count": 1, "components": {"nexus:piece": f"{ID}:etabli"}}}, indent=1) + "\n")
print(len(l), "boîtes")
