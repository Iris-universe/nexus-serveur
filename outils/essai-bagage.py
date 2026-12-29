#!/usr/bin/env python3
"""Le bagage : ce qu'un univers dit d'un joueur au suivant, avec un vrai jeu.
  essai-bagage.py usine       Minecraft → l'usine (scene/) : ses minerais passent sur un tapis, en copie, et elle lui donne des plaques en sortant, que Minecraft change en lingots (3 min)
  essai-bagage.py minecraft   Minecraft → Minecraft : l'arrivée lit, une fonction s'en sert ; un sujet qu'elle n'a pas demandé, un joueur qui coupe (3 min)
BANC=n comme essai-chacun.py. Photos : /tmp/nexus-vue/bagage-*.png. L'usine : cargo build --release dans scene/."""
import importlib.util, json, re, subprocess, sys, time
from pathlib import Path
R = Path(__file__).resolve().parent; s = importlib.util.spec_from_file_location("es", R / "essai-scene-sac.py"); U = importlib.util.module_from_spec(s); s.loader.exec_module(U); K, E, rcon, ok, attendre, x = U.K, U.E, U.rcon, U.ok, U.attendre, U.x
V = K.V; SORTIE = V / f"bagage{E.N}-usine.log"; MINES = ("give Essai iron_ore 40", "give Essai gold_ore 6", "give Essai diamond_ore 3", "give Essai bread 5", 'give Essai iron_ore[custom_name=\'"Secret"\'] 2')
def photo(nom): subprocess.run(["ffmpeg", "-loglevel", "error", "-y", "-f", "x11grab", "-video_size", "1280x720", "-i", U.X["DISPLAY"], "-frames:v", "1", V / f"bagage-{nom}.png"], env=U.X)
def dire(t): # une commande du jeu, tapée comme un joueur
    x("key", "t"); time.sleep(.8); x("type", "--delay", "40", t); time.sleep(.4); x("key", "Return"); time.sleep(.8)
def dit(): return SORTIE.read_text(errors="replace") if SORTIE.exists() else ""
def usine():
    import os; C = Path(os.environ.get("CARGO_TARGET_DIR", Path.home() / ".cache/cargo-cibles/nexus-scene")); p = max((f for q in ("release", "vite") if (f := C / q / "usine").exists()), key=os.path.getmtime)
    U.U = subprocess.Popen(["stdbuf", "-oL", p, "--ecoute", f"127.0.0.1:{U.PORT}", "--voisin", f"{json.loads((R.parent.parent / 'univers-atelier/univers.json').read_text())['id']}={U.CLE}"], stdout=open(SORTIE, "a"), stderr=subprocess.STDOUT)
def lu(q): return rcon(q, "data get entity Essai NeoForgeData.PlayerPersisted.nexus_bagage")
def regle(q, *l): r = rcon(q, *["nexus echanges " + c for c in l]); return r[-1] if isinstance(r, list) else r
def preparer(*q):
    E.preparer(); K.shutil.rmtree(K.C, ignore_errors=True)
    for k in q: f = E.D / k / "server.properties"; f.write_text(f.read_text() + "accepts-transfers=true\nallow-flight=true\nmax-tick-time=-1\n")
def monde(*q):
    for k in q: rcon(k, "gamerule doMobSpawning false", "gamerule fallDamage false", "gamerule naturalRegeneration false", "defaultgamemode survival", "forceload add 0 0 15 15", "setworldspawn 8 -60 3")

def vers_usine():
    preparer("a"); SORTIE.write_text(""); (E.D / "a/voisins.json").write_text(json.dumps({"port": E.S["a"][3], "ecoute": "127.0.0.1", "voisins": {"usine": {"url": f"http://127.0.0.1:{U.PORT}", "cle": U.CLE}}})); usine(); K.relancer("a"); monde("a"); K.ouvrir("A", "a"); print(f"dans le jeu en {time.time() - K.t0:.0f} s")
    rcon("a", "gamemode survival Essai", "clear Essai", *MINES); time.sleep(1); s0 = K.sac("a")
    ok("sans réglage : il entre", U.entrer()); time.sleep(3); ok("et l'usine ne sait rien de lui", "bagage de" not in dit(), dit()); x("keydown", "s"); time.sleep(1.5); x("keyup", "s"); ok("rentré", U.dehors(8))
    ok("l'hôte choisit : donner ses objets, accepter les plaques en lingots", "accepte en cadeau usine:plaque" in regle("a", "donner usine nexus:objets true", "cadeau usine usine:plaque minecraft:iron_ingot 10"), rcon("a", "nexus echanges")); print("  ", rcon("a", "nexus echanges"))
    rcon("a", "tp Essai 8.5 -60 5 0 0"); time.sleep(2.5); photo("annonce"); ok("il entre", U.entrer()); ok("l'usine lit : trois minerais, « Secret » n'y est pas", attendre(lambda: "sur le tapis" in dit(), 10) and "3 choses" not in dit() and "4 choses, 11 minerais" in dit(), dit())
    time.sleep(5); photo("entree"); time.sleep(11); x("keydown", "s"); time.sleep(1.5); x("keyup", "s"); ok("il ressort par la porte", U.dehors(8)); ok("elle lui donne des plaques", attendre(lambda: "cadeau : " in dit(), 5), dit()); n = attendre(lambda: K.a("a", "iron_ingot"), 8); m = int((re.search(r"cadeau : (\d+)", dit()) or [0, 0])[1]); ok(f"Minecraft en fait {m} lingots", n == m > 0, (n, m)); rcon("a", "clear Essai iron_ingot"); ok("ses minerais n'ont jamais bougé", K.sac("a") == s0, K.sac("a"))
    d = dit(); ok("il y retourne", U.entrer()); time.sleep(20); x("keydown", "s"); time.sleep(1.5); x("keyup", "s"); U.dehors(8); time.sleep(3); n2 = K.a("a", "iron_ingot"); ok(f"dix par jour, pas un de plus ({m} + {n2})", m + n2 == 10, n2)
    dire("/bagage"); photo("voir"); dire("/bagage couper"); photo("couper"); d = dit(); ok("il coupe, et y retourne", U.entrer()); time.sleep(5); ok("plus rien ne part", all(re.fullmatch(r"\d+ est (entré|sorti)", l) for l in dit()[len(d):].split("\n") if l), dit()[len(d):]); x("keydown", "s"); time.sleep(1.5); x("keyup", "s"); ok("il rentre, tout est là", U.dehors(8) and K.a("a", "iron_ore") == 42, K.sac("a"))
    dire("/bagage remettre"); ok("remis : il y retourne", U.entrer()); time.sleep(6); [(x("mousemove_relative", "--", -50, 8), time.sleep(.15)) for _ in range(6)]; time.sleep(.5); photo("tapis"); U.U.kill(); ok("usine coupée pendant la visite : ramené, rien de perdu", U.dehors(40) and K.a("a", "iron_ore") == 42, K.sac("a")); E.P.setdefault("b", E.P["a"]); (E.D / "b/sortie.log").write_text(""); K.fin()

def minecraft():
    preparer("a", "b")
    for q in E.S: f = E.D / q / "voisins.json"; v = json.loads(f.read_text()); v["public"] = f"127.0.0.1:{E.S[q][1]}"; f.write_text(json.dumps(v))
    f = E.D / "b/world/datapacks/essai/data/essai/function"; f.mkdir(parents=True); (f.parents[2] / "pack.mcmeta").write_text('{"pack":{"pack_format":48,"description":"essai"}}')
    (f / "arrivee.mcfunction").write_text('execute if data entity @s NeoForgeData.PlayerPersisted.nexus_bagage.sujets."nexus:objets"[{mots:["diamant"]}] run give @s torch 7\n')
    K.relancer("a", "b"); monde("a", "b"); K.ouvrir("A", "a"); print(f"dans le jeu en {time.time() - K.t0:.0f} s"); rcon("a", "gamemode survival Essai", "clear Essai", *MINES, "xp set Essai 9 levels"); time.sleep(1); s0 = K.sac("a")
    ok("sans réglage : il passe, rien n'est dit", K.porte("a", "b") and not time.sleep(2) and "Found no elements" in lu("b"), lu("b")); K.menu("b", "a")
    regle("a", "donner neant nexus:objets true", "donner neant nexus:score true", "donner neant atelier:rang true"); rcon("a", 'nexus echanges dire Essai atelier:rang {"nom":"apprenti"}'); K.porte("a", "b"); time.sleep(2); ok("donné, mais l'arrivée n'a rien demandé : elle ne garde rien", "nexus:" not in lu("b"), lu("b")); K.menu("b", "a")
    regle("b", "accepter atelier nexus:objets true", "accepter atelier atelier:rang true"); g = E.D / "b/world/nexus_echanges.json"; o = json.loads(g.read_text()); o["voisins"]["atelier"]["fonction"] = "essai:arrivee"; time.sleep(1.1); g.write_text(json.dumps(o)); ok("le fichier changé à la main se relit seul", attendre(lambda: "essai:arrivee" in K.journal("b"), 12)); K.porte("a", "b"); time.sleep(2); t = lu("b"); ok("elle lit les objets et le rang, pas le score", "diamond_ore" in t and "apprenti" in t and "nexus:score" not in t, t); print("  ", t[:600])
    ok("on voit qui l'a dit", 'de: "atelier"' in t and re.search(r'cle: "[0-9a-f]{64}"', t), t); ok("ni nom donné par le joueur, ni compte, ni place", "Secret" not in t and "Essai" not in t.split("data:", 1)[1] and "uuid" not in t.lower(), t); ok("sa fonction s'en sert : des torches pour qui a du diamant", K.a("b", "torch") == 7, K.sac("b")); ok("les objets, eux, sont restés", K.a("b", "iron_ore") == 0); K.menu("b", "a"); ok("tous", K.sac("a") == s0, K.sac("a"))
    rcon("b", "data get entity Essai"); time.sleep(1); dire("/bagage couper"); rcon("a", 'nexus echanges dire Essai atelier:rang {"nom":"maitre"}'); K.porte("a", "b"); time.sleep(2); ok("coupé par le joueur : rien de neuf n'arrive", "maitre" not in lu("b") and K.a("b", "torch") == 7, lu("b")); K.fin()

if __name__ == "__main__":
    a = sys.argv[1:]; F = {"usine": vers_usine, "minecraft": minecraft}; K.t0 = U.T0 = time.time()
    if not a or a[0] not in F: sys.exit(__doc__)
    F[a[0]]()
