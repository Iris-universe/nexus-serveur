#!/usr/bin/env python3
"""Ce qui roule et ce qui marche : roue motrice, roue folle, patte, châssis, écrits dans un univers avec leurs recettes et leurs ensembles.
  pieces-robots.py DOSSIER_UNIVERS        (puis pieces-connecteurs.py)
Vraies cotes du commerce (moteur N20 de 12 × 10 × 24 mm, servo SG90 de 23 × 12 × 29 mm, roue de 62 mm) ; les coques sont à l'échelle, sans plan derrière : « idée ».
Repère : mm depuis le coin, Y en haut ; le devant regarde le nord (z 0), donc le dehors d'une roue ou le bout d'une patte. Dernier nombre d'une boîte : 1 s'allume, 3 bouge à part."""
import json, math, sys
from pathlib import Path
if len(sys.argv) != 2: raise SystemExit(__doc__)
U = Path(sys.argv[1]); ID = json.loads((U / "univers.json").read_text())["id"]; N, M = "nexus:", "minecraft:"
CAT = json.loads((Path(__file__).resolve().parent.parent / "mod/src/main/resources/catalogue.json").read_text())
NUIT, BORD, GRIS, CLAIR, ORANGE, CUIVRE, CYAN, OR, VERT, ROUGE, BLEU, BLANC = "#1e212c", "#3a3f52", "#8f98b4", "#dfe4f0", "#e07a2c", "#d68e4e", "#40d0e2", "#f0c850", "#58e88c", "#d84a4a", "#3c7ad0", "#eef1f8"
def b(x, y, z, l, h, p, c, m=0): return [round(v, 2) for v in (x, y, z, x + l, y + h, z + p)] + [c] + ([m] if m else [])
def disque(cx, cy, r, z, p, c, n=7, m=0):
    """Un rond vu de face, en n tranches."""
    l = []
    for i in range(n): y = -r + 2 * r * i / n; h = 2 * r / n; k = math.sqrt(max(0, r * r - (y + h / 2) ** 2)); l.append(b(cx - k, cy + y, z, 2 * k, h, p, c, m))
    return l
def tube(cx, cz, y, h, r, c, n=3, m=0):
    """Un cylindre debout."""
    l = []
    for i in range(n): a, d = r * math.cos((i + .5) * math.pi / 2 / n), r * math.sin((i + .5) * math.pi / 2 / n); l.append(b(cx - a, y + i * .02, cz - d, 2 * a, h - i * .04, 2 * d, c, m))
    return l
def boitier(l, h, p, cotes, fond=2):
    """Corps en retrait, arêtes claires, une cale au ras sous chaque connecteur. Ceux de côté sont à 32 mm de haut, ou au milieu d'un bion plus bas."""
    o = [b(2, 2, fond, l - 4, h - 4, p - 2 - fond, NUIT)] + [b(x, 0, z, 4, h, 4, BORD) for x in (0, l - 4) for z in (0, p - 4)]
    for y in (0, h - 4): o += [b(4, y, z, l - 8, 4, 4, BORD) for z in (0, p - 4)] + [b(x, y, 4, 4, 4, p - 8, BORD) for x in (0, l - 4)]
    c = 32 if h >= 64 else h / 2; X, Y, Z = l / 2 - 8, c - 8, p / 2 - 8
    q = {"nord": ((X, Y, 0, 16, 16, 2), (l / 2, c, 0)), "sud": ((X, Y, p - 2, 16, 16, 2), (l / 2, c, p)), "ouest": ((0, Y, Z, 2, 16, 16), (0, c, p / 2)), "est": ((l - 2, Y, Z, 2, 16, 16), (l, c, p / 2)), "bas": ((X, 0, Z, 16, 2, 16), (l / 2, 0, p / 2)), "haut": ((X, h - 2, Z, 16, 2, 16), (l / 2, h, p / 2))}
    return o + [b(*q[k][0], BORD) for k in cotes], [{"vers": k, "ou": list(q[k][1]), "taille": 16} for k in cotes]
def bion(nom, effet, machine, boites, cn, mm, **k): return {"nom": nom, "etat": "idee", "mm": mm, "effet": effet, **({"connecteurs": cn} if cn else {}), **({"machine": machine} if machine else {}), "boites": boites, **k}

def roue():
    """Un pneu de 62 mm, quatre rayons ; derrière, le moteur N20 dans son boîtier."""
    l = disque(32, 32, 31, 2, 15, "#16181f", 11, 3) + disque(32, 32, 22, 1, 1, GRIS, 9, 3) + [b(29.5, 13, .4, 5, 38, .6, ORANGE, 3), b(13, 29.5, .2, 38, 5, .6, ORANGE, 3)] + disque(32, 32, 5, 0, .2, CLAIR, 5, 3)
    l += [b(x, y, 1.4, 4, 4, .6, CLAIR, 3) for x, y in ((30, 57), (30, 3), (57, 30), (3, 30))]
    l += [b(12, 12, 19, 40, 40, 11, NUIT), b(26, 26, 17, 12, 12, 2, CUIVRE), b(20, 52, 20, 24, 4, 9, BORD), b(20, 8, 20, 24, 4, 9, BORD), b(24, 24, 30, 16, 16, 2, BORD)]
    return bion("Bion roue motrice", "45 g, 2 W. Une de chaque côté, et ta machine roule. Clique dessus pour conduire ; un programme ou un signal la fait partir seule.", {"appui": {"type": "roue", "watts": 2}}, l, [{"vers": "sud", "ou": [32, 32, 32], "taille": 16}], [64, 64, 32])
def folle():
    """Une bille d'acier dans sa cage."""
    l = [b(16 - r, y, 16 - r, 2 * r, h, 2 * r, CLAIR if y < 14 else GRIS) for y, h, r in ((0, 2, 5), (2, 3, 8.5), (5, 8, 10.5), (13, 3, 9))] + [b(3, 14, 3, 26, 12, 26, NUIT), b(1, 26, 1, 30, 4, 30, BORD), b(8, 30, 8, 16, 2, 16, BORD)] + [b(x, 8, z, 4, 6, 4, BORD) for x in (3, 25) for z in (3, 25)]
    return bion("Roue folle", "12 g. Une bille qui suit partout : avec deux roues motrices, elle empêche le robot de basculer.", {"appui": {"type": "folle"}}, l, [{"vers": "haut", "ou": [16, 32, 16], "taille": 16}], [32, 32, 32])
def patte():
    """Deux servos SG90 : la hanche tourne, le genou lève. Le pied est à 12 cm du corps."""
    l = [b(4, 66, 102, 24, 28, 24, NUIT), b(4.4, 70, 98, 23.2, 12, 4, "#2f5fc0"), b(8, 72, 126, 16, 16, 2, BORD), b(24, 88, 101.4, 3, 3, .6, VERT, 1)]
    l += [b(10, 82, 90, 12, 8, 12, BLANC, 3), b(9, 82, 52, 5, 8, 42, CLAIR, 3), b(18, 82, 52, 5, 8, 42, CLAIR, 3), b(4.4, 74, 38, 23.2, 20, 14, "#2f5fc0", 3), b(8, 78, 35, 16, 12, 3, BLANC, 3)]
    n = 9
    for i in range(n): l.append(b(12 - .3 * (i < 5), 6 + i * 8.4, 8 + i * 3.2, 8 + .6 * (i < 5), 9, 7, ORANGE if i % 4 == 2 else CLAIR, 3))
    l += [b(10, 0, 4, 12, 7, 11, "#16181f", 3)]
    return bion("Bion patte", "60 g, 3 W, deux servos. Deux de chaque côté au moins, et ta machine marche. Elle monte et descend un bloc, là où une roue s'arrête.", {"appui": {"type": "patte", "watts": 3}}, l, [{"vers": "sud", "ou": [16, 80, 128], "taille": 16}], [32, 96, 128])
def chassis():
    """Une plaque de 6 mm ajourée, sur deux longerons."""
    l = [b(0, 6, z, 128, 6, 14, NUIT) for z in range(0, 192, 22)] + [b(x, 5, 0, 12, 8, 192, BORD) for x in (0, 58, 116)] + [b(x, 0, z, 12, 5, 12, BORD) for x in (0, 116) for z in (0, 90, 180)] + [b(x, 13, z, 12, 3, 12, BORD) for x in (0, 116) for z in (0, 90, 180)] + [b(x + 3, 15.2, z + 3, 6, .8, 6, GRIS) for x in (0, 116) for z in (0, 90, 180)]
    return bion("Châssis de robot", "110 g. Une plaque de 128 × 192 : des roues à ses côtés, un cubion dessus, tout ce qui la touche tient à elle.", None, l, None, [128, 16, 192], ossature=True)
def bras():
    """Le socle d'un bras à trois axes : sa tourelle et ses servos. Le bras lui-même se dessine en jeu, il bouge."""
    l = [b(4, 4, 14, 56, 56, 16, NUIT)] + [b(x, y, 12, 8, 8, 18, BORD) for x in (2, 54) for y in (2, 54)] + disque(32, 32, 23, 8, 6, GRIS, 9) + disque(32, 32, 17, 5, 3, "#2f5fc0", 7) + [b(20, 24, 0, 6, 16, 6, CLAIR), b(38, 24, 0, 6, 16, 6, CLAIR), b(50, 6, 11, 5, 5, 2, VERT, 1), b(24, 24, 30, 16, 16, 2, BORD)]
    return bion("Bion bras", "140 g, 6 W, quatre servos. En marche, il prend ce qu'il a devant lui : objet, coffre ou bloc léger. Arrêté, il le repose.", {"watts": 6, "geste": "bras"}, l, [{"vers": "sud", "ou": [32, 32, 32], "taille": 16}], [64, 64, 32])
def manette():
    """Deux joysticks, quatre boutons, une antenne."""
    l = [b(14, 6, 0, 84, 48, 14, NUIT), b(0, 0, 0, 26, 40, 16, NUIT), b(86, 0, 0, 26, 40, 16, NUIT), b(16, 8, 14, 80, 44, 1.4, BORD)]
    for x in (13, 99): l += disque(x, 28, 9, 16, 1.5, BORD, 5) + disque(x, 28, 3, 17.5, 4, GRIS, 3) + disque(x, 28, 7, 21.5, 2.5, "#16181f", 5)
    l += [b(x, y, 15.4, 6, 6, 2, c) for x, y, c in ((74, 30, ROUGE), (82, 38, VERT), (66, 38, BLEU), (74, 46, OR))] + [b(32, 28, 15.4, 26, 18, .8, "#0b1a24"), b(35, 31, 16.2, 20, 3, .4, CYAN), b(35, 37, 16.2, 12, 3, .4, CYAN), b(52, 54, 5, 8, 10, 5, ORANGE)]
    l = [[*q[:2], round(24 - q[5], 2), *q[3:5], round(24 - q[2], 2), *q[6:]] for q in l]   # la façade est au nord, c'est elle qu'on voit en main
    return bion("Manette", "Accroupi sur un robot : elle l'apprend. Clic : elle le conduit, à 32 blocs, ou à 128 s'il a un bion radio.", None, l, None, [112, 64, 24], manette=True, outil=True, prix=90)
def i(*l): return [(N if k in CAT["composants"] else M) + k for k in l]
PIECES = {"roue-motrice": (roue, i("coque", "redstone", "copper_ingot", "dried_kelp"), 2), "roue-folle": (folle, i("coque", "iron_nugget", "iron_nugget"), 2), "patte": (patte, i("coque", "aimant", "redstone", "copper_ingot", "dried_kelp"), 2), "bras-robot": (bras, i("coque", "aimant", "redstone", "copper_ingot", "copper_ingot", "stick"), 1), "manette": (manette, i("xiao_c3", "coque", "bouton", "bouton", "radio_tx"), 1), "chassis-robot": (chassis, i("coque", "coque", "iron_ingot"), 1)}
for nom, (f, r, n) in PIECES.items():
    d = f(); t = d["mm"] if isinstance(d["mm"], list) else [d["mm"]] * 3
    for x in d["boites"]: assert all(0 <= x[i] < x[i + 3] <= t[i] for i in range(3)), (nom, x, t)
    assert len(d["boites"]) <= 256 and len(d["effet"]) <= 160, (nom, len(d["boites"]), len(d["effet"])); (U / f"pieces/{nom}.json").write_text(json.dumps({"etiquettes": [], **d}, ensure_ascii=False) + "\n")
    q = U / f"data/{ID}/recipe/{nom}.json"; q.parent.mkdir(parents=True, exist_ok=True); q.write_text(json.dumps({"type": M + "crafting_shapeless", "category": "misc", "ingredients": [{"item": k} for k in r], "result": {"id": N + "piece", "count": n, "components": {N + "piece": f"{ID}:{nom}"}}}, indent=1) + "\n"); print(f"✓ {nom} : {len(d['boites'])} boîtes, {len(d['effet'])} signes")
u = json.loads((U / "univers.json").read_text()); u["requis"] += [c for c in ("robot@1",) if c not in u["requis"]]; (U / "univers.json").write_text(json.dumps(u, ensure_ascii=False, indent=1) + "\n")

# les ensembles : rang 70 et plus. Places en cases de 16 mm ; 8 : vers le nord, 12 : le sud, 16 : l'ouest, 20 : l'est (Rot)
def p(id, x, y, z, rot=8, r=None): return {"id": id if id == "cubion" else f"{ID}:{id}", "c": [x, y, z], "rot": rot, **({"r": r} if r else {})}
E = {
 "robot-a-roues": {"nom": "Robot à roues", "effet": "Clique sur une roue pour le conduire. Son bouton le lâche : il roule droit et contourne ce que voit son capteur.", "mots": "robot, rouler, voiture, télécommandé, xerbot, roue, véhicule, éviter",
  "blocs": [{"o": [0, 0, 0], "pieces": [p("chassis-robot", 28, 2, 26), p("roue-motrice", 26, 0, 30, 16), p("roue-motrice", 36, 0, 30, 20), p("roue-folle", 31, 0, 26), p("roue-folle", 31, 0, 36), p("cubion", 28, 3, 28), p("pile-18650", 31, 4, 31, 8, "{J:44000}"), p("bion-distance", 30, 11, 28), p("bion-bouton", 31, 6, 36, 12)]}]},
 "araignee": {"nom": "Araignée", "effet": "Huit pattes sous un cubion. Clique sur une patte pour la conduire : elle passe les marches d'un bloc.", "mots": "robot, araignée, spider, spiderbot, pattes, marcher, insecte, hexapode, escalier",
  "blocs": [{"o": [0, 0, 0], "pieces": [p("cubion", 28, 4, 28), *(p("patte", x, 0, 28 + 2 * k, r) for k in range(4) for x, r in ((20, 16), (36, 20))), p("pile-18650", 31, 5, 31, 8, "{J:44000}"), p("bion-distance", 30, 12, 28), p("bion-bouton", 31, 12, 33, 4)]}]},
 "robot-a-bras": {"nom": "Robot à bras", "effet": "Conduis-le, puis « Outils » : il prend ce qu'il a devant lui, l'emporte, et le repose où tu veux.", "mots": "robot, bras, pince, ramasser, porter, déménager, ramasse-mégots, manipulateur",
  "blocs": [{"o": [0, 0, 0], "pieces": [p("chassis-robot", 28, 2, 26), p("roue-motrice", 26, 0, 30, 16), p("roue-motrice", 36, 0, 30, 20), p("roue-folle", 31, 0, 26), p("roue-folle", 31, 0, 36), p("cubion", 28, 3, 28), p("pile-18650", 31, 4, 31, 8, "{J:44000}"), p("bras-robot", 30, 5, 26), {"id": "bion_radio", "c": [30, 11, 30], "rot": 8}]}]},
}
(U / "ensembles").mkdir(exist_ok=True)
for n, (k, e) in enumerate(E.items()): (U / f"ensembles/{k}.json").write_text(json.dumps({"rang": 70 + n, **e}, ensure_ascii=False, separators=(",", ":")).replace('{"o":', '\n {"o":') + "\n"); print(f"✓ ensemble {k}")
