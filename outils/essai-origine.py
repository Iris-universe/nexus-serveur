#!/usr/bin/env python3
"""L'origine signée des objets : trois univers (a fabrique, b et c reçoivent), et toutes les façons de tricher.
  essai-origine.py     sans internet, environ 90 s ; BANC=1… pour un autre jeu de ports"""
import importlib.util, json, re, secrets, shutil, subprocess, sys, time
from pathlib import Path
s = importlib.util.spec_from_file_location("v", Path(__file__).with_name("essai-voyage.py")); v = importlib.util.module_from_spec(s); s.loader.exec_module(v); ok, rcon, attendre, M = v.ok, v.rcon, v.attendre, v.MONDE
v.D = Path(f"/tmp/nexus-origine{v.N or ''}"); d = 100 * v.N; v.S = {q: (n, 26431 + i + d, 26441 + i + d, 26451 + i + d) for i, (q, n) in enumerate((("a", "forge"), ("b", "marche"), ("c", "port")))}; U = {q: x[0] for q, x in v.S.items()}
def preparer():
    subprocess.run(["pkill", "-9", "-f", v.ESSAI[1:]]); time.sleep(1); shutil.rmtree(v.D, ignore_errors=True); jar = max((v.R / "mod/build/libs").glob("nexus-*.jar"), key=lambda p: p.stat().st_mtime); cles = {}
    for q, (n, port, rc, web) in v.S.items():
        x = v.D / q; (x / "mods").mkdir(parents=True); (x / "univers").mkdir(); (x / "libraries").symlink_to(v.NF / "libraries"); shutil.copy(jar, x / "mods"); (x / "eula.txt").write_text("eula=true\n")
        (x / "server.properties").write_text(f"online-mode=false\nserver-ip=127.0.0.1\nserver-port={port}\nenable-rcon=true\nrcon.port={rc}\nrcon.password=essai\nlevel-type=minecraft\\:flat\nspawn-protection=0\nview-distance=3\nsimulation-distance=3\nspawn-monsters=false\ngenerate-structures=false\npause-when-empty-seconds=0\n" + ("difficulty=peaceful\n" if q == "c" else ""))
        subprocess.run([sys.executable, v.R / "outils/univers.py", "nouveau", v.D / f"u-{q}", n, n.capitalize()], check=True, stdout=subprocess.DEVNULL); subprocess.run([sys.executable, v.R / "outils/univers.py", "poser", v.D / f"u-{q}", x], check=True, stdout=subprocess.DEVNULL)
        (x / "voisins.json").write_text(json.dumps({"port": web, "voisins": {v.S[z][0]: {"url": f"http://127.0.0.1:{v.S[z][3]}", "cle": cles.setdefault("".join(sorted(q + z)), secrets.token_hex(32))} for z in v.S if z != q}}))
def pose(q, x): rcon(q, f"execute in {M} run summon item 8 81 8 {{Item:{x},NoGravity:1b,PickupDelay:40}}")
def lire(q, x): return rcon(q, f"data get entity {it(x)[:-1]},limit=1] Item") if v.combien(q, it(x)) == 1 else ""
def it(x): return v.item("a", "minecraft:" + x)
def cachet(r): m = re.search(r'"nexus:cachet": (\{[^}]*\})', r); return dict(re.findall(r'(\w+): "([^"]*)"', m[1])) if m else {}
def passer(de, vers, x, n=1):
    """Ce qui est posé dans `de` part chez `vers` ; rend son cachet là-bas."""
    r = attendre(lambda: "ouverte" in v.porte(de, M, "simple", U[vers], M), 25)
    if v.combien(de, it(x)): rcon(de, f"execute as {it(x)} in {M} run tp @s 8 81 8")
    attendre(lambda: v.combien(vers, it(x)) == 1 and v.combien(de, it(x)) == 0, 20); v.ferme(de); return lire(vers, x)
def nette(*q):
    for z in q or v.S: rcon(z, "kill @e[type=!player]")
def copier(q, r, item, n): m = re.search(r'"nexus:cachet": (\{[^}]*\})', r)[1]; pose(q, f'{{id:"minecraft:{item}",count:{n},components:{{"nexus:cachet":{m}}}}}')
t0 = time.time(); preparer(); [v.lancer(q) for q in v.S]; [v.pret(q) for q in v.S]; [rcon(q, "gamerule doMobSpawning false", "forceload add 0 0 15 15") for q in v.S]; print(f"prêts en {time.time() - t0:.0f} s")
# celui qui a salué un voisin pas encore prêt ne réessaie que 20 à 40 s plus tard : on attend que chacun connaisse les deux autres
ok("les trois se connaissent", all([attendre(lambda: "ouverte" in v.porte(x, M, "simple", U[y], M), 90) for x in v.S for y in v.S if x != y])); [v.ferme(q) for q in v.S]; time.sleep(3); nette()
G = lambda n: f'{{id:"minecraft:diamond",count:{n}}}'
pose("a", G(10)); r = passer("a", "b", "diamond"); k = cachet(r); ok("un objet de la forge arrive au marché avec son cachet", k.get("u") == "forge" and len(k.get("s", "")) == 128 and "f" not in k, r); ok("la forge sait où il est", "marche · 10" in rcon("a", "nexus origine"), rcon("a", "nexus origine")); vrai = r
nette("b"); copier("b", vrai, "diamond", 4); r = passer("b", "c", "diamond"); k = cachet(r); ok("4 sur 10 repartent au port : toujours vérifiés par la forge", k.get("u") == "forge" and "f" not in k, r); l = rcon("a", "nexus origine"); ok("le registre suit", "marche · 6" in l and "port · 4" in l, l); nette("c")
copier("b", vrai, "diamond", 20); r = passer("b", "c", "diamond"); k = cachet(r); ok("20 copies alors qu'il en reste 6 : refusées, avec le nom de qui les a faites", k.get("f") == "forge" and k.get("u") == "marche", r); nette("b", "c")
copier("b", vrai, "emerald", 1); r = passer("b", "c", "emerald"); k = cachet(r); ok("un cachet recopié sur un autre objet ne vaut rien", k.get("u") == "marche", r); nette("b", "c")
copier("c", vrai, "diamond", 4); r = passer("c", "a", "diamond"); ok("de retour chez lui, il redevient un objet comme les autres", "count: 4" in r and not cachet(r), r); nette("a", "c")
copier("c", vrai, "diamond", 4); r = passer("c", "a", "diamond"); k = cachet(r); ok("le même présenté une deuxième fois : c'est une copie", k.get("f") == "forge" and k.get("u") == "port", r); nette("a", "c")
pose("a", '{id:"minecraft:iron_sword",count:1,components:{"minecraft:damage":3}}'); r = passer("a", "b", "iron_sword"); e = cachet(r).get("e"); nette("b"); m = re.search(r'"nexus:cachet": (\{[^}]*\})', r)[1]; pose("b", f'{{id:"minecraft:iron_sword",count:1,components:{{"minecraft:damage":90,"nexus:cachet":{m}}}}}'); r = passer("b", "c", "iron_sword"); k = cachet(r); ok("une épée usée reste la même épée", k.get("u") == "forge" and k.get("e") == e and "damage\": 90" in r, r); nette("b", "c")
pose("a", '{id:"minecraft:shulker_box",count:1,components:{"minecraft:container":[{slot:0,item:{id:"minecraft:gold_ingot",count:5}}]}}'); r = passer("a", "b", "shulker_box"); ok("une boîte et ce qu'elle contient ont chacun leur cachet", r.count('u: "forge"') == 2, r); nette("b")
rcon("a", f"execute in {M} run summon zombie 8 80 8 {{NoAI:1b,NoGravity:1b,Tags:[\"zed\"],PersistenceRequired:1b,HandItems:[{{id:\"minecraft:gold_ingot\",count:1}},{{}}]}}"); attendre(lambda: "ouverte" in v.porte("a", M, "simple", "port", M), 20); revenu = attendre(lambda: "survivrait" in (v.D / "a/sortie.log").read_text(), 15); v.ferme("a"); time.sleep(1); r = rcon("a", "data get entity @e[tag=zed,limit=1] HandItems"); ok("refusé là-bas, il revient sans cachet", revenu and "gold_ingot" in r and "cachet" not in r, r); ok("et le registre l'a oublié", re.search(r"port · 1\b", rcon("a", "nexus origine")), rcon("a", "nexus origine")); nette()
# --- l'origine éteinte, puis revenue avec une vieille sauvegarde
pose("a", '{id:"minecraft:apple",count:3}'); vrai = passer("a", "b", "apple"); rcon("a", "save-all flush"); v.tuer("a"); time.sleep(11); r = passer("b", "c", "apple"); k = cachet(r); ok("origine éteinte : il passe, en attente", k.get("u") == "forge" and "a" in k, r)
shutil.rmtree(v.D / "a/world/data", ignore_errors=True); v.lancer("a"); v.pret("a"); rcon("a", "forceload add 0 0 15 15"); ok("l'origine rallumée confirme toute seule", attendre(lambda: "port · 4" in rcon("a", "nexus origine"), 60), rcon("a", "nexus origine")); r = passer("c", "b", "apple"); k = cachet(r); ok("et il repart, vérifié", k.get("u") == "forge" and "a" not in k and "f" not in k, r); nette()
[rcon(q, "stop") for q in v.S]; [v.P[q].wait(60) for q in v.S]
for q in v.S: e = [l for l in (v.D / q / "sortie.log").read_text().splitlines() if ("/ERROR]" in l or "Exception" in l) and not re.search("No key layers|ConnectException", l)]; ok(f"journal de {U[q]} sans erreur", not e, "\n".join(e[:6]))
print(f"{len(v.FAUTES)} échec(s), {time.time() - t0:.0f} s"); sys.exit(bool(v.FAUTES))
