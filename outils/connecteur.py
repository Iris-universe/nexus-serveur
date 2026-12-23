#!/usr/bin/env python3
"""Les images du connecteur de bion, dessinées depuis ses vraies cotes (connecteur-bion : connecteur.scad pour la couronne, pcb/cotes_v4 pour le disque et les clés).
Les mêmes cotes que Connecteur.relief dans le mod. Écrit mailles/connecteur_64.png, connecteur_16.png et connecteur_on.png ; ressources.py les met dans le jeu."""
from pathlib import Path
import numpy as np
from PIL import Image
S = Path(__file__).resolve().parent.parent / "mailles"
CORPS, CREUX, DENT, VERT, OR, ACIER, VIF = (np.array(c, float) for c in ((92, 100, 126), (58, 64, 84), (150, 160, 188), (26, 74, 52), (214, 172, 84), (186, 192, 206), (255, 226, 150)))
ANNEAUX = ((2.15, 3.25, 22.5), (3.45, 4.55, 112.5), (4.75, 5.85, 202.5))
def relief(t, u, v):
    r = np.hypot(u, v); x, y = np.abs(u), np.abs(v); x, y = np.where(u * v < 0, y, x), np.where(u * v < 0, x, y); h = np.zeros_like(r)
    if t == 64:
        a = np.abs((np.degrees(np.arctan2(v, u)) + 360) % 90 - 22.5); a = np.minimum(a, 90 - a); d = np.where(a >= 26.9, -2.2, np.minimum(2, (21.9 - a) / 5 * 2)); h = np.where((r >= 21) & (r <= 30), d, h)
    h = np.where((x < 7.5) & (y < 7.5) & (x >= 1.85) & (y > 2) & (y >= x - .07), -1.2, h)
    if t == 16: h = np.where((r > 6.7) & (y >= 2.1) & (x >= y + .07) & (x < 7.35), 1, h)
    return np.where(r < 6.55, -1.2, h), r
def disque(u, v, vif):
    r = np.hypot(u, v); c = np.broadcast_to(VERT * (1.6 if vif else 1), (*r.shape, 3)).copy()
    for a, b, t in ANNEAUX:
        c[(r > a) & (r < b)] = VIF if vif else OR; m = (a + b) / 2; p = np.hypot(u - m * np.cos(np.radians(t)), v - m * np.sin(np.radians(t))); c[p < .75] = OR * .55; c[p < .42] = 255 if vif else ACIER
    return c
def grille(demi, n, k=4): p = ((np.arange(n * k) + .5) / (n * k) * 2 - 1) * demi; u, v = np.meshgrid(p, -p); return u, v
def reduire(c, a, n, k=4):
    a = a.reshape(n, k, n, k).mean((1, 3)); p = c.reshape(n, k, n, k, 3).mean((1, 3)); return Image.fromarray(np.uint8(np.dstack([np.clip(p, 0, 255), np.where(a > .5, 255, 0)])), "RGBA")
def motif(t, demi, n):
    u, v = grille(demi, n); h, r = relief(t, u, v); c = np.where(h[..., None] > .1, DENT, np.where(h[..., None] < -.1, CREUX, CORPS)); g = np.clip((h + 2.2) / 4.2, 0, 1); c = c * (.78 + .22 * g)[..., None]
    k = max(1, int(.35 / (2 * demi / h.shape[0]))); bord = sum(np.abs(np.roll(h, s, x) - h) > .5 for x in (0, 1) for s in (k, -k)) > 0; c[bord] *= .62
    if t == 64:
        for i in range(8): x = np.radians(22.5 + 45 * i); c[np.hypot(u - 25.5 * np.cos(x), v - 25.5 * np.sin(x)) < 3] = ACIER * (1 if i % 2 == 0 else .72)
    d = r < 6.45; c[d] = disque(u, v, False)[d]; dehors = r > 30.3 if t == 64 else np.maximum(np.abs(u), np.abs(v)) > 7.7; return reduire(c, np.where(dehors, 0, 1.), n)
if __name__ == "__main__":
    motif(64, 32, 256).save(S / "connecteur_64.png", optimize=True); motif(16, 8, 64).save(S / "connecteur_16.png", optimize=True)
    u, v = grille(8, 64); reduire(disque(u, v, True), np.where(np.hypot(u, v) < 6.4, 1., 0), 64).save(S / "connecteur_on.png", optimize=True); print("connecteur_64, connecteur_16, connecteur_on")
