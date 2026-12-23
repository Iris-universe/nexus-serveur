#!/usr/bin/env python3
"""Un monde d'avant la 0.30 : anciens blocs électriques et câbles, posés par l'ancien mod, puis rouverts par celui-ci. Rien ne s'éteint, rien ne se perd.
  essai-anciens.py ANCIEN.jar ANCIEN_UNIVERS     environ 1 min ; BANC=1… comme essai-voyage.py
  ANCIEN_UNIVERS : univers-atelier avant ses bions du courant (git worktree add /tmp/x 514134e)"""
import importlib.util, re, shutil, subprocess, sys, time
from pathlib import Path
if len(sys.argv) != 3: sys.exit(__doc__)
s = importlib.util.spec_from_file_location("v", Path(__file__).with_name("essai-voyage.py")); v = importlib.util.module_from_spec(s); s.loader.exec_module(v); ok, rcon, attendre = v.ok, lambda *c: v.rcon("a", *c), v.attendre
def pose(i, x, y, z): return '{id:"atelier:%s",c:[B;%db,%db,%db,8b]}' % (i, x, y, z)
def cadre(x, y, z, *p): return f"setblock {x} {y} {z} nexus:cadre{{poses:[{','.join(p)}]}}"
def vrai(c): return "passed" in rcon("execute if " + c).lower()
def lampe(x): return vrai(f"block {x} 80 12 nexus:lampe[lit=true]")
def barres(): return re.search(r"barres=(\d)", rcon("nexus essai toile 8 80 8")).group(1)
def reserve(p): return int(re.sub(r"\D", "", rcon(f"nexus portail {p} remplir").split(" J")[0]) or 0)
def relancer(): rcon("save-all flush", "stop"); v.P["a"].wait(60)
if __name__ == "__main__":
    t0 = time.time(); v.preparer(); d = v.D / "a"; neuf = next((d / "mods").glob("nexus-*.jar")); garde = v.D / neuf.name; neuf.rename(garde); vieux = d / "mods/ancien.jar"; shutil.copy(sys.argv[1], vieux)
    def poser(u): subprocess.run([sys.executable, v.R / "outils/univers.py", "poser", u, d], check=True, stdout=subprocess.DEVNULL)
    shutil.rmtree(d / "univers", ignore_errors=True); poser(sys.argv[2]); v.lancer("a"); v.pret("a"); rcon("gamerule doDaylightCycle false", "time set 18000", "forceload add 0 0 15 15")
    # générateur → antenne montée (bion secteur) ; générateur → bloc batterie → interrupteur → lampe ; un deuxième cadre à deux machines
    rcon("setblock 4 80 4 nexus:generateur", cadre(4, 80, 8, pose("antenne", 30, 0, 30), pose("secteur", 26, 0, 30)), "setblock 8 80 4 nexus:bloc_batterie", "setblock 8 80 12 nexus:lampe", cadre(12, 80, 8, pose("antenne", 30, 0, 30), pose("secteur", 26, 0, 30), pose("secteur", 2, 0, 2)), "setblock 12 80 4 nexus:pupitre"); time.sleep(1)
    rcon("nexus portail 4 80 4 remplir", "nexus portail 8 80 4 remplir", *[f"nexus essai cable {a} {b}" for a, b in (("4 80 4", "4 80 8"), ("4 80 4", "8 80 4"), ("8 80 4", "8 80 12"), ("4 80 4", "12 80 8"), ("8 80 4", "12 80 4"))]); time.sleep(2)
    ok("avant : la lampe et les antennes marchent", attendre(lambda: lampe(8) and barres() != "0", 10), rcon("nexus essai toile 8 80 8")); relancer()
    vieux.unlink(); shutil.copy(garde, neuf); shutil.rmtree(d / "univers", ignore_errors=True); poser(v.R.parent / "univers-atelier"); v.lancer("a"); v.pret("a"); time.sleep(3)
    ok("les blocs sont là", all(vrai(f"block {p} nexus:{b}") for p, b in (("4 80 4", "generateur"), ("8 80 4", "bloc_batterie"), ("12 80 4", "pupitre"), ("8 80 12", "lampe")))); ok("la lampe brille", attendre(lambda: lampe(8), 10)); ok("les antennes marchent", attendre(lambda: barres() != "0", 10), rcon("nexus essai toile 8 80 8"))
    k = reserve("4 80 4"); ok("le générateur a gardé son combustible", 0 < k < 5000, str(k)); k = reserve("8 80 4"); ok("la batterie sa charge", k < 5000, str(k)); ok("aucun câble tombé", v.combien("a", "@e[type=item]") == 0)
    rcon("setblock 4 80 4 air"); time.sleep(1); ok("sur la batterie, tout marche encore : les câbles sont restés", lampe(8)); relancer(); v.lancer("a"); v.pret("a"); time.sleep(2); ok("encore après un deuxième redémarrage", attendre(lambda: lampe(8), 10)); rcon("setblock 8 80 4 air"); time.sleep(1); ok("sans rien, tout s'éteint", not lampe(8) and barres() == "0", barres()); relancer()
    e = [l for l in (d / "sortie.log").read_text().splitlines() if ("/ERROR]" in l or "Exception" in l) and "No key layers" not in l and "[nexus] toile" not in l]; ok("journal sans erreur", not e, "\n".join(e[:6])); print(f"{len(v.FAUTES)} échec(s), {time.time() - t0:.0f} s"); sys.exit(bool(v.FAUTES))
