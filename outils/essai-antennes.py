#!/usr/bin/env python3
"""Deux univers reliés par une porte : textos des deux côtés, et le vrai internet qui passe de l'un à l'autre. La météo est demandée pour de vrai.
  essai-antennes.py     mêmes conditions que essai-voyage.py, environ 1 min ; BANC=1… pour un autre jeu de ports"""
import importlib.util, json, re, shutil, subprocess, sys, tempfile, time
from pathlib import Path
s = importlib.util.spec_from_file_location("v", Path(__file__).with_name("essai-voyage.py")); v = importlib.util.module_from_spec(s); s.loader.exec_module(v); ok, rcon, attendre, M = v.ok, v.rcon, v.attendre, v.MONDE
def pose(i, x, y, z): return '{id:"%s",c:[B;%db,%db,%db,8b]}' % (i, x, y, z)
def cadre(x, y, z, *p): return f"setblock {x} {y} {z} nexus:cadre{{poses:[{','.join(p)}]}}"
# à la hauteur des antennes : au sol, 140 m plus bas, elles ne porteraient pas jusqu'à la porte
def porte(): return rcon("a", f"execute in {M} positioned 8 80 8 run nexus porte paire voisin {M} 8 80 8")
def toile(q, texte=""): return rcon(q, f"nexus essai toile 8 80 8 {texte}".strip())
if __name__ == "__main__":
    t0 = time.time(); voisin = Path(tempfile.mkdtemp()) / "univers-voisin"
    try:
        v.preparer(); shutil.copytree(v.R.parent / "univers-atelier", voisin, ignore=shutil.ignore_patterns(".git")); (voisin / "data/atelier").rename(voisin / "data/voisin")
        for f in voisin.rglob("*.json"):
            if "inclus" not in f.relative_to(voisin).parts: f.write_text(re.sub(r'"atelier:', '"voisin:', f.read_text()))
        u = json.loads((voisin / "univers.json").read_text()); u["id"] = "voisin"; u["nom"] = "Le voisin"; (voisin / "univers.json").write_text(json.dumps(u)); d = v.D / "b"; shutil.rmtree(d / "univers", ignore_errors=True)
        subprocess.run([sys.executable, v.R / "outils/univers.py", "poser", voisin, d], check=True, stdout=subprocess.DEVNULL)
        c = v.D / "a/voisins.json"; x = json.loads(c.read_text()); x["voisins"] = {"voisin": x["voisins"].pop("neant")}; c.write_text(json.dumps(x))
        v.lancer("a"); v.lancer("b"); v.pret("a"); v.pret("b")
        for q in v.S: rcon(q, "gamerule doMobSpawning false", "forceload add 0 0 15 15")
        print(f"prêts en {time.time() - t0:.0f} s"); ok("rien ne capte au départ", all("barres=0" in toile(q) for q in v.S), toile("a"))
        for q, u in (("a", "atelier"), ("b", "voisin")): rcon(q, cadre(4, 80, 8, pose(u + ":antenne", 30, 0, 30), pose(u + ":secteur", 26, 0, 30)), "setblock 4 80 4 nexus:generateur"); time.sleep(.5); rcon(q, "nexus portail 4 80 4 remplir", "nexus essai cable 4 80 4 4 80 8")
        ok("les deux antennes marchent, sans vrai internet", attendre(lambda: all(re.search("barres=[1-4] internet=false", toile(q)) for q in v.S), 10), toile("a") + toile("b"))
        toile("a", "avant la porte"); ok("un texto reste chez lui", "avant la porte" in toile("a") and "avant la porte" not in toile("b"))
        # chacun doit déjà connaître l'autre, sinon le double de la porte est refusé
        ok("ils se connaissent", attendre(lambda: "ouverte" in rcon("b", f"execute in {M} positioned 8 80 8 run nexus porte tablette atelier {M} 8 80 8"), 40)); v.ferme("b"); time.sleep(1)
        ok("la porte s'ouvre", attendre(lambda: "ouverte" in porte(), 25), porte()); porte(); print("   portes ouvertes (deux exprès) :", v.combien("a", "@e[type=nexus:porte]"), v.combien("b", "@e[type=nexus:porte]")); time.sleep(12)
        toile("a", "bonjour voisin"); ok("un texto passe la porte", attendre(lambda: "Nexus : bonjour voisin" in toile("b"), 15), toile("b")); toile("b", "bonjour toi"); ok("la réponse aussi, une seule fois", attendre(lambda: toile("a").count("bonjour toi") == 1, 15), toile("a")); ok("l'ancien message n'a pas suivi", "avant la porte" not in toile("b"), toile("b"))
        rcon("b", *[cadre(12, 80 + i, 8, pose("voisin:mat", 28, 0, 28), *([pose("voisin:secteur", 24, 0, 30)] if i == 0 else [])) for i in range(7)], cadre(12, 87, 8, pose("voisin:parabole", 7, 0, 7)), "setblock 12 80 4 nexus:generateur"); time.sleep(.5); rcon("b", "nexus portail 12 80 4 remplir", "nexus essai cable 12 80 4 12 80 8", "nexus essai cable 12 80 4 4 80 4")
        ok("la grande antenne du voisin ouvre le vrai internet", attendre(lambda: "internet=true" in toile("b"), 10), toile("b")); ok("et la vraie météo arrive", attendre(lambda: "meteo.temperature=" in toile("b"), 25), toile("b")); ok("par la porte, le vrai internet arrive aussi ici", attendre(lambda: "internet=true" in toile("a"), 15), toile("a")); ok("avec sa météo", attendre(lambda: "meteo.temperature=" in toile("a"), 25), toile("a")); print("  ", toile("a"))
        rcon("b", "setblock 12 87 8 air"); ok("la grande antenne enlevée : plus rien, des deux côtés", attendre(lambda: all("internet=false" in toile(q) for q in v.S), 25), toile("a") + toile("b")); ok("les textos passent toujours", (toile("b", "encore la") and attendre(lambda: "encore la" in toile("a"), 15)), toile("a"))
        rcon("a", "save-all flush", "stop"); v.P["a"].wait(60); v.lancer("a"); v.pret("a"); ok("après un redémarrage, l'antenne marche encore", attendre(lambda: re.search("barres=[1-4]", toile("a")), 15), toile("a")); v.ferme("a")
        for q in v.S: rcon(q, "stop")
        for q in v.S: v.P[q].wait(60); e = [l for l in (v.D / q / "sortie.log").read_text().splitlines() if ("/ERROR]" in l or "Exception" in l) and "No key layers" not in l and "[nexus] toile" not in l]; ok(f"journal de {q} sans erreur", not e, "\n".join(e[:6]))
    finally: shutil.rmtree(voisin.parent)
    print(f"{len(v.FAUTES)} échec(s), {time.time() - t0:.0f} s"); sys.exit(bool(v.FAUTES))
