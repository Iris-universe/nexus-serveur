#!/usr/bin/env python3
"""essais-retour.py VUES.jsonl : Minecraft vu depuis l'univers, mesuré dans l'image du programme (faux jeu, NEXUS_ESSAI=2). Code 1 si un point rate.
Trois poteaux du monde du jeu : où ils devraient tomber dans l'ouverture, où ils sont. Et l'univers vu du dehors, des deux faces."""
import json, math, statistics, sys
V = [json.loads(l) for l in open(sys.argv[1]) if l.strip().endswith("}")]; F = 360 / math.tan(math.radians(35)); rate = 0
PORTE = (0.5, 64, 4, 0); P = [("rouge", (.3, 64, -1), (.6, 66, -.7)), ("bleu", (-.7, 64, 1.5), (-.4, 65.2, 1.8)), ("jaune", (.8, 64, 7), (1.1, 66, 7.3))]
def vers(p, q): s, c = math.sin(math.radians(p[3])), math.cos(math.radians(p[3])); return (-q[0] * c - q[2] * s, q[1], -q[0] * s + q[2] * c)
def ici(p, v): return vers(p, [v[i] - p[i] for i in range(3)])
def la(p, q): d = vers(p, q); return [p[i] + d[i] for i in range(3)]
def ecran(o, lacet, tangage, p):
    a, b = math.radians(lacet), math.radians(tangage); s, c, t, u = math.sin(a), math.cos(a), math.sin(b), math.cos(b); d = [p[i] - o[i] for i in range(3)]
    f = -s * u * d[0] - t * d[1] + c * u * d[2]; return None if f < .05 else (640 + F * (-c * d[0] - s * d[2]) / f, 360 - F * (-s * t * d[0] + u * d[1] + c * t * d[2]) / f)
def milieu(l):
    l = sorted(set(l)); m = []
    for s in (l, l[::-1]):
        h = []
        for p in s:
            while len(h) > 1 and (h[-1][0] - h[-2][0]) * (p[1] - h[-2][1]) - (h[-1][1] - h[-2][1]) * (p[0] - h[-2][0]) <= 0: h.pop()
            h.append(p)
        m += h[:-1]
    A = X = Y = 0
    for (a, b), (c, d) in zip(m, m[1:] + m[:1]): k = a * d - c * b; A += k; X += (a + c) * k; Y += (b + d) * k
    return X / 3 / A, Y / 3 / A, abs(A) / 2
def ok(q, v, d=""): global rate; print("✓" if v else "✗", q, d); rate += not v
dehors = [v for v in V if not v["dedans"] and not v["retour"] and v["vu"]]
for c, n in ((1, "devant"), (-1, "derrière")):
    l = [v["vu"]["plein"] for v in dehors if v["cote"] == c]; ok(f"l'univers se voit de {n}", l and max(l) > 9000, f"({len(l)} images, jusqu'à {max(l or [0]) / 9216:.0f} % de l'écran)")
passages, avant = [], False; # les visites, une par face
for v in V:
    if v["dedans"] and not avant: passages.append([])
    avant = v["dedans"]
    if avant: passages[-1].append(v)
ok("deux visites, une par face", len(passages) == 2, len(passages))
for n, l in zip(("entré par devant", "entré par derrière"), passages):
    t0 = l[0]["h"]; e = {"arrêté": [], "en marchant": [], "caméra rapprochée (un bloc la gênait)": []}; vu = attendus = 0
    for i, v in enumerate(l):
        if not v["vu"]: continue
        a = v["arrivee"]; o = v["oeil"]; w = l[max(0, i - 12)]; bouge = math.dist(o, w["oeil"]) > .02 or abs(v["lacet"] - w["lacet"]) > .1
        for (nom, b, c), m in zip(P, v["vu"]["poteaux"]):
            coins = [ici(PORTE, (x, y, z)) for x in (b[0], c[0]) for y in (b[1], c[1]) for z in (b[2], c[2])]; oe = ici(a, o); bon = True
            for q in coins: # tout entier derrière l'ouverture, vu de l'œil
                k = oe[2] / (oe[2] - q[2]) if (q[2] < 0) != (oe[2] < 0) else -1; bon &= k > 0 and abs(oe[0] + (q[0] - oe[0]) * k) < .98 and .0 <= oe[1] + (q[1] - oe[1]) * k < 2.98
            s = bon and [ecran(o, v["lacet"], v["tangage"], la(a, q)) for q in coins]
            if not s or not all(s) or not all(8 < x < 1272 and 8 < y < 712 for x, y in s): continue
            x, y, aire = milieu(s)
            if aire < 60 or v["h"] - t0 < 400: continue
            attendus += 1
            if m and m[0] > aire * .6: vu += 1; loin = v["jeu"] and math.dist(v["jeu"][0], la(PORTE, oe)) > 1; e["caméra rapprochée (un bloc la gênait)" if loin else "en marchant" if bouge else "arrêté"].append(math.hypot(m[1] - x, m[2] - y))
    ok(f"{n} : Minecraft se voit par la porte depuis l'univers", attendus > 20 and vu > .9 * attendus, f"({vu} poteaux trouvés sur {attendus} attendus)")
    for k, m in e.items():
        if m: m.sort(); print(f"    {k} : écart {statistics.median(m):.1f} px, pire vingtième {m[len(m) * 95 // 100]:.1f} px ({len(m)} mesures)")
    if e["arrêté"]: ok(f"{n} : au bon endroit une fois arrêté", statistics.median(e["arrêté"]) < 4)
ok("au retour, l'image du jeu tient l'écran jusqu'à ce qu'il reprenne", sum(v["retour"] for v in V) > 4, f"({sum(v['retour'] for v in V)} images)")
sys.exit(bool(rate))
