#!/usr/bin/env python3
"""L'origine des objets et leurs numéros : trois univers, a (forge) fabrique, b (marche) et c (port) reçoivent.
  essai-origine.py honnete     personne ne triche : signatures, commandes de copie, origine éteinte (environ 90 s)
  essai-origine.py pack        mille exemplaires dans les entonnoirs, coffres et distributeurs d'un univers qui a tout le modpack (environ 90 s)
  essai-origine.py tricheur    b a un mod trafiqué, qui recopie tout avec ses numéros et ne dit rien (environ 2 min)
Sans internet. BANC=1… pour un autre jeu de ports : les deux peuvent tourner à la fois."""
import importlib.util, json, re, secrets, shutil, subprocess, sys, time, zipfile
from pathlib import Path
s = importlib.util.spec_from_file_location("v", Path(__file__).with_name("essai-voyage.py")); v = importlib.util.module_from_spec(s); s.loader.exec_module(v); ok, rcon, attendre, M = v.ok, v.rcon, v.attendre, v.MONDE
GARDE = "--garder" in sys.argv and sys.argv.remove("--garder") is None  # mise au point : univers laissés allumés, repris au lancement suivant
QUOI = sys.argv[1] if len(sys.argv) > 1 else ""; QUOI in ("honnete", "tricheur", "pack") or sys.exit(__doc__)
v.D = Path(f"/tmp/nexus-origine{v.N or ''}"); d = 100 * v.N; v.S = {q: (n, 26431 + i + d, 26441 + i + d, 26451 + i + d) for i, (q, n) in enumerate((("a", "forge"), ("b", "marche"), ("c", "port"))[:2 if QUOI == "pack" else 3])}; U = {q: x[0] for q, x in v.S.items()}
def trafiquer(jar, la):
    """Le mod de quelqu'un qui triche : il ne retire aucun cachet, ne compte rien, ne dit rien à personne."""
    J = v.R / "mod/src/main/java/nexus"; T = v.D / "triche"; (T / "s/nexus").mkdir(parents=True); (T / "c").mkdir()
    def refaire(f, *l):
        t = (J / f).read_text()
        for a, b in l: assert a in t, (f, a); t = t.replace(a, b, 1)
        (T / "s/nexus" / f).write_text(t)
    refaire("Numeros.java", ("static boolean marque(ItemStack s) {", "static boolean marque(ItemStack s) { if (true) return false;"), ("static boolean contient(Tag t) {", "static boolean contient(Tag t) { if (true) return false;"))
    refaire("Sejour.java", ("static void tour(MinecraftServer s) {", "static void tour(MinecraftServer s) { if (true) return;"))
    cp = [v.R / "mod/build/classes/java/main", *(v.R / "mod/build/moddev/artifacts").glob("neoforge-*[0-9].jar"), *[p for p in (Path.home() / ".gradle/caches/modules-2").rglob("*.jar") if "sources" not in p.name]]
    r = subprocess.run([v.JAVA.replace("bin/java", "bin/javac"), "-nowarn", "-proc:none", "-d", T / "c", "-cp", ":".join(map(str, cp)), *(T / "s/nexus").glob("*.java")], capture_output=True, text=True); r.returncode and sys.exit(r.stderr[-2000:])
    neufs = {str(p.relative_to(T / "c")): p for p in (T / "c").rglob("*.class")}
    with zipfile.ZipFile(jar) as a, zipfile.ZipFile(la, "w", zipfile.ZIP_DEFLATED) as b:
        for i in a.infolist(): b.writestr(i.filename, neufs[i.filename].read_bytes() if i.filename in neufs else a.read(i))
def preparer():
    subprocess.run(["pkill", "-9", "-f", v.ESSAI[1:]]); time.sleep(1); shutil.rmtree(v.D, ignore_errors=True); jar = max((v.R / "mod/build/libs").glob("nexus-*.jar"), key=lambda p: p.stat().st_mtime); cles = {}
    for q, (n, port, rc, web) in v.S.items():
        x = v.D / q; (x / "mods").mkdir(parents=True); (x / "univers").mkdir(); (x / "libraries").symlink_to(v.NF / "libraries"); (x / "eula.txt").write_text("eula=true\n")
        trafiquer(jar, x / "mods" / jar.name) if q == "b" and QUOI == "tricheur" else shutil.copy(jar, x / "mods")
        if q == "b" and QUOI == "pack": subprocess.run([sys.executable, v.R / "outils/pack.py", "serveur", x / "mods"], check=True, stdout=subprocess.DEVNULL); [p.unlink() for p in (x / "mods").glob("nexus-*") if p.name != jar.name]
        (x / "server.properties").write_text(f"online-mode=false\nserver-ip=127.0.0.1\nserver-port={port}\nenable-rcon=true\nrcon.port={rc}\nrcon.password=essai\nlevel-type=minecraft\\:flat\nspawn-protection=0\nview-distance=3\nsimulation-distance=3\nspawn-monsters=false\ngenerate-structures=false\npause-when-empty-seconds=0\n" + ("difficulty=peaceful\n" if q == "c" else ""))
        subprocess.run([sys.executable, v.R / "outils/univers.py", "nouveau", v.D / f"u-{q}", n, n.capitalize()], check=True, stdout=subprocess.DEVNULL); subprocess.run([sys.executable, v.R / "outils/univers.py", "poser", v.D / f"u-{q}", x], check=True, stdout=subprocess.DEVNULL)
        (x / "voisins.json").write_text(json.dumps({"port": web, "voisins": {v.S[z][0]: {"url": f"http://127.0.0.1:{v.S[z][3]}", "cle": cles.setdefault("".join(sorted(q + z)), secrets.token_hex(32))} for z in v.S if z != q}}))
def pose(q, x): rcon(q, f"execute in {M} run summon item 8 81 8 {{Item:{x},NoGravity:1b,PickupDelay:40}}")
def it(x): return v.item("a", "minecraft:" + x)
def lire(q, x): return rcon(q, f"data get entity {it(x)[:-1]},limit=1] Item") if v.combien(q, it(x)) == 1 else ""
def brut(r): return re.sub(r"^.*?data: ", "", r)
def plages(t): l = [int(x) for x in re.findall(r"(\d+)L", t)]; return [(l[i], l[i + 1]) for i in range(0, len(l), 2)]
def cachet(r):
    """{o, u, e, x…} du premier cachet, et n : combien de numéros."""
    l = v.cachets(r)[0]
    if not l: return {}
    k = dict(re.findall(r'\b([oue]): "([^"]*)"', l[0])); k["x"] = int((re.search(r"\bx: (\d+)", l[0]) or [0, 0])[1]); k["n"] = sum(b - a + 1 for z in re.findall(r"\{[^{}]*\}", l[0][1:]) for a, b in plages((re.search(r"\bn: \[L;([^\]]*)", z) or re.search(r"\br: \[L;([^\]]*)", z))[1])); return k
def passer(de, vers, x, combien=1):
    """Ce qui est posé dans `de` part chez `vers` ; rend ce qui y arrive."""
    avant = v.combien(vers, it(x)); r = attendre(lambda: "ouverte" in v.porte(de, M, "simple", U[vers], M), 25)
    if v.combien(de, it(x)): rcon(de, f"execute as {it(x)} in {M} run tp @s 8 81 8", f"execute as {it(x)} run data merge entity @s {{NoGravity:1b,PortalCooldown:0,Motion:[0d,0d,0d]}}")
    attendre(lambda: v.combien(vers, it(x)) >= avant + combien and v.combien(de, it(x)) == 0, 20); v.ferme(de); return lire(vers, x)
def nette(*q):
    for z in q or v.S: rcon(z, "kill @e[type=!player]")
def tas(q, x):
    """Chaque pile de ce genre posée chez q : (combien, son cachet)."""
    l = []; k = it(x)[:-1] + ",tag=!vu"
    while len(l) < 12 and v.combien(q, k + "]"): r = rcon(q, f"execute as {k},limit=1] run data get entity @s Item"); rcon(q, f"tag {k},limit=1] add vu"); l.append((int(re.search(r"count: (\d+)", v.cachets(r)[1])[1]), cachet(r)))
    rcon(q, "tag @e[tag=vu] remove vu"); return l
def signes(q, x):
    """(objets, objets signés par la forge) de ce genre, posés chez q."""
    l = tas(q, x); return sum(n for n, _ in l), sum(n for n, k in l if k.get("u") == "forge" and k["x"] < 4)
def etat(q): return rcon(q, "nexus essai numeros")
G = lambda n, x="diamond": f'{{id:"minecraft:{x}",count:{n}}}'
def fin():
    if GARDE: sys.exit(f"{len(v.FAUTES)} échec(s), {time.time() - t0:.0f} s, univers laissés allumés")
    [rcon(q, "stop") for q in v.S]; [v.P[q].wait(60) for q in v.S]
    for q in v.S: e = [l for l in (v.D / q / "sortie.log").read_text().splitlines() if ("/ERROR]" in l or "Exception" in l) and not re.search("No key layers|ConnectException|HttpTimeout|HttpConnectTimeout|on redemande", l)]; ok(f"journal de {U[q]} sans erreur", not e, "\n".join(e[:6]))
    print(f"{len(v.FAUTES)} échec(s), {time.time() - t0:.0f} s"); sys.exit(bool(v.FAUTES))

def honnete():
    pose("a", G(10)); r = passer("a", "b", "diamond"); k = cachet(r); ok("dix objets de la forge arrivent au marché, dix numéros", k.get("u") == "forge" and k["n"] == 10, r); ok("la forge répond : vérifiés", attendre(lambda: "à dire 0 sûrs 10" in etat("b"), 15), etat("b")); vrai = brut(r)
    rcon("b", f"execute as {it('diamond')} run data modify entity @s Item.count set value 4"); rcon("b", f"tag {it('diamond')} add moitie"); r = passer("b", "c", "diamond"); k = cachet(r); ok("quatre repartent au port, toujours signés par la forge", k.get("u") == "forge" and k["n"] == 4, r); ok("vérifiés là aussi", attendre(lambda: "sûrs 4" in etat("c"), 25), etat("c"))
    # --- recopier avec le mod normal
    pose("b", vrai); r = lire("b", "diamond"); ok("/summon avec le vrai cachet recopié : une copie sans cachet", "count: 10" in r and not cachet(r), r); nette("b"); pose("b", vrai.replace("minecraft:diamond", "minecraft:emerald")); r = passer("b", "c", "emerald"); ok("un cachet déplacé sur un autre objet ne vaut rien : signé par le marché", cachet(r).get("u") == "marche", r); rcon("c", f"kill {it('emerald')}")
    r = passer("c", "a", "diamond"); ok("de retour chez lui, il redevient un objet comme les autres", "count: 4" in r and not cachet(r), r); nette()
    # --- usé, enchanté, renommé ailleurs ; une boîte et son contenu ; une bête et son épée
    pose("a", '{id:"minecraft:iron_sword",count:1,components:{"minecraft:damage":3}}'); passer("a", "b", "iron_sword"); rcon("b", *[f"data modify entity {it('iron_sword')[:-1]},limit=1] Item.components.\"minecraft:{x}\" set value {y}" for x, y in (("damage", "90"), ("custom_name", "'\"Lame\"'"), ("enchantments", '{levels:{"minecraft:sharpness":3}}'))]); r = passer("b", "c", "iron_sword"); k = cachet(r); ok("usée, renommée et enchantée ailleurs, c'est toujours l'épée de la forge", k.get("u") == "forge" and "90" in r and "Lame" in r and "sharpness" in r and k["x"] & 2, r); nette()
    pose("a", '{id:"minecraft:shulker_box",count:1,components:{"minecraft:container":[{slot:0,item:{id:"minecraft:gold_ingot",count:5}}]}}'); r = passer("a", "b", "shulker_box"); ok("une boîte et ce qu'elle contient ont chacun leur cachet", [cachet('"nexus:cachet": ' + x)["n"] for x in v.cachets(r)[0]].count(1) == 1 and len(v.cachets(r)[0]) == 2, r); nette()
    rcon("a", f"execute in {M} run summon zombie 8 80 8 {{NoAI:1b,NoGravity:1b,Tags:[\"zed\"],PersistenceRequired:1b,HandItems:[{{id:\"minecraft:gold_ingot\",count:1}},{{}}]}}"); attendre(lambda: "ouverte" in v.porte("a", M, "simple", "port", M), 20); revenu = attendre(lambda: "survivrait" in (v.D / "a/sortie.log").read_text(), 15); v.ferme("a"); time.sleep(1); r = rcon("a", "data get entity @e[tag=zed,limit=1] HandItems"); ok("refusé là-bas, il revient sans cachet", revenu and "gold_ingot" in r and "cachet" not in r, r); nette()
    # --- l'origine éteinte : tout passe, et se vérifie plus tard, même après deux passages qu'elle n'a pas vus
    pose("a", G(6, "apple")); passer("a", "b", "apple"); attendre(lambda: "à dire 0" in etat("b"), 15); v.tuer("a"); time.sleep(11); r = passer("b", "c", "apple"); k = cachet(r); ok("origine éteinte : il passe, toujours signé, « pas encore vérifié »", k.get("u") == "forge" and k["n"] == 6 and k["x"] == 1, r); r = passer("c", "b", "apple"); ok("et il revient", cachet(r).get("n") == 6, r); r = passer("b", "c", "apple"); ok("et repart", cachet(r).get("n") == 6, r)
    v.lancer("a"); v.pret("a"); ok("l'origine revient : vérifiés, aucun de trop", attendre(lambda: not re.search(r"à dire [1-9]|en trop [1-9]", etat("c")), 100), etat("c")); r = passer("c", "a", "apple"); ok("et il rentre chez lui", "count: 6" in r and not cachet(r), r); print("  forge :", etat("a")); print("  marché :", etat("b")); fin()

def pack():
    """Une boîte de 27 piles casse au-dessus d'une chaîne : entonnoirs, coffre, distributeur, entonnoir, baril. Chaque numéro doit y être encore, une seule fois."""
    pose("a", '{id:"minecraft:shulker_box",count:1,components:{"minecraft:container":[{slot:0,item:{id:"minecraft:arrow",count:20}}]}}'); rcon("a", *[f"data modify entity {it('shulker_box')[:-1]},limit=1] Item.components.\"minecraft:container\" append value {{slot:{i},item:{G(20 + i, 'diamond' if i % 3 else 'arrow')}}}" for i in range(1, 27)])
    r = passer("a", "b", "shulker_box"); total = sum(20 + i for i in range(27)); ok("la boîte et ses 27 piles arrivent signées", len(v.cachets(r)[0]) == 28, len(v.cachets(r)[0]))
    E = [f"{x} {y} {z}" for x, y, z in ((20, 90, 20), (20, 89, 20), (20, 88, 20), (20, 87, 20), (20, 86, 20), (20, 84, 20), (20, 83, 20))]; rcon("b", "forceload add 16 16 31 31", *[f"setblock {c} minecraft:{b}" for c, b in zip(E, ("hopper", "chest", "hopper", "barrel", "dropper[facing=down]", "hopper", "barrel"))], "setblock 20 82 20 stone"); rcon("b", *[f"setblock {x} {y} {z} glass" for y in (*range(90, 97), 85) for x in (19, 20, 21) for z in (19, 20, 21) if (x, z) != (20, 20)], "setblock 20 87 20 hopper")
    rcon("b", f"execute as {it('shulker_box')} run data merge entity @s {{NoGravity:0b,Motion:[0d,0d,0d]}}", f"tp {it('shulker_box')} 20.5 94 20.5", f"damage {it('shulker_box')[:-1]},limit=1] 100 minecraft:out_of_world"); time.sleep(1); f = time.time() + 45; n = 0
    while time.time() < f:
        rcon("b", "setblock 21 86 20 redstone_block"); time.sleep(.12); rcon("b", "setblock 21 86 20 air"); time.sleep(.12); n += 1
    rcon("b", "tick freeze"); time.sleep(.3); tout = []; vus = [] # figé : rien ne bouge pendant qu'on compte
    for c in E: tout += [x for x in rcon("b", *[f"data get block {c} Items[{i}]" for i in range(27)]) if "count" in x]
    for i in range(80):
        if not v.combien("b", "@e[type=item,tag=!vu]"): break
        tout.append(rcon("b", "execute as @e[type=item,tag=!vu,limit=1] run data get entity @s Item")); rcon("b", "tag @e[type=item,tag=!vu,limit=1] add vu")
    objets = sum(int(re.search(r"count: (\d+)", v.cachets(x)[1])[1]) for x in tout); sans = [x[:200] for x in tout if not cachet(x)]
    for x in tout:
        for l in v.cachets(x)[0]:
            for z in re.findall(r"\{[^{}]*\}", l[1:]): vus += [k for a, b in plages((re.search(r"\bn: \[L;([^\]]*)", z) or re.search(r"\br: \[L;([^\]]*)", z))[1]) for k in range(a, b + 1)]
    fin_ = sum(int(re.search(r"count: (\d+)", v.cachets(x)[1])[1]) for x in rcon("b", *[f"data get block {E[-1]} Items[{i}]" for i in range(27)]) if "count" in x)
    print(f"  {n} coups de distributeur, {len(tout)} piles, {objets} objets dont {fin_} au bout, {len(vus)} numéros dont {len(set(vus))} différents"); ok("tous les objets sont là", objets == total, (objets, total)); ok("tous signés", not sans, sans[:3]); ok("un numéro chacun, jamais deux fois le même", len(vus) == total == len(set(vus)), (len(vus), len(set(vus)))); ok("aucune pile dont le compte ne tombe pas juste", "écarts 0 repris 0 perdus 0" in etat("b"), etat("b")); print("  marché :", etat("b")); fin()

def tricheur():
    pose("a", G(10)); r = passer("a", "b", "diamond"); vrai = brut(r); ok("dix objets de la forge chez le tricheur", cachet(r).get("n") == 10, r); nette("b"); pose("b", vrai); ok("il les recopie, numéros compris", cachet(lire("b", "diamond")).get("n") == 10, lire("b", "diamond"))
    r = passer("b", "c", "diamond"); ok("les dix premiers arrivent au port, signés", signes("c", "diamond") == (10, 10), signes("c", "diamond")); rcon("c", f"execute as {it('diamond')} run data merge entity @s {{NoGravity:1b}}", f"execute in {M} run tp {it('diamond')} 2 90 2")
    pose("b", vrai); passer("b", "c", "diamond"); ok("les mêmes encore : là, mais pas signés", signes("c", "diamond") == (20, 10), signes("c", "diamond")); nette("b")
    pose("b", vrai.replace("count: 10", "count: 64")); passer("b", "c", "diamond"); ok("soixante-quatre avec dix numéros déjà vus : rien de plus", signes("c", "diamond") == (84, 10), signes("c", "diamond")); nette("b")
    # --- les vrais sont au port, une copie arrive à la forge elle-même
    ok("la forge sait que les vrais sont au port", attendre(lambda: re.search(r"sûrs 10 ", etat("c")), 30), etat("c")); pose("b", vrai); passer("b", "a", "diamond"); r = lire("a", "diamond"); ok("une copie revient à la forge : le même objet, pas signé", "count: 10" in r and cachet(r).get("x", 0) & 5, r); print("  tout de suite :", cachet(r).get("x"))
    rcon("a", f"execute in {M} run tp {it('diamond')} 2 90 2")
    # --- un seul numéro pour soixante-quatre, jamais vu ailleurs
    pose("a", G(1, "emerald")); r = passer("a", "b", "emerald"); un = brut(r); nette("b"); pose("b", un.replace("count: 1,", "count: 64,").replace("count: 1}", "count: 64}")); passer("b", "c", "emerald"); ok("soixante-quatre objets, un numéro : un seul est signé, les autres restent", attendre(lambda: signes("c", "emerald") == (64, 1), 5), signes("c", "emerald")); nette("b")
    # --- inventer : numéros jamais donnés, signature d'un autre lot
    pose("b", re.sub(r"\br: \[L;[^\]]*\]", "r: [L; 1L, 64L]", un).replace("emerald", "gold_ingot")); r = passer("b", "c", "gold_ingot"); ok("un cachet inventé au nom de la forge ne passe pas", cachet(r).get("u") != "forge", r); nette()
    # --- la forge éteinte, deux copies vont au même endroit ou chacune de leur côté
    pose("a", G(5, "apple")); r = passer("a", "b", "apple"); p = brut(r); nette("b"); pose("b", p); passer("b", "c", "apple"); ok("la forge apprend que le port les a", attendre(lambda: not re.search("à dire [1-9]", etat("c")), 30), etat("c")); pose("b", p); passer("b", "a", "apple"); r = lire("a", "apple"); rcon("a", f"execute in {M} run tp {it('apple')} 2 90 2"); ok("la copie arrivée à la forge n'est pas signée par elle", cachet(r).get("x", 0) & 5, r); r = passer("c", "a", "apple") if v.combien("a", it("apple")) == 0 else ""; attendre(lambda: "ouverte" in v.porte("c", M, "simple", "forge", M), 25); rcon("c", f"execute as {it('apple')} in {M} run tp @s 8 81 8", f"execute as {it('apple')} run data merge entity @s {{NoGravity:1b,PortalCooldown:0,Motion:[0d,0d,0d]}}"); ok("le vrai rentre : un objet comme les autres, à côté de la copie", attendre(lambda: v.combien("a", it("apple")) == 2, 20) and sorted((n, bool(k)) for n, k in tas("a", "apple")) == [(5, False), (5, True)], tas("a", "apple"))
    print("  forge :", etat("a")); print("  port :", etat("c")); fin()

def vivant(q):
    try: return rcon(q, "list")
    except OSError: return ""
t0 = time.time(); GARDE and all(map(vivant, v.S)) or (preparer(), [v.lancer(q) for q in v.S]); [v.pret(q) for q in v.S]; [rcon(q, "gamerule doMobSpawning false", "forceload add 0 0 15 15") for q in v.S]; print(f"prêts en {time.time() - t0:.0f} s")
# celui qui a salué un voisin pas encore prêt ne réessaie que 20 à 40 s plus tard : on attend que chacun connaisse les deux autres
ok("les trois se connaissent", all([attendre(lambda: "ouverte" in v.porte(x, M, "simple", U[y], M), 90) for x in v.S for y in v.S if x != y])); [v.ferme(q) for q in v.S]; time.sleep(3); nette(); {"honnete": honnete, "tricheur": tricheur, "pack": pack}[QUOI]()
