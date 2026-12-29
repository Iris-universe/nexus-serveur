#!/usr/bin/env python3
"""Les trois bruits d'une faille (docs/FAILLES.md), calculés : elle fend l'air, elle cède, elle se referme. Rien d'enregistré. → mod/src/main/resources/assets/nexus/sounds/faille/*.ogg"""
import json, math, random, subprocess, struct, sys
from pathlib import Path
R = 44100; A = Path(__file__).resolve().parent.parent / "mod/src/main/resources/assets/nexus"; random.seed(7)
def vide(s): return [0.0] * int(s * R)
def grain(o, t, f, d, a):
    """Un éclat : un partiel qui sonne et s'éteint."""
    p = random.random() * 6.28
    for i in range(int(d * 5 * R)):
        k = int(t * R) + i
        if k >= len(o): break
        o[k] += a * math.sin(6.28318 * f * i / R + p) * math.exp(-i / R / d) * min(1, i / 20)
def souffle(o, t, d, a, grave, forme):
    """Du bruit étouffé à `grave` hertz (une fonction du temps), sous une enveloppe."""
    x = y = 0.0
    for i in range(int(d * R)):
        k = int(t * R) + i
        if k >= len(o): break
        u = i / (d * R); c = 1 - math.exp(-6.283 * grave(u) / R); x += c * (random.uniform(-1, 1) - x); y += c * (x - y); o[k] += a * y * forme(u)
def basse(o, t, d, a, f0, f1):
    p = 0.0
    for i in range(int(d * R)):
        k = int(t * R) + i
        if k >= len(o): break
        u = i / (d * R); p += 6.28318 * (f1 + (f0 - f1) * math.exp(-u * 6)) / R; o[k] += a * math.sin(p) * math.exp(-u * 4) * min(1, i / 60)
def craque(o, t, a): grain(o, t, random.uniform(1800, 5200), .004, a); grain(o, t, random.uniform(300, 900), .007, a * .8)
def fend():
    o = vide(.75); t = .0
    while t < .56: craque(o, t, .25 + .5 * random.random() * (t / .56 + .3)); t += random.expovariate(1) * (.05 - .035 * t / .56) + .004
    souffle(o, 0, .62, 2.2, lambda u: 700 + 3500 * u * u, lambda u: u * u * (1 - u) * 4); return o
def ouvre():
    o = vide(1.9); basse(o, 0, 1.5, .85, 95, 34); craque(o, 0, 1); souffle(o, 0, 1.7, 5, lambda u: 2600 * math.exp(-u * 3) + 180, lambda u: min(1, u * 25) * (1 - u) ** 2)
    for _ in range(70): grain(o, abs(random.gauss(0, .10)), random.uniform(1900, 8200), random.uniform(.015, .09), .05 + .09 * random.random())
    for _ in range(26): grain(o, .35 + random.random() * .75, random.uniform(2600, 9000), random.uniform(.02, .06), .035 * random.random() + .01)   # les éclats qui retombent
    return o
def ferme():
    o = vide(1.15); souffle(o, 0, .43, 5, lambda u: 250 + 2600 * u * u, lambda u: u * u); basse(o, .4, .6, .7, 80, 40); [craque(o, .4 + .012 * i, .8 - .2 * i) for i in range(3)]; t = .47
    while t < .95: craque(o, t, .12 * (1 - (t - .47) / .5)); t += .02 + .05 * random.random()
    return o
s = json.loads((A / "sounds.json").read_text()); (A / "sounds/faille").mkdir(parents=True, exist_ok=True)
for n, f in (("fend", fend), ("ouvre", ouvre), ("ferme", ferme)):
    o = f(); m = max(map(abs, o)); fin = int(.03 * R); o = [math.tanh(1.3 * x / m) * .82 * min(1, (len(o) - i) / fin) for i, x in enumerate(o)]
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-f", "s16le", "-ar", str(R), "-ac", "1", "-i", "-", "-map_metadata", "-1", "-c:a", "libvorbis", "-q:a", "4", str(A / f"sounds/faille/{n}.ogg")], input=struct.pack(f"<{len(o)}h", *(int(x * 32767) for x in o)), check=True); s[f"faille.{n}"] = {"sounds": [f"nexus:faille/{n}"]}
(A / "sounds.json").write_text(json.dumps(s, indent=0, ensure_ascii=False) + "\n"); print("fend, ouvre, ferme")
