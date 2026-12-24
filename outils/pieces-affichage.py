#!/usr/bin/env python3
"""Tout ce qui montre de la lumière : face unie, dessin éclairé, matrice 64 × 64, écrans, encre électronique, ruban, guirlande, socle lumineux ; écrits dans un univers avec leurs recettes.
  pieces-affichage.py DOSSIER_UNIVERS
Cotes des vrais modules (REEL). « essai » : un plan imprimable existe déjà ; « idée » : le module s'achète, le bion autour n'existe pas encore.
Repère : mm depuis le coin, Y en haut, nord = z 0 ; vu de devant, la gauche est à l'est (x grand). Dernier nombre d'une boîte : 1 s'allume."""
import json, math, sys
from pathlib import Path
if len(sys.argv) != 2: raise SystemExit(__doc__)
U = Path(sys.argv[1]); ID = json.loads((U / "univers.json").read_text())["id"]; N, M = "nexus:", "minecraft:"
CAT = json.loads((Path(__file__).resolve().parent.parent / "mod/src/main/resources/catalogue.json").read_text())
NUIT, BORD, GRIS, CLAIR, NOIR, ORANGE, OR = "#1e212c", "#3a3f52", "#8f98b4", "#dfe4f0", "#0b0d14", "#e07a2c", "#e2b450"
def b(x, y, z, l, h, p, c, m=0): return [round(v, 2) for v in (x, y, z, x + l, y + h, z + p)] + [c] + ([m] if m else [])
def cadre(l, h, e, z, p, c): return [b(0, 0, z, l, e, p, c), b(0, h - e, z, l, e, p, c), b(0, e, z, e, h - 2 * e, p, c), b(l - e, e, z, e, h - 2 * e, p, c)]
def face(ep, bord, fond, c=NUIT, joues=BORD):
    """Une face de 128 : la façade en retrait d'un millimètre, son cadre, et derrière le boîtier du module."""
    return [b(bord, bord, 1, 128 - 2 * bord, 128 - 2 * bord, 2, fond), b(2, 2, 3, 124, 124, ep - 3, c)] + cadre(128, 128, bord, 0, 3, joues)
DOS = lambda ep: [{"vers": "sud", "ou": [64, 64, ep], "taille": 64}]
def unie(): return face(14, 4, "#e9ebf2", "#c9cede", CLAIR)
def dessin(): return face(12, 6, "#c8ccd8", NUIT, NUIT)
def matrice(): return face(14, 1, NOIR, "#14161e", "#14161e") + [b(20, 20, 13, 88, 6, 1, GRIS), b(20, 102, 13, 88, 6, 1, GRIS)]
def ecran(): return face(12, 5, NOIR, NUIT, "#101218")
def encre(): return face(10, 6, BORD, NUIT, CLAIR) + [b(18, 27, .4, 92, 74, 1.4, "#d8d8d0")] + [b(18, 14, .4, 92, 1.2, .8, GRIS)]
def petit(): return [b(0, 0, 3, 32, 32, 29, NUIT)] + cadre(32, 32, 2, 1, 2, BORD) + [b(2, 2, 2, 28, 28, 1, "#14161e"), b(4.3, 5, 1.4, 23.4, 23.4, 1, NOIR), b(8, 2.6, 1, 16, 1, 1, OR)]
RUBAN = [[16 + 32 * i, 8, 3] for i in range(16)]
def ruban(): return [b(0, 3, 5, 512, 10, 1, CLAIR), b(0, 0, 6, 512, 16, 10, BORD)] + [b(x - 2.5, 5.5, 3.4, 5, 5, 1.6, "#f4f6fa") for x, _, _ in RUBAN] + [b(32 * i - 3 if i else 0, 4, 4.7, 6 if 0 < i < 16 else 3, 1.6, .5, OR) for i in range(16)]
def creux(x): return 118 - 84 * (1 - ((x - 512) / 512) ** 2)
AMPOULES = [[32 + 64 * i, round(creux(32 + 64 * i) - 13, 1), 8] for i in range(16)]
def guirlande():
    l = []
    for i in range(32): x = 32 * i; a, z = sorted((creux(x), creux(x + 32))); l.append(b(x, a - 1.5, 6.5, 32, z - a + 3, 3, "#1f4a2e"))
    return l + [b(x - 2.5, y + 5, 5.5, 5, 8, 5, "#143020") for x, y, _ in AMPOULES] + [b(x - 4, y - 5, 4, 8, 10, 8, "#e8ecf4") for x, y, _ in AMPOULES] + [b(0, 112, 4, 8, 14, 8, GRIS), b(1016, 112, 4, 8, 14, 8, GRIS)]
def carre():
    """Trente-deux LED autour du cubion : huit par côté."""
    l = []
    for i in range(8): t = 17.5 + 17.9 * i; l += [[t, 14.5, 7], [153, 14.5, t], [160 - t, 14.5, 153], [7, 14.5, 160 - t]]
    return [[round(v, 1) for v in x] for x in sorted(l, key=lambda q: math.atan2(q[2] - 80, q[0] - 80))]
def socle(): return [b(0, 0, 0, 160, 12, 160, NUIT)] + [b(0, 12, z, 160, 2, 14, "#c9cede") for z in (0, 146)] + [b(x, 12, 14, 14, 2, 132, "#c9cede") for x in (0, 146)] + [b(16, 12, 16, 128, 4, 128, BORD)] + [b(60, 2, 159, 40, 8, 1, GRIS)]
def aff(genre, scene, couleur, lum, zone=None, points=None, leds=None, taille=None): return {"affiche": {"genre": genre, "scene": scene, "couleur": couleur, "lumiere": lum, **({"zone": zone} if zone else {}), **({"points": points} if points else {}), **({"leds": leds, "taille": taille} if leds else {})}}
LED, C3, S3, COQ = N + "led", N + "xiao_c3", N + "xiao_s3", N + "coque"
PIECES = {
 "face-couleur": (unie, "Face RGB unie", (128, 128, 14), "Toute la face d'une seule couleur, sans une tache. Clic : la choisir. Une molette ou un curseur la dose.", aff("uni", "couleur", "#a05cff", 14, [4, 4, 124, 124, 1]), "anneau de 16 LED WS2812B au fond, diffuseur blanc", [C3, COQ, M + "white_stained_glass_pane", M + "glowstone_dust"], 70, "essai", True),
 "face-dessin": (dessin, "Face dessin", (128, 128, 12), "Un dessin en 16 × 16, une LED de la bonne couleur derrière chaque zone : tout s'allume d'un coup. Clic : le peindre.", aff("dessin", "dessin", "#ffffff", 10, [6, 6, 122, 122, 1], [16, 16]), "LED 5 mm derrière un dessin imprimé, 2 fils", [COQ, M + "white_stained_glass_pane", M + "glowstone_dust", M + "red_dye", M + "lime_dye", M + "blue_dye"], 45, "essai", True),
 "face-matrice-64": (matrice, "Matrice 64 × 64", (128, 128, 14), "4096 LED. Bord à bord, plusieurs réglées pareil font un seul mur. Clic : étoiles, heure, texte, mesure, dessin… Tic peut y venir.", aff("points", "ciel", "#ffffff", 13, [0, 0, 128, 128, 0], [64, 64]), "panneau HUB75 P2, 64 × 64, 128 × 128 mm", [S3, LED, LED, LED, LED, COQ], 260, "idee", True),
 "face-ecran": (ecran, "Face écran", (128, 128, 12), "Un écran de 7 pouces. Une couleur pleine en fait une lampe. Il montre aussi l'heure, un mot, ou ce que mesure son cubion.", aff("image", "heure", "#40d0e2", 12, [5, 5, 123, 123, 1], [128, 128]), "écran carré 720 × 720, 7 pouces", [S3, COQ, M + "glass_pane", M + "glass_pane", M + "glowstone_dust", M + "quartz"], 180, "idee", True),
 "petit-ecran": (petit, "Petit écran", (32, 32, 32), "1,3 pouce : la mesure du capteur ou la valeur du bouton d'à côté, l'heure, un mot.", aff("image", "mesure", "#ffffff", 5, [4.3, 5, 27.7, 28.4, 1.4], [48, 48]), "TFT 1,3 pouce ST7789, 240 × 240", [C3, COQ, M + "glass_pane", M + "glowstone_dust"], 60, "idee", False),
 "face-encre": (encre, "Face à encre", (128, 128, 10), "Elle se lit au jour, pas la nuit. Éteinte, elle garde ce qu'elle montrait. L'heure, un mot, une courbe, un dessin.", aff("encre", "heure", "#16181c", 0, [18, 27, 110, 101, .4], [128, 103]), "e-paper 4,2 pouces, 400 × 300", [C3, COQ, M + "paper", M + "ink_sac", M + "glass_pane"], 120, "idee", True),
 "ruban-led": (ruban, "Ruban LED", (512, 16, 16), "Seize LED sur 50 cm. Bout à bout ou en coin, plusieurs se suivent. Il prend la couleur des écrans de sa machine.", aff("fil", "arc", "#ff5a1f", 9, leds=RUBAN, taille=5), "WS2812B, 30 LED par mètre", [C3] + [M + "glowstone_dust"] * 2 + [M + "copper_ingot"], 55, "essai", False),
 "guirlande": (guirlande, "Guirlande programmable", (1024, 128, 16), "Seize ampoules sur un mètre, chacune sa couleur. Accroche-en d'autres au bout. Clic : scintille, vague, arc-en-ciel…", aff("fil", "scintille", "#ffb84a", 8, leds=AMPOULES, taille=9), "guirlande WS2812B 5 V", [C3] + [M + "glowstone_dust"] * 2 + [M + "copper_ingot", M + "green_dye"], 65, "idee", False),
 "socle-lumineux": (socle, "Socle lumineux", (160, 16, 160), "Pose un cubion dessus : l'énergie grimpe, un éclair, et tout ce qui s'allume dedans s'allume.", {"socle": True, "ossature": True, **aff("fil", "couleur", "#40c8ff", 7, leds=carre(), taille=4)}, "dock secteur + 32 LED WS2812B", [C3, COQ, N + "aimant", M + "glowstone_dust", M + "glowstone_dust", M + "copper_ingot"], 95, "essai", False)}
def main():
    for nom, (f, titre, mm, effet, role, reel, ing, prix, etat, plaque) in PIECES.items():
        d = {"etiquettes": ["affichage"], "etat": etat, "nom": titre, "mm": list(mm), **({"face": True} if plaque else {}), "effet": effet, "reel": reel, "prix": prix, **role, "boites": f()}
        if nom != "face-dessin": d["puce"] = "radio"
        if plaque: d["connecteurs"] = DOS(mm[2])
        elif nom == "petit-ecran": d["connecteurs"] = [{"vers": "sud", "ou": [16, 16, 32], "taille": 16}]
        elif nom == "socle-lumineux": d["connecteurs"] = [{"vers": "haut", "ou": [80, 16, 80], "taille": 64}]
        else: d["ossature"] = True
        for x in d["boites"]: assert all(0 <= x[i] < x[i + 3] <= mm[i] for i in range(3)), (nom, x)
        assert len(d["boites"]) <= 256 and len(effet) <= 160, (nom, len(effet)); assert len(ing) <= 9 and all(i[len(N):] in CAT["composants"] for i in ing if i.startswith(N)), (nom, ing)
        (U / f"pieces/{nom}.json").write_text(json.dumps(d, ensure_ascii=False) + "\n"); q = U / f"data/{ID}/recipe/{nom}.json"; q.parent.mkdir(parents=True, exist_ok=True)
        q.write_text(json.dumps({"type": M + "crafting_shapeless", "category": "misc", "ingredients": [{"item": i} for i in ing], "result": {"id": N + "piece", "count": 1, "components": {N + "piece": f"{ID}:{nom}"}}}, indent=1) + "\n"); print(f"✓ {nom} : {len(d['boites'])} boîtes")
    q = U / "pieces/dock-plat.json"
    if q.exists() and not (d := json.loads(q.read_text())).get("socle"): d["socle"] = True; q.write_text(json.dumps(d, ensure_ascii=False) + "\n")
    u = json.loads((U / "univers.json").read_text())
    if "affiche@1" not in u["requis"]: u["requis"].append("affiche@1"); (U / "univers.json").write_text(json.dumps(u, ensure_ascii=False, indent=1) + "\n")
main()
