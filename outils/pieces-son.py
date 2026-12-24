#!/usr/bin/env python3
"""La musique : un lecteur qui garde une file de disques, et ce qui la fait entendre (petit haut-parleur, face, caisson). Écrits dans un univers avec leurs recettes.
  pieces-son.py DOSSIER_UNIVERS
Les membranes sont aux cotes de vrais haut-parleurs (REEL) ; les bions autour n'existent pas encore : « idée ».
Repère : mm depuis le coin, Y en haut, nord = z 0. Dernier nombre d'une boîte : 1 s'allume."""
import json, runpy, sys
from pathlib import Path
if len(sys.argv) != 2: raise SystemExit(__doc__)
C = runpy.run_path(str(Path(__file__).resolve().parent / "pieces-controles.py")); b, oeil, boitier, N, M, U, ID, CAT = (C[k] for k in ("b", "oeil", "boitier", "N", "M", "U", "ID", "CAT"))
NUIT, BORD, GRIS, CLAIR, NOIR, ORANGE, OR = "#1e212c", "#3a3f52", "#8f98b4", "#dfe4f0", "#0b0d14", "#e07a2c", "#e2b450"
def membrane(x, y, r, z):
    """Un haut-parleur vu de face : saladier, suspension, cône qui s'enfonce, cache-noyau."""
    return oeil(x, y, r, z, 3, GRIS, 5) + oeil(x, y, r * .9, z - .5, 1, NOIR, 5) + oeil(x, y, r * .76, z - .9, 1, BORD, 5) + oeil(x, y, r * .52, z - 1.2, 1, "#2a2f3d", 4) + oeil(x, y, r * .26, z - 2, 1.5, CLAIR, 3)
def lecteur():
    corps, clips = boitier(64, 32, 7); return corps + [b(6, 6, 6, 26, 20, 2, NOIR)] + [b(8 + 2.9 * i, 8, 5.6, 2, h, .8, "#a05cff", 1) for i, h in enumerate((9, 15, 12, 7, 13, 16, 10, 5))] + [b(37 + 8 * i, 12, 5, 6, 6, 3, c) for i, c in enumerate((GRIS, ORANGE, GRIS))], clips
def hp(): corps, clips = boitier(32, 32, 7); return corps + membrane(16, 16, 14, 5), clips
def face():
    f = [b(0, 0, 3, 128, 128, 9, NUIT)] + [b(0, y, 1, 128, 4, 2, BORD) for y in (0, 124)] + [b(x, 4, 1, 4, 120, 2, BORD) for x in (0, 124)] + membrane(64, 52, 39, 2.4) + membrane(64, 108, 12, 2.4); return f, [{"vers": "sud", "ou": [64, 64, 12], "taille": 64}]
def caisson():
    f = [b(0, 0, 4, 128, 128, 124, "#5b3d28"), b(4, 4, 3, 120, 120, 1.2, NUIT)] + membrane(64, 74, 46, 2.6) + oeil(26, 20, 12, 2.4, 2, NOIR, 4) + [b(96, 14, 2.4, 20, 10, 1, OR)]; return f, [{"vers": v, "ou": o, "taille": 64} for v, o in (("sud", [64, 64, 128]), ("haut", [64, 128, 64]), ("bas", [64, 0, 64]), ("ouest", [0, 64, 64]), ("est", [128, 64, 64]))]
PIECES = {
 "bion-musique": (lecteur, "Bion musique", [64, 32, 32], "Tends-lui des disques : il les copie et les joue à la file. Il lui faut un haut-parleur. Un signal : lecture ou pause.", {"lecteur": True}, "ESP32-S3, carte micro-SD et MAX98357", [N + "xiao_s3", N + "coque", N + "aimant", M + "note_block", M + "amethyst_shard"], 90, False, "radio"),
 "haut-parleur": (hp, "Haut-parleur", [32, 32, 32], "Joue ce que dit le bion musique de sa machine, à 16 blocs. Un curseur ou une molette le dose.", {"portee": 16}, "haut-parleur 28 mm, 8 Ω, 2 W", [N + "coque", N + "aimant", N + "aimant", M + "copper_ingot", M + "paper"], 30, False, None),
 "face-hp": (face, "Face haut-parleur", [128, 128, 12], "Un large et un aigu sur toute une face : elle s'entend à 32 blocs.", {"portee": 32}, "large bande 3 pouces et tweeter 1 pouce", [N + "coque", N + "coque", N + "aimant", N + "aimant", M + "copper_ingot", M + "copper_ingot", M + "paper"], 70, True, None),
 "caisson": (caisson, "Caisson de basses", [128, 128, 128], "Un cube et son évent : la musique porte à 64 blocs. Il se clipse de partout, sauf devant.", {"portee": 64}, "bass-reflex, haut-parleur 4 pouces", [N + "coque", M + "oak_planks", M + "oak_planks", M + "oak_planks", M + "iron_ingot", M + "copper_block", M + "paper", N + "aimant"], 160, False, None)}
for nom, (f, titre, mm, effet, son, reel, ing, prix, plaque, puce) in PIECES.items():
    boites, clips = f(); d = {"etiquettes": ["son"], "etat": "idee", "nom": titre, "mm": mm, **({"face": True} if plaque else {}), "effet": effet, "reel": reel, "prix": prix, "son": son, **({"puce": puce} if puce else {}), "connecteurs": clips, "boites": boites}
    for x in boites: assert all(0 <= x[i] < x[i + 3] <= mm[i] for i in range(3)), (nom, x)
    assert len(boites) <= 256 and len(effet) <= 160 and len(ing) <= 9 and all(i[len(N):] in CAT["composants"] for i in ing if i.startswith(N)), nom
    (U / f"pieces/{nom}.json").write_text(json.dumps(d, ensure_ascii=False) + "\n"); q = U / f"data/{ID}/recipe/{nom}.json"; q.parent.mkdir(parents=True, exist_ok=True)
    q.write_text(json.dumps({"type": M + "crafting_shapeless", "category": "misc", "ingredients": [{"item": i} for i in ing], "result": {"id": N + "piece", "count": 1, "components": {N + "piece": f"{ID}:{nom}"}}}, indent=1) + "\n"); print(f"✓ {nom} : {len(boites)} boîtes")
u = json.loads((U / "univers.json").read_text())
if "son@1" not in u["requis"]: u["requis"].append("son@1"); (U / "univers.json").write_text(json.dumps(u, ensure_ascii=False, indent=1) + "\n")
