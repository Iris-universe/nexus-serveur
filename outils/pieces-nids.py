#!/usr/bin/env python3
"""Les nids de Tic en plus : le nid-jeu (un écran, trois boutons) et le nid à quatre dimensions ; écrits dans un univers avec leurs recettes.
  pieces-nids.py DOSSIER_UNIVERS
Les deux nids existent en vrai, en programme (une page où on joue avec lui ; un monde à quatre dimensions) ; les faces qui les portent n'existent pas : « idée ».
Repère : mm depuis le coin, Y en haut, nord = z 0. L'écran et les boutons sont aux cotes de NidJeu.java (LARGE, GRAND, HAUT)."""
import json, runpy, sys
from pathlib import Path
if len(sys.argv) != 2: raise SystemExit(__doc__)
C = runpy.run_path(str(Path(__file__).resolve().parent / "pieces-controles.py")); b, oeil, N, M, U, ID, CAT = (C[k] for k in ("b", "oeil", "N", "M", "U", "ID", "CAT"))
NUIT, BORD, NOIR, CLAIR, CYAN, VIOLET = "#1e212c", "#3a3f52", "#0b0d14", "#dfe4f0", "#40d0e2", "#7a4bff"; CLIP = [{"vers": "sud", "ou": [64, 64, 14], "taille": 64}]
def jeu():
    f = [b(0, 0, 4, 128, 128, 10, NUIT), b(4, 34, 2.2, 120, 90, 1.8, BORD), b(6, 36, 1, 116, 86, 1.4, NOIR)]
    for x, c in ((100, "#f2c21a"), (64, "#2a2f3d"), (28, "#e25c3e")): f += oeil(x, 18, 13, 3, 1.4, BORD, 5) + oeil(x, 18, 11, 0, 3.4, c, 5)
    return f, CLIP
def quatre():
    f = [b(0, 0, 2, 128, 128, 12, NUIT)]
    for e, l, c in ((10, 108, CYAN), (40, 48, VIOLET)): f += [b(e, y, 1, l, 2, 1.2, c, 1) for y in (e, e + l - 2)] + [b(x, e + 2, 1, 2, l - 4, 1.2, c, 1) for x in (e, e + l - 2)]
    return f + [b(52, 52, 0, 24, 24, 2, NOIR)], CLIP
PIECES = {
 "nid-jeu": (jeu, "Nid-jeu", "Vise l'écran : la balle y va. Jaune : elle suit la flèche. Noir : une caresse. Rouge : un cookie. Tic doit être là pour l'attraper.", "jeu", "la page « Jouer avec Tic »", [N + "ecran"] + [N + "bouton"] * 3 + [N + "xiao_c3", N + "coque", N + "aimant"], 150),
 "nid-4d": (quatre, "Nid à quatre dimensions", "Tic y bouge dans une direction de plus. Vue d'ici, elle le fait grandir ou rétrécir : la petite boîte est au fond, la grande devant.", "quatre", "un monde à quatre dimensions, en programme", [N + "ecran", N + "plexi", N + "xiao_c3", N + "coque", N + "aimant", M + "ender_pearl"], 220)}
for nom, (f, titre, effet, geste, reel, ing, prix) in PIECES.items():
    boites, clips = f(); mm = [128, 128, 14]; d = {"etiquettes": ["affichage"], "etat": "idee", "nom": titre, "mm": mm, "face": True, "effet": effet, "reel": reel, "prix": prix, "rayon": geste, "puce": "radio", "connecteurs": clips, "boites": boites}
    for x in boites: assert all(0 <= x[i] < x[i + 3] <= mm[i] for i in range(3)), (nom, x)
    manque = [i for i in ing if i.startswith(N) and i[len(N):] not in CAT["composants"]]; assert not manque and len(effet) <= 160 and len(ing) <= 9, (nom, manque, len(effet))
    (U / f"pieces/{nom}.json").write_text(json.dumps(d, ensure_ascii=False) + "\n"); q = U / f"data/{ID}/recipe/{nom}.json"; q.parent.mkdir(parents=True, exist_ok=True)
    q.write_text(json.dumps({"type": M + "crafting_shapeless", "category": "misc", "ingredients": [{"item": i} for i in ing], "result": {"id": N + "piece", "count": 1, "components": {N + "piece": f"{ID}:{nom}"}}}, indent=1) + "\n"); print(f"✓ {nom} : {len(boites)} boîtes")
u = json.loads((U / "univers.json").read_text())
if "jeu@1" not in u["requis"]: u["requis"].append("jeu@1"); (U / "univers.json").write_text(json.dumps(u, ensure_ascii=False, indent=1) + "\n")
