#!/usr/bin/env python3
"""Les bions capteurs : distance, ultrasons, lidar, radar, caméra, thermique, magnétomètre, air, lumière ; écrits dans un univers avec leurs recettes.
  pieces-capteurs.py DOSSIER_UNIVERS
Même boîtier de 64 mm pour tous, devant au nord ; seul le nez change, dessiné aux cotes du vrai module (nommé dans REEL). Le module existe, le bion autour pas encore : « idée ».
Repère : mm depuis le coin, Y en haut, nord = z 0. Dernier nombre d'une boîte : 1 s'allume."""
import json, math, sys
from pathlib import Path
if len(sys.argv) != 2: raise SystemExit(__doc__)
U = Path(sys.argv[1]); ID = json.loads((U / "univers.json").read_text())["id"]; N, M = "nexus:", "minecraft:"
CAT = json.loads((Path(__file__).resolve().parent.parent / "mod/src/main/resources/catalogue.json").read_text())
NUIT, BORD, GRIS, CLAIR, ORANGE, CUIVRE, CYAN, VERT, OR = "#1e212c", "#3a3f52", "#8f98b4", "#dfe4f0", "#e07a2c", "#d68e4e", "#40d0e2", "#58e88c", "#e2b450"
COTES = ("sud", "est", "ouest", "haut", "bas")
def b(x, y, z, l, h, p, c, m=0): return [round(v, 2) for v in (x, y, z, x + l, y + h, z + p)] + [c] + ([m] if m else [])
def oeil(cx, cy, r, z, p, c, n=4, m=0):
    """Un disque debout face au nord, en n bandes emboîtées."""
    l = []
    for i in range(n): a, d = r * math.cos((i + .5) * math.pi / 2 / n), r * math.sin((i + .5) * math.pi / 2 / n); l.append(b(cx - a, cy - d, z + i * .02, 2 * a, 2 * d, p - i * .04, c, m))
    return l
def rond(cx, cz, y, h, r, c, n=4, m=0):
    l = []
    for i in range(n): a, d = r * math.cos((i + .5) * math.pi / 2 / n), r * math.sin((i + .5) * math.pi / 2 / n); l.append(b(cx - a, y + i * .02, cz - d, 2 * a, h - i * .04, 2 * d, c, m))
    return l
def boitier(h=64, cotes=COTES):
    T = 64; o = [b(2, 2, 2, T - 4, h - 4, T - 4, NUIT)] + [b(x, 0, z, 5, h, 5, BORD) for x in (0, T - 5) for z in (0, T - 5)]
    for y in (0, h - 5): o += [b(5, y, z, T - 10, 5, 5, BORD) for z in (0, T - 5)] + [b(x, y, 5, 5, 5, T - 10, BORD) for x in (0, T - 5)]
    ou = {"sud": (32, 32, 64), "est": (64, 32, 32), "ouest": (0, 32, 32), "haut": (32, h, 32), "bas": (32, 0, 32)}; cale = {"sud": (24, 24, 62, 16, 16, 2), "est": (62, 24, 24, 2, 16, 16), "ouest": (0, 24, 24, 2, 16, 16), "haut": (24, h - 2, 24, 16, 2, 16), "bas": (24, 0, 24, 16, 2, 16)}
    return o + [b(*cale[c], BORD) for c in cotes], [{"vers": c, "ou": list(ou[c]), "taille": 16} for c in cotes]
def voyant(x=52, y=8): return [b(x, y, 1, 3, 3, 1.4, VERT, 1)]
def distance(): return [b(20, 20, .8, 24, 24, 1.6, "#2a62c8"), b(28.8, 30.5, .2, 6.4, 3, 1, "#101218"), b(29.4, 31.2, 0, 1.4, 1.4, .6, "#7a2a3a"), b(33, 31.2, 0, 1.4, 1.4, .6, "#7a2a3a")]
def ultrasons(): return [b(9.5, 22, 1, 45, 20, 1.6, "#2454aa")] + [x for cx in (19, 45) for x in oeil(cx, 32, 8, 0, 2.2, "#c4cad8") + oeil(cx, 32, 6.4, -0, 1, "#3a3f46", 3)]
def lidar(): return rond(32, 32, 40, 6, 19.3, "#262a30", 5) + rond(32, 32, 46, 16, 17, "#14161c", 5) + rond(32, 32, 62, 2, 17, "#3a3f46", 5) + [b(24, 50, 14.4, 6, 6, 1.6, "#7a2a3a"), b(34, 50, 14.4, 6, 6, 1.6, "#5a6a8a")]
def radar(): return [b(24, 21, .8, 16, 22, 1.4, "#1c5c46")] + [b(26 + 6.6 * i, 34 - 5.5 * j, .4, 5, 3.6, .8, OR) for i in range(2) for j in range(2)] + [b(28, 23, .3, 8, 3.5, 1, "#101218")]
def camera(): return [b(19.5, 20, .8, 25, 24, 1.4, "#1c5c46"), b(26, 26, .4, 12, 12, 1.6, "#101218")] + oeil(32, 32, 4.6, .1, 1, "#262a30") + oeil(32, 32, 2.6, 0, .6, "#2a4a7a", 3)
def thermique(): return [b(19.3, 23, .8, 25.4, 18, 1.4, "#3a1c14")] + oeil(32, 32, 4.6, .1, 1.6, "#c4cad8") + oeil(32, 32, 3, 0, .8, "#5a2a1c", 3)
def magneto(): return [b(19.3, 19.3, .8, 25.4, 25.4, 1.4, "#aa282e"), b(30.5, 30.5, .4, 3, 3, 1, "#101218"), b(31.2, 36, .3, 1.6, 7, 1, CLAIR), b(29.6, 37.5, .3, 4.8, 1.6, 1, CLAIR), b(31.2, 21, .3, 1.6, 7, 1, ORANGE)]
def air(): return [b(16, 18 + 7 * i, .6, 32, 3, 1.4, "#0b0d14") for i in range(4)] + [b(30.5, 45.5, .4, 3, 3, 1, "#c4cad8")]
def lumiere(): return [b(22, 22, .8, 20, 20, 1.2, "#2454aa")] + oeil(32, 32, 7, .1, 1.6, "#eef2fa", 4) + oeil(32, 32, 4, 0, .8, "#ffe9a8", 3)
def sol(): return [b(20.5, 0, 9, 23, 26, 1.6, "#101218"), b(23, 3, 8.6, 18, 20, .6, "#2a8a4a"), b(22, 34, .8, 20, 14, 1.4, "#1c5c46"), b(31, 36, .3, 2, 8, .8, VERT), b(27, 40, .3, 4, 2, .8, VERT), b(33, 42, .3, 4, 2, .8, VERT)]
REEL = {"distance": "VL53L5CX", "ultrasons": "HC-SR04", "lidar": "LD06", "radar": "LD2410", "camera": "Pi Camera 3", "thermique": "MLX90640", "magneto": "MMC5983", "air": "BME688 + SCD41", "lumiere": "VEML7700", "sol": "sonde capacitive v1.2, 98 × 23 mm"}
BASE = [N + "xiao_c3", N + "coque", N + "aimant"]
PIECES = {
 "bion-distance": (distance, "Bion distance", "distance", "Un laser mesure à 4 m ce qu'il a devant. Il traverse le verre. Trop près : il allume le cubion.", [M + "amethyst_shard", M + "glass_pane"], 90),
 "bion-ultrasons": (ultrasons, "Bion ultrasons", "ultrasons", "Un écho mesure à 4 m ce qu'il a devant. Il voit le verre, mais la laine l'avale.", [M + "note_block", M + "copper_ingot"], 70),
 "bion-lidar": (lidar, "Bion lidar", "lidar", "Il tourne et voit à plat, à 12 m tout autour. Une face matrice en dessine le plan.", [M + "amethyst_shard", M + "compass", M + "glass_pane"], 220),
 "bion-radar": (radar, "Bion radar", "radar", "Il sent s'il y a quelqu'un à 5 m, même derrière un mur. Le métal l'arrête.", [M + "ender_pearl", M + "copper_ingot"], 110),
 "bion-camera": (camera, "Bion caméra", "camera", "Il compte les joueurs, les bêtes ou les monstres qu'il voit à 16 m. Une face matrice montre son image.", [M + "spyglass"], 130),
 "bion-thermique": (thermique, "Bion thermique", "thermique", "Il voit la chaleur à 12 m : lave, feu, bêtes. Une face matrice montre son image.", [M + "spyglass", M + "blaze_powder"], 200),
 "bion-magneto": (magneto, "Bion magnétomètre", "magneto", "Il sent le fer à 3 m : blocs, minerai, wagonnets, armures. Ou il dit son cap.", [M + "compass"], 80),
 "bion-air": (air, "Bion air", "air", "Température, humidité, CO₂ ou altitude, là où il est.", [M + "copper_grate", M + "glass_bottle"], 120),
 "bion-lumiere-ambiante": (lumiere, "Bion lumière ambiante", "lumiere", "Il mesure la lumière. La nuit, il allume le cubion.", [M + "daylight_detector"], 60),
 "bion-sonde": (sol, "Sonde de champ", "sol", "Plantée à 4 blocs d'un champ, elle dit s'il a soif, ou s'il est mûr. Trop sec : elle allume le cubion.", [M + "copper_ingot", M + "wheat_seeds"], 60)}
for nom, (f, titre, genre, effet, ing, prix) in PIECES.items():
    cotes = COTES if genre != "lidar" else tuple(c for c in COTES if c != "haut"); corps, clips = boitier(64 if genre != "lidar" else 40, cotes)
    if genre == "sol":   # le boîtier en haut, la lame dessous, comme plantée
        cotes = ("sud", "est", "ouest", "haut"); corps, clips = boitier(40, cotes); k = len(cotes); corps = [[*x[:1], x[1] + d, *x[2:4], x[4] + d, *x[5:]] for i, x in enumerate(corps) for d in [16 if len(corps) - k <= i < len(corps) - 1 else 24]]; clips = [{**c, "ou": [c["ou"][0], c["ou"][1] + (24 if c["vers"] == "haut" else 16), c["ou"][2]]} for c in clips]
    d = {"etiquettes": ["capteur"], "etat": "idee", "nom": titre, "mm": 64, "effet": effet, "reel": REEL[genre], "prix": prix, "puce": "radio", "connecteurs": clips, "mesure": {"genre": genre}, "boites": corps + f() + voyant(y=8 if genre != "sol" else 32)}
    for x in d["boites"]: assert all(0 <= x[i] < x[i + 3] <= 64 for i in range(3)), (nom, x)
    assert len(d["boites"]) <= 256 and len(effet) <= 160, nom; ing = BASE + ing; assert len(ing) <= 9 and all(i[len(N):] in CAT["composants"] for i in ing if i.startswith(N)), nom
    (U / f"pieces/{nom}.json").write_text(json.dumps(d, ensure_ascii=False) + "\n"); q = U / f"data/{ID}/recipe/{nom}.json"; q.parent.mkdir(parents=True, exist_ok=True)
    q.write_text(json.dumps({"type": M + "crafting_shapeless", "category": "misc", "ingredients": [{"item": i} for i in ing], "result": {"id": N + "piece", "count": 1, "components": {N + "piece": f"{ID}:{nom}"}}}, indent=1) + "\n"); print(f"✓ {nom} : {len(d['boites'])} boîtes")
u = json.loads((U / "univers.json").read_text())
if "capteur@1" not in u["requis"]: u["requis"].append("capteur@1"); (U / "univers.json").write_text(json.dumps(u, ensure_ascii=False, indent=1) + "\n")
