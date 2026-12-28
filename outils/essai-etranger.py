#!/usr/bin/env python3
"""Un joueur au modpack ordinaire passe la porte d'un univers dont il n'a ni les blocs ni les bêtes (exemples/jardin), les mains vides, et retrouve ses affaires en revenant.
  essai-etranger.py [--garder]    d'un serveur à l'autre : voir par la porte, passer, changer de monde, revenir (ses objets de là-bas y sont restés), y retourner (il les retrouve). --garder : laisse tout tourner, pour essai-jardin.py
  essai-etranger.py solo          la même chose depuis son monde solo ouvert au multivers
  essai-etranger.py file          à peine arrivé, son hôte l'envoie dans une autre dimension pendant que son jeu n'a pas fini de lire les messages d'arrivée (la file est tenue 8 s, comme sur un PC lent)
  essai-etranger.py refuse        l'hôte garde sa liste blanche : le même joueur reste dehors, chez lui, avec son sac
L'univers visité a toujours une liste blanche dont le joueur n'est pas ; sauf avec « refuse », son hôte laisse entrer ceux qui passent une porte (/nexus multivers visiteurs true).
UNIVERS=dossier, MODS=jar,jar : un autre univers à visiter ; DIM=, MOT= et OBJET= : sa dimension, son espace de noms, un objet à en rapporter. JARJOUEUR= : le mod du joueur, s'il n'est pas le dernier construit.
Environ 2 min ; images dans /tmp/nexus-vue. Réserver nexus-banc."""
import gzip, importlib.util, json, os, re, shutil, subprocess, sys, time
from pathlib import Path
R = Path(__file__).resolve().parent.parent; s = importlib.util.spec_from_file_location("m", R / "outils/essai-multivers.py"); m = importlib.util.module_from_spec(s); s.loader.exec_module(m); v = m.v; rcon, attendre, ok = v.rcon, v.attendre, v.ok
SOLO = "solo" in sys.argv; GARDER = "--garder" in sys.argv; REFUSE = "refuse" in sys.argv; FILE = "file" in sys.argv; U = Path(os.environ.get("UNIVERS", R / "exemples/jardin")); DIM = os.environ.get("DIM", "jardin:jour"); MOT = os.environ.get("MOT", "jardin"); OBJET = os.environ.get("OBJET", "jardin:lanterne"); XZ = int(os.environ.get("XZ", "8"))
JEU = Path.home() / ".cache/nexus-client/jeu"; V = Path("/tmp/nexus-vue"); L = JEU / "logs/latest.log"; t0 = time.time(); E = {**os.environ, "DISPLAY": ":93"}; nom = "solo" if SOLO else "serveur"
def x(*a): subprocess.run(["xdotool", *map(str, a)], env=E)
def photo(n): subprocess.run([R / "outils/vue.sh", "photo", f"{MOT}-{nom}-{n}"])
def journal(): return L.read_text(errors="replace") if L.exists() else ""
def fin(sig="-TERM"): subprocess.run(["pkill", sig, "-f", f"gameDir {JEU}"])
def jeu(**k):
    L.unlink(missing_ok=True); subprocess.Popen([R / "outils/vrai-client.sh"], env={**E, "MEMOIRE": f"-Dnexus.essai.voyage=1,-Dnexus.salon={m.SALON},-Dnexus.lien.sanslocal=true,{'-Dnexus.essai.file=8000,' if FILE else ''}-Xmx2200m", **({"JAR": os.environ["JARJOUEUR"]} if "JARJOUEUR" in os.environ else {}), **k}, start_new_session=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
la = lambda q: "Essai" in rcon(q, "list"); liste = lambda q: rcon(q, "nexus multivers liste"); sac = lambda q: rcon(q, "data get entity Essai Inventory"); vivant = lambda: subprocess.run(["pgrep", "-f", f"gameDir {JEU}"], capture_output=True).returncode == 0
def finir(): photo("fin"); fin(); [rcon(q, "stop") for q in v.S if v.P[q].poll() is None]; [v.P[q].wait(60) for q in v.S]; print(f"{len(v.FAUTES)} échec(s), {time.time() - t0:.0f} s"); sys.exit(bool(v.FAUTES))
def vital(n, r, plus=""): ok(n, r, plus); r or (print("\n".join(l[:260] for l in journal().splitlines() if re.search("pions|Crash|raté|rror.*nexus|disconnect", l) and "mod file" not in l and "DBG" not in l)[-2500:]), finir())
fin("-KILL"); v.preparer()
for q in v.S:
    d = v.D / q; (d / "voisins.json").unlink(); shutil.rmtree(d / "univers"); f = d / "server.properties"; f.write_text(f.read_text() + "accepts-transfers=true\nallow-flight=true\ngamemode=creative\n" + ("white-list=true\n" if q == "b" else ""))
    for y in json.loads((R / "serveur/mods.lock.json").read_text()).values():
        if y["cote"] == "deux": shutil.copy(JEU / "mods" / y["fichier"], d / "mods")
shutil.copytree(U, v.D / "b/univers"); [shutil.copy(j, v.D / "b/mods") for j in os.environ.get("MODS", "").split(",") if j]
m.lancer("a"); m.lancer("b"); v.pret("a"); v.pret("b"); rcon("a", "nexus multivers ouvrir Chez Alice", "gamerule doMobSpawning false", "gamerule doDaylightCycle false", "time set noon"); rcon("b", "nexus multivers ouvrir Chez Lui", f"nexus multivers visiteurs {str(not REFUSE).lower()}", "gamerule doMobSpawning false", f"execute in {DIM} run forceload add {XZ - 24} {XZ - 24} {XZ + 24} {XZ + 24}")
if not SOLO: jeu(PORT=str(v.S["a"][1]))
vital("les deux univers se trouvent", attendre(lambda: "allumé" in liste("a") and "allumé" in liste("b"), 90), liste("a")); ia = re.search(r"(\w+) · « Chez Alice", liste("b"))[1]; ib = re.search(r"(\w+) · «", liste("a"))[1]
def porte(q, u, px, dim): rcon(q, "kill @e[type=nexus:porte]"); return attendre(lambda: "ouverte" in rcon(q, f"execute positioned {px} -60 8 rotated 0 0 run nexus porte paire {u} {dim} {XZ} -9999 {XZ}"), 25)
def decor(): return "blocs de là-bas posés" in journal()
if SOLO:
    # le monde d'Alice, sa clé et sa porte passent à son jeu : le joueur naît devant, un diamant à ses pieds
    ok("la porte s'ouvre", attendre(lambda: "ouverte" in rcon("a", f"execute positioned 8 -60 8 rotated 0 0 run nexus porte simple {ib} {DIM} {XZ} -9999 {XZ}"), 25)); rcon("a", "setworldspawn 8 -60 2 0", "gamerule spawnRadius 0", "gamerule keepInventory true", 'summon item 8.5 -60 2.5 {Item:{id:"minecraft:diamond",count:7},Age:-32768}', "save-all flush"); rcon("a", "stop"); v.P["a"].wait(60)
    M = JEU / "saves/essai"; shutil.rmtree(M, ignore_errors=True); M.parent.mkdir(exist_ok=True); shutil.copytree(v.D / "a/world", M); garde = JEU / "nexus.garde"; shutil.rmtree(garde, ignore_errors=True); shutil.rmtree(JEU / "nexus", ignore_errors=True); shutil.copytree(v.D / "a/nexus", JEU / "nexus"); jeu(MONDE="essai", VUE="3", FPS="10")
    def cliquer(): subprocess.run("for w in $(xdotool search --name 'Minecraft NeoForge'); do xdotool getwindowname $w | grep -q ' - ' || { xdotool windowraise $w mousemove 800 310 click 1 sleep .3 mousemove 720 335 click 1; }; done", shell=True, env=E, capture_output=True); time.sleep(2)
    vital("son monde solo s'ouvre au multivers", attendre(lambda: "ouvert au multivers" in journal() or (re.search(r"Loaded \d+ advancements", journal()) and cliquer()), 120))
else:
    vital("le joueur est chez Alice, un univers ordinaire", attendre(lambda: la("a"), 90)); rcon("a", "gamemode survival Essai", "clear Essai", "give Essai diamond 7"); vital("la porte s'ouvre", porte("a", ib, 8, DIM)); rcon("a", "tp Essai 8 -60 2.5 0 4")
if REFUSE:
    ok("sa connexion est refusée", attendre(lambda: re.search(r"raté : .*(whitelist|liste blanche|liste)", journal()), 40), "\n".join(l[:240] for l in journal().splitlines() if "raté" in l)); rcon("a", "tp Essai 8 -60 8"); time.sleep(12); ok("il est toujours chez Alice", la("a") and not la("b")); ok("avec son sac", attendre(lambda: "count: 7" in sac("a"), 25), sac("a")); ok("son jeu tient", vivant()); finir()
vital("en s'approchant, il reçoit de quoi le voir", attendre(lambda: "Univers prêt" in journal(), 25)); ok("les vrais blocs de là-bas sont dans la porte", attendre(decor, 30)); time.sleep(6); photo("porte"); ok("son jeu tient", vivant())
if SOLO: x("keydown", "w"); passe = attendre(lambda: la("b"), 25); x("keyup", "w")
else: rcon("a", "tp Essai 8 -60 8"); passe = attendre(lambda: la("b"), 40)
vital("il est chez lui", passe)
if FILE:
    vital("l'échange est fait", attendre(lambda: "Échangé avec" in journal(), 80)); time.sleep(1); rcon("b", "execute in minecraft:overworld run tp Essai 8 -60 2 0 0"); arrivee = lambda: journal().split("Échangé avec", 1)[1]
    vital("le changement de dimension était bien dans la file", attendre(lambda: re.search(r"Bascule.*ClientboundRespawnPacket", arrivee()), 40)); time.sleep(8); ok("son jeu tient", vivant()); ok("aucun monde dépareillé", "The player level is not the same" not in arrivee()); ok("il est dans l'autre dimension, au bon endroit", la("b") and "minecraft:overworld" in rcon("b", "data get entity Essai Dimension"), rcon("b", "data get entity Essai Pos")); photo("file"); finir()
time.sleep(3); photo("chezlui"); ok("à la bonne place, au sol", DIM in rcon("b", "data get entity Essai Dimension"), rcon("b", "data get entity Essai Dimension", "data get entity Essai Pos")); ok("les mains vides", "Slot" not in sac("b"), sac("b"))
if not SOLO: ok("et n'est plus chez Alice", attendre(lambda: not la("a"), 15))
if GARDER: print(f"gardé ({time.time() - t0:.0f} s)", flush=True); os._exit(bool(v.FAUTES))
rcon("b", f"give Essai {OBJET} 5", f'give Essai minecraft:chest[minecraft:container=[{{slot:0,item:{{id:"{OBJET}",count:3}}}}]]'); time.sleep(1); ok("il prend cinq choses de là-bas, et trois dans un coffre", sac("b").count(OBJET) == 2, sac("b"))
def retour(i, px):
    rcon("b", "execute in minecraft:overworld run tp Essai 8 -60 2 0 0"); time.sleep(3); r = attendre(lambda: "ouverte" in rcon("b", f"execute in minecraft:overworld positioned {px} -60 8 rotated 0 0 run nexus porte paire {i} minecraft:overworld {px} -60 8"), 25); rcon("b", f"execute in minecraft:overworld run tp Essai {px} -60 5.5 0 4"); time.sleep(4); photo("retour"); rcon("b", f"execute in minecraft:overworld run tp Essai {px} -60 8"); return r
if SOLO and not os.environ.get("PRESSE"): ok("son jeu y est aussi", attendre(lambda: "Échangé avec" in journal(), 80)); time.sleep(3); photo("labas")   # PRESSE=1 : il repart avant d'avoir fini d'arriver
ok("une porte du retour", retour(ia, 12))
if SOLO:
    ok("il rentre dans son solo", attendre(lambda: not la("b"), 40)); ok("sans rater la porte", "raté" not in journal() and attendre(lambda: journal().count("Échangé avec") >= 2, 40)); time.sleep(4); photo("rentre"); ok("son jeu tient", vivant()); fin(); attendre(lambda: not vivant(), 40); b = gzip.decompress((JEU / "saves/essai/level.dat").read_bytes()); i = b.find(b"\x09\x00\x09Inventory"); t = b[i:]
    ok("dans sa sauvegarde : ses diamants, et rien de là-bas", b"minecraft:diamond" in t and OBJET.encode() not in t, t[:900])
else:
    vital("il revient chez Alice", attendre(lambda: la("a") and not la("b"), 60)); time.sleep(3); i = sac("a"); ok("il y retrouve ses sept diamants, et rien de là-bas", "diamond" in i and "count: 7" in i and i.count("Slot") == 1, i); photo("alice")
    ok("la porte se rouvre", porte("a", ib, 16, DIM)); rcon("a", "tp Essai 16 -60 5.5 0 4"); time.sleep(3); rcon("a", "tp Essai 16 -60 8"); vital("il y retourne", attendre(lambda: la("b") and not la("a"), 60)); time.sleep(3); i = sac("b"); ok("ce qu'il avait pris là-bas l'attendait, dans le coffre aussi", i.count(f'id: "{OBJET}"') == 2 and "nexus:origine" not in i and "count: 5" in i and "count: 3" in i, i); photo("encore")
finir()
