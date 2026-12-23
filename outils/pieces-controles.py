#!/usr/bin/env python3
"""Les bions contrôles : bouton, touche, clavier, trackpad, molette, joystick, curseur, tactile ; écrits dans un univers avec leurs recettes.
  pieces-controles.py DOSSIER_UNIVERS
Un boîtier bas, la commande au nord, le connecteur au dos : ils se clipsent sur la façade d'un cubion. Commandes aux cotes du vrai composant (REEL) ; le bion autour n'existe pas encore : « idée ».
Repère : mm depuis le coin, Y en haut, nord = z 0. Dernier nombre d'une boîte : 1 s'allume."""
import json, math, sys
from pathlib import Path
if len(sys.argv) != 2: raise SystemExit(__doc__)
U = Path(sys.argv[1]); ID = json.loads((U / "univers.json").read_text())["id"]; N, M = "nexus:", "minecraft:"
CAT = json.loads((Path(__file__).resolve().parent.parent / "mod/src/main/resources/catalogue.json").read_text())
NUIT, BORD, GRIS, CLAIR, ORANGE, CYAN, VERT = "#1e212c", "#3a3f52", "#8f98b4", "#dfe4f0", "#e07a2c", "#40d0e2", "#58e88c"
def b(x, y, z, l, h, p, c, m=0): return [round(v, 2) for v in (x, y, z, x + l, y + h, z + p)] + [c] + ([m] if m else [])
def oeil(cx, cy, r, z, p, c, n=4, m=0):
    """Un disque debout face au nord, en n bandes emboîtées."""
    l = []
    for i in range(n): a, d = r * math.cos((i + .5) * math.pi / 2 / n), r * math.sin((i + .5) * math.pi / 2 / n); l.append(b(cx - a, cy - d, z + i * .02, 2 * a, 2 * d, p - i * .04, c, m))
    return l
def boitier(l, h, avant):
    """Le corps va de `avant` jusqu'au dos (z 32) ; devant, la commande dépasse."""
    P = 32; e = 3; o = [b(1.5, 1.5, avant + 1.5, l - 3, h - 3, P - avant - 3, NUIT)] + [b(x, 0, z, e, h, e, BORD) for x in (0, l - e) for z in (avant, P - e)]
    for y in (0, h - e): o += [b(e, y, z, l - 2 * e, e, e, BORD) for z in (avant, P - e)] + [b(x, y, avant + e, e, e, P - avant - 2 * e, BORD) for x in (0, l - e)]
    return o + [b(l / 2 - 8, h / 2 - 8, P - 2, 16, 16, 2, BORD)], [{"vers": "sud", "ou": [l / 2, h / 2, P], "taille": 16}]
def bouton(): return oeil(16, 16, 9, 6, 3, GRIS) + oeil(16, 16, 6, 1, 7, "#e25c3e")
def touche(): return [b(9, 9, 6, 14, 14, 3, "#101218"), b(7.2, 7.2, 1, 17.6, 17.6, 5, CLAIR), b(9, 9, .4, 14, 14, .8, "#f2f4f8"), b(12, 12, 0, 8, 1.6, .6, ORANGE)]
def clavier():
    l = []
    for r, n in enumerate((10, 10, 10, 7)):
        for i in range(n): l.append(b(6.5 + 11.6 * i + (0, 1, 2, 8)[r], 48 - 10 * r, 2, 10, 8.6, 5, CLAIR if (r, i) != (3, 6) else ORANGE))
    return [x if x[3] <= 124 else x[:3] + [124] + x[4:] for x in l] + [b(36, 7.6, 2, 56, 8.6, 5, GRIS)]
def trackpad(): return [b(5, 5, 7, 54, 54, 1.6, "#2a2f3d"), b(7, 7, 6.6, 50, 50, .8, "#4a5064")] + [b(31, 9, 6.4, 2, 2, .6, CYAN, 1)]
def molette(): return oeil(16, 16, 7, 8, 2, GRIS) + oeil(16, 16, 9.5, 1, 7.4, "#c4cad8", 5) + [b(15.2, 19, .5, 1.6, 6, .8, ORANGE)]
def joystick(): return oeil(32, 32, 20, 6.5, 2, "#101218", 5) + oeil(32, 32, 7, 4, 3, "#262a30") + oeil(32, 32, 12.5, 0, 4.4, "#3a3f46", 5) + [b(31, 52, 7, 2, 4, 1.4, CLAIR), b(31, 8, 7, 2, 4, 1.4, CLAIR), b(8, 31, 7, 4, 2, 1.4, CLAIR), b(52, 31, 7, 4, 2, 1.4, CLAIR)]
def curseur(): return [b(9.6, 14, 7.4, 76.8, 4, 1.4, "#0b0d14"), b(44, 8, 1, 8, 16, 7, CLAIR), b(47.4, 8, .6, 1.2, 16, .8, ORANGE)] + [b(9.6 + 7.68 * i - .4, 21, 7.6, .8, 3, 1, GRIS) for i in range(11) if i not in (5,)]
def tactile(): return oeil(16, 16, 10, 7.6, 1.2, "#e2b450", 5) + oeil(16, 16, 8, 7.2, 1, "#2a2f3d", 5) + oeil(16, 16, 2, 6.9, .8, CYAN, 2, 1)
REEL = {"bouton": "bouton poussoir 12 mm", "touche": "Kailh Choc / Cherry MX bas", "clavier": "touches + MCP23017", "trackpad": "Azoteq IQS5xx", "molette": "encodeur EC11", "joystick": "joystick 2 axes + bouton", "curseur": "potentiomètre à glissière", "tactile": "le touch de l'ESP32"}
BASE = [N + "xiao_c3", N + "coque", N + "aimant"]; B = N + "bouton"
PIECES = {
 "bion-bouton": (bouton, "Bion bouton", (32, 32, 8), "Une pression allume le cubion une seconde, et met ses machines en marche ou à l'arrêt.", [B], 45),
 "bion-touche": (touche, "Bion touche", (32, 32, 8), "Une vraie touche : molette de la souris pour choisir sa lettre, clic pour la taper.", [B, M + "quartz"], 45),
 "bion-clavier": (clavier, "Bion clavier", (128, 64, 6), "Clic, puis tape sur le tien. Une matrice l'écrit, les flèches pilotent un cubion sur tuyau.", [B] * 4 + [M + "quartz"] * 2, 90),
 "bion-trackpad": (trackpad, "Bion trackpad", (64, 64, 7), "Glisse dessus : de gauche à droite, les lampes suivent. Une matrice montre ton doigt.", [M + "glass_pane", M + "copper_ingot"], 80),
 "bion-molette": (molette, "Bion molette", (32, 32, 8), "Molette de la souris dessus : dose les lampes. Clic : coupe, puis remet pareil.", [N + "potentiometre", B], 55),
 "bion-joystick": (joystick, "Bion joystick", (64, 64, 7), "Pilote un cubion sur tuyau à 4 blocs, ou à 128 par radio. Haut et bas : machines en marche ou à l'arrêt.", [N + "potentiometre", N + "potentiometre", B], 75),
 "bion-curseur": (curseur, "Bion curseur", (96, 32, 7.8), "Clique où tu veux le mettre : les lampes et ce qui lit sa valeur suivent.", [N + "potentiometre", M + "iron_nugget"], 50),
 "bion-tactile": (tactile, "Bion tactile", (32, 32, 8), "Effleure-le : allumé. Encore : éteint.", [M + "gold_nugget"], 40)}
for nom, (f, titre, (l, h, a), effet, ing, prix) in PIECES.items():
    corps, clips = boitier(l, h, a); d = {"etiquettes": ["controle"], "etat": "idee", "nom": titre, "mm": [l, h, 32], "effet": effet, "reel": REEL[nom[5:]], "prix": prix, "puce": "radio", "connecteurs": clips, "commande": {"genre": nom[5:]}, "boites": corps + f()}
    for x in d["boites"]: assert all(0 <= x[i] < x[i + 3] <= d["mm"][i] for i in range(3)), (nom, x)
    assert len(d["boites"]) <= 256 and len(effet) <= 160, nom; ing = BASE + ing; assert len(ing) <= 9 and all(i[len(N):] in CAT["composants"] for i in ing if i.startswith(N)), nom
    (U / f"pieces/{nom}.json").write_text(json.dumps(d, ensure_ascii=False) + "\n"); q = U / f"data/{ID}/recipe/{nom}.json"; q.parent.mkdir(parents=True, exist_ok=True)
    q.write_text(json.dumps({"type": M + "crafting_shapeless", "category": "misc", "ingredients": [{"item": i} for i in ing], "result": {"id": N + "piece", "count": 1, "components": {N + "piece": f"{ID}:{nom}"}}}, indent=1) + "\n"); print(f"✓ {nom} : {len(d['boites'])} boîtes")
u = json.loads((U / "univers.json").read_text())
if "controle@1" not in u["requis"]: u["requis"].append("controle@1"); (U / "univers.json").write_text(json.dumps(u, ensure_ascii=False, indent=1) + "\n")
