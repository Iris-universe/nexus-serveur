#!/usr/bin/env python3
"""Les pièces qui ont un geste à elles : faisceau, œil, porte optique, message par lumière, plateau Lego qui tourne, plaque à tenons, Rubik ; écrites dans un univers avec leurs recettes.
  pieces-rayons.py DOSSIER_UNIVERS
Le plateau (Ø 104, 112 tenons, NEMA 17), les tenons (plaques Lego 1 × 1, réf. 3024) et le Rubik (152 mm, 8 cages de 64) suivent de vrais plans imprimables : « essai ». La porte optique n'existe pas : « idée ».
Repère : mm depuis le coin, Y en haut, nord = z 0. Dernier nombre d'une boîte : 1 s'allume."""
import json, math, runpy, sys
from pathlib import Path
if len(sys.argv) != 2: raise SystemExit(__doc__)
C = runpy.run_path(str(Path(__file__).resolve().parent / "pieces-controles.py")); b, oeil, boitier, N, M, U, ID, CAT = (C[k] for k in ("b", "oeil", "boitier", "N", "M", "U", "ID", "CAT"))
NUIT, BORD, GRIS, CLAIR, NOIR, OR, ROUGE, JAUNE, BLEU = "#1e212c", "#3a3f52", "#8f98b4", "#dfe4f0", "#0b0d14", "#e2b450", "#ff3b30", "#f2c21a", "#40a0ff"
def tenon(x, y, z, c): return b(x - 2.4, y - 2.4, z, 4.8, 4.8, 1.8, c)
def faisceau(): c, k = boitier(32, 32, 8); return c + oeil(16, 16, 6, 2, 7, OR, 4) + oeil(16, 16, 3, 1, 1.2, ROUGE, 3, 1), k
def vue(): c, k = boitier(32, 32, 7); return c + oeil(16, 16, 10, 5, 3, GRIS, 4) + oeil(16, 16, 7, 4, 1.4, NOIR, 4) + [b(14.5, 27, 5, 3, 2, 2.5, "#58e88c", 1)], k
def porte():
    c, k = boitier(32, 32, 8); return c + oeil(16, 16, 6, 2, 7, GRIS, 4) + oeil(16, 16, 3, 1, 1.2, BLEU, 3, 1) + [b(x, 11, 11, 1.5, 10, 10, NOIR) for x in (0, 30.5)] + [b(9, 26, 7, 14, 1.4, 1.2, BLEU, 1)], k
def message(): c, k = boitier(32, 32, 8); return c + oeil(16, 13, 5, 1.5, 7, ROUGE, 4, 1) + [b(7 + 5 * i, 24, 6.8, 3, 2.4, 1.4, CLAIR) for i in range(4)], k
def lego():
    f = [b(0, 0, 9, 128, 128, 5, "#c9cede"), b(4, 4, 8, 120, 120, 1, BORD)] + oeil(64, 64, 52, 3, 5, JAUNE, 6); r = 0
    for j in range(12):
        for i in range(12):
            x, y = 64 + 8 * (i - 5.5), 64 + 8 * (j - 5.5)
            if math.hypot(x - 64, y - 64) < 48.5: f.append(tenon(x, y, 1.2, JAUNE if (i + j) % 2 else "#e0b010")); r += 1
    return f, [{"vers": "sud", "ou": [64, 64, 14], "taille": 64}]
def tenons():
    f = [b(0, 0, 0, 128, 12, 128, BLEU)] + [[8 + 16 * i - 3, 12, 8 + 16 * j - 3, 8 + 16 * i + 3, 16, 8 + 16 * j + 3, "#6ab8ff"] for i in range(8) for j in range(8)]; return f, None
def rubik():
    F = {"b": "#ffd500", "h": "#f4f4f4", "n": "#009b48", "s": "#0046ad", "o": "#ff5800", "e": "#b71234"}; f = [b(1 + 76 * x, 1 + 76 * y, 1 + 76 * z, 74, 74, 74, "#101218") for x in (0, 1) for y in (0, 1) for z in (0, 1)]
    for a in (0, 1):
        for c in (0, 1): u, v = 7 + 76 * a, 7 + 76 * c; f += [b(u, 0, v, 62, 1, 62, F["b"]), b(u, 151, v, 62, 1, 62, F["h"]), b(u, v, 0, 62, 62, 1, F["n"]), b(u, v, 151, 62, 62, 1, F["s"]), b(0, u, v, 1, 62, 62, F["o"]), b(151, u, v, 1, 62, 62, F["e"])]
    return f, None
BASE = [N + "xiao_c3", N + "coque", N + "aimant"]
PIECES = {
 "bion-faisceau": (faisceau, "Bion faisceau", [32, 32, 32], "Allumé, il tire un trait de lumière à 32 blocs. Un mur ou quelqu'un le coupe, pas le verre.", "faisceau", "laser KY-008, 650 nm", BASE + [M + "redstone", M + "amethyst_shard"], 45, "idee", False, "radio"),
 "bion-oeil": (vue, "Bion œil", [32, 32, 32], "Un faisceau le touche : sa machine s'allume. Le trait est coupé : elle s'éteint.", "oeil", "phototransistor", BASE + [M + "ender_pearl"], 45, "idee", False, "radio"),
 "porte-optique": (porte, "Porte optique", [32, 32, 32], "Elle calcule avec de la lumière : un œil de chaque côté, la réponse sort devant. Clic : les deux, un seul, aucun, mémoire…", "porte", "calcul optique", [N + "coque", N + "aimant", M + "ender_pearl", M + "redstone_torch", M + "amethyst_shard"], 60, "idee", False, None),
 "bion-message": (message, "Bion message", [32, 32, 32], "Il envoie le mot de son clavier, ou la valeur de son capteur, en clignotant, à un bion œil. Le faisceau coupé : une lettre se perd.", "message", "LED rouge, 10 bits par seconde", BASE + [M + "redstone", M + "glass_pane"], 45, "essai", False, "radio"),
 "face-lego": (lego, "Face Lego qui tourne", [128, 128, 14], "Un présentoir : tends-lui un objet, il en montre un pareil. Clic : il tourne ou s'arrête. Un curseur règle sa vitesse.", "plateau", "NEMA 17, plateau de 104 mm, 112 tenons", [N + "nema17", N + "coque", N + "coque", M + "yellow_dye"], 130, "essai", True, "radio"),
 "plaque-tenons": (tenons, "Plaque à tenons", [128, 16, 128], "Tout ce qu'on pose dessus est relié, même sans connecteur.", None, "plaques Lego 1 × 1, réf. 3024", [N + "coque", N + "coque", M + "light_blue_dye", M + "copper_ingot"], 30, "essai", False, None),
 "rubik-bions": (rubik, "Rubik en bions", [152, 152, 152], "Clic à droite ou à gauche d'une face : elle tourne. Un signal le mélange. Résolu, il en donne un.", "rubik", "2 × 2 × 2, 8 cages pour des bions de 64", [N + "coque"] * 4 + [N + "aimant", N + "vis_m2", M + "white_dye", M + "red_dye", M + "blue_dye"], 150, "essai", False, None)}
for nom, (f, titre, mm, effet, geste, reel, ing, prix, etat, plaque, puce) in PIECES.items():
    boites, clips = f(); d = {"etiquettes": ["objet"], "etat": etat, "nom": titre, "mm": mm, **({"face": True} if plaque else {}), "effet": effet, "reel": reel, "prix": prix, **({"rayon": geste} if geste else {}), **({"puce": puce} if puce else {}), **({"connecteurs": clips} if clips else {"ossature": True}), "boites": boites}
    for x in boites: assert all(0 <= x[i] < x[i + 3] <= mm[i] for i in range(3)), (nom, x)
    assert len(boites) <= 256 and len(effet) <= 160 and len(ing) <= 9 and all(i[len(N):] in CAT["composants"] for i in ing if i.startswith(N)), (nom, len(boites), len(effet))
    (U / f"pieces/{nom}.json").write_text(json.dumps(d, ensure_ascii=False) + "\n"); q = U / f"data/{ID}/recipe/{nom}.json"; q.parent.mkdir(parents=True, exist_ok=True)
    q.write_text(json.dumps({"type": M + "crafting_shapeless", "category": "misc", "ingredients": [{"item": i} for i in ing], "result": {"id": N + "piece", "count": 1, "components": {N + "piece": f"{ID}:{nom}"}}}, indent=1) + "\n"); print(f"✓ {nom} : {len(boites)} boîtes")
u = json.loads((U / "univers.json").read_text())
if "rayon@1" not in u["requis"]: u["requis"].append("rayon@1"); (U / "univers.json").write_text(json.dumps(u, ensure_ascii=False, indent=1) + "\n")
