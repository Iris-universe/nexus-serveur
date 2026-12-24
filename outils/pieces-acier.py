#!/usr/bin/env python3
"""Le portique façon Ender 3 en cubion, et l'acier du cubion : coin, arête, barres.  Écrits dans un univers avec leurs recettes et leurs ensembles.
  pieces-acier.py DOSSIER_UNIVERS        (puis pieces-connecteurs.py)
Coin de 16 mm, arête de 96 × 12 × 12 et cube d'acier de 10 : ses vrais plans (kit goupilles, pas encore monté). Imprimante : cotes publiques de l'Ender 3 Pro, arrondies à la grille de 16 mm.
Repère : mm depuis le coin, Y en haut, le devant au nord (z 0). Dernier nombre d'une boîte : 1 s'allume, 2 prend la teinte, 3 bouge à part."""
import json, sys
from pathlib import Path
if len(sys.argv) != 2: raise SystemExit(__doc__)
U = Path(sys.argv[1]); ID = json.loads((U / "univers.json").read_text())["id"]; N, M = "nexus:", "minecraft:"
CAT = json.loads((Path(__file__).resolve().parent.parent / "mod/src/main/resources/catalogue.json").read_text())
NUIT, BORD, GRIS, CLAIR, ORANGE, CUIVRE, CYAN, ACIER = "#1e212c", "#3a3f52", "#8f98b4", "#dfe4f0", "#e07a2c", "#d68e4e", "#40d0e2", "#aab2bd"
def b(x, y, z, l, h, p, c, m=0): return [round(v, 2) for v in (x, y, z, x + l, y + h, z + p)] + [c] + ([m] if m else [])
def a(t, x, y, z, vers): return {"type": t, "ou": [x, y, z], "vers": vers}

# --- l'imprimante ---------------------------------------------------------------------------------------------------------------------------
def cadre():
    """Deux longerons, une poutre centrale où roule le plateau, deux montants, la barre du haut, l'alimentation et l'écran."""
    l = [b(x, 10, 24, 40, 40, 400, BORD) for x in (0, 408)] + [b(x + 40 * (x == 0) - .6 * (x > 0), 26, 24, .6, 8, 400, NUIT) for x in (0, 408)] + [b(40, 14, z, 368, 32, 20, BORD) for z in (60, 368)] + [b(x, 0, z, 28, 10, 28, NUIT) for x in (6, 414) for z in (34, 386)]
    l += [b(204, 38, 14, 40, 38, 420, GRIS), b(202, 50, 14, 2, 10, 420, NUIT), b(244, 50, 14, 2, 10, 420, NUIT), b(200, 32, 6, 48, 42, 8, NUIT), b(203, 34, 434, 42, 42, 14, NUIT)]
    for x in (4, 424): l += [b(x, 50, 214, 20, 396, 20, GRIS), b(x + 7, 50, 213.4, 6, 396, .6, NUIT), b(x - 4 * (x > 4), 50, 206, 24, 8, 36, ORANGE)]
    l += [b(4, 446, 212, 440, 18, 24, GRIS), b(4, 452, 211.4, 440, 6, .6, NUIT), b(28, 50, 236, 8, 396, 8, CUIVRE), b(24, 50, 230, 18, 34, 18, NUIT)]
    l += [b(412, 50, 250, 34, 112, 160, ACIER), b(411.4, 62, 262, .6, 88, 136, BORD), b(446, 84, 380, .8, 20, 14, "#d84a4a", 1)]
    l += [b(330, 12, 4, 92, 64, 14, NUIT), b(338, 32, 2.6, 56, 34, 1.4, "#0b1a24"), b(342, 52, 2, 46, 6, .6, CYAN, 1), b(342, 40, 2, 30, 6, .6, CYAN, 1), b(400, 42, 0, 14, 14, 4, GRIS)]
    return {"nom": "Cadre d'imprimante", "etat": "idee", "mm": [448, 464, 448], "effet": "Un cubion fait de profilés de 20 : monte dedans un plateau, une poutre, une tête, puis tout ce que tu veux autour.", "reel": "Ender 3 Pro, 440 × 440 × 465 mm", "creux": True,
            "accroches": [a("plateau-224", 224, 80, 224, "haut"), a("poutre-448", 224, 416, 224, "bas"), a("broche-bobine", 448, 400, 224, "est"), a("broche-bobine", 0, 400, 224, "ouest")], "boites": l}
def poutre():
    """Elle monte entre les deux montants ; la tête court dessus, et c'est le plateau qui avance et recule."""
    l = [b(28, 8, 22, 392, 20, 20, GRIS), b(28, 15, 21.4, 392, 6, .6, NUIT), b(40, 28, 27, 368, 1.5, 6, NUIT), b(40, 5, 27, 368, 1.5, 6, NUIT)]
    for x in (0, 400): l += [b(x, 1, 12, 48, 30, 5, NUIT), b(x + 4, 4, 11, 8, 8, 1, ORANGE), b(x + 34, 4, 11, 8, 8, 1, ORANGE), b(x, 1, 46, 48, 30, 5, NUIT)]
    l += [b(0, 2, 51, 40, 28, 13, NUIT), b(4, 6, 6, 24, 20, 5, CUIVRE), b(204, 1, 16, 40, 30, 5, ORANGE)]
    return {"nom": "Poutre d'imprimante", "etat": "idee", "mm": [448, 32, 64], "effet": "Porte la tête : 220 × 220 × 250 mm. Elle monte, la tête va de côté, et c'est le plateau qui avance.", "reel": "Ender 3 Pro, axe X", "machine": {"watts": 40, "portique": {"largeur": 220, "profondeur": 220, "hauteur": 256, "lit": True}},
            "accroches": [a("tete-64", 224, 0, 32, "bas")], "prises": [a("poutre-448", 224, 32, 32, "haut")], "boites": l, "ossature": True}
def plateau():
    T = 224; l = [b(0, 5, 0, T, 5, T, ACIER), b(2, 10, 2, T - 4, 6, T - 4, NUIT)] + [b(x, 0, z, 16, 5, 16, ORANGE) for x in (4, T - 20) for z in (4, T - 20)] + [b(88, 0, 40, 48, 5, 144, BORD), b(92, 11, 0, 40, 4, 2, CLAIR)]
    for i in range(1, 7): l += [b(32 * i - .5, 15.6, 6, 1, .4, T - 12, "#4a5064"), b(6, 15.6, 32 * i - .5, T - 12, .4, 1, "#4a5064")]
    return {"nom": "Plateau 224", "etat": "idee", "mm": [T, 16, T], "effet": "Le plateau chauffant d'une petite imprimante. Sous une poutre, il avance et recule pendant qu'elle imprime.", "reel": "Ender 3 Pro, 235 × 235 mm", "machine": {"plateau": True, "watts": 60}, "prises": [a("plateau-224", 112, 0, 112, "bas")], "boites": l, "ossature": True}

# --- l'acier ---------------------------------------------------------------------------------------------------------------------------------
def coin():
    """Le cube d'acier de 10 mm dans sa coque de 16 ; par les fenêtres, un aimant de 8 × 5 contre l'acier."""
    l = [b(x, 0, z, 3, 16, 3, NUIT) for x in (0, 13) for z in (0, 13)] + [b(3, y, z, 10, 3, 3, NUIT) for y in (0, 13) for z in (0, 13)] + [b(x, y, 3, 3, 3, 10, NUIT) for x in (0, 13) for y in (0, 13)] + [b(3, 3, 3, 10, 10, 10, ACIER)]
    return {"nom": "Coin en acier", "etat": "essai", "mm": 16, "effet": "Un cube d'acier de 8 g dans sa coque. Huit coins et douze arêtes font un cubion que tu démontes ; le signal passe par eux.", "reel": "cube de 10 mm, trois aimants de 8 × 5 × 3", "ossature": True, "boites": l + [b(4, 5.5, .4, 8, 5, 2.6, CLAIR), b(4, 5.5, 13, 8, 5, 2.6, CLAIR), b(.4, 5.5, 4, 2.6, 5, 8, CLAIR), b(13, 5.5, 4, 2.6, 5, 8, CLAIR)]}
def arete():
    l = [b(2, 0, 2, 12, 96, 12, NUIT)] + [b(4, y, 1.4, 8, 1.5, 13.2, "#5c647e", 2) for y in (10, 84.5)] + [b(5, 30, 1.4, 6, 36, .6, "#5c647e", 2)] + [b(6.5, y, 1.2, 3, 3, .9, ACIER) for y in (3, 90)]
    return {"nom": "Arête à goupilles", "etat": "essai", "mm": [16, 96, 16], "effet": "Imprimée, tenue entre deux coins par des goupilles d'acier. Retire-la : ce qu'elle reliait est coupé.", "reel": "96 × 12 × 12 mm, deux goupilles par bout", "imprime": {"grammes": 11}, "ossature": True, "boites": l}
def barre(h):
    l = [b(3, 0, 3, 10, h, 10, ACIER), b(5, 0, 2.9, 1, h, .1, CLAIR)] if h < 1000 else [b(3, k * 128, 3, 10, 128, 10, ACIER) for k in range(8)] + [b(2.9, k * 128 - .5, 2.9, 10.2, 1, 10.2, GRIS) for k in range(1, 8)]
    return {"nom": "Barre d'acier 128" if h < 1000 else "Barre d'acier 1 m", "etat": "idee", "mm": [16, h, 16], "effet": "100 g d'acier, 10 mm de côté. Elle porte et relie tout ce qui la touche : la charpente de ta machine." if h < 1000 else "800 g d'acier, 10 mm de côté. D'un bloc à l'autre, elle relie tout ce qui la touche. Sciée, elle en donne huit de 128.", "reel": "barre carrée pleine 10 × 10 mm", "ossature": True, "boites": l}
PIECES = {
 "cadre-448": (cadre, ["iron_ingot"] * 6 + ["aimant", "redstone"], 1), "poutre-448": (poutre, ["nema17", "nema17", "galet", "galet", "iron_ingot"], 1), "plateau-224": (plateau, ["nema17", "iron_ingot", "iron_ingot", "redstone"], 1),
 "coin-acier": (coin, ["iron_nugget", "iron_nugget", "coque", "aimant"], 4), "arete-goupilles": (arete, ["coque", "iron_nugget"], 4), "barre-1m": (lambda: barre(1024), ["iron_ingot", "iron_ingot"], 1), "barre-128": (lambda: barre(128), None, 8)}
for nom, (f, r, n) in PIECES.items():
    d = f(); t = d["mm"] if isinstance(d["mm"], list) else [d["mm"]] * 3
    for x in d["boites"]: assert all(0 <= x[i] < x[i + 3] <= t[i] for i in range(3)), (nom, x, t)
    assert len(d["effet"]) <= 160, (nom, len(d["effet"])); (U / f"pieces/{nom}.json").write_text(json.dumps({"etiquettes": [], **d}, ensure_ascii=False) + "\n")
    q = U / f"data/{ID}/recipe/{nom}.json"; ing = [{"item": (N if k in CAT["composants"] else M) + k} for k in r] if r else [{"type": "neoforge:components", "items": N + "piece", "components": {N + "piece": f"{ID}:barre-1m"}, "strict": False}]
    q.write_text(json.dumps({"type": M + "crafting_shapeless", "category": "misc", "ingredients": ing, "result": {"id": N + "piece", "count": n, "components": {N + "piece": f"{ID}:{nom}"}}}, indent=1) + "\n"); print(f"✓ {nom} : {len(d['boites'])} boîtes, {len(d['effet'])} signes")

# --- les ensembles : rang 73 et plus. Cases de 16 mm ; 8 : debout, vers le nord, 9 : couché le long de X, 4 : couché le long de Z (Rot) -------
def p(id, x, y, z, rot=8, r=None): return {"id": id if id == "cubion" else f"{ID}:{id}", "c": [x, y, z], "rot": rot, **({"r": r} if r else {})}
cage = [p("coin-acier", 28 + 7 * i, 7 * j, 28 + 7 * k) for i in (0, 1) for j in (0, 1) for k in (0, 1)] + [p("arete-goupilles", 28 + 7 * i, 1, 28 + 7 * k) for i in (0, 1) for k in (0, 1)]
cage += [p("arete-goupilles", 29, 7 * j, 28 + 7 * k, 9) for j in (0, 1) for k in (0, 1)] + [p("arete-goupilles", 28 + 7 * i, 7 * j, 29, 4) for i in (0, 1) for j in (0, 1)]
E = {
 "imprimante-cubion": {"nom": "Imprimante en cubion", "effet": "Un cadre, une poutre qui monte, un plateau qui avance. Relie sa prise à du courant, puis clique sur la tête.", "mots": "imprimer, impression 3d, ender 3, portique, filament, plastique, bobine",
  "blocs": [{"o": [0, 0, 0], "pieces": [p("cadre-448", 18, 0, 18), p("plateau-224", 25, 5, 25), p("poutre-448", 18, 24, 30), p("tete", 30, 22, 30), p("bobine", 46, 22, 29, 20), p("secteur", 46, 0, 24, 20)]}]},
 "cubion-acier": {"nom": "Cubion à coins d'acier", "effet": "Huit coins, douze arêtes. Le bouton allume la lampe à travers la cage ; ouvre-la en retirant une arête.", "mots": "acier, coin, arête, goupille, cage, frame, démonter, lampe",
  "blocs": [{"o": [0, 0, 0], "pieces": [*cage, p("batterie", 29, 1, 32, 8, "{J:400000}"), p("lampe", 30, 8, 28), p("bion-bouton", 31, 6, 26)]}]},
}
for n, (k, e) in enumerate(E.items()): (U / f"ensembles/{k}.json").write_text(json.dumps({"rang": 73 + n, **e}, ensure_ascii=False, separators=(",", ":")).replace('{"o":', '\n {"o":') + "\n"); print(f"✓ ensemble {k}")
