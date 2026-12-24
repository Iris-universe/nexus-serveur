#!/usr/bin/env python3
"""Un SSD passe une porte vers un autre univers : ses fichiers le suivent, et ne sont plus que là-bas ; puis il revient.
  essai-disque.py [UNIVERS]     mêmes conditions que essai-voyage.py, environ 1 min ; BANC=1… pour un autre jeu de ports"""
import importlib.util, json, re, shutil, subprocess, sys, tempfile, time
from pathlib import Path
s = importlib.util.spec_from_file_location("v", Path(__file__).with_name("essai-voyage.py")); v = importlib.util.module_from_spec(s); s.loader.exec_module(v); ok, rcon, attendre, M = v.ok, v.rcon, v.attendre, v.MONDE; U = Path(sys.argv[1]) if len(sys.argv) > 1 else v.R.parent / "univers-atelier"; NOM = {"a": "atelier", "b": "voisin"}
def ordi(q, x): rcon(q, f"execute in {M} positioned {x} 80 24 run nexus ensemble {NOM[q]}:ordinateur-complet")
def ssd(q, x):
    """Où est le SSD de l'ordinateur posé en x : (bloc, rang dans ses pièces, réglage)."""
    for dx in range(3):
        for i in range(24):
            r = rcon(q, f"data get block {x + dx} 80 24 poses[{i}]")
            if "ssd-" in r: m = re.search(r"disque: \"(\w+)\"", r); c = re.search(r"chez: \"([^\"]+)\"", r); return x + dx, i, m and m.group(1), c and c.group(1)
            if "poses" not in r and "has the following" not in r: break
    sys.exit("✗ pas de SSD : " + r)
def allumes(q): return int(re.search(r"\d+", rcon(q, "nexus ordis")).group())
def allumer(q, x): rcon(q, f"execute positioned {x} 80 24 run nexus ordis allumer")
def taper(q, t): rcon(q, "nexus ordis taper " + t)
def fichiers(q): return sorted(p.name for p in (v.D / q / "world/nexus_disques").glob("*.nxd"))
def lit(q, nom):
    """Linux ne s'éteint que si le fichier dit bien ce qu'on y a écrit."""
    ok(f"{nom} : il démarre", attendre(lambda: allumes(q) == 1 and fichiers(q), 20)); time.sleep(8); taper(q, "grep -q bonjour /root/voyage && poweroff"); ok(f"{nom} : le fichier est là", attendre(lambda: allumes(q) == 0, 25), rcon(q, "nexus ordis")); time.sleep(1)
def passer(de, vers, x, y):
    b, i, k, chez = ssd(de, x); r = f'{{disque:"{k}",chez:"{chez}"}}'; rcon(de, f"data remove block {b} 80 24 poses[{i}]"); rcon(de, f"execute in {M} positioned 8 80 8 run nexus porte tablette {NOM[vers]} {M} 8 80 8"); time.sleep(.5)
    rcon(de, f'summon item 8 81 8 {{Item:{{id:"nexus:piece",count:1,components:{{"nexus:piece":"{NOM[de]}:ssd-64","nexus:donnees":{{r:{r}}}}}}},NoGravity:1b,PickupDelay:40}}')
    l = attendre(lambda: (lambda t: t if k in t else None)(rcon(vers, "data get entity @e[type=item,limit=1,distance=0..]")), 20); ok("le SSD passe la porte avec son nom", l, rcon(de, "data get entity @e[type=item,limit=1]")); rcon(vers, "kill @e[type=item]"); v.ferme(de); v.ferme(vers)
    b, i, _, _ = ssd(vers, y); rcon(vers, f"data modify block {b} 80 24 poses[{i}].r set value {r}"); ok("posé là-bas", ssd(vers, y)[2] == k, ssd(vers, y)); allumer(vers, y); return k
if __name__ == "__main__":
    t0 = time.time(); tmp = Path(tempfile.mkdtemp()); voisin = tmp / "univers-voisin"
    try:
        v.preparer(); shutil.copytree(U, voisin, ignore=shutil.ignore_patterns(".git")); (voisin / "data/atelier").rename(voisin / "data/voisin")
        for f in voisin.rglob("*.json"):
            if "inclus" not in f.relative_to(voisin).parts: f.write_text(re.sub(r'"atelier:', '"voisin:', f.read_text()))
        u = json.loads((voisin / "univers.json").read_text()); u["id"] = "voisin"; u["nom"] = "Le voisin"; (voisin / "univers.json").write_text(json.dumps(u))
        for q, w in (("a", U), ("b", voisin)): d = v.D / q; shutil.rmtree(d / "univers", ignore_errors=True); subprocess.run([sys.executable, v.R / "outils/univers.py", "poser", w, d], check=True, stdout=subprocess.DEVNULL)
        c = v.D / "a/voisins.json"; x = json.loads(c.read_text()); x["voisins"] = {"voisin": x["voisins"].pop("neant")}; c.write_text(json.dumps(x))
        v.lancer("a"); v.lancer("b"); v.pret("a"); v.pret("b")
        for q in v.S: rcon(q, "gamerule doMobSpawning false", "gamerule randomTickSpeed 0", "forceload add 0 0 31 31", "fill 0 79 0 31 79 31 stone"); ordi(q, 16)
        print(f"prêts en {time.time() - t0:.0f} s"); ok("ils se connaissent", all(attendre(lambda: "ouverte" in rcon(q, f"execute in {M} positioned 8 80 8 run nexus porte tablette {NOM[w]} {M} 8 80 8"), 40) for q, w in ("ab", "ba"))); v.ferme("a"); v.ferme("b")
        allumer("a", 16); ok("il s'allume", attendre(lambda: allumes("a") == 1, 10)); time.sleep(8); taper("a", "echo bonjour > /root/voyage; sync; poweroff"); ok("il écrit, et s'éteint", attendre(lambda: allumes("a") == 0, 25)); time.sleep(1); n = fichiers("a")
        k = passer("a", "b", 16, 16); ok("c'est bien ce disque", n == [k + ".nxd"], n); lit("b", "chez le voisin"); ok("ses fichiers ne sont plus que là-bas", fichiers("a") == [] and len(fichiers("b")) == 1 and fichiers("b") != n, (fichiers("a"), fichiers("b")))
        ordi("a", 24); k = passer("b", "a", 16, 24); lit("a", "de retour"); ok("et plus qu'ici", fichiers("b") == [] and len(fichiers("a")) == 1, (fichiers("a"), fichiers("b")))
        # un nom connu ailleurs ne sert à rien tant que le disque n'est pas parti
        _, _, k, chez = ssd("a", 24); ordi("b", 24); b, i, _, _ = ssd("b", 24); rcon("b", f'data modify block {b} 80 24 poses[{i}].r set value {{disque:"{k}",chez:"{chez}"}}'); allumer("b", 24); time.sleep(4); ok("on ne prend pas un disque resté chez lui", allumes("b") == 0 and fichiers("a") == [k + ".nxd"], (rcon("b", "nexus ordis"), fichiers("a")))
    finally:
        for q in v.P:
            if v.P[q].poll() is None: v.tuer(q)
        shutil.rmtree(tmp, ignore_errors=True)
    print(f"{len(v.FAUTES)} échec(s), {time.time() - t0:.0f} s"); sys.exit(bool(v.FAUTES))
