#!/usr/bin/env python3
"""Le dock d'un portable : un seul câble USB-C vers lui, et tout le reste derrière. Avec son ensemble, « Poste de travail ».
  pieces-dock.py DOSSIER_UNIVERS        (après pieces-ordi.py et pieces-courant.py)"""
import sys
from pathlib import Path
if len(sys.argv) != 2: raise SystemExit(__doc__)
sys.path.insert(0, str(Path(__file__).resolve().parent)); from formes import *
U = Path(sys.argv[1]); L, H, P = 192, 48, 64
def dock():
    """Une barre basse : cinq prises derrière, un connecteur de chaque côté pour le courant."""
    o = [b(0, 0, 0, L, H - 1, P, "#2b2f3a"), b(4, H - 1, 4, L - 8, .5, P - 8, "#171a22"), b(12, H - 1, 10, 60, 1, 3, CYAN, 1)]
    o += [b(x - 6, 21, P - .8, 12, 6, .8, CLAIR) for x in (32, 64, 96, 128, 160)]
    return {"nom": "Dock USB-C", "etat": "idee", "mm": [L, H, P], "effet": "Un câble vers le portable : il se charge, et trouve son écran, son clavier et sa souris. Clipse-lui un bion secteur ou une batterie.", "etiquettes": ["ordinateur"], "prix": 110,
        "ordi": {"role": "dock", "watts": 45}, "machine": {"watts": 1, "lampe": 1}, "connecteurs": [{"vers": "est", "ou": [L, 32, 32], "taille": 28}, {"vers": "ouest", "ou": [0, 32, 32], "taille": 28}], "accroches": [{"type": "usb-c", "ou": [x, 24, P], "vers": "sud"} for x in (32, 64, 96, 128, 160)], "boites": o}
ecrire(U, {"dock-usb-c": (dock, [N + "xiao_c3", N + "coque", N + "pogo", N + "pogo", M + "copper_ingot", M + "iron_ingot"])})

# l'ensemble : l'écran, le clavier et la souris devant toi ; le portable à côté, un seul câble dans sa prise
import json; ID = json.loads((U / "univers.json").read_text())["id"]
def lire(n): return json.loads((U / f"pieces/{n}.json").read_text())
C = lire("cable-usb-c"); PR = C["prises"][0]["ou"]; TC = C["mm"]
def cable(nom, c, n, paire):
    """Le câble dans la n-ième prise USB-C de cette pièce, posée en `c` (cases), comme Montage.monter (une pièce est centrée dans ses cases) : une prise au sud, ou à l'ouest."""
    a = [x for x in lire(nom)["accroches"] if x["type"] == "usb-c"][n]; m = lire(nom)["mm"]; q = [16 * c[k] + -m[k] % 16 / 2 + a["ou"][k] for k in range(3)]; v = [PR[k] - TC[k] / 2 for k in range(3)]; t = TC
    if a["vers"] == "ouest": v, t, rot = [-v[2], v[1], v[0]], [TC[2], TC[1], TC[0]], 20
    else: assert a["vers"] == "sud"; rot = 8
    return {"id": f"{ID}:cable-usb-c", "mm": [int(q[k] - v[k] - t[k] / 2 + .5) for k in range(3)], "rot": rot, "r": f'{{paire:"*{paire}"}}'}
def p(id, c, r=None, rot=8): return {"id": f"{ID}:{id}", "c": c, "rot": rot, **({"r": r} if r else {})}
def dessous(id, type, n, c):
    """Une pièce sous le portable, sur son accroche (qui regarde en bas) ; un disque, qui se branche par l'ouest, est couché d'un quart de tour. Rend {mm, rot}."""
    a = [x for x in lire("portable-ouvert")["accroches"] if x["type"] == type][n]; d = lire(id); o = next(x for x in d["prises"] if x["type"] == type); t = d["mm"]; v, rot = [o["ou"][k] - t[k] / 2 for k in range(3)], 8
    if o["vers"] == "ouest": v, t, rot = [v[1], -v[0], v[2]], [t[1], t[0], t[2]], 11
    else: assert o["vers"] == "haut"
    return {"mm": [int(16 * c[k] + a["ou"][k] - v[k] - t[k] / 2 + .5) for k in range(3)], "rot": rot}
E_, K, S, D, O = [15, 0, 40], [18, 0, 19], [11, 0, 20], [4, 0, 40], [4, 0, 16]
monte = [{"id": f"{ID}:{i}", **dessous(i, t, n, O), **({"r": r} if r else {})} for i, t, n, r in (("memoire-portable-32", "ordi-sodimm", 0, None), ("memoire-portable-32", "ordi-sodimm", 1, None), ("ssd-64", "ordi-baie-mince", 0, None), ("batterie-portable", "ordi-accu", 0, "{J:60000}"))]
e = {"rang": 2, "nom": "Poste de travail", "effet": "Un portable et son dock : un seul câble, et il se charge avec un grand écran, un vrai clavier, une souris. Clic sur le portable : il démarre.", "mots": "dock, portable, bureau, poste de travail, écran, clavier, souris, usb-c, ordinateur, télétravail",
 "blocs": [{"o": [0, 0, 0], "pieces": [p("ecran-24", E_), p("clavier-ordi", K), p("souris-ordi", S), cable("ecran-24", E_, 0, 2), cable("clavier-ordi", K, 0, 3), cable("souris-ordi", S, 0, 4)]},
  {"o": [1, 0, 0], "pieces": [p("portable-ouvert", O), *monte, p("dock-usb-c", D), p("batterie", [16, 0, 40], "{J:408000}"), p("secteur", [22, 0, 40]), cable("dock-usb-c", D, 0, 1), cable("portable-ouvert", O, 0, 1), *(cable("dock-usb-c", D, k, k + 1) for k in (1, 2, 3))]}]}
(U / "ensembles").mkdir(exist_ok=True); (U / "ensembles/poste-de-travail.json").write_text(json.dumps(e, ensure_ascii=False, separators=(",", ":")).replace('{"o":', '\n {"o":') + "\n"); print("✓ ensemble poste-de-travail")
