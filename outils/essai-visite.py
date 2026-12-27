"""Un vrai jeu passe d'un univers à un inconnu, de machine à machine, et revient. 
  essai-visite.py [complet]    environ 2 min (complet : tout le modpack) ; images dans /tmp/nexus-vue"""
import importlib.util, os, re, subprocess, sys, time
from pathlib import Path
import shutil
R = Path(__file__).resolve().parent; s = importlib.util.spec_from_file_location("m", R / "essai-multivers.py"); m = importlib.util.module_from_spec(s); s.loader.exec_module(m); v = m.v; rcon, attendre, ok = v.rcon, v.attendre, v.ok
la=lambda q:"Essai" in rcon(q,"list"); liste=lambda q:rcon(q,"nexus multivers liste"); photo=lambda n:subprocess.run([R/"vue.sh","photo",n])
COMPLET = "complet" in sys.argv; DOS = "jeu" if COMPLET else "seul"; J = Path.home() / f".cache/nexus-client/{DOS}/logs/latest.log"
def bilan(n): # le n-ième passage, vu par le jeu
    f = lambda: [l for l in J.read_text(errors="replace").splitlines() if "images du passage" in l]; attendre(lambda: len(f()) >= n, 15); print("  ", (f() or ["pas de bilan"])[-1][:1000])
t0 = time.time(); v.preparer()
for q in v.S:
    (v.D / q / "voisins.json").unlink(); shutil.rmtree(v.D / q / "univers"); f = v.D / q / "server.properties"; f.write_text(f.read_text() + "accepts-transfers=true\nallow-flight=true\n")
if COMPLET:
    for q in v.S:
        for x in __import__("json").loads((R.parent / "serveur/mods.lock.json").read_text()).values():
            c = Path.home() / ".cache/nexus-client/jeu/mods" / x["fichier"]
            if x["cote"] == "deux": shutil.copy(c, v.D / q / "mods" / x["fichier"])
m.lancer("a"); m.lancer("b"); v.pret("a"); v.pret("b"); rcon("a", "nexus multivers ouvrir Chez Alice"); rcon("b", "nexus multivers ouvrir Chez Bob")
subprocess.run(["pkill","-f","gameDir .*nexus-client/"+DOS]); time.sleep(1); subprocess.Popen([R/"vrai-client.sh"],env={**os.environ,**({} if COMPLET else {"SEUL":"1"}),"FPS":"60","RES":os.environ.get("RES","640x360"),"MEMOIRE":"-Dnexus.essai.voyage=1,-Xmx3G","PORT":str(v.S["a"][1])},start_new_session=True,stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL)
ok("ouverts tous les deux",attendre(lambda:"allumé" in liste("a") and "allumé" in liste("b"),120),liste("a")); ia=re.search(r"(\w+) · « Chez Alice",liste("b"))[1]; ib=re.search(r"(\w+) · « Chez Bob",liste("a"))[1]
ok("le jeu entre chez Alice",attendre(lambda:la("a"),90)); rcon("a","gamemode survival Essai","clear Essai","give Essai diamond 7","effect give Essai night_vision infinite 0 true"); time.sleep(25 if COMPLET else 3)  # que tout le modpack ait fini de se charger
def passer(q,u,x):
    rcon(q,"kill @e[type=nexus:porte]"); r=attendre(lambda:"ouverte" in rcon(q,f"execute positioned {x} -60 8 rotated 0 0 run nexus porte paire {u} minecraft:overworld {x} -60 8"),25); ok("la porte s'ouvre vers "+u,r); rcon(q,f"tp Essai {x} -60 5.5 0 8"); time.sleep(6); photo("p"+q); rcon(q,f"tp Essai {x} -60 8")
passer("a",ib,8); ok("il arrive chez Bob, de machine à machine",attendre(lambda:la("b"),60)); ok("et n'est plus chez Alice",attendre(lambda:not la("a"),15)); time.sleep(3); photo("chezbob")
X=lambda *c:subprocess.run(["xdotool",*map(str,c)],env={**os.environ,"DISPLAY":":93"}); X("key","e"); time.sleep(1.5); X("mousemove",500,498); time.sleep(.3); X("mousemove",496,494); time.sleep(1); photo("origine"); X("key","Escape")
i=rcon("b","data get entity Essai Inventory"); ok("les mains vides, sans son effet","Slot" not in i and "night_vision" not in rcon("b","data get entity Essai"),i); p=rcon("b","data get entity Essai Pos"); print("  ",p); bilan(1); rcon("b","give Essai apple 3")
passer("b",ia,12); ok("il revient chez Alice",attendre(lambda:la("a"),60)); time.sleep(2); i=rcon("a","data get entity Essai Inventory"); ok("avec ses diamants, sans la pomme de là-bas","diamond" in i and "count: 7" in i and "apple" not in i,i); bilan(2)
passer("a",ib,16); ok("il y retourne",attendre(lambda:la("b"),60)); i=rcon("b","data get entity Essai Inventory"); ok("et y retrouve sa pomme, sans les diamants","apple" in i and "diamond" not in i,i); bilan(3)
# --- le bannissement : quel que soit celui des deux qui scelle, il rentre chez lui et y retrouve tout
sac=lambda q:sorted(re.findall(r'id: "minecraft:(diamond|apple)"|count: (\d+)',rcon(q,"data get entity Essai Inventory"))); s0=[("diamond",""),("","7")]; s0.sort()
rcon("b",f"nexus multivers bloquer {ia}"); ok("Bob scelle : le joueur rentre chez Alice",attendre(lambda:la("a"),60) and attendre(lambda:not la("b"),15)); time.sleep(2); ok("avec tout son sac",sac("a")==s0,(s0,sac("a")))
rcon("b",f"nexus multivers debloquer {ia}"); attendre(lambda:"scellé" not in liste("a")+liste("b"),40); passer("a",ib,20); ok("levé : il y retourne",attendre(lambda:la("b"),60)); time.sleep(2)
rcon("a",f"nexus multivers bloquer {ib}"); ok("Alice scelle pendant qu'il est chez Bob : il rentre quand même",attendre(lambda:la("a"),60) and attendre(lambda:not la("b"),15)); time.sleep(2); ok("avec tout son sac, encore",sac("a")==s0,(s0,sac("a")))
subprocess.run(["pkill", "-f", "gameDir .*nexus-client/"+DOS]); [rcon(q, "stop") for q in v.S]; [v.P[q].wait(60) for q in v.S]
print(f"{len(v.FAUTES)} échec(s), {time.time() - t0:.0f} s"); sys.exit(bool(v.FAUTES))
