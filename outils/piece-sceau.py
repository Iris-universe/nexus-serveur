#!/usr/bin/env python3
"""Le bion sceau, livré par le mod (nexus:sceau) : il existe dans tous les univers, même sans fichiers. Écrit mod/src/main/resources/pieces/sceau.json. Repère : mm, Y en haut, devant = z 0."""
import json, math
from pathlib import Path
NUIT, BORD, OR, PALE, VIOLET, CLAIR = "#1e212c", "#3a3f52", "#c9a25a", "#e8cf94", "#8f6cf0", "#d9c8ff"
def b(x0, y0, z0, x1, y1, z1, c, m=0): return [round(v, 2) for v in (x0, y0, z0, x1, y1, z1)] + [c] + ([m] if m else [])
def disque(z0, z1, r, c, n=6, m=0):
    """Un disque debout, face au nord : n bandes emboîtées."""
    for i in range(n): a, h = r * math.cos((i + .5) * math.pi / 2 / n), r * math.sin((i + .5) * math.pi / 2 / n); yield b(32 - a, 32 - h, z0 + i * .02, 32 + a, 32 + h, z1, c, m)
l = [b(2, 2, 10, 62, 62, 62, NUIT)] + [b(x, 0, z, x + 5, 64, z + 5, BORD) for x in (0, 59) for z in (8, 59)]
for y in (0, 59): l += [b(5, y, z, 59, y + 5, z + 5, BORD) for z in (8, 59)] + [b(x, y, 13, x + 5, y + 5, 59, BORD) for x in (0, 59)]
l += [b(0, 24, 24, 2, 40, 40, BORD), b(62, 24, 24, 64, 40, 40, BORD), b(24, 0, 24, 40, 2, 40, BORD), b(24, 62, 24, 40, 64, 40, BORD), b(24, 24, 62, 40, 40, 64, BORD)]
# la cire : un anneau d'or, une porte barrée qui luit
l += [*disque(6, 10, 27, OR), *disque(5, 6.2, 23, NUIT), *disque(4, 5.2, 19, VIOLET, 5, 1), *disque(3, 4.2, 14, NUIT, 5)]
l += [b(25, 20, 2, 39, 23, 3.2, CLAIR, 1), b(25, 41, 2, 39, 44, 3.2, CLAIR, 1), b(25, 23, 2, 28, 41, 3.2, CLAIR, 1), b(36, 23, 2, 39, 41, 3.2, CLAIR, 1), b(8, 29.5, 0, 56, 34.5, 2, PALE)]
l += [b(x, y, 5, x + 4, y + 4, 8, PALE) for x in (3, 57) for y in (3, 57)]
f = lambda vers, x, y, z: {"vers": vers, "ou": [x, y, z], "taille": 16}
o = {"etiquettes": [], "etat": "idee", "nom": "Bion sceau", "mm": 64, "effet": "15 W. Touché près d'une porte, il prend le nom de l'univers où elle mène : engagé et sous tension, plus aucune porte entre lui et ici.", "machine": {"secteur": True, "watts": 15, "sceau": True},
     "connecteurs": [f("est", 64, 32, 32), f("ouest", 0, 32, 32), f("sud", 32, 32, 64), f("bas", 32, 0, 32), f("haut", 32, 64, 32)], "boites": l}
assert len(o["effet"]) <= 160 and all(0 <= x[i] < x[i + 3] <= 64 for x in l for i in range(3))
q = Path(__file__).resolve().parent.parent / "mod/src/main/resources/pieces/sceau.json"; q.write_text(json.dumps(o, ensure_ascii=False) + "\n"); print("✓ sceau :", len(l), "boîtes")
