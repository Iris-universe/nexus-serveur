#!/usr/bin/env python3
"""Le journal d'une partie du robot (partie-contrats.py) → un tableau : durée, gagné, dépensé et ce qui reste, contrat par contrat.   bilan-partie.py partie.log"""
import re, sys
l, d, avant = [], 0, 0
for t, quoi, reste, n in re.findall(r"^ *([\d.]+) min  (.*?)   \[(\d+) cr, ([+-]\d+)", open(sys.argv[1]).read(), re.M):
    t, n = float(t), int(n); d += -n if n < 0 else 0
    if m := re.match(r"« (\w+) » livré", quoi): l.append((m[1], t - avant, n if n > 0 else 0, d, int(reste))); avant, d = t, 0
print("| Contrat | Minutes | Dépensé | Payé | Il reste |\n|---|---|---|---|---|")
for c, m, g, d, r in l: print(f"| {c} | {m:.1f} | {d} | {g} | {r} |")
print(f"| **en tout** | {sum(x[1] for x in l):.1f} | {sum(x[3] for x in l)} | {sum(x[2] for x in l)} | |")
