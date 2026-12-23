#!/usr/bin/env python3
"""Les pièces du réseau (secteur, antenne, mât, parabole, info), dessinées ici, écrites dans un univers avec leurs recettes.
  pieces-antennes.py DOSSIER_UNIVERS
Pas de vrai plan derrière : des formes à l'échelle de vraies pièces du commerce, donc « idée ». Repère : mm depuis le coin, Y en haut, nord = z 0."""
import json, math, sys
from pathlib import Path
if len(sys.argv) != 2: raise SystemExit(__doc__)
U = Path(sys.argv[1]); ID = json.loads((U / "univers.json").read_text())["id"]
NUIT, BORD, GRIS, CLAIR, ORANGE, CUIVRE, VERT, BLEU = "#1e212c", "#3a3f52", "#8f98b4", "#dfe4f0", "#e07a2c", "#d68e4e", "#58e88c", "#40d0e2"
def b(x, y, z, l, h, p, c, vif=0): return [round(v, 1) for v in (x, y, z, x + l, y + h, z + p)] + [c] + ([1] if vif else [])
def boitier(haut=64):
    """Une coque de 64 mm : corps, arêtes plus claires, couches d'impression visibles."""
    l = [b(2, 2, 2, 60, haut - 4, 60, NUIT)]
    for x in (0, 59):
        for z in (0, 59): l.append(b(x, 0, z, 5, haut, 5, BORD))
    for y in (0, haut - 5):
        for z in (0, 59): l.append(b(5, y, z, 54, 5, 5, BORD))
        for x in (0, 59): l.append(b(x, y, 5, 5, 5, 54, BORD))
    return l
def rond(cx, cz, y, h, r, c, n=4, vif=0):
    """Un disque à plat en n bandes emboîtées."""
    l = []
    for i in range(n): a = r * math.cos((i + .5) * math.pi / 2 / n); d = r * math.sin((i + .5) * math.pi / 2 / n); l.append(b(cx - a, y + i * .02, cz - d, 2 * a, h - i * .04, 2 * d, c, vif))
    return l
def secteur():
    l = boitier() + [b(16, 64, 24, 8, 10, 16, CLAIR), b(40, 64, 24, 8, 10, 16, CLAIR), b(18, 74, 28, 4, 4, 8, CUIVRE), b(42, 74, 28, 4, 4, 8, CUIVRE), b(14, 18, .8, 36, 26, 1.2, "#2a2e3c")]
    l += [b(30, 33, .3, 8, 8, .6, ORANGE), b(26, 27, .3, 8, 8, .6, ORANGE), b(28, 38, .3, 6, 5, .6, ORANGE), b(29, 21, .3, 4, 7, .6, ORANGE)]
    return {"nom": "Bion secteur", "etat": "idee", "mm": [64, 78, 64], "effet": "Branche un câble : il donne le courant à tout ce qui est monté avec lui.", "machine": {"secteur": True}, "boites": l}
def antenne():
    l = [e for e in boitier()] + rond(32, 32, 64, 14, 11, CUIVRE, 3) + rond(32, 32, 78, 22, 8, NUIT, 3) + [b(29.5, 100, 29.5, 5, 140, 5, BORD), b(28.5, 240, 28.5, 7, 16, 7, ORANGE)]
    l += [b(20 + 7 * i, 18, .4, 5, 8 + 7 * i, 1.6, VERT, 1) for i in range(4)]
    return {"nom": "Bion antenne", "etat": "idee", "mm": [64, 256, 64], "effet": "Couvre 48 blocs, et 8 de plus par mètre de haut. Se relie aux antennes qu'elle voit.", "machine": {"watts": 15, "antenne": {"portee": 48, "par-metre": 8, "max": 160}}, "boites": l}
def mat():
    """Un tronçon de pylône : quatre tubes et des croisillons en escalier."""
    l = []
    for x in (0, 116):
        for z in (0, 116): l.append(b(x, 0, z, 12, 1024, 12, GRIS))
    for y in (0, 338, 676, 1012):
        for k in (2, 118): l += [b(12, y, k, 104, 12, 8, GRIS), b(k, y, 12, 8, 12, 104, GRIS)]
    for e in range(3):
        for i in range(12):
            y, u = 12 + 338 * e + i * 27, 12 + i * 8.7
            for f, k in enumerate((4, 119)):
                v = u if (e + f) % 2 else 116 - u - 8.7
                l += [b(v, y, k, 8.7, 28, 5, BORD), b(k, y, v, 5, 28, 8.7, BORD)]
    return {"nom": "Mât 1 m", "etat": "idee", "mm": [128, 1024, 128], "effet": "Empile-les : plus une antenne est haute, plus elle porte loin.", "boites": l}
def parabole():
    """Une coupe de 800 mm qui regarde le ciel, sur son pied, avec son bras et sa tête."""
    R, C, l = 400, 400, []; l += rond(C, C, 0, 40, 64, NUIT, 3) + rond(C, C, 40, 70, 34, BORD, 3)
    pas = 50
    # par anneaux : la coupe monte vers le bord ; chaque rangée ne garde que ses deux bouts
    niveaux = [(0, 150), (150, 235), (235, 300), (300, 352), (352, R)]
    for k, (r0, r1) in enumerate(niveaux):
        y = 104 + 30 * k; c = CLAIR if k < 4 else ORANGE
        for i in range(-8, 8):
            z = (i + .5) * pas
            if abs(z) >= r1: continue
            a1 = math.sqrt(r1 * r1 - z * z); a0 = math.sqrt(r0 * r0 - z * z) if abs(z) < r0 else 0
            for s in ([(-a1, a1)] if a0 == 0 else [(-a1, -a0), (a0, a1)]): l.append(b(C + s[0], y, C + z - pas / 2, s[1] - s[0], 34 if k < 4 else 40, pas, c))
    for i in range(7): l += [b(C - 220 + 30 * i, 225 + 28 * i, C - 8, 34, 30, 16, BORD), b(C + 186 - 30 * i, 225 + 28 * i, C - 8, 34, 30, 16, BORD)]
    l += rond(C, C, 380, 60, 38, NUIT, 3) + rond(C, C, 440, 10, 24, BLEU, 3, 1)
    return {"nom": "Parabole", "etat": "idee", "mm": [800, 450, 800], "effet": "Relie tout le réseau au vrai internet. À 6 m de haut, à l'air libre, avec un bion antenne.", "machine": {"watts": 400, "passerelle": {"hauteur": 6}}, "boites": l}
def info():
    l = boitier() + [b(9, 14, .6, 46, 38, 1.4, "#0b1420"), b(14, 40, .2, 36, 4, .6, BLEU, 1), b(14, 32, .2, 24, 4, .6, CLAIR, 1), b(14, 20, .2, 6, 6, .6, ORANGE, 1), b(24, 20, .2, 6, 9, .6, ORANGE, 1), b(34, 20, .2, 6, 5, .6, ORANGE, 1), b(44, 20, .2, 6, 8, .6, ORANGE, 1)]
    return {"nom": "Bion info", "etat": "idee", "mm": 64, "effet": "Choisis une vraie info, la pluie par exemple : quand c'est vrai, il allume le cubion.", "machine": {"donnee": True}, "boites": l}
N, M = "nexus:", "minecraft:"
PIECES = {"secteur": (secteur, [N + "coque", N + "pogo", M + "copper_ingot", M + "copper_ingot", M + "redstone"], 1), "antenne": (antenne, [N + "esp32", N + "radio_tx", N + "radio_rx", N + "coque", N + "aimant", M + "copper_ingot"], 1),
  "mat": (mat, [M + "iron_ingot"] * 3 + [M + "iron_bars"] * 2, 2), "parabole": (parabole, [M + "diamond_block", M + "gold_block", M + "ender_eye"] + [M + "iron_block"] * 2 + [M + "copper_block"] * 2 + [N + "pico", N + "radio_rx"], 1),
  "info": (info, [N + "esp32", N + "coque", N + "aimant", N + "led"], 1)}
for nom, (f, recette, n) in PIECES.items():
    d = f(); t = d["mm"] if isinstance(d["mm"], list) else [d["mm"]] * 3
    for x in d["boites"]:
        for i in range(3): x[i], x[i + 3] = max(0, x[i]), min(t[i], x[i + 3])
    assert len(d["boites"]) <= 256, (nom, len(d["boites"])); p = U / f"pieces/{nom}.json"; p.write_text(json.dumps({"etiquettes": [], **d}, ensure_ascii=False) + "\n")
    r = U / f"data/{ID}/recipe/{nom}.json"; r.parent.mkdir(parents=True, exist_ok=True); r.write_text(json.dumps({"type": M + "crafting_shapeless", "category": "misc", "ingredients": [{"item": i} for i in recette], "result": {"id": N + "piece", "count": n, "components": {N + "piece": f"{ID}:{nom}"}}}, indent=1) + "\n")
    print(f"✓ {nom} : {len(d['boites'])} boîtes, {p.stat().st_size} octets")
