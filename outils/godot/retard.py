#!/usr/bin/env python3
"""Le retard d'un visiteur : retard.py JOURNAL SUIVI COLONNE_J COLONNE_S. Décale l'un sur l'autre et garde le décalage où les deux courbes se superposent."""
import sys, bisect
def lire(f, c): l = [x.split() for x in open(f)]; l = [x for x in l if len(x) > c]; return [float(x[0]) for x in l], [float(x[c]) for x in l]
tj, xj = lire(sys.argv[1], int(sys.argv[3])); ts, xs = lire(sys.argv[2], int(sys.argv[4]))
def vrai(t):
    i = bisect.bisect(tj, t)
    if i <= 0 or i >= len(tj): return None
    k = (t - tj[i - 1]) / max(1e-9, tj[i] - tj[i - 1]); return xj[i - 1] + (xj[i] - xj[i - 1]) * k
def ecart(d): l = [(x - v) ** 2 for t, x in zip(ts, xs) if (v := vrai(t - d)) is not None]; return (sum(l) / len(l)) ** .5 if len(l) > 50 else 1e9
e, d = min((ecart(d / 1000), d) for d in range(-300, 700, 2)); sauts = sorted(abs(b - a) / max(1e-3, u - t) for t, u, a, b in zip(ts, ts[1:], xs, xs[1:])); print(f"retard {d} ms, écart moyen {e*100:.1f} cm, {len(ts)} vues, vitesse vue max {sauts[-1]:.1f} m/s")
