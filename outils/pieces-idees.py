#!/usr/bin/env python3
"""Ses idées de bions : regard, clavier pilotable, compteur, buzzer qui parle, cadenas, carte NFC, télécommande ; écrits dans un univers avec leurs recettes.
  pieces-idees.py DOSSIER_UNIVERS
Même boîtier que les contrôles (pieces-controles.py). Le composant cité dans `reel` existe, pas encore le bion : « idée » ; « essai » là où un prototype tourne déjà.
Repère : mm depuis le coin, Y en haut, nord = z 0. Dernier nombre d'une boîte : 1 s'allume."""
import json, runpy, sys
from pathlib import Path
if len(sys.argv) != 2: raise SystemExit(__doc__)
C = runpy.run_path(str(Path(__file__).resolve().parent / "pieces-controles.py")); b, oeil, boitier, N, M, U, ID, CAT = (C[k] for k in ("b", "oeil", "boitier", "N", "M", "U", "ID", "CAT"))
NUIT, BORD, GRIS, CLAIR, ORANGE, CYAN, VERT, OR = "#1e212c", "#3a3f52", "#8f98b4", "#dfe4f0", "#e07a2c", "#40d0e2", "#58e88c", "#e2b450"
def regard(): return oeil(16, 16, 9, 6.5, 2.4, "#f2f4f8", 5) + oeil(16, 16, 5, 5.6, 2, "#2a6ea0", 4) + oeil(16, 16, 2.4, 5, 1.4, "#0b0d14", 3) + [b(17, 18, 4.8, 1.4, 1.4, .6, "#ffffff", 1)]
def macro(): return [b(5 + 8 * i, 14 + 8 * j, 5, 6.4, 6.4, 4, CLAIR) for i in range(3) for j in range(2)] + [b(5, 6, 6, 22, 5, 3, ORANGE), b(14.6, 7.4, 5.6, 2.8, 2.2, 1, "#ff5a5a", 1)]
def compteur(): return [b(5, 7, 6.6, 44, 18, 2, "#0b0d14")] + [b(7 + 10.4 * i, 9, 6, 9, 14, 1.4, CLAIR) for i in range(4)] + [b(10.6 + 10.4 * i, 11.5, 5.7, 1.8, 9, .8, NUIT) for i in range(4)] + oeil(56, 16, 4.6, 4, 5, "#e25c3e")
def buzzer(): return oeil(16, 16, 9, 2, 7, "#14161c", 5) + oeil(16, 16, 2, 1.7, .8, "#6a7088", 2) + [b(9, 25, 6.8, 14, 2, 1.6, GRIS)]
def empreinte(): return oeil(16, 16, 9.5, 5, 4, GRIS, 5) + oeil(16, 16, 7.6, 4.6, 2, "#14161c", 5) + [b(11 + 2.4 * i, 12.4 - (i % 2), 4.4, 1, 7 + 2 * (i % 2), .6, CYAN, 1) for i in range(5)]
def cadenas(): return [b(6, 6, 9, 52, 20, 1.6, "#8f98b4"), b(20, 10, 0, 24, 12, 11, "#c4cad8"), b(24, 13, 0, 16, 6, .4 + 9, OR), b(8, 14, 8.6, 4, 4, 1, "#ff5a5a", 1), b(52, 14, 8.6, 4, 4, 1, VERT, 1)]
REEL = {"bion-regard": "caméra + suivi du visage", "bion-clavier-pilotable": "clé USB clavier (RP2040 + ESP32)", "bion-compteur": "compteur à main 4 chiffres", "bion-buzzer": "buzzer passif", "bion-empreinte": "lecteur capacitif rond R503, 28 mm", "cadenas": "solénoïde 5 V + contact reed", "carte-nfc": "carte NTAG215, 85,6 × 54 mm", "telecommande": "LED + récepteur infrarouge 38 kHz"}
BASE = [N + "xiao_c3", N + "coque", N + "aimant"]
def carte(): return [b(0, 0, 0, 86, 54, 1.6, "#2a62c8"), b(6, 34, 1.6, 12, 9, .4, OR), b(6, 8, 1.6, 40, 4, .4, CLAIR), b(6, 15, 1.6, 28, 4, .4, CLAIR), b(62, 8, 1.6, 16, 16, .4, CYAN)]
def telecommande(): return [b(0, 0, 0, 40, 100, 14, NUIT), b(2, 2, 14, 36, 96, 2, BORD), b(16, 68, 16, 8, 8, 2, CLAIR), b(16, 44, 16, 8, 8, 2, CLAIR), b(4, 56, 16, 8, 8, 2, CLAIR), b(28, 56, 16, 8, 8, 2, CLAIR), b(17, 57, 16, 6, 6, 1.4, ORANGE), b(16, 100, 4, 8, 4, 6, "#5a286e")]
PIECES = {
 "bion-regard": (regard, "Bion regard", (32, 32, 8), {"commande": {"genre": "regard"}}, "Regarde une commande de son cubion et accroupis-toi : c'est un clic, à 8 blocs, mains libres.", [M + "spyglass", M + "ender_pearl"], 160, "idee"),
 "bion-clavier-pilotable": (macro, "Bion clavier pilotable", (32, 32, 8), {"commande": {"genre": "macro"}}, "Clic : il apprend ce que tapent le clavier et le joystick d'à côté. Clic : fini. Au signal, il le refait.", [N + "bouton", N + "bouton", M + "book"], 90, "essai"),
 "bion-compteur": (compteur, "Bion compteur", (64, 32, 8), {"commande": {"genre": "compteur"}}, "Clic en haut : un de plus. En bas : un de moins. Rouge : zéro. Chaque signal compte aussi.", [N + "bouton", M + "iron_nugget", M + "iron_nugget"], 55, "idee"),
 "bion-buzzer": (buzzer, "Bion buzzer", (32, 32, 8), {"commande": {"genre": "buzzer"}}, "Il parle. Molette de la souris : quoi dire, un mot ou le nombre du capteur. Au signal, il le dit.", [N + "buzzer"], 60, "idee"),
 "bion-empreinte": (empreinte, "Bion empreinte", (32, 32, 8), {"commande": {"genre": "empreinte"}}, "Le premier doigt est le maître. Accroupi, il en ajoute ou en retire. Un doigt connu allume le cubion.", [M + "amethyst_shard", M + "glass_pane"], 120, "idee"),
 "cadenas": (cadenas, "Cadenas", (64, 32, 10), {"serrure": True}, "Le pêne contre un coffre ou une porte : fermé, sauf quand son cubion est allumé. Une carte, une touche, un capteur l'ouvre.", [M + "iron_ingot", M + "iron_ingot", M + "redstone", M + "tripwire_hook"], 110, "idee"),
 "carte-nfc": (carte, "Carte NFC", (86, 54, 2), {"carte": True, "outil": True}, "Clic sur un bion NFC : bip. Accroupi, il l'apprend, et n'obéit plus qu'à ses cartes.", [M + "paper", M + "copper_ingot", M + "lapis_lazuli"], 10, "marche"),
 "telecommande": (telecommande, "Télécommande", (40, 104, 18), {"telecommande": True, "outil": True}, "Accroupi sur un cubion à œil infrarouge : elle l'apprend. Clic : elle le bascule, à 16 blocs. Accroupi en l'air : flèche suivante.", [N + "xiao_c3", N + "ir", N + "bouton", N + "bouton", N + "coque"], 80, "idee")}
for nom, (f, titre, (l, h, a), role, effet, ing, prix, etat) in PIECES.items():
    main = "outil" in role
    if main: corps, clips, mm = [], [], [l, h, a]
    else: (corps, clips), mm = boitier(l, h, a), [l, h, 32]; ing = BASE + ing
    d = {"etiquettes": ["idee"], "etat": etat, "nom": titre, "mm": mm, "effet": effet, "reel": REEL[nom], "prix": prix, **({"connecteurs": clips, "puce": "radio"} if clips else {}), **role, "boites": corps + f()}
    if main: d["boites"] = [[*x[:2], round(a - x[5], 2), *x[3:5], round(a - x[2], 2), *x[6:]] for x in d["boites"]]   # la façade est au nord, c'est elle qu'on voit en main
    for x in d["boites"]: assert all(0 <= x[i] < x[i + 3] <= mm[i] for i in range(3)), (nom, x)
    assert len(d["boites"]) <= 256 and len(effet) <= 160, (nom, len(effet)); assert len(ing) <= 9 and all(i[len(N):] in CAT["composants"] for i in ing if i.startswith(N)), nom
    (U / f"pieces/{nom}.json").write_text(json.dumps(d, ensure_ascii=False) + "\n"); q = U / f"data/{ID}/recipe/{nom}.json"
    q.write_text(json.dumps({"type": M + "crafting_shapeless", "category": "misc", "ingredients": [{"item": i} for i in ing], "result": {"id": N + "piece", "count": 1, "components": {N + "piece": f"{ID}:{nom}"}}}, indent=1) + "\n"); print(f"✓ {nom} : {len(d['boites'])} boîtes")
u = json.loads((U / "univers.json").read_text())
if "serrure@1" not in u["requis"]: u["requis"].append("serrure@1"); (U / "univers.json").write_text(json.dumps(u, ensure_ascii=False, indent=1) + "\n")
