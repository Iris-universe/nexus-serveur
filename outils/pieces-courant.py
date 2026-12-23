#!/usr/bin/env python3
"""Les bions du courant : foyer, moteur, panneau solaire, batterie, lampe, interrupteur, relais, pupitre de portail ; écrits dans un univers avec leurs recettes.
  pieces-courant.py DOSSIER_UNIVERS
Cotes, masses et watts de vraies machines du commerce de même puissance (docs/ARCHITECTURE.md, « Les bions du courant ») ; dessin à l'échelle, sans plan derrière : « idée ».
Repère : mm depuis le coin, Y en haut, nord = z 0. Dernier nombre d'une boîte : 1 s'allume."""
import json, math, sys
from pathlib import Path
if len(sys.argv) != 2: raise SystemExit(__doc__)
U = Path(sys.argv[1]); ID = json.loads((U / "univers.json").read_text())["id"]; N, M = "nexus:", "minecraft:"
CAT = json.loads((Path(__file__).resolve().parent.parent / "mod/src/main/resources/catalogue.json").read_text())
NUIT, BORD, GRIS, CLAIR, ORANGE, CUIVRE, CYAN, VERT, ROUGE = "#1e212c", "#3a3f52", "#8f98b4", "#dfe4f0", "#e07a2c", "#d68e4e", "#40d0e2", "#58e88c", "#d84a4a"
def b(x, y, z, l, h, p, c, m=0): return [round(v, 1) for v in (x, y, z, x + l, y + h, z + p)] + [c] + ([m] if m else [])
def rond(cx, cz, y, h, r, c, n=4, m=0):
    """Un disque à plat en n bandes emboîtées."""
    l = []
    for i in range(n): a, d = r * math.cos((i + .5) * math.pi / 2 / n), r * math.sin((i + .5) * math.pi / 2 / n); l.append(b(cx - a, y + i * .02, cz - d, 2 * a, h - i * .04, 2 * d, c, m))
    return l
def clip(vers, x, y, z): return {"vers": vers, "ou": [x, y, z], "taille": 16}
def coque(l, h, p, cotes, c=None):
    """Un boîtier de bion : corps en retrait de 2, arêtes claires, et une cale au ras là où il a un connecteur. c : hauteur des connecteurs de côté, la même (32) d'un bion à l'autre, sinon ils ne se touchent pas."""
    o = [b(2, 2, 2, l - 4, h - 4, p - 4, NUIT)] + [b(x, 0, z, 5, h, 5, BORD) for x in (0, l - 5) for z in (0, p - 5)]
    for y in (0, h - 5): o += [b(5, y, z, l - 10, 5, 5, BORD) for z in (0, p - 5)] + [b(x, y, 5, 5, 5, p - 10, BORD) for x in (0, l - 5)]
    c = c or h / 2; X, Y, Z = l / 2 - 8, c - 8, p / 2 - 8
    pose = {"nord": ((X, Y, 0, 16, 16, 2), (l / 2, c, 0)), "sud": ((X, Y, p - 2, 16, 16, 2), (l / 2, c, p)), "ouest": ((0, Y, Z, 2, 16, 16), (0, c, p / 2)), "est": ((l - 2, Y, Z, 2, 16, 16), (l, c, p / 2)), "bas": ((X, 0, Z, 16, 2, 16), (l / 2, 0, p / 2)), "haut": ((X, h - 2, Z, 16, 2, 16), (l / 2, h, p / 2))}
    return o + [b(*pose[c][0], BORD) for c in cotes], [clip(c, *pose[c][1]) for c in cotes]

def foyer():
    """Un petit poêle de 256 : pieds, corps d'acier, porte vitrée, plaque de chauffe."""
    T = 256; l = [b(x, 0, z, 24, 20, 24, NUIT) for x in (8, T - 32) for z in (12, T - 32)] + [b(8, 20, 14, T - 16, 200, T - 22, NUIT), b(0, 220, 6, T, 12, T - 6, BORD), b(16, 28, 8, T - 32, 10, 6, BORD)]
    l += [b(40, 70, 6, 176, 120, 8, BORD), b(56, 86, 4, 144, 88, 3, "#160d08")] + [b(56 + 36 * i, 86, 2.4, 6, 88, 2, BORD) for i in range(1, 4)]
    l += [b(64 + 22 * i, 88, 3, 16, h, 1, c, 1) for i, (h, c) in enumerate(((34, "#ff9a3d"), (52, "#ffb84d"), (66, "#ffd86a"), (58, "#ffb84d"), (44, "#ff9a3d"), (28, "#ff7a2d")))]
    l += [b(222, 118, 0, 8, 40, 6, CLAIR), b(222, 112, 4, 8, 52, 8, GRIS), b(60, 44, 10, 136, 14, 5, GRIS)] + [b(70 + 20 * i, 48, 9, 12, 6, 2, NUIT) for i in range(6)]
    l += rond(128, 131, 232, 12, 84, GRIS, 5) + rond(128, 131, 244, 12, 70, BORD, 5) + [b(x, 60 + 26 * i, 40, 4, 10, T - 70, BORD) for x in (4, T - 8) for i in range(6)]
    return {"nom": "Foyer", "mm": [T, T, T], "effet": "9 kg. Brûle ce que tu y mets, 64 charbons au plus. Il chauffe les moteurs montés avec lui.", "ossature": True, "machine": {"combustible": 2560000}, "boites": l}
def moteur():
    """Un moteur Stirling à piston libre : la tête chaude en bas, les ailettes, la cuve de l'alternateur."""
    L, H, C = 192, 320, 96; l = rond(C, C, 0, 18, 66, "#6a4a3a", 5) + rond(C, C, 18, 34, 54, "#8a5a40", 4)
    for i in range(6): l += rond(C, C, 54 + 11 * i, 5, 80, GRIS, 4)
    l += rond(C, C, 52, 68, 50, BORD, 3) + rond(C, C, 120, 14, 90, NUIT, 5) + rond(C, C, 134, 130, 78, "#2a4a6e", 6) + rond(C, C, 264, 14, 90, NUIT, 5) + rond(C, C, 278, 22, 60, BORD, 4)
    l += [b(C - 4 + 82 * math.cos(k * math.pi / 4), 114, C - 4 + 82 * math.sin(k * math.pi / 4), 8, 170, 8, GRIS) for k in range(8)] + [b(C - 26, 300, C - 26, 52, 20, 52, NUIT), b(C - 18, 306, C - 27.4, 36, 8, 1.6, VERT, 1), b(C - 30, 180, 12, 60, 40, 8, ORANGE), b(C - 22, 192, 11, 44, 16, 1.4, CLAIR)]
    return {"nom": "Moteur Stirling", "mm": [L, H, L], "effet": "25 kg. 500 W tant qu'un foyer monté avec lui brûle. Deux moteurs, deux fois plus.", "ossature": True, "machine": {"produit": 500}, "boites": l}
def panneau():
    """Un demi-panneau de 100 W : 32 cellules sous verre dans un cadre d'aluminium."""
    T = 512; l = [b(0, 0, 0, T, 32, 12, CLAIR), b(0, 0, T - 12, T, 32, 12, CLAIR), b(0, 0, 12, 12, 32, T - 24, CLAIR), b(T - 12, 0, 12, 12, 32, T - 24, CLAIR), b(12, 22, 12, T - 24, 4, T - 24, "#c4cad8"), b(206, 4, 420, 100, 18, 60, NUIT)]
    p = (T - 24 - 6) / 6
    for i in range(6):
        for j in range(6):
            x, z = 15 + p * i, 15 + p * j; l += [b(x + 1, 26, z + 1, p - 2, 2, p - 2, "#16264a"), b(x + p * .3, 28, z + 1, 1.6, .3, p - 2, "#9aa6c4"), b(x + p * .7, 28, z + 1, 1.6, .3, p - 2, "#9aa6c4")]
    return {"nom": "Panneau solaire", "mm": [T, 32, T], "effet": "3 kg. 50 W en plein jour, à plat sous le ciel. La moindre ombre l'arrête.", "ossature": True, "machine": {"produit": 50, "soleil": True}, "boites": l}
def batterie():
    L = 96; l, c = coque(L, 64, 64, ("nord", "sud", "est", "ouest", "haut", "bas")); l += [b(10, 14, z, L - 20, 36, .8, "#12141c") for z in (1.2, 62)]
    l = [q for q in l if q[:6] != [40, 24, 0, 56, 40, 2]] + [b(40, 24, 0, 16, 16, 2, BORD)] + [b(14 + 6 * i, 18, .6, 4, 28, .6, VERT, 1) for i in range(4)] + [b(62 + 6 * i, 18, .6, 4, 28, .6, VERT, 1) for i in range(4)] + [b(L - 14, 52, .4, 8, 4, 1.6, ROUGE), b(6, 52, .4, 8, 4, 1.6, GRIS)]
    return {"nom": "Bion batterie", "mm": [L, 64, 64], "effet": "550 g, neuf accus 18650 : 113 Wh. Donne 324 W, se recharge à 113 W. Repris en main, il garde sa charge.", "connecteurs": c, "machine": {"reserve": {"joules": 408000, "sort": 324, "entre": 113}}, "boites": l}
def lampe():
    """Une LED de 10 W sur son radiateur : la lumière sort par le haut."""
    l, c = coque(64, 48, 64, ("nord", "sud", "est", "ouest", "bas"), 32); l += [b(6 + 7 * i, 48, 4, 2.4, 5, 56, GRIS) for i in range(8)] + rond(32, 32, 48, 10, 25, CLAIR, 4) + rond(32, 32, 58, 6, 21, "#fff2cc", 4, 1)
    return {"nom": "Bion lampe", "mm": [64, 64, 64], "effet": "140 g. 10 W, autant qu'une ampoule de salon. Elle éclaire tant qu'elle a du courant.", "connecteurs": c, "machine": {"watts": 10, "lampe": 15}, "boites": l}
def interrupteur():
    l, c = coque(64, 64, 64, ("sud", "est", "ouest", "haut", "bas")); l += [b(16, 12, .6, 32, 40, 1.6, "#2a2e3c"), b(22, 18, 0, 20, 28, 1.2, CLAIR), b(25, 34, 0, 14, 8, .6, ORANGE), b(50, 46, .4, 6, 6, 1.6, VERT, 1)]
    l[-3][2] = 0; return {"nom": "Bion interrupteur", "mm": 64, "effet": "80 g. Clic droit : coupe la machine où il est monté, et le câble qui la traverse. Suit la redstone.", "connecteurs": c, "machine": {"interrupteur": True}, "boites": l}
def relais():
    l, c = coque(64, 64, 64, ("sud", "est", "ouest", "haut", "bas")); l += [b(12, 16, .4, 40, 32, 1.8, "#2a4a8a"), b(18, 22, .1, 12, 20, 1, "#9ab0e0"), b(36, 34, 0, 10, 8, 1, ROUGE, 1), b(36, 22, .1, 10, 6, 1, CUIVRE)]
    return {"nom": "Bion relais", "mm": 64, "effet": "90 g, 1 W. Sous tension, il donne un signal de redstone tout autour.", "connecteurs": c, "machine": {"watts": 1, "redstone": True}, "boites": l}
def pupitre():
    """Dix supercondensateurs de 60 × 138 debout dans un bac, sous un écran penché."""
    L, H, P = 320, 256, 192; l = [b(0, 0, 0, L, 14, P, NUIT), b(4, 14, 40, L - 8, 6, P - 44, BORD)]
    for i in range(5):
        for j in range(2): l += rond(34 + 63 * i, 74 + 64 * j, 20, 132, 29, "#2a6ea0" if (i + j) % 2 else "#2f7ab0", 3) + rond(34 + 63 * i, 74 + 64 * j, 152, 6, 24, GRIS, 2)
    l += [b(4 + 63 * i, 158, 70, 60, 4, 8, CUIVRE) for i in range(5)] + [b(x, 14, z, 10, 154, 10, BORD) for x in (0, L - 10) for z in (34, P - 10)] + [b(0, 168, 28, L, 8, P - 28, NUIT)]
    for i in range(8): l.append(b(8, 176 + 9 * i, 40 + 16 * i, L - 16, 9, P - 44 - 16 * i, BORD)); l.append(b(24, 185 + 9 * i, 41 + 16 * i, L - 48, 1.2, 14, "#7a5ce0" if i % 2 else "#8f6cf0", 1))
    return {"nom": "Pupitre de portail", "mm": [L, H, P], "effet": "7 kg. À 8 blocs de l'anneau au plus. Ses supercondensateurs gardent de quoi l'ouvrir.", "ossature": True, "puce": "fil", "machine": {"portail": True}, "boites": l}
PIECES = {
  "foyer": (foyer, [M + "furnace", M + "iron_ingot", M + "iron_ingot", M + "iron_bars"], None), "moteur-stirling": (moteur, [M + "iron_ingot"] * 2 + [M + "copper_ingot"] * 3 + [M + "redstone"] * 2 + [N + "aimant"], ("generateur", 1)),
  "panneau-solaire": (panneau, [M + "glass"] * 2 + [M + "lapis_lazuli", M + "quartz", M + "copper_ingot", M + "iron_ingot"], ("panneau", 2)), "batterie": (batterie, [N + "batterie"] * 3 + [N + "coque", N + "pogo", M + "copper_ingot"], ("bloc_batterie", 1)),
  "lampe": (lampe, [N + "led", N + "coque", N + "pogo", M + "copper_ingot"], ("lampe", 1)), "interrupteur": (interrupteur, [M + "lever", N + "coque", N + "pogo"], ("interrupteur", 1)),
  "relais": (relais, [M + "redstone", M + "copper_ingot", N + "coque", N + "pogo"], ("prise", 1)), "pupitre": (pupitre, [N + "ecran", N + "pico", M + "ender_pearl", M + "ender_pearl"] + [M + "copper_ingot"] * 2 + [M + "iron_ingot"], ("pupitre", 1))}
def recette(nom, ing, n): q = U / f"data/{ID}/recipe/{nom}.json"; q.parent.mkdir(parents=True, exist_ok=True); q.write_text(json.dumps({"type": M + "crafting_shapeless", "category": "misc", "ingredients": [{"item": i} for i in ing], "result": {"id": N + "piece", "count": n, "components": {N + "piece": f"{ID}:{nom.removeprefix('ancien-')}"}}}, indent=1) + "\n")
for nom, (f, r, vieux) in PIECES.items():
    d = f(); t = d["mm"] if isinstance(d["mm"], list) else [d["mm"]] * 3
    for x in d["boites"]: assert all(-.05 <= x[i] < x[i + 3] <= t[i] + .05 for i in range(3)), (nom, x)
    for x in d["boites"]:
        for i in range(3): x[i], x[i + 3] = max(0, x[i]), min(t[i], x[i + 3])
    assert len(d["boites"]) <= 256 and len(d["effet"]) <= 160, (nom, len(d["boites"]), len(d["effet"])); assert all(i[len(N):] in CAT["composants"] for i in r if i.startswith(N)), r
    (U / f"pieces/{nom}.json").write_text(json.dumps({"etiquettes": [], "etat": "idee", **d}, ensure_ascii=False) + "\n"); recette(nom, r, 1)
    # un ancien bloc, seul sur la table, devient son bion
    if vieux: recette("ancien-" + nom, [N + vieux[0]], vieux[1])
    print(f"✓ {nom} : {len(d['boites'])} boîtes")
u = json.loads((U / "univers.json").read_text())
if "courant@1" not in u["requis"]: u["requis"].append("courant@1"); (U / "univers.json").write_text(json.dumps(u, ensure_ascii=False, indent=1) + "\n")
