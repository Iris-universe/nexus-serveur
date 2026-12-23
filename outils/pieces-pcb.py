#!/usr/bin/env python3
"""Les circuits imprimés : la fraise qui se monte à la place de la tête d'impression, la plaque de cuivre, et les circuits tirés de vrais fichiers KiCad ; écrits dans un univers.
  pieces-pcb.py DOSSIER_UNIVERS        (après pieces-braser.py : la plaque 64 imprimée sert de coque)
Les circuits sont dans outils/circuits/ (outils/pcb.py les lit dans un .kicad_pcb)."""
import json, sys
from pathlib import Path
if len(sys.argv) != 2: raise SystemExit(__doc__)
U = Path(sys.argv[1]); ID = json.loads((U / "univers.json").read_text())["id"]; N, M = "nexus:", "minecraft:"; ICI = Path(__file__).resolve().parent / "circuits"
NUIT, BORD, GRIS, CLAIR, ORANGE, CUIVRE, CYAN = "#1e212c", "#3a3f52", "#8f98b4", "#dfe4f0", "#e07a2c", "#d68e4e", "#40d0e2"
def b(x, y, z, l, h, p, c, m=0): return [round(v, 2) for v in (x, y, z, x + l, y + h, z + p)] + [c] + ([m] if m else [])
def fraise():
    """Même boîtier et même prise que la tête d'impression : elles s'échangent. Dessous, la broche (mobile) et sa pointe en V."""
    l = [b(0, 14, 0, 64, 16, 64, BORD), b(2, 30, 2, 60, 2, 60, NUIT), b(8, 18, 0, 48, 8, .8, NUIT), b(12, 20, 0, 8, 4, .9, ORANGE, 1), b(26, 20, 0, 26, 4, .9, GRIS)] + [b(x, 16, 12 + 8 * i, 1, 12, 4, NUIT) for x in (0, 63) for i in range(5)]
    for e in l: e[2], e[5] = max(0, e[2]), max(e[5], e[2] + .4)
    l += [b(16, 12, 16, 32, 8, 32, GRIS, 3), b(20, 8, 20, 24, 4, 24, CLAIR, 3), b(26, 5, 26, 12, 3, 12, ORANGE, 3), b(29, 3, 29, 6, 2, 6, NUIT, 3), b(30.8, 1, 30.8, 2.4, 2, 2.4, CLAIR, 3), b(31.5, 0, 31.5, 1, 1, 1, "#f4f7ff", 3)]
    return {"nom": "Fraise à circuits", "etat": "idee", "mm": [64, 32, 64], "effet": "À la place de la tête d'impression : taille un circuit dans la plaque de cuivre posée sous elle.", "machine": {"watts": 90, "tete": {"course": 1536, "travers": 128, "ms-par-mm": 50}}, "prises": [{"type": "tete-64", "ou": [32, 32, 32], "vers": "haut"}], "boites": l}
def plaque():
    l = [b(0, 0, 0, 96, .3, 96, CUIVRE), b(0, .3, 0, 96, 1.3, 96, "#c9b98a"), b(0, 1.6, 0, 96, .3, 96, CUIVRE)] + [b(8 + 16 * i, 1.9, 0, 2 + i % 3, .05, 96, "#dc9a5c") for i in range(6)]
    return {"nom": "Plaque de cuivre", "etat": "idee", "mm": [96, 2, 96], "effet": "De la fibre de verre entre deux feuilles de cuivre. À poser sous une fraise.", "prix": 10, "machine": {"cuivre": True}, "boites": l}
CIRCUITS = {
  "pcb-face-rgb": ("face-rgb", "Circuit face RGB 8 × 8", 40, "64 LED au pas de 8 mm. Le vrai circuit, piste par piste, tiré de son fichier KiCad.", "Brasé. Avec un Pico, des contacts et une coque : une face matrice 8 × 8."),
  "pcb-contact": ("contact", "Circuit de contact v5", 8, "La croix de contacts d'un bion, hermaphrodite. Le vrai circuit, tiré de son fichier KiCad.", "Brasé : les contacts d'un bion.")}
def piece(k): return {"type": "neoforge:components", "items": N + "piece", "components": {N + "piece": f"{ID}:{k}"}, "strict": False}
def recette(nom, ing, res): r = U / f"data/{ID}/recipe/{nom}.json"; r.parent.mkdir(parents=True, exist_ok=True); r.write_text(json.dumps({"type": M + "crafting_shapeless", "category": "misc", "ingredients": ing, "result": res}, indent=1) + "\n")
def ecrire(nom, d): (U / f"pieces/{nom}.json").write_text(json.dumps({"etiquettes": [], **d}, ensure_ascii=False, separators=(",", ":") if "pcb" in d else None) + "\n"); print(f"✓ {nom}")
for nom, f, ing in (("fraise", fraise, [N + "nema17", N + "pico", N + "coque", M + "iron_ingot", M + "flint"]), ("plaque-cuivre", plaque, [M + "copper_ingot", M + "glass_pane", M + "paper"])):
    d = f(); assert all(0 <= x[i] < x[i + 3] <= d["mm"][i] for x in d["boites"] for i in range(3)), nom; ecrire(nom, d); recette(nom, [{"item": i} for i in ing], {"id": N + "piece", "count": 1, "components": {N + "piece": f"{ID}:{nom}"}})
for nom, (f, titre, prix, effet, donne) in CIRCUITS.items(): ecrire(nom, {"nom": titre, "etat": "idee", "effet": effet, "donne": donne, "prix": prix, "pcb": json.loads((ICI / f"{f}.json").read_text())})
coque = [{"type": "neoforge:compound", "children": [{"item": N + "coque"}, piece("plaque-64")]}] if (U / "pieces/plaque-64.json").exists() else [{"item": N + "coque"}]
recette("monter-face-matrice-circuit", [piece("pcb-face-rgb-brasee"), {"item": N + "pico"}, {"item": N + "pogo"}] + coque, {"id": N + "face_matrice", "count": 1})
recette("monter-contacts", [piece("pcb-contact-brasee")], {"id": N + "pogo", "count": 1})
u = json.loads((U / "univers.json").read_text())
if "pcb@1" not in u["requis"]: u["requis"].append("pcb@1"); (U / "univers.json").write_text(json.dumps(u, ensure_ascii=False, indent=1) + "\n")
