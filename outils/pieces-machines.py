#!/usr/bin/env python3
"""Les faces qui automatisent (tapis roulant, foreuses, trieuse, pince, poseuse) et la face projecteur, à clipser sur un cubion. Écrites dans un univers avec leurs recettes.
  pieces-machines.py DOSSIER_UNIVERS
Formes à l'échelle, sans vrai plan derrière : « idée ». Repère d'une face : mm depuis le coin, elle regarde le nord (z 0), son dos est à z = épaisseur. Dernier nombre : 1 s'allume, 3 bouge à part."""
import json, math, sys
from pathlib import Path
if len(sys.argv) != 2: raise SystemExit(__doc__)
U = Path(sys.argv[1]); ID = json.loads((U / "univers.json").read_text())["id"]; N, M = "nexus:", "minecraft:"
CAT = json.loads((Path(__file__).resolve().parent.parent / "mod/src/main/resources/catalogue.json").read_text())
NUIT, BORD, GRIS, CLAIR, ORANGE, CUIVRE, CYAN, OR = "#1e212c", "#3a3f52", "#8f98b4", "#dfe4f0", "#e07a2c", "#d68e4e", "#40d0e2", "#f0c850"
def b(x, y, z, l, h, p, c, m=0): return [round(v, 2) for v in (x, y, z, x + l, y + h, z + p)] + [c] + ([m] if m else [])
def disque(r, z, p, c, n, m=0):
    """Un rond en n tranches, au milieu d'une face de 128."""
    l = []
    for i in range(n): y = -r + 2 * r * i / n; h = 2 * r / n; k = math.sqrt(max(0, r * r - (y + h / 2) ** 2)); l.append(b(64 - k, 64 + y, z, 2 * k, h, p, c, m))
    return l
DOS = [{"vers": "sud", "ou": [64, 64, 12], "taille": 64}]
def tapis():
    """Une bande de caoutchouc de 92 mm entre deux longerons, un rouleau à chaque bout, le moteur dans le rouleau du haut. Les flèches disent vers où."""
    l = [b(0, 0, 1, 10, 128, 11, BORD), b(118, 0, 1, 10, 128, 11, BORD), b(10, 6, 1.2, 108, 116, 6, NUIT), b(10, 0, 2, 108, 6, 8, GRIS), b(10, 122, 2, 108, 6, 8, CUIVRE), b(24, 14, 7.2, 80, 100, 4.8, "#2b2f3f")]
    l += [b(x, y, 0, 6, 10, 1, ORANGE) for x in (2, 120) for y in (12, 106)]
    for y in (24, 80):
        for i in range(5): l += [b(64 - 4 * (i + 1), y + 4 * (4 - i), .8, 4, 7, .5, "#6a728c"), b(64 + 4 * i, y + 4 * (4 - i), .8, 4, 7, .5, "#6a728c")]
    return {"nom": "Face tapis roulant", "etat": "idee", "face": True, "mm": [128, 128, 12], "effet": "380 g, 3 W. Porte ce qu'on y pose dans le sens de ses flèches. De cubion en cubion, un seul long tapis, qui tourne et qui monte.", "connecteurs": DOS, "machine": {"watts": 3, "tapis": {"dessus": "nord", "sens": "haut"}, "chaine": "convoyeur"}, "boites": l}
def foreuse(nom, effet, dent, corps, outil, vitesse, watts):
    """Une couronne plate de 112 mm et ses dents, sur un moteur-couple. Elle avance de quelques millimètres dans le bloc quand elle travaille."""
    def f():
        l = [b(0, 0, 10, 128, 128, 6, NUIT)] + [b(x, y, 2, 14, 14, 8, BORD) for x in (0, 114) for y in (0, 114)] + [b(x, y, 1, 6, 6, 1, CUIVRE) for x in (4, 118) for y in (4, 118)] + [b(14, y, 6, 100, 4, 4, BORD) for y in (0, 124)] + [b(x, 14, 6, 4, 100, 4, BORD) for x in (0, 124)] + [b(44, 2, 1, 40, 8, 5, BORD)]
        l += disque(52, 6, 4, GRIS, 9, 3) + disque(38, 3.5, 2.5, corps, 7, 3) + disque(12, 1.5, 2, BORD, 3, 3)
        for r, n, t in ((46, 14, 8), (30, 9, 7), (9, 4, 5)):
            for i in range(n): a = 2 * math.pi * i / n + r; l.append(b(64 + r * math.cos(a) - t / 2, 64 + r * math.sin(a) - t / 2, 0 if r != 46 else 2, t, t, 1.5 if r == 9 else 3.5 if r == 30 else 4, dent, 3))
        return {"nom": nom, "etat": "idee", "face": True, "mm": [128, 128, 16], "effet": effet, "connecteurs": [{"vers": "sud", "ou": [64, 64, 16], "taille": 64}], "machine": {"watts": watts, "foreuse": {"outil": outil, "vitesse": vitesse}}, "boites": l}
    return f
def coins(ep, c): return [b(x, y, 0, 26, 26, ep, BORD) for x in (0, 102) for y in (0, 102)] + [b(x, y, 0, 26, 1.6, .6, c) for x in (0, 102) for y in (26, 100.4)]
def trieuse():
    """Une table à galets orientables : l'œil lit, les galets tournent, l'objet part tout droit ou de côté. Aux coins, ce qu'on lui a montré."""
    l = [b(0, 26, 4, 128, 76, 8, NUIT), b(26, 0, 4, 76, 26, 8, NUIT), b(26, 102, 4, 76, 26, 8, NUIT)] + coins(12, CYAN)
    l += [b(33 + 13 * i, 33 + 13 * j, 1, 9, 9, 3, GRIS) for i in range(5) for j in range(5) if (i, j) != (2, 2)] + [b(58, 58, 1.5, 12, 12, 2.5, "#0b1a22"), b(61, 61, 1, 6, 6, .6, CYAN, 1)]
    for i in range(4): l += [b(64 - 5 * (i + 1), 118 - 4 * i, 3, 5, 5, 1, ORANGE), b(64 + 5 * i, 118 - 4 * i, 3, 5, 5, 1, ORANGE)] + [b(x, y, 3, 5, 5, 1, CYAN) for x in (5 + 4 * i, 118 - 4 * i) for y in (64 - 5 * (i + 1), 64 + 5 * i)]
    return {"nom": "Face trieuse", "etat": "idee", "face": True, "mm": [128, 128, 12], "effet": "520 g, 8 W. Montre-lui un objet, clic droit : il partira de côté, le reste va tout droit. Un signal à chaque fois ; sans rien à trier, elle compte tout ce qui passe.", "connecteurs": DOS, "machine": {"watts": 8, "tapis": {"dessus": "nord", "sens": "haut", "tri": True}}, "boites": l}
def pince():
    """Une tourelle au ras de la face. Le bras, qui bouge, est dessiné par le jeu."""
    l = [b(0, 0, 10, 128, 128, 6, NUIT)] + coins(10, ORANGE) + disque(40, 5, 5, GRIS, 9) + disque(30, 2, 3, CLAIR, 7) + disque(14, 0, 2, BORD, 3) + [b(44, 2, 6, 40, 8, 4, BORD)]
    for i in range(4): l += [b(64 - 4 * (i + 1), 118 - 3 * i, 9, 4, 5, 1, ORANGE), b(64 + 4 * i, 118 - 3 * i, 9, 4, 5, 1, ORANGE)]
    return {"nom": "Face pince", "etat": "idee", "face": True, "mm": [128, 128, 16], "effet": "900 g, 30 W. Prend derrière, pose devant, dans le sens de sa flèche : tapis, coffre, caisse. Montre-lui un objet et elle ne prend que lui.", "connecteurs": [{"vers": "sud", "ou": [64, 64, 16], "taille": 64}], "machine": {"watts": 30, "pince": True}, "boites": l}
def poseuse():
    """Une bouche carrée, quatre rouleaux qui poussent le bloc dehors."""
    l = [b(0, 0, 12, 128, 128, 4, NUIT)] + [b(0, y, 0, 128, 14, 12, BORD) for y in (0, 114)] + [b(x, 14, 0, 14, 100, 12, BORD) for x in (0, 114)] + [b(18, y, 3, 92, 7, 7, GRIS) for y in (18, 103)] + [b(x, 28, 3, 7, 72, 7, GRIS) for x in (18, 103)]
    l += [b(x, y, 2.4, 3, 8, .6, ORANGE) for x in (24, 60, 101) for y in (17.5, 102.5)] + [b(28, 28, 11, 72, 72, 1, "#0b1a22")]
    return {"nom": "Face poseuse", "etat": "idee", "face": True, "mm": [128, 128, 16], "effet": "1,4 kg, 40 W. Pose devant elle un bloc, ou une pièce qui se clipse, dès que la place est libre. Se sert sur le tapis ou dans le coffre d'à côté.", "connecteurs": [{"vers": "sud", "ou": [64, 64, 16], "taille": 64}], "machine": {"watts": 40, "poseuse": True}, "boites": l}
def four():
    """Un tunnel court : la bande de rouleaux, deux joues en brique réfractaire, quatre résistances rouges et une hotte ouverte au milieu."""
    l = [b(0, 0, 4, 128, 128, 8, NUIT)] + [b(x, 0, 0, 14, 128, 4, "#8a4b36") for x in (0, 114)]
    l += [b(18, y, 1.5, 92, 7, 2.5, GRIS) for y in range(4, 124, 12)] + [b(18, y, 2.6, 92, 3, 1.4, "#ff6a30", 1) for y in range(12, 118, 12)] + [b(x, y, 0, 4, 10, .6, ORANGE) for x in (5, 119) for y in (12, 106)]
    return {"nom": "Face four", "etat": "idee", "face": True, "mm": [128, 128, 12], "effet": "2,1 kg, 600 W quand il chauffe. Un bout de tapis : le minerai s'y arrête et repart en lingots, deux secondes chacun. Le reste passe.", "connecteurs": DOS, "machine": {"watts": 600, "tapis": {"dessus": "nord", "sens": "haut", "four": 40}}, "boites": l}
def comptoir():
    """Une borne : trappe devant et derrière au ras d'un tapis, un écran incliné en haut, une bouche de rangement sur les côtés."""
    l = [b(0, 0, 0, 96, 10, 112, BORD), b(4, 10, 4, 88, 126, 104, NUIT), b(0, 136, 0, 96, 24, 112, BORD)] + [b(x, 10, z, 6, 126, 6, GRIS) for x in (0, 90) for z in (0, 106)]
    l += [b(12, 100, z, 72, 32, 2, "#0b1a22") for z in (2, 108)] + [b(18, 106 + 8 * i, z, 60 - 16 * i, 4, 1, CYAN, 1) for i in range(3) for z in (1, 110)] + [b(14, 40, z, 68, 48, 2, CUIVRE) for z in (2, 108)] + [b(20, 46, z, 56, 36, 1, "#0b0d14") for z in (1, 110)]
    l += [b(x, 40, 20, 2, 48, 72, CUIVRE) for x in (2, 92)] + [b(x, 46, 26, 1, 36, 60, "#0b0d14") for x in (1, 94)] + [b(24, 160 - 1, 24, 48, 1, 64, OR)]
    return {"nom": "Comptoir du magasin", "etat": "idee", "mm": [96, 160, 112], "effet": "3 kg, 15 W. Vend sur ton compte ce qu'un tapis lui apporte, commande ce qui manque à la ligne montée avec lui. Montre-lui un article : il en garde d'avance.", "machine": {"watts": 15, "comptoir": True}, "boites": l}
def projecteur():
    """Un petit bloc optique DLP au milieu : son objectif au ras de la face, son radiateur autour, sa carte dessous. Rien ne dépasse : la lumière part de z 0."""
    l = [b(0, 0, 13, 128, 128, 3, NUIT)] + [b(0, y, 0, 128, 5, 13, BORD) for y in (0, 123)] + [b(x, 5, 0, 5, 118, 13, BORD) for x in (0, 123)] + [b(x, y, 0, 26, 1.6, .6, OR) for x in (0, 102) for y in (26, 100.4)]
    l += [b(8 + 5 * i, 72, 4, 2, 46, 9, GRIS) for i in range(5)] + [b(100 + 5 * i, 72, 4, 2, 46, 9, GRIS) for i in range(5)] + [b(8, 10, 9, 112, 26, 4, "#1d5a3c"), b(16, 14, 6, 18, 18, 3, "#0b0d14"), b(44, 16, 7, 12, 12, 2, "#0b0d14"), b(92, 12, 5, 16, 20, 4, CLAIR)]
    l += disque(30, 5, 8, "#2b2f3f", 9) + disque(24, 1.5, 3.5, BORD, 9) + disque(18, .8, .7, "#0b0d14", 7) + disque(12, .3, .5, "#10303c", 7) + disque(7, 0, .3, "#e8fbff", 5, 1)
    return {"nom": "Face projecteur", "etat": "idee", "face": True, "mm": [128, 128, 16], "puce": "radio", "effet": "310 g, 10 W, 20 lumens. Éclaire les surfaces devant elle, jusqu'à 8 m : plus c'est sombre, mieux on voit. Clic : allumer, éteindre. Sur un réseau, Tic peut venir s'y promener ; plusieurs qui se recouvrent font un seul terrain.", "connecteurs": [{"vers": "sud", "ou": [64, 64, 16], "taille": 64}], "machine": {"watts": 10, "projecteur": {"ouverture": 40, "portee": 8, "lumens": 20}}, "boites": l}
PIECES = {
  "face-projecteur": (projecteur, [N + "xiao_s3", N + "led", N + "coque", M + "spyglass", M + "copper_ingot"], 1),
  "face-four": (four, [N + "nema17", N + "galet", N + "coque", M + "furnace", M + "brick", M + "brick", M + "copper_ingot"], 1),
  "comptoir": (comptoir, [N + "xiao_s3", N + "ecran", N + "coque", N + "coque", M + "chest", M + "redstone"], 1),
  "face-tapis": (tapis, [N + "nema17", N + "galet", N + "galet", N + "coque", M + "leather"], 4),
  "face-foreuse": (foreuse("Face foreuse", "1,9 kg, 150 W. Mine le bloc devant elle comme une pioche en fer, et pose ce qui tombe sur le tapis ou dans le coffre d'à côté.", CLAIR, ORANGE, M + "iron_pickaxe", 2, 150), [N + "nema17", N + "nema17", N + "coque", M + "iron_pickaxe", M + "iron_ingot", M + "iron_ingot"], 1),
  "face-foreuse-diamant": (foreuse("Face foreuse diamant", "2 kg, 300 W. Deux fois plus vite, et l'obsidienne ne l'arrête pas.", "#6fe6dc", CUIVRE, M + "diamond_pickaxe", 4, 300), [N + "nema17", N + "nema17", N + "coque", M + "diamond_pickaxe", M + "iron_ingot", M + "iron_ingot"], 1),
  "face-trieuse": (trieuse, [N + "nema17", N + "xiao_s3", N + "galet", N + "galet", N + "coque", M + "comparator"], 1),
  "face-pince": (pince, [N + "nema17", N + "nema17", N + "xiao_s3", N + "coque", M + "iron_ingot"], 1),
  "face-poseuse": (poseuse, [N + "nema17", N + "galet", N + "galet", N + "coque", M + "dispenser"], 1),
}
for nom, (f, r, n) in PIECES.items():
    d = f(); t = d["mm"]
    for x in d["boites"]: assert all(0 <= x[i] < x[i + 3] <= t[i] for i in range(3)), (nom, x)
    assert len(d["boites"]) <= 256; (U / f"pieces/{nom}.json").write_text(json.dumps({"etiquettes": [], **d}, ensure_ascii=False) + "\n"); assert all(i[len(N):] in CAT["composants"] for i in r if i.startswith(N)), r
    q = U / f"data/{ID}/recipe/{nom}.json"; q.parent.mkdir(parents=True, exist_ok=True); q.write_text(json.dumps({"type": M + "crafting_shapeless", "category": "misc", "ingredients": [{"item": i} for i in r], "result": {"id": N + "piece", "count": n, "components": {N + "piece": f"{ID}:{nom}"}}}, indent=1) + "\n"); print(f"✓ {nom} : {len(d['boites'])} boîtes")
u = json.loads((U / "univers.json").read_text()); neuf = [c for c in ("chaine@1", "face@1", "tapis@1", "foreuse@1", "tri@1", "pince@1", "poseuse@1", "projection@1", "four@1", "comptoir@1") if c not in u["requis"]]; u["requis"] += neuf
if any(i["univers"] == "neant" for i in u.get("inclus", [])): u["creuser"] = {**u.get("creuser", {}), "neant:neant": False}
(U / "univers.json").write_text(json.dumps(u, ensure_ascii=False, indent=1) + "\n")
