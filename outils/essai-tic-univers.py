#!/usr/bin/env python3
"""Tout l'univers est un nid : un Tic D'ESSAI se promène dans Minecraft sans rien de posé, passe une porte, vit dans l'usine, rentre. Réseau coupé (sinon il refuse de partir).
  nexus-banc sur dysno outils/banc-pc/isole.sh essai-tic-univers.py mc | univers | freedoom | librequake | pannes | etranger        une minute environ chacun ; plusieurs à la fois avec BANC=1…
  … essai-tic-univers.py suit mc | usine | freedoom | librequake | kit        il va vers la personne qu'on lui dit : une seule, puis deux, chacune son tour (3 min chacun)
Il faut le mod et l'usine compilés (BIN/usine) et nexus-lien (lien/dist)."""
import base64, importlib.util, json, os, re, secrets, shutil, signal, socket, struct, subprocess, sys, tempfile, threading, time
from pathlib import Path
s = importlib.util.spec_from_file_location("n", Path(__file__).with_name("essai-nid.py")); n = importlib.util.module_from_spec(s); s.loader.exec_module(n)
v, ok, rcon, attendre, M, W = n.v, n.ok, n.rcon, n.attendre, n.M, n.W
BIN = Path(os.environ.get("BIN", "/tmp/cargo-nexus-tic")); LIEN = v.R / "lien/dist/nexus-lien/linux-x64"; U = v.D / "usine"; PU, PA = 26461, v.S["a"][3]; SECRET = secrets.token_hex(32)
jeu = lambda: n.jeu("a"); la = lambda: jeu().get("la"); corps = lambda: v.combien("a", "@e[type=nexus:promeneur]")

# --- un univers du kit, et quelqu'un qui le regarde
KIT = {"usine": [BIN / "usine"], "freedoom": [BIN / "nexus-freedoom", "--prets", "/prets", "--parties", U / "parties"], "librequake": [BIN / "nexus-librequake", "--prets", os.environ.get("QUAKE", "/quake"), "--parties", U / "parties"], "kit": [BIN / "univers", U / "monde"]}; QUI = "usine"
def usine():
    U.mkdir(exist_ok=True); QUI == "kit" and not (U / "monde").exists() and subprocess.run([BIN / "univers", "neuf", "monde"], cwd=U, check=True, stdout=subprocess.DEVNULL); n.NP["usine"] = subprocess.Popen([*KIT[QUI], "--id", "usine", "--ecoute", f"127.0.0.1:{PU}", "--voisin", f"atelier={SECRET}", "--joindre", f"atelier=http://127.0.0.1:{PA}", "--lien", LIEN, "--cle", U / "univers.cle"], stdout=open(W / "usine.log", "a"), stderr=subprocess.STDOUT); return n.NP["usine"]
def fichier(): return next((f for f in U.glob("tic/*.json") if f.name != "cles.json"), None)
def hote():
    f = fichier()
    try: return json.loads(f.read_text()) if f else {}
    except (OSError, ValueError): return {}
def chez(): h = hote(); return [x for x in n.PORTS if n.etat(x).get("tic")] + (["nu"] if h.get("tic") and not h.get("route") else [])
class Regard(threading.Thread):
    """Un visiteur : qui est là, sous quelle forme, où. `entre` : il y joue, sans bouger."""
    def __init__(s, porte="", entre=False): super().__init__(daemon=True); s.gens, s.place, s.images, s.formes, s.porte, s.entre = {}, {}, [], [], porte, entre; s.moi, s.pas, s.verrou = None, 0, threading.Lock(); s.start()
    def dire(s, o): b = json.dumps(o).encode(); s.trame(0x81, b)
    def trame(s, g, b):
        m = os.urandom(4)
        with s.verrou: s.c.sendall(bytes([g, 0x80 | min(len(b), 126)]) + (struct.pack(">H", len(b)) if len(b) > 125 else b"") + m + bytes(x ^ m[i % 4] for i, x in enumerate(b)))
    def marcher(s, dure, lacet):
        """Il marche tout droit, comme un joueur : soixante pas par seconde, six par paquet."""
        for _ in range(int(dure * 10)): s.trame(0x82, bytes([1, 6]) + b"".join(struct.pack("<IbbBf", s.pas + i + 1, 127, 0, 0, lacet) for i in range(6))); s.pas += 6; time.sleep(.1)
    def run(s):
        s.c = c = socket.create_connection(("127.0.0.1", PU)); c.sendall(f"GET /scene HTTP/1.1\r\nHost: x\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Version: 13\r\nSec-WebSocket-Key: {base64.b64encode(os.urandom(16)).decode()}\r\n\r\n".encode()); f = c.makefile("rb")
        while f.readline().strip(): pass
        s.dire({"t": "bonjour", "scene": 1, "cap": {}, "porte": s.porte, "visiteur": "a" * 64}); dit = time.time()
        try:
            while (h := f.read(2)):
                if time.time() - dit > 5: dit = time.time(); s.dire({"t": "echo", "n": 1})
                l = h[1] & 127; l = struct.unpack(">H", f.read(2))[0] if l == 126 else struct.unpack(">Q", f.read(8))[0] if l == 127 else l; b = f.read(l); q = h[0] & 15
                if q == 1:
                    o = json.loads(b); t = o.get("t")
                    if "formes" in o: s.formes = list(o["formes"]); s.gens, s.place = {}, {}; s.entre and s.dire({"t": "entre"})
                    elif t == "voyageur": s.gens[o["id"]] = o.get("forme")
                    elif t == "part": s.gens.pop(o["id"], None); s.place.pop(o["id"], None)
                elif q == 2 and b[0] == 1:
                    if b[13] & 1: s.moi = struct.unpack_from("<3d", b, 14)
                    d = 14 + 72 * (b[13] & 1); k, = struct.unpack_from("<H", b, d); d += 2
                    for i, x, y, z, l, a in struct.iter_unpack("<HffffB", b[d:d + 19 * k]): s.place.setdefault(i, []).append((x, y, z, a))
                elif q == 2 and b[0] == 2:
                    k, = struct.unpack_from("<H", b, 9); o = 11
                    for _ in range(k):
                        i, im, x, y, z = struct.unpack_from("<HHfff", b, o); o += 20
                        if i == 65535: s.place.setdefault(0, []).append((x, y, z, im)); s.gens[0] = "figure"
                    k, = struct.unpack_from("<H", b, o)
                    if 65535 in struct.unpack_from(f"<{k}H", b, o + 2): s.gens.pop(0, None)
        except (OSError, ValueError): pass

def debut(avec):
    v.preparer(); v.S.pop("b"); u = json.loads((v.D / "a/univers/univers.json").read_text()) if (v.D / "a/univers/univers.json").exists() else None
    (v.D / "a/voisins.json").write_text(json.dumps({"port": PA, "voisins": {"usine": {"url": f"http://127.0.0.1:{PU}", "cle": SECRET}}})); (v.D / "a/nexus").mkdir(exist_ok=True); (v.D / "a/nexus/nid.json").write_text(json.dumps({"port": n.JEU["na"][1], "cle": n.CLE["na"]}))
    W.mkdir(); (W / "dehors").mkdir(); (W / "dehors/tic.tic").write_text("TIC 3\ng 1\nne 1796209200\npropre 0\nfuseau 3600\nk 0\n%%\n" + n.FIN); n.chez = chez; v.lancer("a"); avec and usine(); v.pret("a"); threading.Thread(target=n.veiller, daemon=True).start()
    rcon("a", "gamerule doMobSpawning false", "gamerule doDaylightCycle false", "time set 6000", "forceload add -16 -16 31 31", "setworldspawn 8 -60 8"); [n.nid(x) for x in n.PORTS]; ok("Tic d'essai est dehors", n.ici("dehors"), n.detail())
    n.programme("dehors", '(si (dans "na" ouverts) (fait "aller" "na"))\n(fait "montrer" "attend")\n'); ok("rien de posé dans ce monde : il vient quand même", n.ici("na", 40), n.detail()); ok("il a un corps, un seul", attendre(lambda: jeu().get("corps", -1) >= 0 and corps() == 1, 15), jeu()); print("   ", jeu().get("la"))
def fin():
    n.programme("na", '(fait "aller" "dehors")\n'); time.sleep(1); n.ici("dehors", 40); time.sleep(1); f = [str(p.relative_to(W)) for p in W.rglob("tic.tic")]; ok("à la fin, un seul fichier de lui ; jamais deux Tic", f == ["dehors/tic.tic"] and not hote().get("tic") and n.MAX[0] == 1, (f, n.MAX)); ok("et plus de corps", attendre(lambda: corps() == 0, 10))
    e = [l for l in (v.D / "a/sortie.log").read_text().splitlines() if ("/ERROR]" in l or "Exception" in l) and "No key layers" not in l and "[nexus] toile" not in l and not re.search("ggdrasil|authlib|UnknownHost|HttpTimeout|ConnectException", l)]; ok("journal du jeu sans erreur", not e, "\n".join(e[:6])); e = [l for p in W.glob("*.log") for l in p.read_text(errors="replace").splitlines() if "raté" in l or "jeu :" in l or "Traceback" in l or "panicked" in l]; ok("journaux des nids sans erreur", not e, "\n".join(e[:6]))
def moteur(): return {q[0]: q[1:] for q in jeu().get("moteur", [])}

def mc():
    debut(False); n.veut("na"); time.sleep(3); p = la(); time.sleep(3); ok("sans ordre, il ne bouge pas", max(abs(a - b) for a, b in zip(p, la())) < .02, (p, la()))
    rcon("a", "fill 24 -60 -16 24 -55 31 stone", "fill -16 -60 -16 23 -57 31 air"); n.veut("na", '"bouge" (liste (liste "x" 100))'); t = time.time(); a = la(); time.sleep(2); b = la(); print(f"    {(b[0] - a[0]) / (time.time() - t):.2f} m/s"); ok("il marche vers +x", b[0] > a[0] + 2, (a, b)); ok("le mur l'arrête, et il le sent", attendre(lambda: abs(la()[0] - 23.75) < .02 and moteur().get("x") == [0, -100], 15), (la(), moteur()))
    rcon("a", "fill 10 -60 -16 11 -60 31 stone"); n.veut("na", '"bouge" (liste (liste "x" -100))'); time.sleep(8); ok("un bloc plein est trop haut pour un pas", abs(la()[0] - 12.25) < .02, la()); n.veut("na", '"bouge" (liste (liste "x" -100) (liste "y" 100))'); ok("en sautant, il passe", attendre(lambda: la()[0] < 9, 12), la())
    rcon("a", "fill -16 -60 -16 23 -59 31 water"); n.veut("na", '"bouge" (liste (liste "y" 100))'); ok("dans l'eau, il nage", attendre(lambda: la()[1] > -58.9, 10), la()); rcon("a", "fill -16 -60 -16 23 -59 31 air")
    n.programme("na", '(si suit (fait "bouge" suit))\n' + n.FIN); time.sleep(3); p = la(); rcon("a", f"nexus essai quelquun {p[0] - 7:.2f} -60 {p[2] + 7:.2f}"); q = (p[0] - 7, p[2] + 7); ok("il sent où est quelqu'un, et s'il veut, il y va", attendre(lambda: abs(la()[0] - q[0]) + abs(la()[2] - q[1]) < 1.5, 12), (p, la(), jeu())); ok("il sent qu'il y a quelqu'un", dict(jeu()["sens"]).get("personnes", 0) > 0 if jeu()["sens"] else False, jeu()["sens"]); rcon("a", "nexus essai quelquun"); n.veut("na")
    c = jeu()["corps"]; rcon("a", "kill @e[type=nexus:promeneur]"); ok("tué : lui n'a rien, il a un autre corps, un seul", attendre(lambda: jeu()["corps"] not in (c, -1), 8) and corps() == 1 and chez() == ["na"], jeu()); p = la(); rcon("a", f"summon tnt {p[0]:.1f} {p[1]:.1f} {p[2]:.1f} {{fuse:1}}"); time.sleep(3); ok("une explosion non plus", corps() == 1 and chez() == ["na"], jeu())
    p = la(); x, y, z = int(p[0] // 1) + 3, int(p[1] // 1), int(p[2] // 1); rcon("a", n.cadre(x, y, z, n.pose("bion_interface", 28, 0, 28))); L = lambda: n.lieu("a", "bioninterface"); attendre(L, 12); n.veut("na", f'"lieu" "{L()}"'); ok("un appareil à côté : il peut y entrer, son corps s'en va", attendre(lambda: jeu()["tic"] == L() and corps() == 0, 15), jeu()); n.veut("na", '"lieu" "univers"'); ok("et en ressortir, à côté", attendre(lambda: jeu()["tic"] == "univers" and corps() == 1, 15) and sum((a - b) ** 2 for a, b in zip(la(), (x, y, z))) < 9, (la(), (x, y, z)))
    r = rcon("a", "nexus tic"); ok("/nexus tic dit où il se promène", "se promène ici" in r, r); rcon("a", "save-all flush"); time.sleep(1); ok("rien de lui dans le monde sauvegardé", subprocess.run(["grep", "-rlaE", "TIC 3|nexus:promeneur", str(v.D / "a/world")], capture_output=True).stdout == b"")
    rcon("a", "stop"); v.P["a"].wait(60); ok("le jeu s'arrête : il sort", n.ici("dehors", 45), n.detail()); v.lancer("a"); v.pret("a"); rcon("a", "forceload add -16 -16 31 31"); n.programme("dehors", '(si (dans "na" ouverts) (fait "aller" "na"))\n(fait "montrer" "attend")\n'); ok("relancé : il revient", n.ici("na", 40) and attendre(lambda: corps() == 1, 15), n.detail())

SORTE = "paire"
PORTE = lambda: rcon("a", f"execute in {M} positioned 8 -60 12 run nexus porte {SORTE} usine scene:{'minecraft' if QUI == 'usine' else 'ensemble'} 0 0 0")
def porte(t=40): v.ferme("a"); time.sleep(.5); return attendre(lambda: "ouverte" in PORTE(), t) and attendre(lambda: "usine" in rcon("a", "nexus tic"), 12)
# là-bas il marche, compte ses tours, et rentre au bout de K
def voyage(k): return f'(si (= ici "univers-usine") (fais (mets k (+ k 1)) (fait "bouge" (liste (liste "x" 60) (liste "z" -40))) (si (> k {k}) (fait "aller" "na"))))\n(si (= ici "na") (fais (si (> k 0) (mets fini 1)) (si (et (= k 0) (dans "univers-usine" ouverts)) (fait "aller" "univers-usine"))))\n' + n.FIN
def part(k): n.programme("na", "(mets k 0)\n" + n.FIN); time.sleep(2.5); n.programme("na", voyage(k)); return n.ici("nu", 45)
def univers():
    debut(True); n.veut("na"); ok("la porte s'ouvre sur l'usine", porte(), rcon("a", "nexus tic") + PORTE()); R = Regard(); time.sleep(1); ok("personne d'autre dans l'usine", 0 not in R.gens, R.gens)
    ok("il passe la porte : il vit dans l'usine", part(14), n.detail() + (W / "usine.log").read_text()[-600:]); ok("en petit robot", attendre(lambda: R.gens.get(0) == "robot", 5) and "robot" in R.formes, (R.gens, R.formes)); ok("son corps n'est plus dans Minecraft", attendre(lambda: corps() == 0, 5)); r = attendre(lambda: (t := rcon("a", "nexus tic")) and "Tic est dans l'univers" in t and t, 10); ok("et chez nous on sait où il est", bool(r), rcon("a", "nexus tic"))
    ok("il y marche", attendre(lambda: len(R.place.get(0, [])) > 60, 12), len(R.place.get(0, []))); l = R.place.get(0, []); d = [max(q[i] for q in l) - min(q[i] for q in l) for i in range(3)] if l else []; print("    vu", len(l), "fois, il a parcouru", [round(q, 1) for q in d]); ok("il s'y est déplacé pour de vrai", l and max(d) > 2, l[-3:])
    ok("et il revient tout seul", n.ici("na", 45), n.detail()); ok("on le voit repartir", attendre(lambda: 0 not in R.gens, 5), R.gens); ok("il est de nouveau dans Minecraft, près de la porte", attendre(lambda: corps() == 1, 10) and sum((a - b) ** 2 for a, b in zip(la(), (8, -60, 12))) < 3, la())
    ok("il y retourne", porte() and part(22), n.detail()); v.ferme("a"); ok("porte fermée derrière lui : il vit là-bas", n.reste("nu", 14), n.detail()); ok("rouverte : il rentre", porte() and n.ici("na", 45), n.detail())
def freedoom():
    global QUI, SORTE; QUI, SORTE = "freedoom", "simple"; debut(True); n.veut("na"); ok("la porte s'ouvre sur Freedoom", porte(), PORTE()); R = Regard("ensemble", True); ok("quelqu'un y joue", attendre(lambda: "1 est entré" in (W / "usine.log").read_text(), 20), (W / "usine.log").read_text()[-500:]); ok("il y va", part(16), n.detail() + (W / "usine.log").read_text()[-600:]); ok("dessiné comme les bêtes d'ici", attendre(lambda: R.gens.get(0) == "figure", 6), R.gens)
    ok("il y marche, une image après l'autre", attendre(lambda: len(R.place.get(0, [])) > 60, 12) and len({q[3] for q in R.place[0]}) == 3, {q[3] for q in R.place.get(0, [])}); l = R.place.get(0, []); d = [max(q[i] for q in l) - min(q[i] for q in l) for i in range(3)] if l else []; print("    parcouru", [round(q, 1) for q in d]); ok("pour de vrai", l and max(d) > 1.5, d); ok("il rentre, entier", n.ici("na", 45), n.detail()); ok("plus personne", attendre(lambda: 0 not in R.gens, 6), R.gens); ok("Freedoom n'a pas bronché", n.NP["usine"].poll() is None and "panicked" not in (W / "usine.log").read_text())
def librequake():
    global QUI, SORTE; QUI, SORTE = "librequake", "simple"; debut(True); n.veut("na"); lu = lambda: (W / "usine.log").read_text(); ok("la porte s'ouvre sur LibreQuake", porte(), PORTE()); R = Regard("ensemble", True); ok("quelqu'un y joue", attendre(lambda: "1 est entré" in lu(), 30), lu()[-500:]); ok("il y va", part(16), n.detail() + lu()[-600:]); ok("en petite bête", attendre(lambda: R.gens.get(0) == "tic", 6) and "tic" in R.formes, R.gens)
    ok("il y marche", attendre(lambda: len(R.place.get(0, [])) > 60, 12), len(R.place.get(0, []))); l = R.place.get(0, []); d = [max(q[i] for q in l) - min(q[i] for q in l) for i in range(3)] if l else []; print("    parcouru", [round(q, 1) for q in d]); ok("pour de vrai, sur le sol", l and max(d) > 1.5 and min(q[1] for q in l) > -200, d); ok("il rentre, entier", n.ici("na", 45), n.detail()); ok("plus personne", attendre(lambda: 0 not in R.gens, 6), R.gens); ok("LibreQuake n'a pas bronché", n.NP["usine"].poll() is None and "panicked" not in lu())
def pres(a, b, d): return a and b and (a[0] - b[0]) ** 2 + (a[2] - b[2]) ** 2 < d * d
def compagnie(tic, gens, t):
    """Pendant t secondes, auprès de qui il est (à moins de 2 m, d'un seul), dans l'ordre."""
    l, fin = [], time.time() + t
    while time.time() < fin:
        q = [i for i, g in enumerate(gens) if pres(tic(), g(), 2)]
        if len(q) == 1 and l[-1:] != q: l += q; print(f"    {t - fin + time.time():.0f} s : près de {'AB'[q[0]]}")
        time.sleep(.2)
    return l
def suit():
    """`suit` dit où est quelqu'un ; ce Tic d'essai y va toujours. Une seule personne, puis deux : chacune son tour (scene/src/suivi.rs, Suivi.java)."""
    global QUI, SORTE; QUI = sys.argv[2]; mc = QUI == "mc"; debut(not mc); n.veut("na")
    if mc:
        rcon("a", "fill -16 -60 -16 31 -55 31 air"); p = la(); A, B = (p[0] - 6, -60, p[2]), (p[0] + 7, -60, p[2]); n.programme("na", '(si suit (fait "bouge" suit))\n' + n.FIN); time.sleep(3); ok("personne : il ne bouge pas", pres(p, la(), .1), (p, la())); q = lambda i, g: rcon("a", f"nexus essai quelquun {g[0]:.2f} {g[1]} {g[2]:.2f} {i}")
        q(1, A); ok("une seule personne : il va vers elle", attendre(lambda: pres(la(), A, 1.5), 15), (la(), A)); time.sleep(5); ok("et il reste autour (il va et vient : ses ordres ont un temps de retard)", pres(la(), A, 3), (la(), A)); q(2, B); tic, gens = la, [lambda: A, lambda: B]
    else:
        SORTE = "paire" if QUI == "usine" else "simple"; ou = "ensemble" if QUI in ("freedoom", "librequake") else ""; lu = lambda: (W / "usine.log").read_text()[-700:]
        P = lambda: re.search(r"porte « (\S+) »", (W / "usine.log").read_text()); global PORTE
        if QUI == "kit": attendre(P, 10); PORTE = lambda: rcon("a", f"execute in {M} positioned 8 -60 12 run nexus porte simple usine scene:{P()[1]} 0 0 0")
        ok("la porte s'ouvre", porte(), PORTE() + lu()); a = Regard(ou, True); ok("A y joue", attendre(lambda: a.moi, 30), lu()); d0 = a.moi; ok("personne d'autre", 0 not in a.gens, a.gens)
        for i in range(8): # le côté dégagé : il s'éloigne de sa porte tout droit
            x = a.moi; a.marcher(1.2, i * .785); time.sleep(.3)
            if ((a.moi[0] - x[0]) ** 2 + (a.moi[2] - x[2]) ** 2) ** .5 > 3 and abs(a.moi[1] - x[1]) < .3: break
            a.marcher(1.2, i * .785 + 3.1416); time.sleep(.3)
        a.marcher(.6, i * .785); time.sleep(.3); print("    A de", [round(q, 1) for q in d0], "à", [round(q, 1) for q in a.moi]); tic = lambda: (a.place.get(0) or [None])[-1]
        n.programme("na", "(mets k 0)\n" + n.FIN); time.sleep(2.5); n.programme("na", '(si (= ici "univers-usine") (fais (mets k (+ k 1)) (si suit (fait "bouge" suit)) (si (> k 140) (fait "aller" "na"))))\n(si (= ici "na") (si (et (= k 0) (dans "univers-usine" ouverts)) (fait "aller" "univers-usine")))\n' + n.FIN); ok("il y va", n.ici("nu", 45), n.detail() + lu())
        ok("une seule personne : il va vers elle", attendre(lambda: pres(tic(), a.moi, 2), 25), (tic(), a.moi)); time.sleep(4); ok("et il y reste", pres(tic(), a.moi, 2), (tic(), a.moi)); b = Regard(ou, True); ok("B arrive par la porte", attendre(lambda: b.moi, 20), lu()); b.marcher(.9, i * .785 + 3.1416); time.sleep(.3); print("    B en", [round(q, 1) for q in b.moi], "· A en", [round(q, 1) for q in a.moi]); ok("assez loin l'un de l'autre pour en juger", not pres(a.moi, b.moi, 4), (a.moi, b.moi)); gens = [lambda: a.moi, lambda: b.moi]
    l = compagnie(tic, gens, 105); ok("à deux : A, puis B, puis A, sans hésiter", l[:3] == [0, 1, 0] and len(l) <= 4, l)
    if mc: rcon("a", "nexus essai quelquun"); n.veut("na")
    else: QUI == "usine" and porte(); ok("il rentre, entier", n.ici("na", 60), n.detail()); ok("l'univers n'a pas bronché", n.NP["usine"].poll() is None and "panicked" not in lu())
def pannes():
    debut(True); n.veut("na"); ok("la porte s'ouvre", porte(), PORTE()); ok("il est dans l'usine", part(9999), n.detail()); u = n.NP["usine"]; u.kill(); u.wait(); time.sleep(2); ok("usine tuée net : personne ne le recrée", [c for c in chez() if c != "nu"] == [], n.detail()); usine(); ok("elle repart : il s'y réveille", n.ici("nu", 30), n.detail())
    # sa volonté est là-bas : on la lui change en lui faisant croire à une minute plus tard, comme le ferait le temps
    n.NP["usine"].terminate(); n.NP["usine"].wait(20); time.sleep(1); f = fichier(); ok("usine arrêtée, sans envie de partir : il y dort, entier", chez() == ["nu"] and "TIC 3" in f.read_text(), n.detail()); f.write_text(f.read_text().replace("(> k 9999)", "(> k 0)")); usine(); ok("rouverte : il rentre", porte() and n.ici("na", 50), n.detail())
    L = lambda: (W / "na.log").read_text().count("passe la porte")
    for i in range(3):
        n.programme("na", "(mets k 0)\n" + n.FIN); porte(); time.sleep(2); k = L(); n.programme("na", voyage(2)); attendre(lambda: L() > k, 40)
        if i == 0: n.NP["usine"].kill(); n.NP["usine"].wait(); time.sleep(2); usine()
        if i == 1: n.NP["na"].kill(); n.NP["na"].wait(); time.sleep(1); n.nid("na")
        if i == 2: v.tuer("a"); v.lancer("a"); v.pret("a"); rcon("a", "forceload add -16 -16 31 31")
        c = attendre(lambda: len(chez()) == 1, 50); ok(["l'usine", "son nid", "Minecraft"][i] + " tué net pendant le passage : un seul, quelque part", c, n.detail()); porte(); ok("et il finit chez lui", attendre(lambda: porte(10) and n.ici("na", 25) or n.ici("dehors", 1), 90), n.detail())
        if chez() == ["dehors"]: n.programme("dehors", '(si (dans "na" ouverts) (fait "aller" "na"))\n(fait "montrer" "attend")\n'); n.ici("na", 40)
def etranger():
    """L'usine de quelqu'un d'autre, sur invitation : Tic n'y va que si quelqu'un d'ici a dit oui, et il en rentre toujours. La liaison est fausse (faux-lien.py) : pas de réseau ici."""
    F = Path(__file__).with_name("faux-lien.py"); os.environ.update(VRAI_LIEN=str(LIEN), NEXUS_LIEN=str(F), JAVA_TOOL_OPTIONS=f"-Dnexus.lien={F}"); debut(False); n.veut("na"); d = v.D / "ailleurs"; d.mkdir(); e = dict(os.environ, XDG_DATA_HOME=str(d)); lire = lambda: (W / "usine.log").read_text(errors="replace")
    n.NP["usine"] = subprocess.Popen([BIN / "usine", "--nom", "Chez Hibou", "--invitation"], stdout=open(W / "usine.log", "a"), stderr=subprocess.STDOUT, cwd=d, env=e); c = attendre(lambda: re.search(r"nexus-[0-9a-f]{64}-[0-9a-f]{32}", lire()), 20); ok("un code d'invitation", c, lire()); rcon("a", "nexus multivers ouvrir Chez A"); attendre(lambda: "Ouvert" in rcon("a", "nexus multivers liste"), 20); R = lambda: rcon("a", f"nexus multivers rejoindre {c[0]}")
    L = lambda: rcon("a", "nexus multivers liste"); u = attendre(lambda: (R(), time.sleep(4), re.search(r"(\w+) · « Chez Hibou", L()))[2], 60); ok("on se trouve, sans internet", u, L() + lire()); u = u[1]; print("   ", u); P = lambda: rcon("a", f"execute in {M} positioned 8 -60 12 run nexus porte simple {u} scene:minecraft 0 0 0"); ok("la porte s'ouvre", attendre(lambda: "ouverte" in P(), 30), P())
    f = lambda: next((x for x in d.rglob("*.json") if x.parent.name == "tic" and x.name != "cles.json"), None)
    def la_bas():
        try: h = json.loads(f().read_text()) if f() else {}
        except (OSError, ValueError): h = {}
        return ["nu"] if h.get("tic") and not h.get("route") else []
    n.chez = lambda: [x for x in n.PORTS if n.etat(x).get("tic")] + la_bas(); va = lambda k: f'(si (= ici "na") (fais (si (> k 0) (mets fini 1)) (si (et (= k 0) (dans "univers-{u}" ouverts)) (fait "aller" "univers-{u}"))))\n(si (= ici "univers-{u}") (fais (mets k (+ k 1)) (si (> k {k}) (fait "aller" "na"))))\n' + n.FIN
    def pars(k): n.programme("na", "(mets k 0)\n" + n.FIN); time.sleep(2.5); n.programme("na", va(k))
    ouvre = lambda: (v.ferme("a"), time.sleep(.5), attendre(lambda: "ouverte" in P(), 30))[2]
    r = attendre(lambda: (t := rcon("a", "nexus tic")) and "Par les portes" in t and "aucun univers" not in t and t, 15); print("   ", (r or rcon("a", "nexus tic")).strip())
    pars(5); ok("personne n'a dit oui : il a beau vouloir, il reste", n.reste("na", 12), n.detail()); r = rcon("a", f"nexus tic confiance {u} oui"); ok("quelqu'un dit oui", "peut y aller" in r, r); ok("il y va", n.ici("nu", 40), n.detail() + lire()[-600:]); ok("et il en rentre", n.ici("na", 45), n.detail() + lire()[-600:])
    ouvre(); pars(12); ok("il y retourne", n.ici("nu", 40), n.detail()); r = rcon("a", f"nexus tic confiance {u} non"); ok("on dit non pendant qu'il y est : il rentre quand même", "n'ira plus" in r and n.ici("na", 50), r + n.detail()); ouvre(); pars(5); ok("et n'y retourne plus", n.reste("na", 12), n.detail()); ok("le oui était gardé hors du monde, avec la clé", (v.D / "a/nexus/tic/confiance.json").read_text() == "{}")
if __name__ == "__main__":
    t0 = time.time(); tmp = tempfile.mkdtemp()
    try: {"mc": mc, "univers": univers, "freedoom": freedoom, "librequake": librequake, "pannes": pannes, "etranger": etranger, "suit": suit}[sys.argv[1]](); fin()
    finally:
        for p in [*n.NP.values(), *v.P.values()]: p.kill()
        shutil.rmtree(tmp)
    print(f"{len(v.FAUTES)} échec(s), {time.time() - t0:.0f} s"); sys.exit(bool(v.FAUTES))
