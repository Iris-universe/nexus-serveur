#!/usr/bin/env python3
"""Le sac suit le joueur, quoi qu'il arrive aux univers : un vrai jeu, deux serveurs, et tout ce qui peut casser.
  essai-sac.py pannes      porte, menu, renvoi (2 min)
  essai-sac.py echange     serveur tué en plein échange avec un coffre (2 min)
  essai-sac.py coupures    serveur gelé en plein passage, mort là-bas, monde effacé (2 min)
  essai-sac.py machines    deux ordinateurs, un univers injoignable puis revenu, un vieux sac rejoué, les deux en même temps (3 min)
  essai-sac.py creatif     l'écran du créatif avec de vrais clics : déplacer garde la signature, copier non ; images des infobulles dans /tmp/nexus-vue (2 min)
  essai-sac.py anciens JAR les sacs restés ailleurs/, rendus/ et partis/ avec le mod d'avant (JAR), récupérés par celui-ci (2 min)
Mêmes conditions que essai-voyage.py, plus portablemc (voir vrai-client.sh). BANC=n : un autre jeu de ports."""
import importlib.util, json, os, re, shutil, signal, subprocess, sys, time
from pathlib import Path
R = Path(__file__).resolve().parent; s = importlib.util.spec_from_file_location("ev", R / "essai-voyage.py"); E = importlib.util.module_from_spec(s); s.loader.exec_module(E); rcon, ok, attendre, S = E.rcon, E.ok, E.attendre, E.S
C = Path.home() / f".cache/nexus-client/sac{E.N or ''}"; V = Path("/tmp/nexus-vue"); V.mkdir(exist_ok=True)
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
    fermer(m, True); subprocess.Popen([R / "vrai-client.sh"], env={**os.environ, "SEUL": "1", "JEU": str(C / m), "JOURNAL": f"sac{E.N}{m}", "PORT": str(S[q][1]), "MEMOIRE": "-Xmx1300M", "FPS": "10"}, start_new_session=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    if attend and not attendre(lambda: la(q), 90): print((V / f"sac{E.N}{m}.log").read_text(errors="replace")[-1500:]); fin(f"le jeu {m} n'entre pas chez {q}")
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
def signes(q):
    """Honnête : tout ce qui vient de l'autre univers le dit encore, chaque exemplaire a son numéro, et rien n'est « copie »."""
    r = rcon(q, "data get entity Essai Inventory") + rcon(q, "data get entity Essai EnderItems"); l = E.cachets(r)[0]; return [x for x in l if "n: [L" not in x and "r: [L" not in x or re.search(r"\bx: [4-7]\b", x)], len(l)
def fin(non=None, trop=False):
    if non: ok(non, False)
    for q in S:
        if E.P[q].poll() is None: print(f"  numéros chez {q} :", rcon(q, "nexus essai numeros").strip())
        x = [l for l in journal(q).splitlines() if "exemplaires en trop" in l]; trop or ok(f"aucune signature perdue chez {q}", not x, x)
    for m in "AB": fermer(m, True)
    [p.send_signal(signal.SIGCONT) or p.kill() for p in E.P.values() if p.poll() is None]
    for q in S:
        e = [l for l in journal(q).splitlines() if ("/ERROR]" in l or "Exception" in l) and not re.search("No key layers|ConnectException|on redemande|HttpTimeout|HttpConnectTimeout|Exception caught in connection|Connection reset by peer|Sac illisible|pas encore rendu", l)] if (E.D / q / "sortie.log").exists() else []; ok(f"journal de {q} sans erreur", not e, "\n".join(e[:6]))
    print(f"{len(E.FAUTES)} échec(s), {time.time() - t0:.0f} s"); sys.exit(bool(E.FAUTES))

def pannes():
    lancer(); ouvrir("A", "a"); print(f"dans le jeu en {time.time() - t0:.0f} s"); rcon("a", "gamemode survival Essai", "clear Essai", *PLEIN); s0 = sac("a"); ok("le sac d'essai est complet", s0[0].count("Slot") == 5 and "emerald" in s0[1] and "12" in s0[2], s0)
    # --- la porte, puis le menu depuis le Néant
    ok("il arrive par la porte", porte("a", "b")); ok("tout de suite avec tout son sac", attendre(lambda: sac("b") == s0, 1), f"\n{s0}\n{sac('b')}"); ok("chaque objet dit d'où il vient", signes("b") == ([], 6), signes("b")); ok("dans la bonne dimension", "neant:neant" in rcon("b", "data get entity Essai Dimension")); ok("et n'est plus au départ", attendre(lambda: not la("a"), 5))
    rcon("b", "give Essai apple 5"); time.sleep(1.5); t = menu("b", "a"); ok("sorti du Néant par le menu", t); s1 = sac("a"); ok("avec son sac et ses pommes, à l'instant même", s1[1:] == s0[1:] and "apple" in s1[0] and "Lame" in s1[0], s1); print(f"  {t:.1f} s")
    rcon("a", "clear Essai apple"); ok("rien d'autre n'a bougé", sac("a") == s0, sac("a")); menu("a", "b"); ok("et il retourne au Néant avec", attendre(lambda: sac("b") == s0, 1), sac("b")); time.sleep(6); ok("toujours signé, vérifié", signes("b") == ([], 6) and "x: 1" not in rcon("b", "data get entity Essai Inventory"), signes("b"))
    # --- renvoyé juste après avoir reçu quelque chose : la dernière seconde est du voyage
    rcon("b", "give Essai gold_ingot 6", "kick Essai"); ouvrir("A", "a"); ok("renvoyé à l'instant d'un cadeau : il l'a", a("a", "gold_ingot") == 6 and "Lame" in sac("a")[0], sac("a")); rcon("a", "clear Essai gold_ingot"); time.sleep(1.5); menu("a", "b")
    fin()

def echange():
    lancer(); ouvrir("A", "a"); print(f"dans le jeu en {time.time() - t0:.0f} s"); rcon("a", "gamemode survival Essai", "clear Essai", *PLEIN); s0 = sac("a"); ok("il arrive au Néant", porte("a", "b")); rcon("b", "execute in neant:neant run setblock 8 66 12 chest"); N = "execute in neant:neant run "
    # --- l'autre serveur meurt pendant qu'il y est, au milieu d'un échange avec un coffre
    rcon("b", "give Essai iron_ingot 40"); time.sleep(1.5); rcon("b", "save-all flush"); time.sleep(1)
    for i in range(6): rcon("b", "clear Essai iron_ingot 3", N + f"item replace block 8 66 12 container.{i} with iron_ingot 3"); time.sleep(.3)
    time.sleep(1.2); E.tuer("b"); ouvrir("A", "a"); s1 = sac("a"); ok("serveur tué : il a tout, tout de suite", s1[1:] == s0[1:] and "Lame" in s1[0] and a("a", "iron_ingot") == 22, s1); ok("et rien ne le prive", "encore dans" not in journal("a"))
    rcon("a", "clear Essai iron_ingot 2"); relancer("b"); ok("l'autre revient en arrière avec ses coffres : le compte y est", attendre(lambda: a("a", "iron_ingot") + coffre("b", "iron_ingot", N + "data get block 8 66 12 Items") == 38, 45), f"{a('a', 'iron_ingot')} + {coffre('b', 'iron_ingot')}"); time.sleep(12); ok("et il y reste", a("a", "iron_ingot") + coffre("b", "iron_ingot", N + "data get block 8 66 12 Items") == 38, f"{a('a', 'iron_ingot')} + {coffre('b', 'iron_ingot')}"); print("  sac", a("a", "iron_ingot"), "coffre", coffre("b", "iron_ingot", N + "data get block 8 66 12 Items")); rcon("a", "clear Essai iron_ingot"); ok("le reste est intact", sac("a") == s0, sac("a"))
    fin()

def coupures():
    lancer(); ouvrir("A", "a"); print(f"dans le jeu en {time.time() - t0:.0f} s"); rcon("a", "gamemode survival Essai", "clear Essai", *PLEIN); s0 = sac("a")
    # --- gelé (coupé du réseau) pendant le passage, puis pendant qu'on joue ailleurs
    os.kill(E.P["b"].pid, signal.SIGSTOP); rcon("a", "kill @e[type=nexus:porte]"); rcon("a", "execute positioned 8 100 8 run nexus porte tablette neant neant:neant 8 -9999 8"); time.sleep(2.5); rcon("a", "tp Essai 8 100 8"); r = attendre(lambda: "Départ de Essai" in journal("a").split("Sac de Essai")[-1], 8)
    ok("l'autre gelé en plein passage : il garde tout ici", attendre(lambda: sac("a") == s0, 25), sac("a")); print("  parti puis revenu :", bool(r)); os.kill(E.P["b"].pid, signal.SIGCONT); time.sleep(3); ok("toujours là quand l'autre se réveille", sac("a") == s0 and la("a"), sac("a"))
    # --- la mort : ce qui tombe tombe là-bas
    ok("il repart", menu("a", "b")); time.sleep(1.5); rcon("b", "kill Essai"); time.sleep(2.5); n = E.combien("b", "@e[type=item]"); s1 = sac("b"); ok("mort : tout est tombé là-bas", n >= 5 and "Slot" not in s1[0] and "emerald" in s1[1], f"{n} {s1}"); rcon("b", "kill @e[type=experience_orb]"); xp = sac("b")[2]; print("  niveau après la mort, orbes ramassés compris :", xp); menu("b", "a"); s1 = sac("a"); ok("et le sac est ce qu'il est après la mort", "Slot" not in s1[0] and "emerald" in s1[1] and s1[2] == xp, s1); ok("vivant", "20" in rcon("a", "data get entity Essai Health"))
    # --- l'autre monde effacé pour toujours
    rcon("a", *PLEIN); time.sleep(1.5); menu("a", "b"); rcon("b", "give Essai apple 2"); time.sleep(1.5); E.tuer("b"); shutil.rmtree(E.D / "b/world"); shutil.rmtree(E.D / "b/nexus"); ouvrir("A", "a"); s1 = sac("a"); ok("monde effacé : le sac est là", "Lame" in s1[0] and a("a", "apple") == 2 and "emerald" in s1[1], s1)
    relancer("b"); rcon("b", "forceload add 0 0 15 15"); s1 = sac("a"); menu("a", "b"); time.sleep(1); ok("et le monde neuf l'accueille pareil", sac("b") == s1, sac("b")); time.sleep(6); ok("signé pareil", signes("b")[1] >= 6 and not signes("b")[0], signes("b")); fin()

def machines():
    lancer(); ouvrir("A", "a"); rcon("a", "gamemode survival Essai", "clear Essai", "give Essai diamond 20", "give Essai iron_sword[damage=3] 1"); time.sleep(1.5); menu("a", "b"); rcon("b", "give Essai apple 7", "clear Essai diamond 5", "item replace block 8 -60 12 container.0 with diamond 5"); time.sleep(2)
    ici = lambda q: (a(q, "diamond"), a(q, "apple"), a(q, "iron_sword")); ok("machine A : chez b", ici("b") == (15, 7, 1), ici("b")); fermer("A"); attendre(lambda: not la("b"), 15)
    # --- la machine B n'a rien : l'autre univers le dit
    ouvrir("B", "a"); ok("machine B, jamais vue : le sac de b arrive", attendre(lambda: ici("a") == (15, 7, 1), 5), ici("a")); rcon("a", "clear Essai apple 2"); time.sleep(1.5)
    # --- b injoignable : B joue avec ce qu'elle a, puis b revient
    menu("a", "b"); rcon("b", "clear Essai diamond 10", "item replace block 8 -60 12 container.1 with diamond 10", "give Essai iron_sword[damage=50,custom_name='\"Deux\"'] 1"); time.sleep(1.5); ok("B range 10 diamants chez b", ici("b") == (5, 5, 2), ici("b")); fermer("B"); rcon("b", "save-all flush"); E.tuer("b")
    ouvrir("A", "a"); r = ici("a"); ok("machine A, b éteint : elle a tout de suite un sac", r[0] >= 15 and r[1] >= 5, r); print("  en attendant b :", r); rcon("a", "clear Essai apple 3", "clear Essai diamond 12", "item replace entity Essai enderchest.0 with emerald 4"); time.sleep(1.5); relancer("b")
    ok("b revient : chaque chose comptée une fois, l'épée de B est là", attendre(lambda: ici("a") == (0, 2, 2), 45), ici("a")); ok("la bonne épée", "Deux" in sac("a")[0], sac("a")); ok("ce qu'il a gagné entre-temps reste", "emerald" in sac("a")[1]); rcon("a", "give Essai diamond 10"); time.sleep(2.5); ok("7 diamants avaient servi deux fois : repris, une fois", a("a", "diamond") == 3, a("a", "diamond")); time.sleep(12); ok("et une seule", a("a", "diamond") == 3, a("a", "diamond"))
    # --- un vieux sac rejoué
    p = next((C / "A/nexus/sacs").glob("*.sac")); vieux = p.read_bytes(); rcon("a", "clear Essai diamond", "item replace block 8 -60 12 container.5 with diamond 3"); time.sleep(2); ok("le fichier suit", p.read_bytes() != vieux); fermer("A"); p.write_bytes(vieux); ouvrir("A", "a"); ok("vieux sac rejoué là où un plus récent a été vu : refusé", a("a", "diamond") == 0, ici("a"))
    fermer("A"); p.write_bytes(vieux); ouvrir("A", "b"); ok("et ailleurs, repris dès qu'on sait", attendre(lambda: a("b", "diamond") == 0, 12), ici("b")); fermer("A"); q = bytearray(p.read_bytes()); q[-20] ^= 1; p.write_bytes(q); ouvrir("A", "a"); ok("fichier abîmé : l'univers donne ce qu'il sait", ici("a") == (0, 2, 2), ici("a"))
    # --- les deux ordinateurs en même temps
    rcon("a", "give Essai gold_ingot 8"); time.sleep(1.5); ouvrir("B", "b"); ok("les deux en même temps : B a aussi le sac", attendre(lambda: a("b", "gold_ingot") == 8, 12)); rcon("a", "clear Essai gold_ingot 5"); rcon("b", "clear Essai gold_ingot 2"); ok("ce qui sert d'un côté disparaît de l'autre", attendre(lambda: a("a", "gold_ingot") == 1 and a("b", "gold_ingot") == 1, 25), (a("a", "gold_ingot"), a("b", "gold_ingot"))); fin(trop=True)

def creatif():
    lancer(); ouvrir("A", "a"); rcon("a", "gamemode survival Essai", "clear Essai", *["item replace entity Essai hotbar." + x for x in ("0 with diamond 40", "1 with iron_sword", "2 with golden_apple 3", "3 with shulker_box[container=[{slot:0,item:{id:'minecraft:emerald',count:5}}]]")]); time.sleep(1.5); ok("chez b", menu("a", "b")); time.sleep(6)
    def x(*c): subprocess.run(["xdotool", *map(str, c)], env={**os.environ, "DISPLAY": ":" + os.environ.get("ECRAN", "93")}, check=True, stdout=subprocess.DEVNULL); time.sleep(.45)
    def case(i, g=222, h=112, sx=9, sy=112): x("mousemove", 2 * (g + sx + 18 * i + 8), 2 * (h + sy + 8)) # rangée du bas, écran du créatif
    def clic(i, b=1): case(i); x("click", b)
    def photo(n): time.sleep(.5); subprocess.run(["ffmpeg", "-loglevel", "error", "-y", "-f", "x11grab", "-video_size", "1280x720", "-i", ":" + os.environ.get("ECRAN", "93"), "-frames:v", "1", V / f"origine-{n}.png"])
    def pile(i): r = rcon("b", f"data get entity Essai Inventory[{{Slot:{i}b}}]"); k = E.cachets(r)[0]; m = re.search(r"count: (\d+)", E.cachets(r)[1]); return (int(m[1]) if m else 0, bool(k))
    x("mousemove", 640, 300); x("click", 1); rcon("b", "gamemode creative Essai"); time.sleep(1); x("key", "e"); time.sleep(1.2); photo("creatif")
    clic(0); clic(5); time.sleep(.6); ok("déplacée dans l'écran du créatif : toujours signée", (pile(0), pile(5)) == ((0, False), (40, True)), (pile(0), pile(5)))
    clic(5, 3); clic(6); clic(7); time.sleep(.6); print("  partagée :", pile(5), pile(6), pile(7)); ok("partagée au clic droit : rien de perdu, tout est signé", sum(pile(i)[0] for i in (5, 6, 7)) == 40 and all(pile(i)[1] for i in (5, 6, 7) if pile(i)[0]), [pile(i) for i in (5, 6, 7)])
    clic(1, 2); clic(8); time.sleep(.6); ok("copiée au clic molette : la copie n'est pas signée, l'épée oui", (pile(1), pile(8)) == ((1, True), (1, False)), (pile(1), pile(8))); clic(3, 2); clic(4); time.sleep(.6); ok("une boîte copiée : ni elle ni ce qu'elle contient", (pile(3), pile(4)) == ((1, True), (1, False)), (pile(3), pile(4)))
    x("key", "e"); rcon("b", "gamemode survival Essai", "enchant Essai sharpness 1"); time.sleep(1); x("key", "e"); time.sleep(1)
    for n, i in (("signee", 5), ("epee", 1), ("copie", 8)): case(i, 232, 97, 8, 142); photo(n)
    x("key", "e"); E.tuer("a"); ok("l'origine éteinte, il a toujours tout, signé", signes("b")[1] >= 5 and not signes("b")[0], signes("b")); fin()

def anciens(jar):
    P = lambda q, d: E.D / q / "world/nexus_voyages" / d; neuf = max((R.parent / "mod/build/libs").glob("nexus-*.jar"), key=os.path.getmtime); os.environ["JAR"] = jar; lancer(jar); ouvrir("A", "a"); rcon("a", "gamemode survival Essai", "clear Essai", *PLEIN); s0 = sac("a")
    ok("mod d'avant : il est au Néant avec son sac", porte("a", "b") and attendre(lambda: sac("b") == s0, 10), sac("b")); time.sleep(2); fermer("A"); attendre(lambda: not la("b"), 10)
    # b a rendu le sac, mais la réponse se perd : il n'est plus que dans rendus/
    rcon("b", "nexus essai perdre"); ouvrir("A", "a"); ok("sac rendu, réponse perdue", attendre(lambda: list(P("b", "rendus").glob("*.nbt")), 20)); ok("il joue les mains vides", "Slot" not in sac("a")[0]); rcon("a", "give Essai apple 5"); time.sleep(1); fermer("A"); attendre(lambda: not la("a"), 10); [rcon(q, "save-all flush") for q in S]; [E.tuer(q) for q in S]; print("  ", [x.name for q in S for d in ("ailleurs", "rendus") for x in P(q, d).iterdir()])
    def passer():
        for q in S: [x.unlink() for x in (E.D / q / "mods").glob("nexus-*")]; shutil.copy(neuf, E.D / q / "mods")
    passer(); os.environ.pop("JAR"); relancer("a", "b"); ouvrir("A", "a"); f = lambda: (lambda s: s[2] == s0[2] and "Lame" in s[0] and "balise" in s[0] and (s[0] + s[1]).count("Slot") == 7 and (s[0] + s[1]).count("count: 9") == 1 and a("a", "apple") == 5)(sac("a")); ok("mod neuf : le sac perdu en route est revenu, avec les pommes", attendre(f, 25), sac("a")); time.sleep(12); ok("une seule fois", f(), sac("a")); ok("plus rien dans ailleurs/ ni rendus/", not list(P("a", "ailleurs").iterdir()) and not list(P("b", "rendus").glob("*.nbt"))); fin()

if __name__ == "__main__":
    t0 = time.time(); x = sys.argv[1:]
    if not x or x[0] not in ("pannes", "echange", "coupures", "machines", "creatif", "anciens"): sys.exit(__doc__)
    globals()[x[0]](*x[1:])
