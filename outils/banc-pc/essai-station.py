#!/usr/bin/env python3
"""La Station spatiale (docs/ESPACE-TEMPS.md) dans le vrai Minecraft, sur Hibou : mêmes ordres que essai-espace-temps.py, avec les portes « station-dehors » et « station ».
  essai-station.py portes PORTE PORTE   deux portes posées"""
import runpy, sys
from pathlib import Path
m = runpy.run_path(str(Path(__file__).with_name("essai-espace-temps.py")), run_name="station")
g = m["serveur"].__globals__; vraies = g["portes"]; g["portes"] = lambda a="station-dehors", b="station": vraies(a, b)
sys.argv[0] = "essai-espace-temps.py"
q, *r = sys.argv[1:] or ["aide"]; import os
if q == "lancer": g["serveur"](os.path.abspath(r[0])); g["jeu"](os.path.abspath(r[0])); g["ici"]()
elif q == "portes": g["portes"](*r)
elif q in ("envoyer", "film", "photo", "ips"): g[q](*r)
elif q == "jouer": print(g["jouer"](*r))
elif q == "relancer": g["jeu"](os.path.abspath(r[0])); g["ici"]()
elif q == "rallumer": g["univers"]()
elif q == "ici": g["ici"](*map(float, r))
elif q == "journal": print(g["journal"]())
elif q == "cmd": print("\n".join(g["B"].rcon(*r)))
elif q == "arreter": g["B"].arreter_serveur(); g["B"].la(f"docker rm -f $(docker ps -aq --filter name=^{g['B'].C})")
else: print(__doc__)
