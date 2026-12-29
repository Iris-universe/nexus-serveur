#!/usr/bin/env python3
"""L'inventaire commun de deux univers qui l'ont choisi tous les deux : un vrai jeu, deux serveurs, et entre eux un fil qu'on coupe où on veut.
  essai-commun.py passe      il suit par la porte et le menu, deux inventaires se rejoignent, option coupée puis remise (3 min)
  essai-commun.py pannes     réponse perdue, serveurs tués avant, pendant et après, coffre vidé juste avant de partir, jeu tué (4 min)
  essai-commun.py machines   un deuxième ordinateur, l'autre univers éteint, un seul des deux d'accord (3 min)
BANC=n : un autre jeu de ports, pour en lancer deux à la fois. Conditions : celles de essai-chacun.py."""
import importlib.util, json, os, re, socket, sys, threading, time
from pathlib import Path
R = Path(__file__).resolve().parent; s = importlib.util.spec_from_file_location("ec", R / "essai-chacun.py"); K = importlib.util.module_from_spec(s); s.loader.exec_module(K); E, rcon, ok, attendre, sac, a, menu, la = K.E, K.rcon, K.ok, K.attendre, K.sac, K.a, K.menu, K.la
ID = {"a": "atelier", "b": "neant"}; AUTRE = {"a": "b", "b": "a"}; FIL = {"mode": "passe", "vus": 0}

class Fil(threading.Thread):
    """Entre deux serveurs, le courrier `/commun` passe, ou se perd : à l'aller (rien n'arrive), au retour (l'autre a donné, celui-ci ne le saura pas)."""
    def __init__(s, port, vers): super().__init__(daemon=True); s.port, s.vers = port, vers; s.e = socket.create_server(("127.0.0.1", port)); s.start()
    def run(s):
        while True: c, _ = s.e.accept(); threading.Thread(target=s.un, args=(c,), daemon=True).start()
    @staticmethod
    def lire(c):
        b = b""
        while b"\r\n\r\n" not in b:
            x = c.recv(65536)
            if not x: return b
            b += x
        t, corps = b.split(b"\r\n\r\n", 1); m = re.search(rb"(?i)content-length: *(\d+)", t); n = int(m[1]) if m else None
        while n is None or len(corps) < n:
            x = c.recv(65536)
            if not x: break
            corps += x
        return t + b"\r\n\r\n" + corps
    def un(s, c):
        try:
            with c:
                c.settimeout(20); q = s.lire(c); commun = b"/commun" in q.split(b"\r\n", 1)[0]; mode = FIL["mode"] if commun else "passe"; FIL["vus"] += commun
                if mode == "aller": return
                q = re.sub(rb"(?i)\r\n(connection|upgrade|http2-settings):[^\r]*", b"", q).replace(b"\r\n\r\n", b"\r\nConnection: close\r\n\r\n", 1)
                with socket.create_connection(("127.0.0.1", s.vers), 5) as d:
                    d.settimeout(20); d.sendall(q); r = s.lire(d)
                if mode == "retour": FIL["perdus"] = FIL.get("perdus", 0) + 1; return
                c.sendall(r)
        except OSError: pass

def regler(q, oui): r = rcon(q, f"nexus echanges synchroniser {ID[AUTRE[q]]} {str(oui).lower()}"); return r
def debut(oui=True):
    E.preparer(); K.shutil.rmtree(K.C, ignore_errors=True)
    for q in E.S:
        d = E.D / q; f = d / "server.properties"; f.write_text(f.read_text() + "accepts-transfers=true\nallow-flight=true\nmax-tick-time=-1\n"); f = d / "voisins.json"; v = json.loads(f.read_text()); v["public"] = f"127.0.0.1:{E.S[q][1]}"; fil = E.S[AUTRE[q]][3] + 20; v["voisins"][ID[AUTRE[q]]]["url"] = f"http://127.0.0.1:{fil}"; f.write_text(json.dumps(v)); Fil(fil, E.S[AUTRE[q]][3])
        if oui: (d / "world").mkdir(exist_ok=True); (d / "world/nexus_echanges.json").write_text(json.dumps({"voisins": {ID[AUTRE[q]]: {"synchroniser": True}}}))
    K.relancer(*E.S)
    for q in E.S: rcon(q, "gamerule doMobSpawning false", "gamerule fallDamage false", "gamerule naturalRegeneration false", "gamerule doImmediateRespawn true", "defaultgamemode survival", "forceload add 0 0 15 15", "setblock 8 -60 12 chest", "save-all flush")
    if oui: ok("les deux d'accord : en marche", attendre(lambda: "en marche" in rcon("a", "nexus echanges") and "en marche" in rcon("b", "nexus echanges"), 40), rcon("a", "nexus echanges"))
    K.ouvrir("A", "a"); print(f"dans le jeu en {time.time() - K.t0:.0f} s"); rcon("a", "gamemode survival Essai", "clear Essai", *K.PLEIN); time.sleep(1); return sac("a")
def pareil(q, s0, t=12): return attendre(lambda: sac(q) == s0, t)
def aller(de, vers): return menu(de, vers)
def lieu(q): return rcon(q, "nexus echanges inventaire Essai")
def coffre(q, x): return K.coffre(q, x)
def tuer(*l):
    for q in l: E.tuer(q)
def seul(nom, x, n, *l):
    """Combien il y en a en tout : ses poches là où il est, les coffres. L'autre dit où est l'inventaire."""
    v = sum(a(q, x) for q in l if la(q)) + sum(coffre(q, x) for q in E.S); ok(nom, v == n, f"{v} au lieu de {n}")

def passe():
    s0 = debut(); ok("l'inventaire d'essai est complet", s0[0].count("Slot") == 5 and "emerald" in s0[1] and "12" in s0[2], s0)
    ok("il passe la porte", K.porte("a", "b")); ok("tout l'a suivi : poches, armure, coffre de l'Ender, expérience, à la même place", pareil("b", s0), f"\n{s0}\n{sac('b')}"); print("  ", lieu("a")); ok("et le départ dit où il est", "chez «" in lieu("a"), lieu("a"))
    rcon("b", "give Essai apple 5"); time.sleep(.5); s1 = sac("b"); ok("rentré par le menu : avec les pommes de là-bas", aller("b", "a") and pareil("a", s1), sac("a"))
    t = [aller(*(("a", "b") if i % 2 == 0 else ("b", "a"))) for i in range(4)]; ok("quatre passages à la suite : rien en double, rien de perdu", all(t) and pareil("a", s1), sac("a"))
    # la mort : ses affaires tombent là où il est mort, et ne sont plus ailleurs
    aller("a", "b"); pareil("b", s1); rcon("b", "forceload add 80 80 95 95", "tp Essai 88 -60 88"); time.sleep(2); rcon("b", "kill Essai"); time.sleep(1); sol = E.combien("b", "@e[type=item]"); vide = sac("b"); rcon("b", "kill @e[type=item]", "kill @e[type=experience_orb]");   # il réapparaît sur place : compter avant qu'il ne ramasse (2 s)
    ok("mort là-bas : ses piles sont au sol là-bas", sol == s1[0].count("Slot") and "Slot" not in vide[0], (sol, vide)); aller("b", "a"); time.sleep(2); ok("et ici il n'a plus que son coffre de l'Ender", "Slot" not in sac("a")[0] and sac("a")[1] == s1[1], sac("a"))
    rcon("b", "kill @e[type=item]", "kill @e[type=experience_orb]"); rcon("a", "clear Essai", "xp set Essai 0 levels", *K.PLEIN); time.sleep(1); s0 = sac("a")
    # l'option coupée d'un seul côté : chacun chez soi, tout de suite
    regler("b", False); ok("coupé par un seul : arrêté des deux côtés", attendre(lambda: "en marche" not in rcon("a", "nexus echanges"), 40), rcon("a", "nexus echanges")); aller("a", "b"); time.sleep(3); ok("son inventaire reste à l'univers où il était", "Slot" not in sac("b")[0] + sac("b")[1], sac("b")); rcon("b", "give Essai bread 7", "xp set Essai 2 levels"); time.sleep(.5); aller("b", "a"); time.sleep(2); ok("là, tout est là", sac("a") == s0, sac("a"))
    # coupé pendant qu'il est ailleurs : l'inventaire est à l'univers où il joue
    regler("b", True); attendre(lambda: "en marche" in rcon("a", "nexus echanges") and "en marche" in rcon("b", "nexus echanges"), 40); ok("remis : ce qu'il avait là-bas le rejoint ici, à côté du reste", attendre(lambda: a("a", "bread") == 7, 25) and sac("a")[0].count("Slot") == 6 and sac("a")[1] == s0[1], sac("a")); s2 = sac("a"); aller("a", "b"); ok("là-bas, le même", pareil("b", s2), sac("b"))
    regler("a", False); attendre(lambda: "en marche" not in rcon("b", "nexus echanges"), 40); rcon("b", "give Essai carrot 1"); time.sleep(.5); s3 = sac("b"); aller("b", "a"); time.sleep(6); ok("coupé pendant qu'il était là-bas : rien ici", "Slot" not in sac("a")[0] + sac("a")[1], sac("a")); print("  ", lieu("a")); ok("et on sait où tout est", "ne le partage plus" in lieu("a"), lieu("a")); aller("a", "b"); time.sleep(2); ok("là-bas : tout", sac("b") == s3, sac("b"))
    # le joueur choisit pour lui
    regler("a", True); attendre(lambda: "en marche" in rcon("b", "nexus echanges"), 40); rcon("b", "execute as Essai run inventaire garder"); aller("b", "a"); time.sleep(4); ok("/inventaire garder : le sien reste là-bas", "Slot" not in sac("a")[0], sac("a")); aller("a", "b"); time.sleep(1); ok("il y est toujours", sac("b") == s3, sac("b")); rcon("b", "execute as Essai run inventaire suivre"); aller("b", "a"); ok("/inventaire suivre : il le suit", pareil("a", s3), sac("a")); K.fin()

def pannes():
    s0 = debut(); rcon("a", "save-all flush")
    FIL["mode"] = "aller"; aller("a", "b"); time.sleep(4); ok("le courrier n'arrive pas : là-bas, rien encore", "Slot" not in sac("b")[0], sac("b")); FIL["mode"] = "passe"; ok("le fil revient : tout arrive", pareil("b", s0, 25), sac("b"))
    FIL["mode"] = "retour"; FIL["perdus"] = 0; aller("b", "a"); attendre(lambda: FIL["perdus"], 10); time.sleep(5); ok(f"la réponse se perd {FIL['perdus']} fois : parti de là-bas, pas encore ici", "Slot" not in sac("a")[0] and "chez «" in lieu("b"), (sac("a"), lieu("b"))); FIL["mode"] = "passe"; ok("le fil revient : tout, une fois", pareil("a", s0, 25), sac("a"))
    # la réponse s'est perdue, et il rentre sans l'avoir eue
    FIL["mode"] = "retour"; FIL["perdus"] = 0; aller("a", "b"); attendre(lambda: FIL["perdus"], 10); aller("b", "a"); time.sleep(3); FIL["mode"] = "passe"; ok("rentré sans l'avoir reçu : l'autre jure qu'il n'a rien eu, tout revient", pareil("a", s0, 30), sac("a")); aller("a", "b"); ok("et repasse, une fois", pareil("b", s0, 20), sac("b")); aller("b", "a"); pareil("a", s0)
    # le donneur tué juste après avoir donné, avec un coffre vidé juste avant
    rcon("a", "setblock 8 -60 12 chest{Items:[{Slot:0b,id:\"minecraft:diamond\",count:20}]}", "save-all flush"); time.sleep(1); rcon("a", "tp Essai 8.5 -60 10.5"); time.sleep(.5); rcon("a", "data remove block 8 -60 12 Items", "give Essai diamond 20"); time.sleep(.3); s1 = sac("a"); aller("a", "b"); r = pareil("b", s1); tuer("a"); ok("20 diamants pris au coffre, il passe, l'univers de départ est tué", r); K.relancer("a"); seul("les 20 diamants : dans sa poche, plus dans le coffre", "diamond", 20, "b")
    # l'arrivée tuée juste après avoir reçu, sans avoir sauvé
    aller("b", "a"); pareil("a", s1); aller("a", "b"); pareil("b", s1); tuer("b"); K.relancer("b"); K.ouvrir("A", "b"); ok("l'arrivée tuée juste après : tout y est", pareil("b", s1, 25), sac("b"))
    # les deux tués en plein passage, réponse perdue
    FIL["mode"] = "retour"; FIL["perdus"] = 0; aller("b", "a"); attendre(lambda: FIL["perdus"], 10); tuer("a", "b"); FIL["mode"] = "passe"; K.relancer("a", "b"); K.ouvrir("A", "a"); ok("les deux tués entre les deux : tout, une fois", pareil("a", s1, 40), sac("a")); seul("et les diamants ne sont pas doublés", "diamond", 20, "a")
    # le jeu tué en plein passage
    rcon("a", "transfer 127.0.0.1 %d Essai" % E.S["b"][1]); time.sleep(.35); K.fermer("A", True); time.sleep(3); K.ouvrir("A", "b"); ok("jeu tué en plein passage : tout est où il revient", pareil("b", s1, 30), sac("b")); K.fermer("A", True); attendre(lambda: not la("b"), 40); K.ouvrir("A", "a"); ok("jeu tué là-bas, rouvert ici : tout l'a suivi", pareil("a", s1, 30), sac("a")); K.fin()

def machines():
    s0 = debut(); K.fermer("A"); attendre(lambda: not la("a"), 15); K.ouvrir("B", "b"); ok("un autre ordinateur, qui n'a jamais rien vu, dans l'autre univers : tout", pareil("b", s0, 25), sac("b")); rcon("b", "give Essai apple 3"); time.sleep(.5); s1 = sac("b"); K.fermer("B"); attendre(lambda: not la("b"), 15); K.ouvrir("A", "a"); ok("le premier ordinateur : le même, avec les pommes", pareil("a", s1, 25), sac("a"))
    aller("a", "b"); pareil("b", s1); K.fermer("A"); attendre(lambda: not la("b"), 15); tuer("b"); K.ouvrir("A", "a"); time.sleep(8); ok("l'autre univers éteint avec son inventaire : ici rien, et on lui dit où", "Slot" not in sac("a")[0] and "chez «" in lieu("a"), (sac("a"), lieu("a"))); print("  ", lieu("a")); rcon("a", "give Essai stick 2"); K.relancer("b"); ok("il se rallume : tout le rejoint, à côté de ce qu'il a trouvé entre-temps", attendre(lambda: a("a", "apple") == 3 and a("a", "stick") == 2 and sac("a")[1] == s1[1] and sac("a")[0].count("Slot") == s1[0].count("Slot") + 1, 45), sac("a"))
    # deux inventaires pleins se rejoignent
    rcon("a", "clear Essai stick"); regler("a", False); attendre(lambda: "en marche" not in rcon("b", "nexus echanges"), 40); s2 = sac("a"); aller("a", "b"); time.sleep(2); rcon("b", *[f"item replace entity Essai {c} with cobblestone 64" for c in [f"hotbar.{i}" for i in range(9)] + [f"inventory.{i}" for i in range(27)]]); time.sleep(.5); regler("a", True); attendre(lambda: "en marche" in rcon("b", "nexus echanges"), 40); time.sleep(6); ok("les poches pleines : rien n'est jeté", a("b", "cobblestone") == 36 * 64 and E.combien("b", "@e[type=item]") == 0, sac("b")); rcon("b", "clear Essai cobblestone"); ok("la place faite, le reste arrive", attendre(lambda: sac("b")[0].count("Slot") == s2[0].count("Slot") and a("b", "apple") == 3 and "Lame" in sac("b")[0] and "balise" in sac("b")[0], 20), sac("b")); K.fin()

if __name__ == "__main__":
    x = sys.argv[1:]; F = {"passe": passe, "pannes": pannes, "machines": machines}; K.t0 = time.time()
    if not x or x[0] not in F: sys.exit(__doc__)
    F[x[0]]()
