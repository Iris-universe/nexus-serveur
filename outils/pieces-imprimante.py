#!/usr/bin/env python3
"""De quoi monter une imprimante 3D (châssis, portique, tête, plateau, bobine), et ce qu'on peut imprimer ; écrits dans un univers avec leurs recettes.
  pieces-imprimante.py DOSSIER_UNIVERS        (après pieces-cubion.py, qui réécrit ses pièces sans leur poids)
Pas de vrai plan derrière la machine : des formes à l'échelle, donc « idée ». Repère : mm depuis le coin, Y en haut, nord = z 0.
Dernier nombre d'une boîte : 1 s'allume, 2 prend la teinte du filament, 3 bouge à part pendant l'impression."""
import json, math, sys
from pathlib import Path
if len(sys.argv) != 2: raise SystemExit(__doc__)
U = Path(sys.argv[1]); ID = json.loads((U / "univers.json").read_text())["id"]
NUIT, BORD, GRIS, CLAIR, ORANGE, CUIVRE, CYAN = "#1e212c", "#3a3f52", "#8f98b4", "#dfe4f0", "#e07a2c", "#d68e4e", "#40d0e2"
def b(x, y, z, l, h, p, c, m=0): return [round(v, 1) for v in (x, y, z, x + l, y + h, z + p)] + [c] + ([m] if m else [])
def p(type, x, y, z, vers): return {"type": type, "ou": [x, y, z], "vers": vers}
def chassis():
    """Trois cubions de côté : des profilés de 16 avec leur rainure, des équerres orange, deux traverses qui portent le plateau."""
    T, l = 384, []
    for x in (0, T - 16):
        for z in (0, T - 16): l += [b(x, 0, z, 16, T, 16, BORD), b(x + 5, 16, 0 if z == 0 else T - .5, 6, T - 32, .5, NUIT), b(0 if x == 0 else T - .5, 16, z + 5, .5, T - 32, 6, NUIT)]
    for y in (0, T - 16):
        for k in (0, T - 16): l += [b(16, y, k, T - 32, 16, 16, BORD), b(k, y, 16, 16, 16, T - 32, BORD), b(16, y + 5, 0 if k == 0 else T - .5, T - 32, 6, .5, NUIT), b(0 if k == 0 else T - .5, y + 5, 16, .5, 6, T - 32, NUIT)]
    for x in (16, T - 40):
        for y in (16, T - 40):
            for z in (2, T - 8): l.append(b(x, y, z, 24, 24, 6, ORANGE))
    l += [b(16, 4, z, T - 32, 12, 16, GRIS) for z in (104, 264)]
    broches = [p("broche-bobine", 384, 192, 192, "est"), p("broche-bobine", 0, 192, 192, "ouest"), p("broche-bobine", 192, 192, 384, "sud")]
    return {"nom": "Châssis 384", "etat": "idee", "mm": [T, T, T], "effet": "Une grande frame, trois cubions de côté : monte dedans un plateau, un portique, une tête.", "creux": True,
            "accroches": [p("plateau-256", 192, 16, 192, "haut"), p("portique-352", 192, 368, 192, "bas"), *broches], "boites": l}
def plateau():
    l = [b(0, 0, 0, 256, 6, 256, BORD), b(3, 6, 3, 250, 8, 250, NUIT), b(5, 14, 5, 246, 2, 246, "#2b2f3f")]
    for i in range(1, 8): k = 32 * i; l += [b(k - .6, 15.6, 6, 1.2, .4, 244, "#4a5064"), b(6, 15.6, k - .6, 244, .4, 1.2, "#4a5064")]
    l += [b(112, 13, 0, 32, 3, 5, ORANGE)] + [b(x, 0, z, 14, 6.4, 14, ORANGE) for x in (0, 242) for z in (0, 242)]
    for e in l: e[4] = min(e[4], 16)
    return {"nom": "Plateau 256", "etat": "idee", "mm": [256, 16, 256], "effet": "Ce qui s'imprime se pose dessus. Dans un châssis, ou sous un tuyau.", "machine": {"plateau": True}, "prises": [p("plateau-256", 128, 0, 128, "bas")], "boites": l}
def portique():
    """Deux rails, un moteur par coin, et la poutre (mobile) qui porte la tête."""
    L, l = 352, []
    for x in (0, L - 18): l += [b(x, 8, 0, 18, 18, L, GRIS), b(x + 6, 26, 0, 6, 3, L, CLAIR)]
    for z in (0, L - 14): l.append(b(18, 12, z, L - 36, 10, 14, BORD))
    for x in (0, L - 42): l += [b(x, 0, L - 42, 42, 32, 42, NUIT), b(x + 14, 30, L - 28, 14, 2, 14, CUIVRE)]
    l += [b(18, 23, 169, L - 36, 9, 14, CLAIR, 3), b(18, 26, 168, L - 36, 2, 1, NUIT, 3), b(0, 21, 158, 24, 11, 36, ORANGE, 3), b(L - 24, 21, 158, 24, 11, 36, ORANGE, 3)]
    return {"nom": "Portique 352", "etat": "idee", "mm": [L, 32, L], "effet": "Déplace la tête sur 256 × 256 × 280 mm.", "machine": {"watts": 60, "portique": {"largeur": 256, "profondeur": 256, "hauteur": 280}},
            "accroches": [p("tete-64", 176, 0, 176, "bas")], "prises": [p("portique-352", 176, 32, 176, "haut")], "boites": l}
def tete():
    """Un boîtier plat ; la buse (mobile) pend dessous. Sans portique, elle descend au bout de quatre câbles."""
    l = [b(0, 9, 0, 64, 21, 64, NUIT), b(2, 30, 2, 60, 2, 60, BORD), b(8, 13, -0. + 0, 48, 12, 1.2, BORD), b(12, 16, 0, 10, 6, .8, CYAN, 1), b(26, 16, 0, 26, 6, .8, GRIS), b(0, 12, 18, 1, 14, 28, ORANGE), b(63, 12, 18, 1, 14, 28, ORANGE)]
    l += [b(22, 5, 22, 20, 9, 20, CUIVRE, 3), b(26, 2.5, 26, 12, 2.5, 12, CUIVRE, 3), b(29.5, 0, 29.5, 5, 2.5, 5, "#f0c850", 3)]
    return {"nom": "Tête d'impression", "etat": "idee", "mm": [64, 32, 64], "effet": "Imprime sous elle. Il lui faut de quoi bouger : un portique, ou un cubion qui roule sur son tuyau.", "machine": {"watts": 60, "tete": {"course": 1536, "travers": 128, "ms-par-gramme": 500}},
            "prises": [p("tete-64", 32, 32, 32, "haut")], "boites": l}
def disque(z, e, r, c, n=5, m=0, trou=0):
    """Un disque debout, face au nord, en bandes emboîtées, avec un trou carré."""
    l = []
    for i in range(n):
        y0, y1 = r * i / n, r * (i + 1) / n; a = math.sqrt(r * r - ((y0 + y1) / 2) ** 2)
        for s in (1, -1):
            y = 48 + (y0 if s > 0 else -y1)
            if y0 >= trou: l.append(b(48 - a, y, z, 2 * a, y1 - y0, e, c, m))
            else: l += [b(48 - a, y, z, a - trou, y1 - y0, e, c, m), b(48 + trou, y, z, a - trou, y1 - y0, e, c, m)]
    return l
def bobine():
    l = disque(0, 3, 48, BORD, 6, trou=12) + disque(29, 3, 48, BORD, 6, trou=12) + disque(3, 26, 41, CLAIR, 6, 2, 12) + disque(-.0, 1, 20, ORANGE, 3, trou=12)
    return {"nom": "Bobine de filament", "etat": "idee", "mm": [96, 96, 32], "effet": "200 g de plastique. Sa couleur devient celle de la pièce.", "prix": 6, "machine": {"bobine": 200}, "prises": [p("broche-bobine", 48, 48, 32, "sud")], "boites": l}
N, M = "nexus:", "minecraft:"
PIECES = {"chassis-384": (chassis, [M + "iron_ingot"] * 6 + [N + "aimant"]), "plateau-256": (plateau, [M + "iron_ingot"] * 2 + [M + "copper_ingot", N + "aimant"]), "portique-352": (portique, [N + "nema17"] * 2 + [N + "galet"] * 2 + [M + "iron_ingot"] * 2),
  "tete": (tete, [N + "pico", N + "coque", M + "copper_ingot", M + "copper_ingot", M + "blaze_powder"]), "bobine": (bobine, None)}
TEINTES = {"white": "e8ecf8", "light_gray": "aab2c8", "gray": "4a5064", "black": "1e212c", "brown": "8a5a3a", "red": "e25c3e", "orange": "e07a2c", "yellow": "f0c850", "lime": "9ad84a", "green": "2f8a58", "cyan": "28b5c8", "light_blue": "7cc4f4", "blue": "3c6ae0", "purple": "9a8cff", "magenta": "e664f0", "pink": "f4a6c0"}
def recette(nom, ingredients, composants):
    r = U / f"data/{ID}/recipe/{nom}.json"; r.parent.mkdir(parents=True, exist_ok=True)
    r.write_text(json.dumps({"type": M + "crafting_shapeless", "category": "misc", "ingredients": [{"item": i} for i in ingredients], "result": {"id": N + "piece", "count": 1, "components": composants}}, indent=1) + "\n")
for nom, (f, r) in PIECES.items():
    d = f(); t = d["mm"]
    for x in d["boites"]:
        for i in range(3): x[i], x[i + 3] = max(0, x[i]), min(t[i], x[i + 3])
        assert all(x[i] < x[i + 3] for i in range(3)), (nom, x)
    assert len(d["boites"]) <= 256, (nom, len(d["boites"])); (U / f"pieces/{nom}.json").write_text(json.dumps({"etiquettes": [], **d}, ensure_ascii=False) + "\n")
    if r: recette(nom, r, {N + "piece": f"{ID}:{nom}"})
    print(f"✓ {nom} : {len(d['boites'])} boîtes")
# le PLA vient de l'amidon : du sucre, et un colorant
for c, h in TEINTES.items(): recette(f"bobine-{c.replace('_', '-')}", [M + "sugar"] * 4 + [M + "paper", M + c + "_dye"], {N + "piece": f"{ID}:bobine", N + "donnees": {"r": {"teinte": int(h, 16), "g": 200}}})
# ce qui s'imprime : le poids des vrais plans, plein, en PLA (1,24 g/cm3)
for nom, g in {"demi-frame": 46, "plaque-128": 50, "pyramide-128": 38, "plaque-64": 38, "dock-plat": 192, "bion-64": 195, "connecteur": 1}.items():
    f = U / f"pieces/{nom}.json"
    if not f.exists(): continue
    d = json.loads(f.read_text()); d["imprime"] = {"grammes": g}
    for k in ("boites", "detail"):
        for x in d.get(k, []): x[7:] = [2]
    f.write_text(json.dumps(d, ensure_ascii=False) + "\n"); print(f"✓ {nom} s'imprime : {d['imprime']['grammes']} g")
