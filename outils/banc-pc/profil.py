#!/usr/bin/env python3
"""profil.py FICHIER.json [SECONDES [LIGNES [AVANT-LA-FIN]]] : ce que fait le fil de rendu, d'après « jfr print --json --stack-depth 100 --events jdk.ExecutionSample,jdk.NativeMethodSample ». Les dernières SECONDES seulement."""
import collections, datetime, json, re, sys
ev = json.load(open(sys.argv[1]))["recording"]["events"]; dur = float(sys.argv[2]) if len(sys.argv) > 2 else 28
saut = float(sys.argv[4]) if len(sys.argv) > 4 else 0; sec = lambda t: datetime.datetime.fromisoformat(re.sub(r"\.(\d{6})\d*Z$", r".\1+00:00", t)).timestamp(); fin = max(sec(e["values"]["startTime"]) for e in ev); incl, feu, fils, n = collections.Counter(), collections.Counter(), collections.Counter(), 0
for e in ev:
    v = e["values"]; t = v.get("sampledThread") or {}; nom = t.get("javaName") or t.get("osName")
    if not saut <= fin - sec(v["startTime"]) <= saut + dur: continue
    fils[nom] += 1
    if nom not in ("Render thread", "main"): continue
    n += 1; fr = [f["method"]["type"]["name"].replace("/", ".") + "." + f["method"]["name"] for f in v["stackTrace"]["frames"]]; incl.update(set(fr)); feu[fr[0]] += 1
print("fils :", fils.most_common(6), "\nrendu :", n); [print(f"{100 * c / n:4.0f} % {k}") for k, c in incl.most_common(int(sys.argv[3]) if len(sys.argv) > 3 else 70)]; print("-- au bout"); [print(f"{100 * c / n:4.0f} % {k}") for k, c in feu.most_common(22)]
