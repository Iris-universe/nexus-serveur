#!/usr/bin/env python3
"""Ce qu'on dit à Tic est-il ce que son DERNIER ordre a fait ? Un faux jeu mène son corps comme les vrais (Promeneur, scene/src/tic.rs), un Tic D'ESSAI donne un ordre différent
chaque seconde et compte les réponses qui ne vont pas avec. Le vrai nid.py et le vrai module_nexus.py, réseau coupé (il se relance lui-même dans une boîte sans réseau). Une demi-minute.
  outils/essai-nid-juste.py [DOSSIER_DU_MODULE]      (défaut : outils/nid ; NID=~/idees/labo/tic-simple). Le nid Rust a le même essai : cargo test, l_ordre_et_sa_reponse_vont_ensemble"""
import http.server, json, os, pathlib, shutil, subprocess, sys, tempfile, threading, time
if os.environ.get("BOITE") != "1": sys.exit(subprocess.run(["sudo", "unshare", "-n", "sh", "-c", 'ip link set lo up && exec setpriv --reuid "$1" --regid "$1" --clear-groups env HOME="$2" BOITE=1 NID="$3" "$0" "$4" $5', sys.executable, str(os.getuid()), os.environ["HOME"], os.environ.get("NID", os.path.expanduser("~/idees/labo/tic-simple")), str(pathlib.Path(__file__).resolve()), *map(os.path.abspath, sys.argv[1:])]).returncode)
ICI = pathlib.Path(__file__).resolve().parent; NID = pathlib.Path(os.environ.get("NID", pathlib.Path.home() / "idees/labo/tic-simple")); MODULE = pathlib.Path(sys.argv[1] if len(sys.argv) > 1 else ICI / "nid").resolve()
corps = {"ordre": 0.0, "t": time.monotonic(), "x": 0.0, "arret": 0.0}; coups = []; verrou = threading.Lock()
class Jeu(http.server.BaseHTTPRequestHandler):
    def log_message(s, *a): pass
    def do_POST(s):
        m = json.loads(s.rfile.read(int(s.headers["Content-Length"])))
        with verrou:
            t = time.monotonic(); dt = t - corps["t"]; b = round(corps["ordre"]) if dt > .2 else 0; o = next((q[1] for q in m.get("bouge") or [] if q[0] == "x"), None)
            if o is None and m["ici"] and coups: corps["arret"] += 1
            corps.update(ordre=o or 0.0, t=t); m["ici"] and coups.append((dt, o)); r = {"moi": "essai", "lieux": ["univers"], "arret": False, "internet": True, "entree": True, "portes": [], "passages": [], "entrees": [], "courrier": [], "vus": 1, "ecran": "", "moteur": [["x", b, 0]], "sens": []}
        d = json.dumps(r).encode(); s.send_response(200); s.send_header("Content-Length", str(len(d))); s.end_headers(); s.wfile.write(d)
PROG = '''(si (et k axes) (fais (mets n (+ (ou n 0) 1)) (si (= (choisir (premier axes) 1) k) (mets juste (+ (ou juste 0) 1)))))
(mets k (si (> (ou k 0) 50) (- k 43) (+ (ou k 0) 17)))
(fait "bouge" (liste (liste "x" k)))
(fait "montrer" "attend")
'''
w = pathlib.Path(tempfile.mkdtemp()); srv = http.server.ThreadingHTTPServer(("127.0.0.1", 0), Jeu); threading.Thread(target=srv.serve_forever, daemon=True).start()
try:
    lib = w / "lib"; lib.mkdir(); [shutil.copy(f, lib) for f in NID.glob("*.py")]; [shutil.copy(f, lib) for f in MODULE.glob("module_*.py")]; d = w / "na"; d.mkdir(); (d / "tic.tic").write_text("TIC 3\ng 1\nne 1796209200\npropre 0\nfuseau 3600\n%%\n" + PROG)
    (w / "conf.json").write_text(json.dumps({"url": f"http://127.0.0.1:{srv.server_port}/nid", "cle": "k"})); sys.path.insert(0, str(lib)); import tic, ticz
    p = subprocess.Popen([sys.executable, "-I", str(lib / "nid.py"), "--nom", "na", "--dossier", str(d), "--caps", "base,ecran", "--ecoute", "127.0.0.1:0", "--appareil", "non", "--module", f"nexus:{w}/conf.json"], stdout=(w / "log").open("w"), stderr=subprocess.STDOUT)
    time.sleep(28); p.terminate(); p.wait(15); e, _, _ = tic.lire(ticz.ouvrir((d / "tic.tic").read_bytes(), 1 << 30)); n, j = int(e.get("n", 0)), int(e.get("juste", 0))
    print(f"réponses : {n}, dont {j} vont avec son dernier ordre ; {len(coups)} battements, {int(corps['arret'])} sans ordre"); bon = n >= 15 and j >= n - 3
    print("ok" if bon else "RATÉ"); bon or print((w / "log").read_text()[-1500:]); sys.exit(not bon)
finally: srv.shutdown(); shutil.rmtree(w)
