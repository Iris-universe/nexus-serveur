#!/usr/bin/env python3
"""Chaque univers garde l'inventaire du joueur chez lui, et l'ancien sac commun d'avant la 0.73 se retrouve une seule fois : un vrai jeu, deux serveurs.
  essai-chacun.py porte        passer, revenir, mourir, être renvoyé ; ce qui ne passe pas (2 min)
  essai-chacun.py coupures     serveur gelé en plein passage, tué pendant qu'il y est, monde effacé (2 min)
  essai-chacun.py ici JAR      avec le mod d'avant (JAR, 0.71), il était ici en dernier ; puis celui-ci (2 min)
  essai-chacun.py ailleurs JAR il était parti dans l'autre univers, qui garde encore l'ancienne version quelque temps (3 min)
  essai-chacun.py passage JAR  les deux serveurs et le jeu tués en plein passage ; arrivee : juste à l'arrivée (2 min chacun)
  essai-chacun.py disparu JAR  l'univers où il était n'existe plus, puis revient d'une sauvegarde (3 min)
  essai-chacun.py machines JAR un deuxième ordinateur, qui n'a jamais rien vu (3 min)
Mêmes conditions que essai-voyage.py, plus portablemc (voir vrai-client.sh). BANC=n : un autre jeu de ports, pour en lancer deux à la fois."""
import importlib.util, json, os, re, shutil, signal, subprocess, sys, time
from pathlib import Path
R = Path(__file__).resolve().parent; s = importlib.util.spec_from_file_location("ev", R / "essai-voyage.py"); E = importlib.util.module_from_spec(s); s.loader.exec_module(E); rcon, ok, attendre, S = E.rcon, E.ok, E.attendre, E.S
C = Path.home() / f".cache/nexus-client/chacun{E.N or ''}"; V = Path("/tmp/nexus-vue"); V.mkdir(exist_ok=True)
def la(q):
    try: return "Essai" in rcon(q, "list")
    except OSError: return False
def sans(r): # d'où vient un objet change exprès d'un univers à l'autre
    r = E.cachets(r)[1]; r = re.sub(r"(?<=[{ ]), |, (?=[,}])", "", r); return re.sub(r"components: \{\}, |, components: \{\}", "", r)
def sac(q): return [sans(re.sub(r"^.*?data: ", "", rcon(q, f"data get entity Essai {k}")).strip()) for k in ("Inventory", "EnderItems", "XpLevel")]
def a(q, x): m = re.search(r"Found (\d+)", rcon(q, f"clear Essai {x} 0")); return int(m[1]) if m else 0
def coffre(q, x, c="data get block 8 -60 12 Items"): r = rcon(q, c); return sum(int(n) for n in re.findall(rf'count: (\d+)[^}}]*id: "minecraft:{x}"', r))
def fermer(m, dur=False): subprocess.run(["pkill", "-KILL" if dur else "-TERM", "-f", f"gameDir {C}/{m}( |$)"]); attendre(lambda: subprocess.run(["pgrep", "-f", f"gameDir {C}/{m}( |$)"], capture_output=True).returncode, 20)
def ouvrir(m, q, attend=True):
    fermer(m, True); subprocess.Popen([R / "vrai-client.sh"], env={**os.environ, "SEUL": "1", "JEU": str(C / m), "JOURNAL": f"chacun{E.N}{m}", "PORT": str(S[q][1]), "MEMOIRE": "-Xmx1300M", "FPS": "10"}, start_new_session=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    if attend and not attendre(lambda: la(q), 90): print((V / f"chacun{E.N}{m}.log").read_text(errors="replace")[-1500:]); fin(f"le jeu {m} n'entre pas chez {q}")
def menu(de, vers): t = time.time(); rcon(de, f"transfer 127.0.0.1 {S[vers][1]} Essai"); r = attendre(lambda: la(vers) and not la(de), 40); return r and time.time() - t
def porte(de, vers, attend=True):
    u, dim, sorte = (("neant", "neant:neant", "tablette") if vers == "b" else ("atelier", "minecraft:overworld", "tablette")); ici = re.search(r'"(.*?)"', rcon(de, "data get entity Essai Dimension"))[1]; rcon(de, "kill @e[type=nexus:porte]")
    ok(f"la porte vers {u} s'ouvre", attendre(lambda: "ouverte" in rcon(de, f"execute in {ici} positioned 8 100 8 run nexus porte {sorte} {u} {dim} 8 -9999 8"), 25)); time.sleep(2.5); rcon(de, f"execute in {ici} run tp Essai 8 100 8"); return attend and attendre(lambda: la(vers) and not la(de), 40)
def journal(q): return (E.D / q / "sortie.log").read_text(errors="replace")
def relancer(*q): [E.lancer(x) for x in q]; [E.pret(x) for x in q]
def lancer(jar=None):
    E.preparer(); shutil.rmtree(C, ignore_errors=True)
    for q in S:
        f = E.D / q / "server.properties"; f.write_text(f.read_text() + "accepts-transfers=true\nallow-flight=true\nmax-tick-time=-1\n"); f = E.D / q / "voisins.json"; v = json.loads(f.read_text()); v["public"] = f"127.0.0.1:{S[q][1]}"; f.write_text(json.dumps(v))
        if jar: [x.unlink() for x in (E.D / q / "mods").glob("nexus-*")]; shutil.copy(jar, E.D / q / "mods")
    relancer(*S)
    for q in S: rcon(q, "gamerule doMobSpawning false", "gamerule fallDamage false", "gamerule naturalRegeneration false", "gamerule doImmediateRespawn true", "defaultgamemode survival", "forceload add 0 0 15 15", "execute in neant:neant run forceload add 0 0 15 15", "setblock 8 -60 12 chest", "save-all flush")
PLEIN = [*["item replace entity Essai " + x for x in ('hotbar.3 with diamond_sword[damage=7,custom_name=\'"Lame"\'] 1', 'inventory.5 with nexus:piece[nexus:piece="atelier:balise"] 3', "armor.head with golden_helmet", "weapon.offhand with shield", "enderchest.4 with emerald 9", "hotbar.0 with nexus:cubion[nexus:donnees={dedans:[{id:\"bion_micro\",c:[B;0b,0b,0b,8b]}]}]")], "xp set Essai 12 levels"]
def vide(q): s = sac(q); return "Slot" not in s[0] + s[1] and s[2].strip() in ("0", "")
def tout(s0, extra=0): return lambda q: (lambda s: s[1:] == s0[1:] and s[0].count("Slot") == s0[0].count("Slot") + extra and "Lame" in s[0] and "balise" in s[0])(sac(q))
def fin(non=None):
    if non: ok(non, False)
    for m in "AB": fermer(m, True)
    [p.send_signal(signal.SIGCONT) or p.kill() for p in E.P.values() if p.poll() is None]
    for q in S:
        e = [l for l in journal(q).splitlines() if ("/ERROR]" in l or "Exception" in l) and not re.search("^ +\\d+ fois :|No key layers|ConnectException|on redemande|HttpTimeout|HttpConnectTimeout|Exception caught in connection|Connection reset by peer|ne dit pas s'il a un inventaire", l)] if (E.D / q / "sortie.log").exists() else []; ok(f"journal de {q} sans erreur", not e, "\n".join(e[:6])); print("  ", *[l[l.index("Ancien sac"):] for l in journal(q).splitlines() if "Ancien sac de" in l], sep="\n   ")
    print(f"{len(E.FAUTES)} échec(s), {time.time() - t0:.0f} s"); sys.exit(bool(E.FAUTES))
def debut(jar=None):
    lancer(jar); ouvrir("A", "a"); print(f"dans le jeu en {time.time() - t0:.0f} s"); rcon("a", "gamemode survival Essai", "clear Essai", *PLEIN); time.sleep(1); return sac("a")
def dit(q, ici=False): return rcon(q, "execute as Essai run ancien-sac" + " ici" * ici)

def porte_():
    s0 = debut(); f = E.D / "b/univers/univers.json"; u = json.loads(f.read_text()); u["depart"] = [{"id": "minecraft:bread", "count": 3}, {"id": "nexus:piece", "components": {"nexus:piece": "nexus:sceau"}}]; f.write_text(json.dumps(u)); rcon("b", "save-all flush"); E.tuer("b"); relancer("b"); ok("l'inventaire d'essai est complet", s0[0].count("Slot") == 5 and "emerald" in s0[1] and "12" in s0[2], s0); rcon("a", "effect give Essai speed infinite 1 true", "effect give Essai hunger 8 120 true"); time.sleep(9); vie = lambda q: rcon(q, "data get entity Essai foodLevel"); f0 = re.search(r"data: (\d+)", vie("a"))[1]
    ok("il arrive par la porte", porte("a", "b")); ok("avec seulement ce que cet univers donne au départ", a("b", "bread") == 3 and "nexus:sceau" in sac("b")[0] and sac("b")[0].count("Slot") == 2 and "Slot" not in sac("b")[1] and sac("b")[2].strip() == "0", sac("b")); ok("sans les effets de là-bas, le ventre plein", "speed" not in rcon("b", "data get entity Essai active_effects") and re.search(r"data: 20", vie("b")), vie("b")); ok("dans la bonne dimension", "neant:neant" in rcon("b", "data get entity Essai Dimension")); ok("et n'est plus au départ", attendre(lambda: not la("a"), 5))
    rcon("b", "give Essai apple 5", "xp set Essai 3 levels", "item replace entity Essai enderchest.2 with gold_ingot 8"); time.sleep(1); b0 = sac("b"); t = menu("b", "a"); ok("rentré par le menu : tout ce qu'il avait ici, rien de là-bas", t and sac("a") == s0, sac("a")); ok("sa faim et ses effets aussi", "speed" in rcon("a", "data get entity Essai active_effects") and int(re.search(r"data: (\d+)", vie("a"))[1]) <= int(f0) < 20, (f0, vie("a")))
    menu("a", "b"); ok("il y retourne : ce qu'il avait là-bas, pas une chose de plus", sac("b") == b0, sac("b")); rcon("b", "execute in neant:neant positioned 8 100 8 run nexus porte tablette ici minecraft:overworld 8 -9999 8"); time.sleep(2.5); rcon("b", "execute in neant:neant run tp Essai 8 100 8"); attendre(lambda: "overworld" in rcon("b", "data get entity Essai Dimension"), 8); ok("une autre dimension du même univers : le même inventaire", "overworld" in rcon("b", "data get entity Essai Dimension") and sac("b") == b0, sac("b"))
    time.sleep(3); rcon("b", "execute in minecraft:overworld run tp Essai 90 -60 90"); time.sleep(2); rcon("b", "kill Essai"); time.sleep(2.5); ok("mort là-bas : il y perd ses pommes, et le départ n'est pas donné deux fois", "Slot" not in sac("b")[0] and "gold_ingot" in sac("b")[1], sac("b")); menu("b", "a"); ok("ici, rien n'a bougé, et il est vivant", sac("a") == s0 and not re.search(r"data: 0\.0f", rcon("a", "data get entity Essai Health")), sac("a"))
    # --- ce qui ne passe pas : lancé dans la porte, chargé, monté
    rcon("b", "kill @e[type=item]"); rcon("a", "effect clear Essai", "kill @e[type=nexus:porte]", "tp Essai 20 -60 20"); ok("une porte", attendre(lambda: "ouverte" in rcon("a", "execute positioned 8 100 8 run nexus porte tablette neant neant:neant 8 -9999 8"), 25)); time.sleep(2)
    rcon("a", 'summon item 8 100.5 8 {Tags:[essai],NoGravity:1b,Item:{id:"minecraft:diamond",count:3}}', 'summon donkey 8 100 8 {Tags:[essai],NoGravity:1b,NoAI:1b,Tame:1b,ChestedHorse:1b,Items:[{Slot:0b,id:"minecraft:diamond",count:3}]}', 'summon zombie 8 100 8 {Tags:[essai],NoGravity:1b,NoAI:1b,PersistenceRequired:1b,HandItems:[{id:"minecraft:diamond_sword",count:1},{}]}', "summon chest_minecart 8 100 8 {Tags:[essai],NoGravity:1b}", "summon sheep 8 100 8 {Tags:[nu],NoGravity:1b,NoAI:1b}")
    ok("un mouton passe", attendre(lambda: E.combien("b", "@e[tag=nu]") == 1 and E.combien("a", "@e[tag=nu]") == 0, 15)); time.sleep(4); ok("un objet, un âne chargé, un zombie armé, un wagon-coffre restent", E.combien("a", "@e[tag=essai]") == 4 and E.combien("b", "@e[tag=essai]") == 0 and E.combien("b", "@e[type=item]") == 0, (E.combien("a", "@e[tag=essai]"), E.combien("b", "@e[type=item]")))
    rcon("a", "kick Essai"); ouvrir("A", "a"); ok("renvoyé puis revenu : tout est là", sac("a") == s0, sac("a")); fin()

def coupures():
    s0 = debut(); os.kill(E.P["b"].pid, signal.SIGSTOP); rcon("a", "kill @e[type=nexus:porte]"); rcon("a", "execute positioned 8 100 8 run nexus porte tablette neant neant:neant 8 -9999 8"); time.sleep(2.5); rcon("a", "tp Essai 8 100 8"); r = attendre(lambda: "Départ de Essai" in journal("a"), 8)
    ok("l'autre gelé en plein passage : il reste, avec tout", attendre(lambda: la("a") and sac("a") == s0, 25), sac("a")); print("  parti puis revenu :", bool(r)); time.sleep(12); os.kill(E.P["b"].pid, signal.SIGCONT); time.sleep(4); ok("toujours là quand l'autre se réveille", la("a") and sac("a") == s0, sac("a"))
    ok("il repart", porte("a", "b") if not la("b") else True); rcon("b", "give Essai apple 2", "save-all flush"); time.sleep(1); E.tuer("b"); ouvrir("A", "a"); ok("l'autre serveur tué : ici, tout est là", sac("a") == s0, sac("a")); relancer("b"); ok("il y retourne", attendre(lambda: menu("a", "b"), 60)); ok("et y retrouve ses deux pommes", a("b", "apple") == 2 and sac("b")[0].count("Slot") == 1, sac("b"))
    E.tuer("b"); shutil.rmtree(E.D / "b/world"); shutil.rmtree(E.D / "b/nexus"); ouvrir("A", "a"); ok("l'autre monde effacé : ici, tout est là", sac("a") == s0, sac("a")); relancer("b"); rcon("b", "forceload add 0 0 15 15"); menu("a", "b"); ok("le monde neuf l'accueille les mains vides", vide("b"), sac("b")); menu("b", "a"); ok("et ici, toujours tout", sac("a") == s0, sac("a")); fin()

# --- l'ancien sac commun -------------------------------------------------------------------------------------------------------------
NEUF = lambda: max((R.parent / "mod/build/libs").glob("nexus-*.jar"), key=os.path.getmtime)
def ancien(jar): os.environ["JAR"] = jar; return debut(jar)
def eteindre(dur=False):
    fermer("A", dur); fermer("B", dur)
    for q in S:
        if E.P[q].poll() is None: dur or rcon(q, "save-all flush"); E.tuer(q)
def passer(*q):
    for x in q: [f.unlink() for f in (E.D / x / "mods").glob("nexus-*")]; shutil.copy(NEUF(), E.D / x / "mods")
def neuf(): passer("a", "b"); os.environ.pop("JAR", None)
def ici(jar):
    s0 = ancien(jar); ok("mod d'avant : au Néant avec son sac", porte("a", "b") and attendre(lambda: sac("b")[2] == s0[2] and a("b", "shield") == 1, 10), sac("b")); time.sleep(1.5); menu("b", "a"); time.sleep(1.5); s1 = sac("a"); ok("puis revenu", tout(s0)("a"), s1); fermer("A"); attendre(lambda: not la("a"), 10); eteindre(); neuf(); relancer(*S)
    ouvrir("A", "a"); ok("mod neuf : tout est ici, où il était en dernier", attendre(lambda: "il reste ici" in journal("a"), 12) and sac("a") == s1, sac("a")); ok("chez l'autre : rien", menu("a", "b") and attendre(lambda: vide("b"), 6), sac("b")); print("  ", dit("b")); ok("il ne peut pas le reprendre une deuxième fois", "chez «" in dit("b")); dit("b", True); time.sleep(1); ok("même en insistant", vide("b"), sac("b"))
    rcon("b", "give Essai apple 4"); menu("b", "a"); ok("de retour : tout, une fois", sac("a") == s1, sac("a")); rcon("a", "clear Essai shield"); s2 = sac("a"); fermer("A"); rcon("a", "save-all flush"); E.tuer("a"); relancer("a"); ouvrir("A", "a"); time.sleep(5); ok("après un redémarrage, l'ancien sac ne revient pas", sac("a") == s2, sac("a")); ok("là-bas, ses pommes", menu("a", "b") and a("b", "apple") == 4 and sac("b")[0].count("Slot") == 1, sac("b")); fin()

def ailleurs(jar):
    s0 = ancien(jar); ok("mod d'avant : au Néant avec son sac", porte("a", "b") and attendre(lambda: a("b", "shield") == 1, 10), sac("b")); rcon("b", "give Essai apple 5"); time.sleep(2); s1 = sac("b"); fermer("A"); attendre(lambda: not la("b"), 10); eteindre(); passer("a"); os.environ.pop("JAR"); relancer(*S)
    ouvrir("A", "a"); ok("un seul univers à jour : ici, il n'a rien", attendre(lambda: vide("a"), 8), sac("a")); r = dit("a"); print("  ", r); ok("on lui dit où", "chez «" in r, r); time.sleep(20); r = dit("a", True); print("  ", r); time.sleep(1); ok("l'autre est allumé : pas de copie", vide("a"), (r, sac("a"))); r = rcon("a", "execute positioned 8 100 8 run nexus porte tablette neant neant:neant 8 -9999 8"); time.sleep(3); rcon("a", "tp Essai 8 100 8"); time.sleep(6); ok("vers l'ancienne version, il ne passe pas", la("a") and not la("b"), r)
    rcon("a", "give Essai diamond 2"); rcon("b", "save-all flush"); E.tuer("b"); passer("b"); relancer("b"); ok("l'autre à jour : il y va", attendre(lambda: menu("a", "b"), 60)); ok("et retrouve tout, pommes comprises", attendre(lambda: sac("b") == s1, 10), f"{s1}\n{sac('b')}"); ok("ici, seulement ses deux diamants", menu("b", "a") and a("a", "diamond") == 2 and sac("a")[0].count("Slot") == 1, sac("a")); menu("a", "b"); ok("là-bas, une seule fois", sac("b") == s1, sac("b")); fin()

def passage(jar):
    s0 = ancien(jar); rcon("a", "save-all flush"); rcon("a", "execute positioned 8 100 8 run nexus porte tablette neant neant:neant 8 -9999 8"); attendre(lambda: "ouverte" in rcon("a", "execute positioned 8 100 8 run nexus porte tablette neant neant:neant 8 -9999 8"), 25); time.sleep(2.5); os.kill(E.P["b"].pid, signal.SIGSTOP); rcon("a", "tp Essai 8 100 8"); r = attendre(lambda: "Départ de Essai" in journal("a"), 10); time.sleep(.3); ok("mod d'avant : en plein passage", r); rcon("a", "save-all flush"); eteindre(True)
    neuf(); relancer(*S); ouvrir("A", "a"); time.sleep(6); x, y = sac("a"), dit("a"); print("  ", y); menu("a", "b"); time.sleep(6); z = sac("b"); ok("coupé entre deux mondes : tout, à un seul endroit", (tout(s0)("b"), "Slot" in x[0] + x[1]) == (True, False) or (x == s0 and vide("b")), f"\n{s0}\nici {x}\nlà-bas {z}"); print("  resté", "ici" if x == s0 else "là-bas"); fin()

def arrivee(jar):
    s0 = ancien(jar); rcon("a", "save-all flush"); ok("mod d'avant : au Néant", porte("a", "b")); time.sleep(2.5); eteindre(True) # b n'a encore rien sauvé de lui
    [f.unlink() for f in (E.D / "b/world/playerdata").glob("*.dat*")]; neuf(); relancer(*S); ouvrir("A", "a"); time.sleep(6); ok("tué juste à l'arrivée : ici, plus rien", vide("a"), sac("a")); menu("a", "b"); ok("là-bas, qui avait tout oublié : son jeu l'a gardé", attendre(lambda: tout(s0)("b"), 12), f"{s0}\n{sac('b')}"); menu("b", "a"); ok("une seule fois", vide("a"), sac("a")); fin()

def disparu(jar):
    s0 = ancien(jar); ok("mod d'avant : au Néant avec son sac", porte("a", "b") and attendre(lambda: a("b", "shield") == 1, 10)); rcon("b", "give Essai apple 5"); time.sleep(2); fermer("A"); attendre(lambda: not la("b"), 10); eteindre(); G = E.D / "b.garde"; shutil.rmtree(G, ignore_errors=True); shutil.copytree(E.D / "b/world", G); neuf(); relancer("a")
    ouvrir("A", "a"); ok("ici, sa copie est retirée", attendre(lambda: vide("a"), 8), sac("a")); print("  ", dit("a")); r = dit("a", True); time.sleep(1); s = sac("a"); t = s[0] + s[1]; ok("/ancien-sac ici : tout revient, pommes comprises", a("a", "apple") == 5 and "Lame" in t and "balise" in t and "bion_micro" in t and "emerald" in t and a("a", "shield") == 1 and a("a", "golden_helmet") == 1 and "12" in s[2] and t.count("Slot") == 7, (r, s)); r = dit("a", True); ok("une seule fois", "ici" in r and sac("a") == s, r)
    relancer("b"); ok("l'univers disparu revient d'une sauvegarde : sa copie est retirée", attendre(lambda: menu("a", "b"), 60) and attendre(lambda: vide("b"), 8), sac("b")); menu("b", "a"); ok("et ici, tout est toujours là", sac("a") == s, sac("a")); fin()

def machines(jar):
    s0 = ancien(jar); fermer("A"); attendre(lambda: not la("a"), 10); vieux = next((C / "A/nexus/sacs").glob("*.sac")).read_bytes(); ouvrir("A", "a"); ok("mod d'avant : au Néant avec son sac", porte("a", "b") and attendre(lambda: a("b", "shield") == 1, 10)); rcon("b", "give Essai apple 5"); time.sleep(2); s1 = sac("b"); fermer("A"); attendre(lambda: not la("b"), 10); eteindre(); neuf(); relancer(*S)
    ouvrir("B", "a"); time.sleep(5); ok("un ordinateur qui n'a rien vu : ici, plus rien, il était parti", vide("a"), sac("a")); print("  ", dit("a")); menu("a", "b"); ok("là-bas, tout", attendre(lambda: sac("b") == s1, 10), sac("b")); fermer("B"); attendre(lambda: not la("b"), 10)
    f = next((C / "A/nexus/sacs").glob("*.sac")); f.write_bytes(vieux); ouvrir("A", "a"); time.sleep(6); ok("l'autre ordinateur, avec un vieux sac qui dit « ici » : pas de copie", vide("a"), sac("a")); dit("a", True); time.sleep(1); ok("même en insistant", vide("a"), sac("a")); menu("a", "b"); ok("là-bas, toujours tout, une fois", attendre(lambda: sac("b") == s1, 6), sac("b")); fin()

if __name__ == "__main__":
    t0 = time.time(); x = sys.argv[1:]; F = {"porte": porte_, "coupures": coupures, "ici": ici, "ailleurs": ailleurs, "passage": passage, "arrivee": arrivee, "disparu": disparu, "machines": machines}
    if not x or x[0] not in F: sys.exit(__doc__)
    F[x[0]](*x[1:])
