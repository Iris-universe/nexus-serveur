#!/usr/bin/env python3
"""Le contrôle final des idées : hélice, chenille, coussin d'air, bion frappe, bion tsoin, grand caisson ; leurs recettes et leurs ensembles.
  pieces-final.py DOSSIER_UNIVERS        (puis pieces-connecteurs.py)
Repère : mm depuis le coin, Y en haut ; le devant regarde le nord (z 0). Dernier nombre d'une boîte : 1 s'allume, 3 bouge à part."""
import json, math, sys
from pathlib import Path
if len(sys.argv) != 2: raise SystemExit(__doc__)
U = Path(sys.argv[1]); ID = json.loads((U / "univers.json").read_text())["id"]; N, M = "nexus:", "minecraft:"
CAT = json.loads((Path(__file__).resolve().parent.parent / "mod/src/main/resources/catalogue.json").read_text())
NUIT, BORD, GRIS, CLAIR, ORANGE, CUIVRE, CYAN, VERT, NOIR, OR, ROUGE = "#1e212c", "#3a3f52", "#8f98b4", "#dfe4f0", "#e07a2c", "#d68e4e", "#40d0e2", "#58e88c", "#101218", "#e2b450", "#e25c3e"
def b(x, y, z, l, h, p, c, m=0): return [round(v, 2) for v in (x, y, z, x + l, y + h, z + p)] + [c] + ([m] if m else [])
def rond(cx, cy, r, z, p, c, n=5, m=0):
    """Un disque debout face au nord."""
    l = []
    for i in range(n): a, d = r * math.cos((i + .5) * math.pi / 2 / n), r * math.sin((i + .5) * math.pi / 2 / n); l.append(b(cx - a, cy - d, z + i * .02, 2 * a, 2 * d, p - i * .04, c, m))
    return l
def tube(cx, cz, y, h, r, c, n=3, m=0): return [[v[0], round(y + i * .02, 2), v[1], v[3], round(y + h - i * .02, 2), v[4], *v[6:]] for i, v in enumerate(rond(cx, cz, r, 0, 1, c, n, m))]
def boitier(l, h, avant):
    P = 32; e = 3; o = [b(1.5, 1.5, avant + 1.5, l - 3, h - 3, P - avant - 3, NUIT)] + [b(x, 0, z, e, h, e, BORD) for x in (0, l - e) for z in (avant, P - e)]
    for y in (0, h - e): o += [b(e, y, z, l - 2 * e, e, e, BORD) for z in (avant, P - e)] + [b(x, y, avant + e, e, e, P - avant - 2 * e, BORD) for x in (0, l - e)]
    return o + [b(l / 2 - 8, h / 2 - 8, P - 2, 16, 16, 2, BORD)], [{"vers": "sud", "ou": [l / 2, h / 2, P], "taille": 16}]
def helice():
    """Cinq pouces dans un anneau, un moteur sans balais au milieu, un bras jusqu'au connecteur."""
    l = []; n = 20
    for i in range(n):
        a = 2 * math.pi * (i + .5) / n; x, z = 64 + 60.5 * math.cos(a), 64 + 60.5 * math.sin(a); u = 3 + 7.6 * abs(math.sin(a)); w = 3 + 7.6 * abs(math.cos(a)); x0, z0 = max(0, x - u), max(0, z - w); l.append(b(x0, 40, z0, min(128, x + u) - x0, 20, min(128, z + w) - z0, ORANGE if i in (14, 15) else BORD))
    l += tube(64, 64, 34, 12, 12, GRIS, 4) + tube(64, 64, 46, 2, 13, CUIVRE, 3) + [b(60, 30, 4, 8, 5, 120, NUIT), b(4, 30, 60, 120, 5, 8, NUIT), b(50, 18, 116, 28, 28, 12, NUIT), b(56, 20, 100, 16, 12, 16, NUIT), b(62, 47, 127.4, 4, 3, .6, VERT, 1)]
    l += [b(x, 0, z, 8, 40, 8, BORD) for x, z in ((8, 30), (112, 30), (8, 90), (112, 90))]
    l += tube(64, 64, 48, 6, 7, CLAIR, 3, 3) + [b(8, 50, 58, 50, 2, 9, CYAN, 3), b(70, 50, 61, 50, 2, 9, CYAN, 3), b(58, 50, 8, 9, 2, 50, CYAN, 3), b(61, 50, 70, 9, 2, 50, CYAN, 3)]
    return l, [{"vers": "sud", "ou": [64, 32, 128], "taille": 16}]
def chenille():
    """Une bande crantée sur deux barbotins et trois galets."""
    l = [b(26, 0, 2, 140, 5, 34, NOIR), b(26, 59, 2, 140, 5, 34, NOIR)]
    for cx in (32, 160):
        l += rond(cx, 32, 32, 2, 34, NOIR, 7) + rond(cx, 32, 24, 1.2, 1, GRIS, 5) + rond(cx, 32, 8, .4, 1, ORANGE, 3)
    l += [b(26 + 14 * i, y, 1, 6, 3, 36, BORD) for i in range(10) for y in (0, 61)] + [b(32, 14, 6, 128, 36, 30, NUIT)]
    for cx in (68, 96, 124): l += rond(cx, 14, 9, 1.4, 4, CLAIR, 4)
    return l + [b(56, 36, 5, 80, 8, 1.4, ORANGE), b(80, 16, 36, 32, 32, 12, BORD), b(88, 52, 40, 3, 3, 3, VERT, 1)], [{"vers": "sud", "ou": [96, 32, 48], "taille": 16}]
def coussin():
    """Une jupe souple, une plaque, sa turbine."""
    l = [b(6, 2, 6, 180, 22, 180, "#2a2f3d"), b(2, 6, 2, 188, 14, 188, "#343a4a"), b(0, 24, 0, 192, 6, 192, NUIT)] + [b(4 + 24 * i, 0, z, 18, 24, 3, BORD) for i in range(8) for z in (0, 189)] + [b(x, 0, 4 + 24 * i, 3, 24, 18, BORD) for i in range(8) for x in (0, 189)]
    l += [b(64, 30, 64, 64, 18, 64, BORD)] + [b(x, 30, z, 14, 18, 14, BORD) for x in (32, 146) for z in (32, 146)]
    for x in (16, 144): l += [b(x, 30, 176, 32, 16, 14, NUIT), b(x + 3, 33, 189.4, 26, 10, .8, CYAN)]
    return l + [b(94, 26, .2, 4, 3, .4, VERT, 1)], [{"vers": "haut", "ou": [96, 48, 96], "taille": 64}]
def frappe():
    c, k = boitier(32, 32, 8); return c + [b(5, 5, 6.6, 22, 22, 2, "#2a2f3d")] + [b(7 + 6.6 * x, 7 + 6.6 * y, 5.8, 4.8, 4.8, 1, OR if (x, y) == (0, 2) else GRIS) for x in range(3) for y in range(3)] + [b(14.6, 28.4, 7.6, 2.8, 1.6, .6, CYAN, 1)], k
def tsoin():
    c, k = boitier(32, 32, 8); return c + [b(5, 5, 6.6, 22, 22, 2, "#2a2f3d")] + rond(10.5, 18, 4.4, 5.2, 2, CLAIR, 3) + rond(21.5, 18, 4.4, 5.2, 2, CLAIR, 3) + rond(10.5, 18, 1.6, 4.8, 1, NOIR, 2) + rond(21.5, 18, 1.6, 4.8, 1, NOIR, 2) + [b(10, 12.6, 5.6, 12, 1.2, 1, GRIS), b(14.5, 7, 5.4, 3, 3, 1.6, ROUGE, 1)], k
def caisson():
    BOIS, VEINE = "#9a6b40", "#855a34"; f = [b(0, 0, 4, 256, 256, 252, BOIS), b(6, 6, 3, 244, 244, 1.2, VEINE)] + [b(6, y, 2.6, 244, 1.2, .6, "#7a5230") for y in (52, 198)]
    f += rond(128, 140, 102.5, 1.6, 2, GRIS, 7) + rond(128, 140, 94, 1.1, 1, NOIR, 7) + rond(128, 140, 80, .8, 1, BORD, 7) + rond(128, 140, 52, .5, 1, "#2a2f3d", 6) + rond(128, 140, 26, .1, 1, CLAIR, 5)
    f += [b(36, 14, 2, 184, 18, 1.2, NOIR)] + [b(x, y, 2, 10, 10, 1, NUIT) for x in (8, 238) for y in (8, 238)] + [b(118, 24, 1.4, 20, 4, .8, OR)]
    k = [{"vers": v, "ou": o, "taille": 64} for p in (64, 192) for q in (64, 192) for v, o in (("sud", [p, q, 256]), ("haut", [p, 256, q]), ("bas", [p, 0, q]), ("ouest", [0, p, q]), ("est", [256, p, q]))]; return f, k
def i(*l): return [(N if k in CAT["composants"] else M) + k for k in l]
C = {"etiquettes": ["controle"], "puce": "radio"}
PIECES = {
 "helice": (helice, "Hélice", [128, 64, 128], "110 g, 40 W. Quatre autour d'un cubion, un bion gyro et une batterie : il vole. Clique sur l'une d'elles pour le piloter.", i("coque", "coque", "redstone", "copper_ingot", "copper_ingot", "feather"), 2, {"etat": "idee", "machine": {"appui": {"type": "helice", "watts": 40}}, "reel": "hélice 5 pouces sous anneau, moteur 2207"}),
 "chenille": (chenille, "Chenille", [192, 64, 48], "300 g, 5 W. Une de chaque côté : pas besoin de roue folle, et ni la boue ni une marche d'un bloc ne l'arrêtent.", i("coque", "coque", "redstone", "copper_ingot", "dried_kelp", "dried_kelp", "iron_nugget"), 2, {"etat": "idee", "machine": {"appui": {"type": "chenille", "watts": 5}}, "reel": "chenille en caoutchouc, 6 cm de haut ; en vrai, elle passe une marche de 3 cm"}),
 "coussin-air": (coussin, "Coussin d'air", [192, 48, 192], "400 g, 60 W. Il glisse sur le sol comme sur l'eau. Pose un cubion dessus, avec une batterie.", i("coque", "coque", "redstone", "copper_ingot", "feather", "leather", "leather"), 1, {"etat": "idee", "machine": {"appui": {"type": "coussin", "watts": 60}}, "reel": "aéroglisseur de modélisme : jupe souple, une turbine, deux buses"}),
 "bion-frappe": (frappe, "Bion frappe", [32, 32, 32], "Tape n'importe où sur sa machine : il sent où, de 1 à 9. Un programme en fait ce que tu veux. Accroupi, tu prends la pièce.", i("xiao_c3", "coque", "aimant", "gyro"), 1, {**C, "etat": "essai", "commande": {"genre": "frappe"}, "prix": 60, "reel": "XIAO ESP32-S3 et accéléromètre : le programme existe, pas le boîtier"}),
 "bion-tsoin": (tsoin, "Bion tsoin", [32, 32, 32], "Clic : il retient ce que tu fais sur sa machine. Clic : il le refait en boucle. Clic : stop. Un signal : une fois.", i("xiao_c3", "coque", "aimant", "bouton", "amethyst_shard"), 1, {**C, "etat": "idee", "commande": {"genre": "tsoin"}, "prix": 60}),
 "caisson-256": (caisson, "Caisson en bois 256", [256, 256, 256], "7 kg, 20 cm de haut-parleur. La musique porte à 128 blocs. Empile-les, clipse des lumières dessus.", i("coque", "oak_planks", "oak_planks", "oak_planks", "oak_planks", "iron_ingot", "copper_block", "paper", "aimant"), 1, {"etiquettes": ["son"], "etat": "idee", "son": {"portee": 128}, "prix": 280, "reel": "contreplaqué de bouleau 12 mm, haut-parleur 8 pouces"})}
for nom, (f, titre, mm, effet, ing, n, plus) in PIECES.items():
    l, k = f(); d = {"etiquettes": [], "nom": titre, "mm": mm, "effet": effet, "connecteurs": k, **plus, "boites": l}
    for x in l: assert all(0 <= x[q] < x[q + 3] <= mm[q] for q in range(3)), (nom, x)
    assert len(l) <= 256 and len(effet) <= 160 and len(ing) <= 9, (nom, len(l), len(effet)); (U / f"pieces/{nom}.json").write_text(json.dumps(d, ensure_ascii=False) + "\n")
    q = U / f"data/{ID}/recipe/{nom}.json"; q.parent.mkdir(parents=True, exist_ok=True); q.write_text(json.dumps({"type": M + "crafting_shapeless", "category": "misc", "ingredients": [{"item": x} for x in ing], "result": {"id": N + "piece", "count": n, "components": {N + "piece": f"{ID}:{nom}"}}}, indent=1) + "\n"); print(f"✓ {nom} : {len(l)} boîtes, {len(effet)} signes")
u = json.loads((U / "univers.json").read_text()); u["requis"] += [c for c in ("drone@1", "frappe@1") if c not in u["requis"]]; (U / "univers.json").write_text(json.dumps(u, ensure_ascii=False, indent=1) + "\n")

def p(id, x, y, z, rot=8, r=None): return {"id": id if id in ("cubion", "nid") or id.startswith(("bion_", "face_")) else f"{ID}:{id}", "c": [x, y, z], "rot": rot, **({"r": r} if r else {})}
PLEIN = "{J:408000}"
E = {
 "drone": (75, "Drone", "Clique sur une hélice : tes touches, saut et accroupi le pilotent. Lâche-le, il se pose. Quarante minutes de vol.", "drone, voler, hélice, quadricoptère, air, piloter, robot, cubion, xerbot",
  [([0, 0, 0], [p("cubion", 28, 0, 28), p("helice", 28, 2, 20), p("helice", 28, 2, 36, 12), p("helice", 20, 2, 28, 16), p("helice", 36, 2, 28, 20), p("batterie", 29, 1, 30, 8, PLEIN), p("bion_gyro", 30, 8, 30), p("bion_radio", 32, 8, 30)])]),
 "robot-a-chenilles": (76, "Robot à chenilles", "Clique sur une chenille pour le conduire. Boue, sable des âmes, marche d'un bloc : il passe.", "robot, chenille, char, tank, boue, marche, escalier, rouler, véhicule",
  [([0, 0, 0], [p("chassis-robot", 28, 2, 26), p("chenille", 25, 0, 26, 16), p("chenille", 36, 0, 26, 20), p("cubion", 28, 3, 28), p("pile-18650", 31, 4, 31, 8, "{J:44000}"), p("bion-distance", 30, 11, 28), p("bion-bouton", 31, 6, 36, 12), p("bion_radio", 30, 11, 32)])]),
 "aeroglisseur": (77, "Aéroglisseur", "Clique sur son coussin pour le conduire. Il passe du sol à l'eau sans s'arrêter.", "aéroglisseur, hovercraft, eau, bateau, coussin d'air, glisser, véhicule, robot",
  [([0, 0, 0], [p("coussin-air", 26, 0, 26), p("cubion", 28, 3, 28), p("batterie", 29, 4, 30, 8, PLEIN), p("bion_radio", 30, 11, 30)])]),
 "mur-de-son": (34, "Mur de son", "Quatre caissons en bois et un bion musique. Tends-lui un disque : tout le village l'entend.", "caisson, basse, son, musique, enceinte, haut-parleur, mur, bois, concert, sound system",
  [([0, 0, 0], [p("caisson-256", x, y, 24) for y in (0, 16) for x in (16, 32)] + [p("bion-musique", 30, 32, 27), p("bion_lumiere", 23, 32, 27), p("bion_lumiere", 39, 32, 27)])]),
 "reverbion": (35, "Réverbion", "Le soleil le remplit. Il éclaire quand quelqu'un approche, et sa radio LoRa prévient les autres, à 2 km.", "réverbère, lampadaire, solaire, lampe, rue, radar, lora, éclairage, autonome, présence",
  [([0, 0, 0], [p("mat", 28, 0, 28), p("lora", 24, 30, 30)]), ([0, 1, 0], [p("cubion", 28, 0, 28), p("face_rgb", 28, 0, 28), p("face_rgb", 28, 0, 35, 12), p("batterie", 29, 1, 30, 8, PLEIN), p("bion-radar", 24, 2, 30), p("panneau-solaire", 16, 8, 16)])])}
(U / "ensembles").mkdir(exist_ok=True)
for k, (r, nom, effet, mots, blocs) in E.items(): (U / f"ensembles/{k}.json").write_text(json.dumps({"rang": r, "nom": nom, "effet": effet, "mots": mots, "blocs": [{"o": o, "pieces": l} for o, l in blocs]}, ensure_ascii=False, separators=(",", ":")).replace('{"o":', '\n {"o":') + "\n"); print(f"✓ ensemble {k}")
