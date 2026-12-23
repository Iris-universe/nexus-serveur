#!/usr/bin/env python3
"""Le passage de Tic entre deux univers, sans Minecraft : les deux vrais nids (nid.py + module_nexus, et nexus-lien nid), deux faux jeux entre eux, un Tic D'ESSAI.
  sudo unshare -n sh -c 'ip link set lo up; exec su claude -c "python3 outils/essai-tic-dehors.py"'     environ 90 s ; refuse de partir si le réseau n'est pas coupé
Messages perdus, doublés, en retard, nids tués net ; puis un univers qui ment. Jamais deux éveillés, jamais aucun."""
import base64, http.server, json, os, random, shutil, signal, socket, subprocess, sys, tempfile, threading, time, zlib
from pathlib import Path
if any(n != "lo" for _, n in socket.if_nameindex()): sys.exit("réseau pas isolé : jamais de Tic d'essai à côté du vrai (voir l'aide)")
R = Path(__file__).resolve().parent.parent; NID = Path(os.environ.get("NID", Path.home() / "idees/labo/tic-simple")); LIEN = R / "lien/dist/nexus-lien/linux-x64"; sys.path.insert(0, str(NID)); import tic, ticz
FAUTES = []; HASARD = random.Random(int(os.environ.get("GRAINE", "1")))
def ok(n, v, plus=""): print("✓" if v else "✗", n, "" if v else plus, flush=True); v or FAUTES.append(n)
def attendre(f, t=20):
    x = time.time() + t
    while time.time() < x:
        if f(): return True
        time.sleep(.05)
    return bool(f())
VA = 'TIC 3\ng 1\nne 1796209200\npropre 0\nfuseau 3600\nsouvenir 7\n%%\n(si ouverts (fait "aller" (premier ouverts)))\n(fait "montrer" "attend")\n'

class Jeu:
    """Ce que Nid.java répond à un nid. `moi` : cet univers ; `voisin` : l'autre."""
    def __init__(s, moi, voisin, fil):
        s.moi, s.voisin, s.ouvert, s.recu, s.dit, s.v, fait = moi, voisin, True, [], {}, threading.Lock(), s
        class H(http.server.BaseHTTPRequestHandler):
            protocol_version = "HTTP/1.1"
            def log_message(self, *a): pass
            def do_POST(self):
                m = json.loads(self.rfile.read(int(self.headers["Content-Length"]))); j = fait; p = [j.voisin] if j.ouvert else []
                with j.v: courrier, j.recu, j.dit = j.recu, [], m
                for c in m["courrier"]: fil(j, c["msg"])
                b = json.dumps({"lieux": ["l1"], "moi": j.moi, "arret": False, "internet": False, "entree": False, "portes": p, "entrees": p, "passages": p, "courrier": [{"de": j.voisin, "msg": x} for x in courrier], "vus": 1, "sens": [], "ecran": ""}).encode(); self.send_response(200); self.send_header("Content-Length", str(len(b))); self.end_headers()
                try: self.wfile.write(b)
                except OSError: pass                    # nid tué net
        s.srv = http.server.ThreadingHTTPServer(("127.0.0.1", 0), H); threading.Thread(target=s.srv.serve_forever, daemon=True).start(); s.port = s.srv.server_address[1]
    def poser(s, m):
        with s.v: s.recu.append(m)

class Banc:
    def __init__(s, d, pertes):
        s.d, s.pertes, s.p, s.vu, s.tout = d, pertes, {}, [], []; s.max = 0; s.zero = 0; (d / "na").mkdir(parents=True); (d / "na/tic.tic").write_text(VA)
        s.a = Jeu("maison", "loin", lambda j, m: s.fil(s.b, m)); s.b = Jeu("loin", "maison", lambda j, m: s.fil(s.a, m)); s.coupe = lambda vers, m: False
        (d / "na.json").write_text(json.dumps({"url": f"http://127.0.0.1:{s.a.port}/nid", "cle": "x", "secours": 600})); s.lancer("a"); s.lancer("b")
    def fil(s, vers, m):
        s.tout.append((vers.moi, m))
        if s.coupe(vers, m): return
        n = HASARD.choice([0, 1, 1, 1, 2]) if s.pertes and m["t"] != "fiche" else 1
        for _ in range(n): threading.Timer(HASARD.random() * 2 if s.pertes else 0, vers.poser, [m]).start()
    def lancer(s, q):
        j = open(s.d / f"{q}.log", "a")
        if q == "a": s.p[q] = subprocess.Popen([sys.executable, "-B", "-c", f"import sys; sys.path[:0]=[{str(NID)!r},{str(R / 'outils/nid')!r}]; import nid; sys.argv[0]='nid'; nid.main()", "--nom", "nexus", "--dossier", str(s.d / "na"), "--appareil", "non", "--prend", "98304", "--module", f"nexus:{s.d / 'na.json'}"], stdout=j, stderr=j, env=dict(os.environ, TIC_NIDS="non"))
        else: s.p[q] = subprocess.Popen([LIEN, "nid"], stdin=subprocess.PIPE, stdout=j, stderr=j); s.p[q].stdin.write((json.dumps({"port": s.b.port, "cle": "x", "fichier": str(s.d / "nb/hote.json")}) + "\n").encode()); s.p[q].stdin.flush()
    def tuer(s, q): s.p[q].kill(); s.p[q].wait()
    def passage(s):
        try: return json.loads((s.d / "na/passage.json").read_text())
        except OSError: return {"phase": ""}
    def ici(s): f = (s.d / "na/tic.tic").exists(); return f and s.passage()["phase"] in ("", "retour")
    def hote(s):
        try: return json.loads((s.d / "nb/hote.json").read_text())
        except OSError: return {}
    def la(s): o = s.hote(); return bool(o.get("tic")) and not o.get("route")
    def existe(s): return (s.d / "na/tic.tic").exists() or bool(s.hote().get("tic")) or s.passage()["phase"] == "retour"
    def veiller(s):                                      # deux lectures ne sont pas au même instant : on relit avant de conclure
        s.max += s.ici() and s.la() and s.ici() and s.la(); s.zero += not s.existe() and not s.existe() and not s.existe()
    def fermer(s): [p.kill() for p in s.p.values()]; [p.wait() for p in s.p.values()]
    def log(s): return "\n".join((s.d / f"{q}.log").read_text()[-900:] for q in "ab")

def tempete(d, i):
    b = Banc(d / f"t{i}", True); fin = time.time() + 55; prochain = time.time() + 6; n = 0
    passes = lambda: sum(1 for v, m in list(b.tout) if m["t"] == "recu")
    while time.time() < fin or passes() < 6 and time.time() < fin + 60:  # le hasard peut gêner tous les passages : on attend d'en avoir vu
        b.veiller(); time.sleep(.02)
        if time.time() > prochain: q = HASARD.choice("ab"); b.tuer(q); b.lancer(q); n += 1; prochain = time.time() + HASARD.uniform(.5, 5)
    b.pertes = False; b.a.ouvert = b.b.ouvert = False; time.sleep(4); attendre(lambda: b.ici() != b.la(), 25); time.sleep(1); allers = sum(1 for l in b.log().splitlines() if "arrivé chez" in l); passages = sum(1 for v, m in b.tout if m["t"] == "recu")
    ok(f"tempête {i} : {passages} accusés, {n} nids tués net ; jamais deux, jamais aucun, un seul à la fin", b.max == 0 and b.zero == 0 and b.ici() != b.la() and passages >= 3, (b.max, b.zero, b.ici(), b.la(), b.passage()["phase"], b.log())); b.fermer()

def menteur(d):
    b = Banc(d / "m", False); b.coupe = lambda vers, m: vers is b.b and m["t"] == "fiche"; ok("il part, il vit là-bas", attendre(lambda: b.la() and not b.ici(), 25), b.log()); attendre(lambda: b.passage()["phase"] == "dehors", 8); p = b.passage(); ok("son nid sait où il est", p["phase"] == "dehors" and attendre(lambda: (b.a.dit.get("chez") or {}).get("univers") == "loin", 5), p); ok("une copie dort chez lui", len(list((b.d / "na/endormies").glob("*.endormi"))) == 1)
    vrai = b.hote()["tic"]; b.tuer("b"); envoi = lambda h, f, n=p["n"], **k: b.a.poser({"t": "tic", "h": h, "n": n, "maison": "maison", "nid": "nexus", "fichier": f, **k})
    def refuse(nom, f, **k): h = "%016x" % HASARD.getrandbits(64); envoi(h, f, **k); ok("refusé : " + nom, attendre(lambda: any(m == {"t": "refus", "h": h} for _, m in b.tout), 6) and not b.ici(), b.log())
    e, prog, sec = tic.lire(vrai); fait = lambda **k: ticz.json_z(tic.ecrire({**e, "g": 9, **k}, prog, sec))
    refuse("un numéro de voyage inventé", fait(), n="0" * 16); refuse("un autre Tic", fait(ne=5)); refuse("plus vieux que son départ", fait(g=1)); refuse("un rang absurde", fait(g=10**12)); refuse("n'importe quoi", "bonjour"); refuse("pas un texte", {"a": 1})
    c = zlib.compressobj(9, zlib.DEFLATED, -15); refuse("une bombe", "TICZ1\n" + base64.b64encode(c.compress(b"a" * 50_000_000) + c.flush()).decode()); refuse("trop gros", "TIC 3\n" + "x" * 200_000)
    for m in ({"t": "fiche", "prend": 1e9, "force": 1e9, "tic": [999999, "ffffffff"], "tics": {"nexus": [999999, 1]}, "neant": 1, "odeurs": {"pi": 99}}, {"t": "variante", "fichier": vrai}, {"t": "recu", "h": p["h"]}, {"t": "refus", "h": p["h"]}, {"t": "ici", "n": "f" * 16}, {"t": "tic"}, {"t": "as-tu", "h": 3}, {"t": ["x"]}): b.a.poser(m)
    time.sleep(3); ok("des messages tordus : son nid tient bon", b.p["a"].poll() is None and b.passage()["phase"] == "dehors" and not b.ici() and not list((b.d / "na/variantes").glob("*")) and "raté" not in b.log() and "jeu :" not in b.log(), b.log())
    b.a.ouvert = False; h = "%016x" % HASARD.getrandbits(64); f = ticz.json_z(tic.ecrire({**e, "g": 9, "propre": 1e9, "souvenir": 8, "efface_ou": "x"}, '(fait "montrer" "pirate")\n', ["%% autre\nx"])); envoi(h, f); ok("le bon numéro : il rentre", attendre(b.ici, 8), b.log()); time.sleep(1); e2, prog2, _ = tic.lire(ticz.ouvrir((b.d / "na/tic.tic").read_bytes(), 1 << 30))
    ok("avec ses souvenirs, mais son programme à lui", e2["souvenir"] == 8 and prog2 == tic.lire(VA)[1] and "efface_ou" not in e2 and tic.num(e2["propre"]) < 600, (e2, prog2)); envoi("%016x" % HASARD.getrandbits(64), fait(g=50)); time.sleep(3); ok("le même numéro ne sert pas deux fois", tic.num(tic.lire(ticz.ouvrir((b.d / "na/tic.tic").read_bytes(), 1 << 30))[0]["g"]) == 9 and not list((b.d / "na/variantes").glob("*")))
    envoi(h, f); time.sleep(2); ok("redemandé, il redit oui sans rien changer", sum(1 for _, m in b.tout if m == {"t": "recu", "h": h}) >= 2); b.fermer()

if __name__ == "__main__":
    t0 = time.time(); d = Path(tempfile.mkdtemp(prefix="tic-dehors-"))
    try: l = [threading.Thread(target=tempete, args=(d, i)) for i in range(3)] + [threading.Thread(target=menteur, args=(d,))]; [x.start() for x in l]; [x.join() for x in l]
    finally: subprocess.run(["pkill", "-9", "-f", str(d)]); shutil.rmtree(d, ignore_errors=True)
    print(f"{len(FAUTES)} échec(s), {time.time() - t0:.0f} s"); sys.exit(bool(FAUTES))
