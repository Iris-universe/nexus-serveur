#!/usr/bin/env python3
"""La tenue : trois vêtements creux où se clipsent les bions, et la visière qui montre ce qu'ils disent ; avec leurs recettes et leurs ensembles.
  pieces-tenue.py DOSSIER_UNIVERS        (après pieces-energie.py, pieces-capteurs.py, pieces-cerveaux.py et pieces-radio.py)
Taille d'un corps de joueur : 960 mm pour 16 pixels de son modèle, tête 480, torse 480 × 720 × 240. Aucun plan derrière : « idée ».
Repère : mm depuis le coin, Y en haut ; le devant regarde le nord (z 0), donc la droite de celui qui la porte est à l'est (x grand).
Autour du tissu, 80 à 96 mm libres : c'est la place des bions, et tout ce qui est dans la boîte part avec le vêtement."""
import json, sys
from pathlib import Path
if len(sys.argv) != 2: raise SystemExit(__doc__)
U = Path(sys.argv[1]); ID = json.loads((U / "univers.json").read_text())["id"]; N, M = "nexus:", "minecraft:"
CAT = json.loads((Path(__file__).resolve().parent.parent / "mod/src/main/resources/catalogue.json").read_text())
TISSU, SOMBRE, BORD, ORANGE, CYAN, NUIT = "#343a4c", "#272c3b", "#4a5268", "#e07a2c", "#40d0e2", "#12151f"
def b(x0, y0, z0, x1, y1, z1, c, m=0): return [x0, y0, z0, x1, y1, z1, c] + ([m] if m else [])
def c(vers, x, y, z, t=28): return {"vers": vers, "ou": [x, y, z], "taille": t}
def manche(x0, x1, y0, y1, z0, z1, couleur, e=8):
    """Quatre pans de tissu, ouverts en haut et en bas."""
    return [b(x0, y0, z0, x1, y1, z0 + e, couleur), b(x0, y0, z1 - e, x1, y1, z1, couleur), b(x0, y0, z0 + e, x0 + e, y1, z1 - e, couleur), b(x1 - e, y0, z0 + e, x1, y1, z1 - e, couleur)]
def vetement(nom, effet, place, mm, coque, cn, boites): return {"nom": nom, "etat": "idee", "mm": mm, "effet": effet, "creux": True, "tenue": {"place": place}, "coque": coque, "connecteurs": cn, "boites": boites}

def capuche():
    """Une tête de 480 dans 512 de tissu, le visage à l'air."""
    A, B = 96, 608; l = [b(A, 0, B - 8, B, 496, B, TISSU), b(A, 0, A, A + 8, 496, B - 8, TISSU), b(B - 8, 0, A, B, 496, B - 8, TISSU), b(A + 8, 488, A, B - 8, 496, B - 8, TISSU), b(A + 8, 384, A, B - 8, 488, A + 8, TISSU), b(A + 8, 0, A, B - 8, 64, A + 8, SOMBRE)]
    l += [b(A + 8, 64, A, A + 56, 384, A + 8, SOMBRE), b(B - 56, 64, A, B - 8, 384, A + 8, SOMBRE), b(A + 56, 376, A - 2, B - 56, 384, A, ORANGE), b(A, 0, A, B, 12, A + 2, BORD)]
    cn = [c("nord", 208, 448, A), c("nord", 352, 400, A), c("nord", 496, 448, A)] + [c("ouest", A, y, 352) for y in (224, 384)] + [c("est", B, y, 352) for y in (224, 384)] + [c("sud", 352, y, B) for y in (208, 384)] + [c("haut", 208, 496, 352), c("haut", 352, 496, 352, 64), c("haut", 496, 496, 352)]
    return vetement("Capuche à bions", "Douze connecteurs autour de la tête. Clipse tes bions dessus, reprends-la à main vide, puis clic droit : tu la portes.", "tete", [704, 560, 704], [[A, 0, A, B, 496, B]], cn, l)
def haut():
    """Le torse au milieu, un bras de chaque côté : chacun suivra le sien."""
    Z0, Z1 = 80, 368; l = manche(272, 752, 0, 736, Z0, Z1, TISSU) + [b(280, 728, Z0 + 8, 400, 736, Z1 - 8, TISSU), b(624, 728, Z0 + 8, 744, 736, Z1 - 8, TISSU)]
    for x0, x1 in ((16, 260), (764, 1008)): l += manche(x0, x1, 0, 736, Z0, Z1, SOMBRE) + [b(x0 + 8, 728, Z0 + 8, x1 - 8, 736, Z1 - 8, SOMBRE), b(x0, 0, Z0 - 2, x1, 16, Z0, ORANGE)]
    l += [b(272, 0, Z0 - 2, 752, 12, Z0, BORD), b(272, 0, Z1, 752, 12, Z1 + 2, BORD), b(438, 340, Z0 - 2, 442, 724, Z0, ORANGE), b(582, 340, Z0 - 2, 586, 724, Z0, ORANGE)]
    X, Y = (368, 512, 656), (112, 272, 432, 592); cn = [c("nord", x, y, Z0, 64 if (x, y) == (512, 432) else 28) for y in Y for x in X] + [c("sud", x, y, Z1, 64 if x == 512 and y > 112 else 28) for y in Y for x in X]
    cn += [c("nord", x, y, Z0) for x in (144, 880) for y in (176, 464)] + [c("ouest", 16, 176, 224), c("est", 1008, 176, 224)]
    return vetement("Veste à bions", "Trente connecteurs, dont quatre pour des faces. Sa doublure de cire tient seule de 10 à 30 °C. Clic droit : tu la portes.", "haut", [1024, 736, 448], [[272, 0, Z0, 752, 736, Z1], [16, 0, Z0, 260, 736, Z1], [764, 0, Z0, 1008, 736, Z1]], cn, l)
def bas():
    """Les deux jambes sous une ceinture ; les chaussures restent celles du joueur."""
    Z0, Z1 = 80, 368; l = manche(80, 592, 520, 640, Z0, Z1, SOMBRE) + [b(80, 520, Z0 - 2, 592, 528, Z0, ORANGE), b(80, 520, Z1, 592, 528, Z1 + 2, ORANGE)]
    for x0, x1 in ((80, 332), (340, 592)): l += manche(x0, x1, 0, 504, Z0, Z1, TISSU) + [b(x0, 0, Z0 - 2, x1, 12, Z0, BORD)]
    cn = [c(v, x, 576, z) for v, z in (("nord", Z0), ("sud", Z1)) for x in (208, 336, 464)] + [c("nord", x, y, Z0) for x in (208, 464) for y in (128, 384)] + [c("sud", x, y, Z1) for x in (208, 464) for y in (128, 384)] + [c("ouest", 80, y, 224) for y in (384, 576)] + [c("est", 592, y, 224) for y in (384, 576)]
    return vetement("Pantalon à bions", "Dix-huit connecteurs, de la ceinture aux mollets : la place des batteries, près du sol. Clic droit : tu le portes.", "bas", [672, 640, 448], [[80, 0, Z0, 332, 640, Z1], [340, 0, Z0, 592, 640, Z1]], cn, l)
def visiere():
    """Un écran transparent qui pend du front, devant les yeux."""
    l = [b(0, 224, 8, 384, 256, 32, NUIT), b(0, 0, 0, 384, 6, 10, BORD), b(0, 6, 0, 6, 224, 10, BORD), b(378, 6, 0, 384, 224, 10, BORD), b(6, 218, 0, 378, 224, 10, BORD), b(14, 20, 3, 370, 22, 5, CYAN, 1), b(14, 202, 3, 370, 204, 5, CYAN, 1), b(300, 236, 6, 340, 244, 8, CYAN, 1)]
    l += [b(6 + 62 * k, 6, 5, 8 + 62 * k, 218, 6, "#2a7f8c") for k in range(1, 6)]
    return {"nom": "Bion visière", "etat": "idee", "mm": [384, 256, 32], "effet": "85 g, 1 W. Devant tes yeux : la charge, la température, et ce que disent tes capteurs. Il lui faut un cerveau.", "connecteurs": [c("sud", 192, 240, 32)], "tenue": {"genre": "visiere", "watts": 1}, "boites": l}
def propulseur():
    """Une turbine dans sa cage : l'air entre par le haut, sort par le bas."""
    l = [b(4, 12, 4, 60, 84, 60, NUIT), b(0, 84, 0, 64, 96, 64, BORD), b(8, 95, 8, 56, 96, 56, "#0b0d14"), b(0, 40, 0, 64, 48, 64, BORD), b(8, 4, 8, 56, 12, 56, "#8f98b4"), b(14, 0, 14, 50, 4, 50, ORANGE, 1), b(18, 18, 2, 46, 34, 4, CYAN, 1), b(18, 18, 60, 46, 46, 64, BORD)]
    return {"nom": "Turbine de saut", "etat": "idee", "mm": [64, 96, 64], "effet": "Saute, puis saute encore en l'air. Elle prend 1000 J d'un coup : trois supercondensateurs. Elle freine aussi les chutes.", "connecteurs": [c("sud", 32, 32, 64)], "tenue": {"genre": "elan"}, "boites": l}
def plaque():
    l = [b(4, 0, 0, 92, 160, 12, "#8f98b4"), b(0, 4, 2, 96, 156, 12, "#7b839c"), b(10, 12, 12, 86, 148, 16, NUIT)]
    return {"nom": "Plaque d'acier", "etat": "idee", "mm": [96, 160, 16], "effet": "0,9 kg, sans courant. Deux points d'armure, et un peu plus lent. Six comptent au plus.", "connecteurs": [c("sud", 48, 80, 16)], "tenue": {"genre": "coque"}, "boites": l}
def montre():
    """Un boîtier de 48 mm, vu de face ; il se clipse au poignet de la veste."""
    l = [b(4, 0, 4, 44, 48, 16, NUIT), b(0, 4, 4, 48, 44, 16, NUIT), b(4, 4, 1, 44, 44, 4, BORD), b(7, 7, 0, 41, 41, 1, "#0b0d14"), b(12, 26, 0, 17, 34, .5, CYAN, 1), b(19, 26, 0, 24, 34, .5, CYAN, 1), b(27, 26, 0, 32, 34, .5, CYAN, 1), b(34, 26, 0, 37, 34, .5, CYAN, 1), b(12, 14, 0, 30, 17, .5, "#58e88c", 1)]
    l[4:] = [[*x[:5], 1, *x[6:]] if x[2] == 0 and x[5] == .5 else x for x in l[4:]]; l[3] = b(7, 7, .5, 41, 41, 1, "#0b0d14")
    return {"nom": "Bion montre", "etat": "essai", "mm": [48, 48, 16], "effet": "30 g, 0,3 W. À ton poignet : l'heure, et ce qu'il reste dans ta tenue. Elle marche sans cerveau, elle a le sien.", "connecteurs": [c("sud", 24, 24, 16)], "tenue": {"genre": "montre", "watts": 0.3}, "boites": l}
def dynamo():
    """Un levier le long du genou, une petite génératrice au milieu."""
    l = [b(16, 120, 8, 48, 224, 24, "#8f98b4"), b(16, 0, 8, 48, 104, 24, "#7b839c"), b(4, 80, 4, 60, 144, 32, NUIT), b(16, 96, 0, 48, 128, 4, ORANGE, 1), b(8, 176, 24, 56, 216, 32, NUIT), b(8, 8, 24, 56, 40, 32, NUIT)]
    return {"nom": "Dynamo de genou", "etat": "idee", "mm": [64, 224, 32], "effet": "2,5 W quand tu marches, un genou chacun. Rien à l'arrêt, ni assis, ni dans l'eau.", "connecteurs": [c("sud", 32, 192, 32)], "tenue": {"genre": "pas", "watts": 2.5}, "boites": l}
PRIX = {"tenue-capuche": 90, "tenue-veste": 160, "tenue-pantalon": 120, "bion-visiere": 130, "turbine-saut": 90, "plaque-acier": 25, "bion-montre": 60, "dynamo-genou": 70}
def i(*l): return [(N if k in CAT["composants"] else M) + k for k in l]
PIECES = {"tenue-capuche": (capuche, i("leather_helmet", "honeycomb", "pogo", "aimant", "copper_ingot")), "tenue-veste": (haut, i("leather_chestplate", "honeycomb", "honeycomb", "pogo", "pogo", "aimant", "copper_ingot")), "tenue-pantalon": (bas, i("leather_leggings", "honeycomb", "honeycomb", "pogo", "aimant", "copper_ingot")), "bion-visiere": (visiere, i("coque", "plexi", "ecran", "xiao_c3", "pogo")),
  "turbine-saut": (propulseur, i("nema17", "nema17", "coque", "galet", "pogo", "iron_ingot")), "plaque-acier": (plaque, i("iron_ingot", "iron_ingot", "iron_ingot", "aimant")), "bion-montre": (montre, i("xiao_c3", "ecran", "leather", "batterie")), "dynamo-genou": (dynamo, i("nema17", "aimant", "leather", "iron_ingot"))}
for nom, (f, r) in PIECES.items():
    d = f(); t = d["mm"]
    for x in d["boites"]: assert all(0 <= x[k] < x[k + 3] <= t[k] for k in range(3)), (nom, x, t)
    assert len(d["connecteurs"]) <= 32 and len(d["effet"]) <= 160, (nom, len(d["connecteurs"]), len(d["effet"])); (U / f"pieces/{nom}.json").write_text(json.dumps({"etiquettes": ["tenue"], **d, "prix": PRIX[nom]}, ensure_ascii=False) + "\n")
    q = U / f"data/{ID}/recipe/{nom}.json"; q.parent.mkdir(parents=True, exist_ok=True); q.write_text(json.dumps({"type": M + "crafting_shapeless", "category": "misc", "ingredients": [{"item": k} for k in r], "result": {"id": N + "piece", "count": 1, "components": {N + "piece": f"{ID}:{nom}"}}}, indent=1) + "\n"); print(f"✓ {nom} : {len(d['boites'])} boîtes, {len(d['connecteurs'])} connecteurs")
u = json.loads((U / "univers.json").read_text()); u["requis"] += [k for k in ("tenue@1",) if k not in u["requis"]]; (U / "univers.json").write_text(json.dumps(u, ensure_ascii=False, indent=1) + "\n")

# une tenue toute prête : trois blocs, un par vêtement ; on reprend chacun à main vide. Places en cases de 16 mm ; 8 vers le nord, 12 vers le sud, 16 l'ouest, 20 l'est, 4 à plat
def p(id, x, y, z, rot=8, r=None): return {"id": id if id in ("bion_lumiere",) else f"{ID}:{id}", "c": [x, y, z], "rot": rot, **({"r": r} if r else {})}
def q(id, x, y, z, rot): return {"id": f"{ID}:{id}", "mm": [x, y, z], "rot": rot}  # au mm
PLEINE = "{J:408000}"
E = {"tenue-complete": {"rang": 90, "nom": "Tenue complète", "effet": "Reprends chaque vêtement à main vide, clic droit : tu le portes. Chaud, froid, lampe, vue thermique, deuxième saut en l'air. Touche B : ses bions.", "mots": "tenue, universal suit, combinaison, armure, vêtement, veste, pantalon, capuche, casque, visière, batterie, porter",
 "blocs": [
  {"o": [0, 0, 0], "pieces": [p("tenue-veste", 0, 0, 18), p("batterie", 20, 5, 19, 8, PLEINE), p("batterie", 38, 5, 19, 8, PLEINE), p("chauffant", 21, 15, 19), p("bion-12v", 39, 15, 19), p("face-bouclier", 28, 23, 22), p("gps", 39, 35, 19), p("bion-magneto", 21, 35, 19), p("cerveau-pi", 28, 5, 41, 12), p("usb-pd", 21, 25, 41, 12), p("face-ventilo", 28, 13, 41, 12), p("face-peltier", 28, 23, 41, 12), p("face-solaire", 28, 33, 41, 12), p("turbine-saut", 21, 35, 41, 12), p("turbine-saut", 39, 35, 41, 12), p("plaque-acier", 6, 24, 22), p("plaque-acier", 52, 24, 22), q("bion-montre", 0, 152, 488, 16)]},
  {"o": [1, 0, 0], "pieces": [p("tenue-pantalon", 0, 0, 18), p("batterie", 10, 34, 19, 8, PLEINE), p("batterie", 26, 34, 19, 8, PLEINE), p("vibreur", 20, 35, 41, 12), p("dynamo-genou", 3, 12, 30, 16), p("dynamo-genou", 37, 12, 30, 20)] + [p("supercondo", x, y, 41, 12, "{J:360}") for x in (12, 28) for y in (6, 22)] + [p("plaque-acier", x, y, 22) for x in (10, 26) for y in (3, 19)]},
  {"o": [2, 0, 0], "pieces": [p("tenue-capuche", 0, 0, 2), p("bion-visiere", 10, 10, 6), p("lampe", 11, 26, 4), p("bion-thermique", 29, 26, 4), p("bion-radar", 40, 22, 22, 20), p("bion-lumiere-ambiante", 2, 22, 22, 16)]}]}}
(U / "ensembles").mkdir(exist_ok=True)
for k, e in E.items(): (U / f"ensembles/{k}.json").write_text(json.dumps(e, ensure_ascii=False, separators=(",", ":")).replace('{"o":', '\n {"o":') + "\n"); print(f"✓ ensemble {k}")
