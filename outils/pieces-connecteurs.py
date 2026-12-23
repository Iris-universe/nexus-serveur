#!/usr/bin/env python3
"""Dit où les pièces d'un univers ont un connecteur (docs/ARCHITECTURE.md, « Le connecteur »). À relancer après les autres pieces-*.py : il ne fait rien deux fois.
    outils/pieces-connecteurs.py [univers…]     sans rien : ../univers-atelier et mod/essais-univers"""
import json, sys
from pathlib import Path
R = Path(__file__).resolve().parent.parent
def c(vers, x=None, y=None, z=None, t=None): return vers if x is None else {"vers": vers, "ou": [x, y, z], **({"taille": t} if t else {})}
def petits(*vers, y=32): ou = {"nord": (32, y, 0), "sud": (32, y, 64), "est": (64, y, 32), "ouest": (0, y, 32), "haut": (32, 64, 32), "bas": (32, 0, 32)}; return [c(v, *ou[v], 16) for v in vers]
SIX = ["nord", "sud", "est", "ouest", "haut", "bas"]
def cales(vers, couleur, e=2):
    """Un boîtier à cadre a ses parois en retrait : une petite cale met le connecteur au ras."""
    b = {"nord": [24, 24, 0, 40, 40, e], "sud": [24, 24, 64 - e, 40, 40, 64], "est": [64 - e, 24, 24, 64, 40, 40], "ouest": [0, 24, 24, e, 40, 40], "haut": [24, 64 - e, 24, 40, 64, 40], "bas": [24, 0, 24, 40, e, 40]}; return [[*b[v], couleur] for v in vers]
CORPS = "#5c647e"
PIECES = {
    # le connecteur est dessiné par le mod : la pièce n'est plus que son corps. Un 16 là où la plaque tient devient une plaque de 28 (Connecteur.lire)
    "bion-64": dict(connecteurs=SIX, boites=[[0, 0, 0, 64, 64, 64, CORPS]]),
    "dock-plat": dict(connecteurs=[c("haut", 65, 9.4, 65)], boites=[[0, 0, 0, 130, 8, 130, "#4a5064"], [1, 8, 1, 129, 9.4, 129, CORPS]]),
    "plaque-64": dict(connecteurs=[c("haut", 39, 6.6, 39)], boites=[[0, 0, 0, 78, 3.5, 78, "#b9622a"], [4, 3.5, 4, 74, 6.6, 74, "#e07a2c"]]),
    "bion-origine": dict(connecteurs=petits(*SIX), cales=cales(["nord", "sud", "est", "ouest"], "#4a5064", 4)),
    "antenne": dict(connecteurs=petits("sud", "est", "ouest", "bas"), cales=cales(["sud", "est", "ouest", "bas"], "#3a3f52")),
    "secteur": dict(connecteurs=petits("sud", "est", "ouest", "bas"), cales=cales(["sud", "est", "ouest", "bas"], "#3a3f52")),
    "info": dict(connecteurs=petits("sud", "est", "ouest", "haut", "bas"), cales=cales(["sud", "est", "ouest", "haut", "bas"], "#3a3f52")),
    "regie": dict(connecteurs=[*petits("sud", "est", "ouest"), c("bas", 32, 0, 32, 16)], sans=[[0, 14, 24, 1, 30, 40], [63, 14, 24, 64, 30, 40]]),
    "prise-test": dict(connecteurs=[*petits("sud", "est", "ouest"), c("bas", 32, 0, 32, 16)]),
    "bras": dict(connecteurs=["bas"]), "balise": dict(connecteurs=["bas"]),
    **{k: dict(ossature=True) for k in ("convoyeur", "caisse", "mat", "parabole", "plateau-256", "portique-352", "tapis", "etabli", "fer")},
}
def main():
    for u in map(Path, sys.argv[1:] or [R.parent / "univers-atelier", R / "mod/essais-univers"]):
        for nom, d in PIECES.items():
            f = u / f"pieces/{nom}.json"
            if not f.exists(): continue
            t = f.read_text(); o = json.loads(t); avant = json.dumps(o)
            for k in ("connecteurs", "ossature"):
                if k in d: o[k] = d[k]
            if "boites" in d: o["boites"] = d["boites"]; o.pop("detail", None)
            o["boites"] = [b for b in o["boites"] if b[:6] not in d.get("sans", [])] + [b for b in d.get("cales", []) if b not in o["boites"]]
            if json.dumps(o) != avant: f.write_text(json.dumps(o, ensure_ascii=False, indent=1 if t.startswith("{\n") else None) + "\n"); print("✓", u.name, nom)
        p = u / "univers.json"; t = p.read_text(); o = json.loads(t)
        if "connecteur@1" not in o["requis"]: o["requis"].append("connecteur@1"); p.write_text(json.dumps(o, ensure_ascii=False, indent=1) + "\n"); print("✓", u.name, "requis : connecteur@1")
main()
