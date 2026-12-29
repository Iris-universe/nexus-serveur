#!/usr/bin/env python3
"""L'image du corps de Tic dans Minecraft (mod/…/textures/entity/promeneur.png), faite ici point par point. Les places : client/PromeneurVu.java."""
import random
from pathlib import Path
from PIL import Image
R = random.Random(8); im = Image.new("RGBA", (64, 32), (0, 0, 0, 0))
def zone(x, y, l, h, c, ecart=9, bas=0):
    for j in range(h):
        for i in range(l): d = R.randint(-ecart, ecart) - bas * j // max(1, h - 1); im.putpixel((x + i, y + j), tuple(max(0, min(255, v + d)) for v in c) + (255,))
def boite(u, v, l, h, p, c, **k): zone(u + p, v, 2 * l, p, c, **k); zone(u, v + p, 2 * (l + p), h, c, bas=26, **k)
boite(0, 0, 8, 7, 6, (86, 166, 157)); boite(0, 13, 2, 3, 3, (58, 118, 111)); boite(28, 0, 2, 2, 2, (230, 200, 60)); boite(12, 13, 1, 4, 2, (72, 142, 134))
zone(6 + 1, 6 + 6, 6, 1, (58, 118, 111)); d = Path(__file__).resolve().parent.parent / "mod/src/main/resources/assets/nexus/textures/entity"; d.mkdir(parents=True, exist_ok=True); im.save(d / "promeneur.png", optimize=True)
