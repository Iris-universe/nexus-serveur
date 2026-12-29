#!/usr/bin/env python3
"""Le prix au magasin des pièces d'un univers qui n'en ont pas : ce que coûtent leurs composants, par la recette la moins chère (le même compte que Ensembles.cout). Une pièce sans prix ne se vend qu'en kit ou dans un ensemble tout fait : on ne peut pas inventer avec.
    outils/prix-pieces.py UNIVERS…            montre
    outils/prix-pieces.py --ecrire UNIVERS…   l'écrit dans pieces/*.json (jamais un prix déjà choisi)"""
import json, math, re, sys
from pathlib import Path
R = Path(__file__).resolve().parents[1]
rachat = {(k if ":" in k else "minecraft:" + k): int(v) for k, v in re.findall(r'RACHAT\.put\("([^"]+)", (\d+)\)', (R / "mod/src/main/java/nexus/Magasin.java").read_text())}
cat = json.loads((R / "mod/src/main/resources/catalogue.json").read_text())
prix = {"nexus:" + k: v["prix"] for k, v in cat["composants"].items() if v.get("prix")}; prix.update({"nexus:" + b["id"]: sum(cat["composants"][k]["prix"] * n for k, n in b.get("recette", {}).items()) for b in (dict(v, id=k) for k, v in cat["bions"].items()) if b.get("recette")})
def noms(i):
    """Tout ce qui convient à cette case."""
    if isinstance(i, list): return [n for x in i for n in noms(x)]
    if i.get("type") == "neoforge:compound": return noms(i["children"])
    if "components" in i: return [i["components"]["nexus:piece"]]
    return ["nexus:lingot_etain" if "tag" in i else i["item"]]
def cout(k, u, pile=()):
    if k in u["prix"]: return u["prix"][k]
    if k in prix: return prix[k]
    if k in rachat: return rachat[k]
    if k in pile: return math.inf
    m = min((sum(min(cout(n, u, pile + (k,)) for n in noms(i)) for i in l) / c for l, c in u["recettes"].get(k, [])), default=math.inf)
    return max(1, m) if m < math.inf else 1 if k.startswith("minecraft:") else math.inf
if __name__ == "__main__":
    ecrire = "--ecrire" in sys.argv
    for d in [Path(a) for a in sys.argv[1:] if a != "--ecrire"] or [R.parent / "univers-atelier"]:
        i = json.loads((d / "univers.json").read_text())["id"]; P = {f"{i}:{f.stem}": f for f in sorted((d / "pieces").glob("*.json"))}; J = {k: json.loads(f.read_text()) for k, f in P.items()}; u = {"prix": {k: j["prix"] for k, j in J.items() if "prix" in j}, "recettes": {}}
        for f in (d / f"data/{i}/recipe").glob("*.json"):
            r = json.loads(f.read_text()); o = r.get("result", {})
            if f.stem.startswith("ancien") or "ingredients" not in r: continue
            u["recettes"].setdefault(o.get("components", {}).get("nexus:piece", o.get("id")), []).append((r["ingredients"], o.get("count", 1)))
        n = 0
        for k, j in J.items():
            if "prix" in j: continue
            c = cout(k, u)
            if c == math.inf: print(f"  {k} : ni prix ni recette, reste hors du magasin"); continue
            c = math.ceil(c - 1e-6); n += 1; print(f"{c:6} {k}")
            if ecrire:   # une seule ligne ajoutée, le reste du fichier ne bouge pas
                t = P[k].read_text(); a = t.index("{") + 1; m = re.match(r"\s*", t[a:]).group(0); P[k].write_text(t[:a] + m + f'"prix": {c},' + (m or " ") + t[a + len(m):]); assert json.loads(P[k].read_text()) == dict(j, prix=c)
        print(n, "pièces chiffrées dans", d)
