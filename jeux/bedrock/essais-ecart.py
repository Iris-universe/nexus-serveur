#!/usr/bin/env python3
"""essais-ecart.py VRAI.jsonl VUES.jsonl : de combien l'image du programme à côté tombe à côté de la porte (pixels, écran de 720 de haut).
Pour chaque image du faux jeu, l'image du programme montrée en même temps, si l'une des deux a 0 à 3 images de retard sur l'autre (60 par seconde)."""
import bisect, json, math, sys
vrai, vues = ([json.loads(l) for l in open(f) if l.strip().endswith("}")] for f in sys.argv[1:3])
vues = [v for v in vues if not v["dedans"]]; hs = [v["h"] for v in vues]
F = 360 / math.tan(math.radians(35)); PORTE = [(-.5, 64, 4), (1.5, 64, 4), (-.5, 67, 4), (1.5, 67, 4)]
def ecran(o, lacet, tangage, p):
    a, b = math.radians(lacet), math.radians(tangage); s, c, t, u = math.sin(a), math.cos(a), math.sin(b), math.cos(b); d = [p[i] - o[i] for i in range(3)]
    f = -s * u * d[0] - t * d[1] + c * u * d[2]; r = -c * d[0] - s * d[2]; h = -s * t * d[0] + u * d[1] + c * t * d[2]
    return (F * r / f, F * h / f) if f > .3 else None
print("décalage   " + "".join(f"{p:>22}" for p in ("bouge", "marche", "immobile", "passe")) + "   (px : médiane, pire vingtième)")
for lag in (0, 8, 16.7, 33.3, 50):
    l = f"{lag:>5} ms   "
    for ph in ("bouge", "marche", "immobile", "passe"):
        e = []
        for v in vrai:
            if v["phase"] != ph: continue
            i = bisect.bisect_right(hs, v["h"] - lag) - 1
            if i < 0 or v["h"] - hs[i] > lag + 40: continue
            q = [(ecran(v["oeil"], v["lacet"], v["tangage"], p), ecran(vues[i]["oeil"], vues[i]["lacet"], vues[i]["tangage"], p)) for p in PORTE]
            q = [math.dist(a, b) for a, b in q if a and b]
            if q: e.append(max(q))
        e.sort(); l += f"{e[len(e)//2]:>14.1f}{e[len(e)*95//100]:>8.1f}" if e else f"{'-':>22}"
    print(l)
