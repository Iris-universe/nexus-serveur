#!/usr/bin/env python3
"""La preuve du passager : un vrai jeu passe d'un serveur à l'autre avec son sac, par une porte ou sans, avec des pannes au milieu. Environ 3 min.
Mêmes conditions que essai-voyage.py, plus portablemc (voir vrai-client.sh)."""
import importlib.util, json, os, re, subprocess, sys, time
from pathlib import Path
s = importlib.util.spec_from_file_location("ev", Path(__file__).with_name("essai-voyage.py")); E = importlib.util.module_from_spec(s); s.loader.exec_module(E); rcon, ok, attendre, S = E.rcon, E.ok, E.attendre, E.S
def la(q):
    try: return "Essai" in rcon(q, "list")
    except OSError: return False
def sans(r): # le cachet d'origine change exprès d'un univers à l'autre
    r = re.sub(r', "nexus:cachet": \{[^}]*\}|"nexus:cachet": \{[^}]*\}(, )?', "", r); return re.sub(r"components: \{\}, |, components: \{\}", "", r)
def sac(q): return [sans(re.sub(r"^.*?data: ", "", rcon(q, f"data get entity Essai {k}")).strip()) for k in ("Inventory", "EnderItems", "XpLevel")]
def client(q):
    subprocess.run(["pkill", "-f", "gameDir .*nexus-client/seul"]); time.sleep(1); subprocess.Popen([Path(__file__).with_name("vrai-client.sh")], env={**os.environ, "SEUL": "1", "PORT": str(S[q][1])}, start_new_session=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    if not attendre(lambda: la(q), 90): print(Path("/tmp/nexus-vue/client.log").read_text()[-1500:]); sys.exit("✗ le jeu n'entre pas")
def aller(q): rcon({"a": "b", "b": "a"}[q], f"transfer 127.0.0.1 {S[q][1]} Essai"); return attendre(lambda: la(q), 40)
def passer(q, sorte, u, dim):
    rcon(q, "kill @e[type=nexus:porte]"); ici = re.search(r'"(.*?)"', rcon(q, "data get entity Essai Dimension")).group(1); attendre(lambda: "ouverte" in rcon(q, f"execute in {ici} positioned 8 100 8 run nexus porte {sorte} {u} {dim} 8 -9999 8"), 25); time.sleep(2.5); rcon(q, f"execute in {ici} run tp Essai 8 100 8")
def journal(q, d): return [x.name for x in (E.D / q / "world/nexus_voyages" / d).glob("*.nbt")]
def fin():
    subprocess.run(["pkill", "-f", "gameDir .*nexus-client/seul"]); [p.kill() for p in E.P.values() if p.poll() is None]; print(f"{len(E.FAUTES)} échec(s), {time.time() - t0:.0f} s"); sys.exit(bool(E.FAUTES))
t0 = time.time(); E.preparer()
for q in S:
    f = E.D / q / "server.properties"; f.write_text(f.read_text() + "accepts-transfers=true\nallow-flight=true\nmax-tick-time=-1\n"); f = E.D / q / "voisins.json"; v = json.loads(f.read_text()); v["public"] = f"127.0.0.1:{S[q][1]}"; f.write_text(json.dumps(v))
E.lancer("a"); E.lancer("b"); E.pret("a"); E.pret("b")
for q in S: rcon(q, "gamerule doMobSpawning false", "gamerule fallDamage false", "gamerule naturalRegeneration false", "gamerule keepInventory true", "forceload add 0 0 15 15", "execute in neant:neant run forceload add 0 0 15 15")
client("a"); print(f"dans le jeu en {time.time() - t0:.0f} s"); rcon("a", "gamemode survival Essai", "clear Essai")
rcon("a", *["item replace entity Essai " + x for x in ('hotbar.3 with diamond_sword[damage=7,custom_name=\'"Lame"\'] 1', 'inventory.5 with nexus:piece[nexus:piece="atelier:balise"] 3', "armor.head with golden_helmet", "weapon.offhand with shield", "enderchest.4 with emerald 9", "hotbar.0 with nexus:cubion[nexus:donnees={dedans:[{id:\"bion_micro\",c:[B;0b,0b,0b,8b]}]}]")], "xp set Essai 12 levels")
s0 = sac("a"); ok("le sac d'essai est complet", s0[0].count("Slot") == 5 and "emerald" in s0[1] and "12" in s0[2], s0)
# --- par une porte
passer("a", "tablette", "neant", "neant:neant"); ok("il arrive chez l'autre par la porte", attendre(lambda: la("b"), 40)); time.sleep(1.5); s1 = sac("b"); ok("avec tout son sac, à l'identique", s1 == s0, f"\n{s0}\n{s1}"); i = rcon("b", "data get entity Essai Inventory"); ok("chaque objet dit d'où il vient", 'u: "atelier"' in i, i); ok("dans la bonne dimension", "neant:neant" in rcon("b", "data get entity Essai Dimension")); ok("et n'est plus au départ", not la("a"))
# --- il revient sans porte : le sac le suit
ok("il revient par le menu", aller("a")); ok("son sac le rejoint", attendre(lambda: sac("a") == s0, 20), sac("a")); ok("il repart par le menu", aller("b")); ok("le sac le rejoint encore", attendre(lambda: sac("b") == s0, 20), sac("b"))
# --- réponses perdues
rcon("a", "nexus essai perdre"); passer("b", "tablette", "atelier", "minecraft:overworld"); time.sleep(3); rcon("a", "nexus essai normal"); ok("réponse perdue : il arrive quand même", attendre(lambda: la("a"), 40)); time.sleep(1.5); ok("une seule fois, sac identique", sac("a") == s0, sac("a")); ok("plus rien en route", attendre(lambda: not journal("b", "partis") and not journal("a", "arrives"), 15))
rcon("a", "nexus essai perdre"); aller("b"); time.sleep(3); rcon("a", "nexus essai normal"); ok("sac redemandé, réponse perdue : il arrive une fois", attendre(lambda: sac("b") == s0, 30), sac("b"))
# --- l'autre serveur est mort : on joue sans sac, puis il rejoint ce qu'on a ramassé
rcon("b", "save-all flush"); E.tuer("b"); time.sleep(1); client("a"); time.sleep(2); ok("l'autre est éteint : on entre quand même, sans copie du sac", "Slot" not in sac("a")[0], sac("a")); rcon("a", "give Essai minecraft:apple 5"); E.lancer("b"); E.pret("b")
def fusion(): s = sac("a"); return s[1:] == s0[1:] and s[0].count("Slot") == 6 and "apple" in s[0] and "Lame" in s[0]
ok("il revient : le sac rejoint les pommes", attendre(fusion, 40), sac("a")); rcon("a", "clear Essai apple"); ok("et le reste n'a pas bougé", sac("a") == s0, sac("a"))
# --- le départ est tué juste après le passage
passer("a", "tablette", "neant", "neant:neant"); attendre(lambda: la("b"), 40); E.tuer("a"); E.tuer("b"); E.lancer("a"); E.lancer("b"); E.pret("a"); E.pret("b"); client("b"); time.sleep(2)
ok("les deux tués en plein passage : le sac est là-bas, entier", attendre(lambda: sac("b") == s0, 20), sac("b")); aller("a"); ok("et une seule fois", attendre(lambda: sac("a") == s0, 20), sac("a")); aller("b"); attendre(lambda: sac("b") == s0, 20); time.sleep(1); ok("toujours une seule fois", sac("b") == s0, sac("b"))
fin()
