#!/usr/bin/env python3
"""Un vrai Minecraft va dans une partie ouverte dans Unreal par jeux/satisfactory (essais/chez-lui.txt), par internet, avec l'invitation. Tout sur DYSNO.
  nexus-banc prendre 30 dysno, puis : nexus-banc sur dysno outils/banc-pc/essai-satisfactory.py lancer MOD.jar   (2 min)
  … essai-satisfactory.py venir     l'usine s'ouvre, Minecraft y entre, sonne, arrête une machine, revient ; filmé des deux côtés (2 min ; code 1 si un point rate)
  … essai-satisfactory.py arreter"""
import importlib.util, os, re, subprocess, sys, time
from pathlib import Path
A = Path(__file__).resolve().parent; s = importlib.util.spec_from_file_location("jeu", A / "essai-jeu.py"); G = importlib.util.module_from_spec(s); s.loader.exec_module(G); B = G.B; NXP = A.parents[1] / "jeux/satisfactory/outils/nxp.sh"; RATE = []
INV = r"C:\IrisBuild\SML\Saved\nxp-essais\chez-lui\invitation.txt"; ROUTE = """attends 1
mc 180
attends 0.8
va 1.2 2.2
va 1.7 2.0
face 135 0.8
touche e
attends 1.5
va 0.5 5
va 1.2 7.2
face -90 1
touche e
attends 1.5
touche 1
attends 2
touche Escape
attends 0.5
va 0 4
va 0 1.5
va 0 -1
attends 2"""
def ok(q, v, d=""): print("✓" if v else "✗", q, d, flush=True); v or RATE.append(q)
def pc(c): return subprocess.run(["pc", c], capture_output=True, text=True).stdout.replace("\ufeff", "").strip()
def lancer(jar):
    G.lancer(jar); print(B.rcon("nexus multivers inviter Essai")[0][:20])
def venir():
    pc(f"Remove-Item {INV} -ErrorAction SilentlyContinue"); u = subprocess.Popen([NXP, "essai", "chez-lui"], stdout=subprocess.PIPE, text=True); i = ""; fin = time.time() + 70
    while not i and time.time() < fin: time.sleep(1); i = pc(f"Get-Content {INV} -ErrorAction SilentlyContinue")
    ok("l'usine s'ouvre", bool(i)); B.rcon("nexus multivers rejoindre " + i); id_ = ""; fin = time.time() + 30
    while not id_ and time.time() < fin: time.sleep(1); l = B.rcon("nexus multivers liste")[0]; id_ = next((x.split(" · ")[0] for x in l.splitlines() if "Satisfactory" in x and "allumé" in x), "")
    ok("Minecraft la voit", bool(id_), id_)
    if id_: B.rcon(f"execute in minecraft:overworld positioned 610.5 {B.Y} 200.5 run kill @e[type=nexus:porte,distance=..3]"); r = B.rcon(f"execute in minecraft:overworld positioned 610.5 {B.Y} 200.5 rotated 0 0 run nexus porte simple {id_} scene:chez 0 0 0")[0]; ok("la porte", "ouverte" in r, r); G.poser(206); time.sleep(4); f = Path("/tmp/route-chez-lui.txt"); f.write_text(ROUTE); os.environ["SUITE"] = "1"; G.route("chez-lui", str(f))
    t = u.communicate()[0]; print(t); ok("côté Unreal", "RATÉ" not in t and "geste reçu : machine" in t); sys.exit(bool(RATE))
if __name__ == "__main__":
    q, a = (sys.argv[1:2] or ["aide"])[0], sys.argv[2:]
    if q in ("lancer", "venir"): globals()[q](*a)
    elif q == "photo": G.photo(*a)
    elif q == "arreter": B.rcon("nexus multivers fermer"); subprocess.run([sys.executable, A / "essai-jeu.py", "arreter"])
    else: print(__doc__)
