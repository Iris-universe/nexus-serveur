#!/usr/bin/env python3
"""La preuve du voyage : deux serveurs (univers atelier et neant), un objet et des mobs qui passent, des pannes en plein passage.
  essai-voyage.py [--garder]     il faut /tmp/nexus-inst/serveur (NeoForge installé) et les deux univers à côté de ce dépôt ; environ 2 min
  BANC=1, 2… : un autre banc (ports et dossier à lui), pour lancer deux essais à la fois"""
import json, os, re, secrets, shutil, signal, socket, struct, subprocess, sys, time
from pathlib import Path
R = Path(__file__).resolve().parent.parent; NF = Path(os.environ.get("NF", "/tmp/nexus-inst/serveur")); N = int(os.environ.get("BANC", "0")); D = Path(f"/tmp/nexus-voyage{N or ''}"); ESSAI = f"-Dnexus.essai.voyage=banc{N}"; JAVA = "/usr/lib/jvm/java-21-openjdk-amd64/bin/java"
S = {"a": ("atelier", 26411 + 100 * N, 26401 + 100 * N, 26421 + 100 * N), "b": ("neant", 26412 + 100 * N, 26402 + 100 * N, 26422 + 100 * N)}; P = {}; FAUTES = []
def rcon(q, *cmds):
    s = socket.create_connection(("127.0.0.1", S[q][2]), 20); s.settimeout(30); f = s.makefile("rb")
    def env(t, x): b = struct.pack("<ii", 1, t) + x.encode() + b"\0\0"; s.sendall(struct.pack("<i", len(b)) + b); n = struct.unpack("<i", f.read(4))[0]; return f.read(n)[8:-2].decode()
    env(3, "essai"); r = [env(2, c) for c in cmds]; s.close(); return r if len(r) > 1 else r[0]
def preparer():
    subprocess.run(["pkill", "-9", "-f", ESSAI[1:]])
    while subprocess.run(["pgrep", "-f", ESSAI[1:]], capture_output=True).stdout: time.sleep(.3)
    shutil.rmtree(D, ignore_errors=True); cle = secrets.token_hex(32); jar = max((R / "mod/build/libs").glob("nexus-*.jar"), key=os.path.getmtime)
    for q, (u, port, rc, web) in S.items():
        d = D / q; (d / "mods").mkdir(parents=True); (d / "libraries").symlink_to(NF / "libraries"); shutil.copy(jar, d / "mods"); (d / "eula.txt").write_text("eula=true\n"); autre = "b" if q == "a" else "a"
        (d / "server.properties").write_text(f"online-mode=false\nserver-ip=127.0.0.1\nserver-port={port}\nenable-rcon=true\nrcon.port={rc}\nrcon.password=essai\nlevel-type=minecraft\\:flat\nspawn-protection=0\nview-distance=4\nsimulation-distance=4\nspawn-monsters=false\ngenerate-structures=false\npause-when-empty-seconds=0\n")
        (d / "voisins.json").write_text(json.dumps({"port": web, "voisins": {S[autre][0]: {"url": f"http://127.0.0.1:{S[autre][3]}", "cle": cle}}}))
        subprocess.run([sys.executable, R / "outils/univers.py", "poser", R.parent / f"univers-{u}", d], check=True, stdout=subprocess.DEVNULL)
def lancer(q):
    d = D / q; a = next((NF / "libraries/net/neoforged/neoforge").glob("*/unix_args.txt"))
    P[q] = subprocess.Popen([JAVA, ESSAI, "-Xmx1200M", "-XX:+UseSerialGC", f"@{a}", "nogui"], cwd=d, stdout=open(d / "sortie.log", "a"), stderr=subprocess.STDOUT, preexec_fn=lambda: os.nice(5))
def pret(q, t=100):
    f = time.time() + t
    while time.time() < f:
        try: rcon(q, "list"); return
        except OSError: time.sleep(1)
        if P[q].poll() is not None: break
    print((D / q / "sortie.log").read_text()[-3000:]); sys.exit(f"✗ {q} pas parti")
def attendre(f, t=30):
    x = time.time() + t
    while time.time() < x:
        r = f()
        if r: return r
        time.sleep(.5)
    return f()
def ok(nom, v, plus=""): print("✓" if v else "✗", nom, plus if not v else ""); v or FAUTES.append(nom)
def combien(q, sel):
    r = rcon(q, f"execute if entity {sel}"); m = re.search(r"count: (\d+)", r); return int(m.group(1)) if m else 0
def tuer(q, *s): os.kill(P[q].pid, signal.SIGKILL); P[q].wait()
MONDE, NEANT = "minecraft:overworld", "neant:neant"
def dans(dim, c): return f"execute in {dim} positioned 8 80 8 run {c}"
def porte(q, dim, sorte, univers, vers, x=8, y=80, z=8): return rcon(q, f"execute in {dim} positioned {x} {y} {z} run nexus porte {sorte} {univers} {vers} 8 -9999 8")
def propre():
    for q in S: rcon(q, "kill @e[type=!player]"); rcon(q, "kill @e[type=!player]")
def objet(q, dim, x): rcon(q, f"execute in {dim} run summon item 8 81 8 {{Item:{x},NoGravity:1b,PickupDelay:40}}")
def ferme(q): rcon(q, "kill @e[type=nexus:porte]")
def item(q, x): return f"@e[type=item,nbt={{Item:{{id:\"{x}\"}}}}]"
if __name__ == "__main__":
    t0 = time.time(); preparer(); lancer("a"); lancer("b"); pret("a"); pret("b")
    for q in S: rcon(q, "gamerule doMobSpawning false", "gamerule doDaylightCycle false", "time set 18000", "forceload add 0 0 15 15", "execute in neant:neant run forceload add 0 0 15 15")
    print(f"prêts en {time.time() - t0:.0f} s")
    # --- l'accès
    attendre(lambda: "ouverte" in porte("a", MONDE, "tablette", "neant", NEANT), 25); ferme("a")
    r = porte("a", MONDE, "simple", "neant", NEANT); ok("une porte simple n'entre pas dans le Néant (autre machine)", "tablette" in r, r)
    r = porte("b", NEANT, "simple", "atelier", MONDE); ok("une porte simple ne s'allume pas dans le Néant (autre machine)", "tablette" in r, r)
    r = porte("a", MONDE, "simple", "ici", NEANT); ok("pareil sur la même machine : entrer", "tablette" in r, r)
    r = porte("a", NEANT, "simple", "ici", MONDE); ok("pareil sur la même machine : sortir", "tablette" in r, r)
    ici = lambda dim, tag: "passed" in rcon("a", f"execute in {dim} if entity @e[tag={tag},distance=0..]").lower()
    for nom, de, vers, tag in (("aucun autre chemin pour entrer (téléportation)", MONDE, NEANT, "triche"), ("ni pour sortir", NEANT, MONDE, "coince")):
        rcon("a", f"execute in {de} run summon pig 8 80 8 {{NoGravity:1b,Tags:[\"{tag}\"]}}"); attendre(lambda: ici(de, tag)); time.sleep(1); rcon("a", f"execute as @e[tag={tag}] in {vers} run tp @s 8 100 8"); time.sleep(.5); ok(nom, ici(de, tag) and not ici(vers, tag))
    propre()
    # --- l'aller
    BAL = '{id:"nexus:piece",count:3,components:{"nexus:piece":"atelier:balise","minecraft:custom_name":\'"Ma balise"\'}}'
    porte("a", MONDE, "tablette", "neant", NEANT); objet("a", MONDE, BAL); B = item("b", "nexus:piece")
    ok("un objet arrive", attendre(lambda: combien("b", B) == 1)); ok("et n'est plus au départ", combien("a", item("a", "nexus:piece")) == 0)
    rcon("a", dans(MONDE, "summon sheep 8 80 8 {Color:6b,CustomName:'\"Rosa\"',NoGravity:1b,Health:5f}"), dans(MONDE, "summon zombie 8 80 8 {NoGravity:1b,Tags:[\"zed\"],PersistenceRequired:1b,HandItems:[{id:\"diamond_sword\",count:1,components:{\"minecraft:damage\":7}},{}]}"))
    ok("un mouton arrive tel quel (rien de prévu pour lui)", attendre(lambda: combien("b", "@e[type=sheep,nbt={Color:6b}]") == 1)); ok("un zombie prend un corps du Néant", attendre(lambda: combien("b", "@e[type=nexus:corps]") == 1)); ok("ils ne sont plus au départ", combien("a", "@e[type=sheep]") + combien("a", "@e[type=zombie]") == 0)
    r = rcon("b", "data get entity @e[type=nexus:corps,limit=1] piece"); ok("il garde son identité", "minecraft:zombie" in r, r)
    # --- le retour
    ferme("a"); time.sleep(2.5); ok("la porte du retour s'ouvre", attendre(lambda: "ouverte" in porte("b", NEANT, "tablette", "atelier", MONDE), 25), porte("b", NEANT, "tablette", "atelier", MONDE)); rcon("b", *[f"execute in {NEANT} run tp @e[type={t}] 8 80.5 8" for t in ("item", "sheep", "nexus:corps")])
    ok("la balise revient intacte (nom, nombre)", attendre(lambda: combien("a", '@e[type=item,nbt={Item:{id:"nexus:piece",count:3,components:{"nexus:piece":"atelier:balise"}}}]') == 1) and "Ma balise" in rcon("a", 'data get entity @e[type=item,nbt={Item:{count:3}},limit=1] Item'))
    ok("le zombie redevient un zombie, avec son épée usée", attendre(lambda: combien("a", '@e[type=zombie,tag=zed]') == 1) and "damage\": 7" in rcon("a", "data get entity @e[type=zombie,limit=1] HandItems"), rcon("a", "data get entity @e[type=zombie,limit=1]"))
    ok("le mouton rose revient avec sa vie", attendre(lambda: combien("a", "@e[type=sheep,nbt={Color:6b,Health:5f}]") == 1)); ok("rien n'est resté dans le Néant", combien("b", "@e[type=!nexus:porte,type=!player]") == 0); propre()
    # --- un objet d'un mod inconnu
    time.sleep(1); porte("b", NEANT, "tablette", "atelier", MONDE)
    # --- sur la même machine
    porte("a", MONDE, "tablette", "ici", NEANT); rcon("a", dans(MONDE, "summon chicken 8 80 8 {NoGravity:1b,Tags:[\"poule\"]}")); ok("même machine : la poule prend un corps", attendre(lambda: combien("a", "@e[type=nexus:corps]") == 1)); ferme("a"); time.sleep(2.5)
    porte("a", NEANT, "tablette", "ici", MONDE); rcon("a", f"execute in {NEANT} run tp @e[type=nexus:corps] 8 80.5 8"); ok("et redevient une poule", attendre(lambda: combien("a", "@e[type=chicken,tag=poule]") == 1 and combien("a", "@e[type=nexus:corps]") == 0)); propre()
    # --- fermer une porte ferme son double
    np = lambda q, d: "passed" in rcon(q, f"execute in {d} if entity @e[type=nexus:porte,distance=0..]").lower(); ferme("a"); ferme("b"); time.sleep(1)
    for de, da, vers, dv, u in (("a", MONDE, "b", NEANT, "neant"), ("b", NEANT, "a", MONDE, "atelier")):
        porte(de, da, "paire", u, dv); ok("la porte et son double", attendre(lambda: np(de, da) and np(vers, dv), 10)); rcon(de, f"execute in {da} run nexus essai fermer"); ok("fermée d'un côté : l'autre machine ferme la sienne", attendre(lambda: not np(vers, dv), 8) and not np(de, da))
    porte("a", MONDE, "paire", "neant", NEANT); attendre(lambda: np("b", NEANT), 10); rcon("b", f"execute in {NEANT} run nexus essai fermer"); ok("fermée depuis l'arrivée aussi", attendre(lambda: not np("a", MONDE), 8))
    # --- le portail électrique : cadre de 3 × 3, pupitre en 12 80 5, générateur en 12 80 3
    ferme("a"); ferme("b"); T = [(0, -2), (1, -2), (2, -1), (2, 0), (2, 1), (1, 2), (0, 2), (-1, 2), (-2, 1), (-2, 0), (-2, -1), (-1, -2)]
    rcon("a", *[f"setblock {8 + u} {81 + v} 8 nexus:anneau" for u, v in T], "setblock 12 80 5 nexus:pupitre", "setblock 12 80 3 nexus:generateur"); time.sleep(.5)
    PU = "nexus portail 12 80 5 "; r = rcon("a", PU + "ouvrir neant neant:neant 8 -9999 8"); ok("un portail ne mène pas au Néant", "tablette" in r, r)
    r = rcon("a", PU + "ouvrir neant minecraft:overworld 8 80 8"); ok("sans courant, il ne s'ouvre pas", "courant" in r, r)
    rcon("a", "nexus portail 12 80 3 remplir", "nexus essai cable 12 80 3 12 80 5"); time.sleep(.3); r = rcon("a", PU + "remplir", PU + "ouvrir neant minecraft:overworld 8 80 8"); ok("il s'ouvre vers l'autre machine", "ouvert" in r[1], r)
    ok("avec son double là-bas", attendre(lambda: np("b", MONDE), 10)); t1 = time.time()
    objet("a", MONDE, '{id:"minecraft:gold_ingot",count:3}'); rcon("b", "setblock 8 79 8 stone"); ok("un objet y passe", attendre(lambda: combien("b", item("b", "minecraft:gold_ingot")) == 1, 15))
    rcon("b", "save-all flush"); tuer("b"); lancer("b"); pret("b"); ok("l'autre machine redémarre : le double tient, et un seul", attendre(lambda: combien("b", "@e[type=nexus:porte]") == 1, 25)); time.sleep(max(0, 22 - (time.time() - t1))); ok("toujours un seul après", combien("b", "@e[type=nexus:porte]") == 1, combien("b", "@e[type=nexus:porte]"))
    np2 = lambda q, t: "passed" in rcon(q, f"execute in {MONDE} if entity @e[type=nexus:{t},distance=0..]").lower(); r = rcon("b", "data get entity @e[type=nexus:porte,limit=1]"); print("  double :", r[:400]); rcon("a", "nexus essai parti"); time.sleep(2); ok("pas d'écho tant que le portail tient", not np2("b", "echo")); rcon("a", "setblock 12 80 3 air"); time.sleep(12); ok("courant coupé : il vacille d'abord", np("a", MONDE) and np("b", MONDE)); ok("puis se ferme des deux côtés", attendre(lambda: not np("a", MONDE) and not np("b", MONDE), 30))
    ok("un écho attend là-bas celui qui n'est pas revenu", attendre(lambda: np2("b", "echo"), 15)); rcon("b", "save-all flush"); tuer("b"); lancer("b"); pret("b"); ok("et encore après un redémarrage", attendre(lambda: np2("b", "echo"), 25))
    rcon("b", "nexus essai echo"); ok("touché, il rouvre le portail des deux côtés, sans courant", attendre(lambda: np("a", MONDE) and np("b", MONDE), 8)); t1 = time.time(); objet("b", MONDE, '{id:"minecraft:emerald",count:2}'); time.sleep(5); ok("mais rien d'autre n'y passe", combien("b", item("b", "minecraft:emerald")) == 1 and combien("a", item("a", "minecraft:emerald")) == 0)
    ok("15 s, pas plus", attendre(lambda: not np("a", MONDE) and not np("b", MONDE), 20) and time.time() - t1 < 21, f"{time.time() - t1:.0f} s"); ok("l'écho revient : personne n'est rentré", attendre(lambda: np2("b", "echo"), 15)); propre()
    # --- les pannes
    DIA = '{id:"minecraft:diamond",count:%d}'
    r = attendre(lambda: "ouverte" in porte("a", MONDE, "tablette", "neant", NEANT), 25); ok("la porte se rouvre après la coupure", r, porte("a", MONDE, "tablette", "neant", NEANT)); rcon("b", "nexus essai perdre"); objet("a", MONDE, DIA % 11); ok("réponse perdue : arrivé", attendre(lambda: combien("b", item("b", "minecraft:diamond")) == 1)); time.sleep(6); rcon("b", "nexus essai normal"); time.sleep(9)
    ok("réponse perdue : une seule fois, et le départ le sait", combien("b", item("b", "minecraft:diamond")) == 1 and not list((D / "a/world/nexus_voyages/partis").glob("*.nbt")))
    tuer("b"); objet("a", MONDE, '{id:"minecraft:emerald",count:12}'); time.sleep(1.5); parti = combien("a", item("a", "minecraft:emerald")) == 0; tuer("a"); lancer("a"); lancer("b"); pret("a"); pret("b")
    # b a été tué juste après une arrivée jamais sauvegardée ; a juste après un départ
    ok("les deux serveurs tués : l'objet déjà arrivé est toujours là, une fois", attendre(lambda: combien("b", '@e[type=item,nbt={Item:{count:11}}]') == 1, 25)); n = lambda: combien("b", '@e[type=item,nbt={Item:{count:12}}]') + combien("a", '@e[type=item,nbt={Item:{count:12}}]')
    ok("celui qui partait existe une seule fois", attendre(lambda: n() == 1, 25), n()); time.sleep(6); ok("toujours une seule fois après", n() == 1 and combien("b", '@e[type=item,nbt={Item:{count:11}}]') == 1, f"{n()} parti={parti}")
    propre(); rcon("b", "stop"); P["b"].wait(60); attendre(lambda: "répond pas" in porte("a", MONDE, "tablette", "neant", NEANT), 15); r = porte("a", MONDE, "tablette", "neant", NEANT); ok("destination éteinte : la porte ne s'ouvre pas", "répond pas" in r, r)
    # --- la signature
    import urllib.request, urllib.error
    try: urllib.request.urlopen(urllib.request.Request(f"http://127.0.0.1:{S['a'][3]}/etat", data=b"", method="POST"), timeout=5); c = 200
    except urllib.error.HTTPError as e: c = e.code
    ok("un inconnu sans clé est refusé", c == 403, c)
    if "--garder" not in sys.argv: rcon("a", "stop"); P["a"].wait(60)
    print(f"{len(FAUTES)} échec(s), {time.time() - t0:.0f} s"); sys.exit(bool(FAUTES))
