#!/usr/bin/env python3
"""Les nids de Tic : un Tic D'ESSAI, dans un réseau coupé du monde (sinon le script refuse de partir), deux univers, et toutes les pannes. Jamais deux Tic, jamais perdu.
  sudo unshare -n sh -c 'ip link set lo up; exec su claude -c "python3 outils/essai-nid.py"'     mêmes conditions que essai-voyage.py, 2 à 3 min
  essai-nid.py chemins | pannes : une moitié seulement ; les deux à la fois avec BANC=1 pour l'une
  NID=dossier de nid.py (défaut ~/idees/labo/tic-simple). Les délais des nids sont raccourcis d'autant : accusé 15 s, fiche 12 s, jeu muet 10 s."""
import importlib.util, json, os, re, shutil, signal, socket, subprocess, sys, tempfile, threading, time, urllib.request, urllib.error
from pathlib import Path
if any(n != "lo" for _, n in socket.if_nameindex()): sys.exit("réseau pas isolé : jamais de Tic d'essai à côté du vrai (voir l'aide)")
s = importlib.util.spec_from_file_location("a", Path(__file__).with_name("essai-antennes.py")); a = importlib.util.module_from_spec(s); s.loader.exec_module(a)
v, ok, rcon, attendre, cadre, pose, M = a.v, a.ok, a.rcon, a.attendre, a.cadre, a.pose, a.M
NID = Path(os.environ.get("NID", Path.home() / "idees/labo/tic-simple")); W = v.D / "nids"; PORTS = {"dehors": 26441, "na": 26442}; JEU = {"na": ("a", 26451)}; CLE = {"na": "a" * 40}; NP = {}; MAX = [0, ""]
LANCEUR = "import sys; sys.path[:0]=[%r,%r]; import nid, module_nexus as m; nid.ATTENTE, nid.FRAIS, m.MORT, m.FRAIS = 15, 12, 10, 8; sys.argv[0]='nid'; nid.main()" % (str(NID), str(v.R / "outils/nid"))
def nid(n):
    (W / n).mkdir(parents=True, exist_ok=True); c = [sys.executable, "-B", "-c", LANCEUR, "--nom", n, "--dossier", str(W / n), "--caps", "base,ecran", "--ecoute", f"127.0.0.1:{PORTS[n]}", "--appareil", "non", "--prend", "98304"]
    if n in JEU: r = W / f"{n}.json"; r.write_text(json.dumps({"url": f"http://127.0.0.1:{JEU[n][1]}/nid", "cle": CLE[n], "secours": 20})); c += ["--voisin", f"http://127.0.0.1:{PORTS['dehors']}/tic-nid", "--module", f"nexus:{r}"]
    NP[n] = subprocess.Popen(c, stdout=open(W / f"{n}.log", "a"), stderr=subprocess.STDOUT, env=dict(os.environ, TIC_NIDS="non"))
def etat(n):
    try: return json.loads(urllib.request.urlopen(f"http://127.0.0.1:{PORTS[n]}/etat", timeout=2).read())
    except OSError: return {}
def invite():                                            # le nid livré avec le mod, chez b : son fichier dit tout
    try: return json.loads((v.D / "b/nexus/tic/voisin.json").read_text())
    except OSError: return {}
def chez(): h = invite(); return [n for n in PORTS if etat(n).get("tic")] + (["nb"] if h.get("tic") and not h.get("route") else [])
def veiller():
    while True:
        c = chez()
        if len(c) > 1: c = [n for n in c if n in chez()]
        if len(c) > MAX[0]: MAX[:] = [len(c), str(c)]
        time.sleep(.3)
def ici(n, t=30): return attendre(lambda: chez() == [n], t)
FIN = '(si arret (fait "aller" (premier ouverts)))\n(fait "montrer" "attend")\n'
def veut(n, *f):                                          # son programme d'essai : ce qu'il veut faire, à la place de choisir
    t = W / n / "g.tmp"; t.write_text("TIC 3\n%%\n" + "".join(f"(fait {x})\n" for x in f) + FIN); t.rename(W / n / "greffe.tic"); return attendre(lambda: not (W / n / "greffe.tic").exists(), 10)
RENTRE = "bioninterface-668-5120-796"; LABAS = '"aller" "univers-voisin"'
def programme(n, corps): t = W / n / "g.tmp"; t.write_text("TIC 3\n%%\n" + corps); t.rename(W / n / "greffe.tic")
def visite():                                            # il y va ; là-bas il reste, jusqu'à ce qu'un appareil apparaisse au bon endroit
    rcon("b", "setblock 10 80 12 air"); programme("na", f'(si (dans "{RENTRE}" lieux) (fait "aller" "na"))\n(si (dans "univers-voisin" ouverts) (fait {LABAS}))\n' + FIN); return ici("nb", 45)
def rentre(t=45): programme("na", FIN); rcon("b", cadre(10, 80, 12, pose("bion_interface", 28, 0, 28))); return ici("na", t)
def jeu(q): return json.loads(rcon(q, "nexus essai nid"))
def lieu(q, p): return next((x["nom"] for x in jeu(q)["lieux"] if x["nom"].startswith(p)), None)
def reste(n, t): f = time.time() + t; return all((time.sleep(1), chez() == [n])[1] for _ in range(int(t)))
def detail(): return json.dumps({n: {k: etat(n).get(k) for k in ("tic", "voisins", "montre")} for n in PORTS}) + "\n" + "\n".join(n + " : " + " | ".join((W / f"{n}.log").read_text().splitlines()[-5:]) for n in PORTS) + "\n" + "\n".join(q + " : " + rcon(q, "nexus tic", "nexus essai nid")[0] for q in v.S if v.P[q].poll() is None)
def appareils(q):                                        # cet essai regarde les appareils : dehors, il se promène (essai-tic-univers.py)
    f = v.D / q / "univers/univers.json"; u = json.loads(f.read_text()); u["tic"] = {"libre": False}; f.write_text(json.dumps(u))
def antenne(q, u): rcon(q, cadre(4, 80, 8, pose(u + ":antenne", 30, 0, 30), pose(u + ":secteur", 26, 0, 30)), "setblock 4 80 4 nexus:generateur"); time.sleep(.5); rcon(q, "nexus portail 4 80 4 remplir", "nexus essai cable 4 80 4 4 80 8")
def parabole(): return cadre(12, 87, 4, pose("atelier:parabole", 7, 0, 7))
def grande(): rcon("a", *[cadre(12, 80 + i, 4, pose("atelier:mat", 28, 0, 28), *([pose("atelier:secteur", 24, 0, 30)] if i == 0 else [])) for i in range(7)], parabole(), "setblock 12 80 0 nexus:generateur", "setblock 8 80 1 nexus:poteau"); time.sleep(.5); r = rcon("a", "nexus portail 12 80 0 remplir", "nexus essai cable 12 80 0 12 80 4", "nexus essai cable 12 80 0 8 80 1", "nexus essai cable 8 80 1 4 80 4"); any(r[1:]) and sys.exit(f"câbles du banc : {r}")
def porte():                                             # un chemin des deux côtés ; un univers qui vient de démarrer refuse la première porte : on rouvre, comme un joueur
    relie = lambda: all("aucun univers" not in rcon(q, "nexus tic") for q in "ab")
    for _ in range(6):
        if attendre(lambda: "ouverte" in a.porte(), 15) and attendre(relie, 9): return True
        v.ferme("a"); v.ferme("b")
    return False
if __name__ == "__main__":
    t0 = time.time(); tmp = Path(tempfile.mkdtemp()); voisin = tmp / "univers-voisin"
    try:
        v.preparer(); shutil.copytree(v.R.parent / "univers-atelier", voisin, ignore=shutil.ignore_patterns(".git")); (voisin / "data/atelier").rename(voisin / "data/voisin")
        for f in voisin.rglob("*.json"):
            if "inclus" not in f.relative_to(voisin).parts: f.write_text(re.sub(r'"atelier:', '"voisin:', f.read_text()))
        u = json.loads((voisin / "univers.json").read_text()); u["id"] = "voisin"; u["nom"] = "Le voisin"; (voisin / "univers.json").write_text(json.dumps(u)); shutil.rmtree(v.D / "b/univers", ignore_errors=True)
        subprocess.run([sys.executable, v.R / "outils/univers.py", "poser", voisin, v.D / "b"], check=True, stdout=subprocess.DEVNULL)
        c = v.D / "a/voisins.json"; x = json.loads(c.read_text()); x["voisins"] = {"voisin": x["voisins"].pop("neant")}; c.write_text(json.dumps(x))
        for n, (q, p) in JEU.items(): (v.D / q / "nexus").mkdir(exist_ok=True); (v.D / q / "nexus/nid.json").write_text(json.dumps({"port": p, "cle": CLE[n]}))
        appareils("a"); appareils("b"); W.mkdir(); (W / "dehors").mkdir(); (W / "dehors/tic.tic").write_text('TIC 3\ng 1\nne 1796209200\npropre 0\nfuseau 3600\n%%\n' + FIN)
        v.lancer("a"); v.lancer("b"); v.pret("a"); v.pret("b"); threading.Thread(target=veiller, daemon=True).start()
        for q in v.S: rcon(q, "gamerule doMobSpawning false", "forceload add 0 0 15 15")
        for n in PORTS: nid(n)
        print(f"prêts en {time.time() - t0:.0f} s"); ok("Tic d'essai est dehors", ici("dehors"), detail())
        # --- les appareils, sans réseau
        PART = sys.argv[1:]; rcon("a", cadre(6, 80, 12, pose("bion_interface", 28, 0, 28)), cadre(9, 80, 12, pose("face_hologramme", 28, 0, 28)), cadre(4, 80, 1, pose("face_matrice", 28, 0, 28), pose("atelier:secteur", 24, 0, 28)), cadre(14, 80, 12, pose("cubion", 28, 0, 28))); time.sleep(1)
        if PART != ["pannes"]:
            l = jeu("a")["lieux"]
            ok("trois appareils à puce, le cubion vide n'en est pas un", len(l) == 3 and not any(x["relie"] for x in l), l); veut("dehors", '"aller" "na"'); ok("sans antenne ni câble : aucun chemin, il reste dehors", reste("dehors", 8), detail())
            antenne("a", "atelier"); ok("une antenne sans vrai internet relie les puces radio, pas la matrice", attendre(lambda: all(x["relie"] != x["nom"].startswith("facematrice") for x in jeu("a")["lieux"]), 10), jeu("a")); ok("il ne peut toujours pas entrer", reste("dehors", 7), detail())
        # --- la passerelle
        if PART == ["pannes"]: antenne("a", "atelier"); veut("dehors", '"aller" "na"')
        grande(); ok("la grande antenne ouvre le chemin : il vient", ici("na", 40), detail()); ok("il est dans un appareil relié", attendre(lambda: jeu("a")["tic"], 10), detail()); print("   dans", jeu("a")["tic"])
        if PART != ["pannes"]:
            H = lieu("a", "facehologramme"); veut("na", f'"lieu" "{H}"'); ok("il va sur la face hologramme", H and attendre(lambda: jeu("a")["tic"] == H, 12), detail()); X = lieu("a", "facematrice"); veut("na", f'"lieu" "{X}"'); time.sleep(4); ok("la matrice n'a ni radio ni câble : il n'y va pas", jeu("a")["tic"] != X, detail())
            print("  ", rcon("a", "nexus essai cable 8 80 1 4 80 1")); ok("un câble branché : il y va", attendre(lambda: jeu("a")["tic"] == X, 12), detail()); veut("na", f'"lieu" "{H}"'); attendre(lambda: jeu("a")["tic"] == H, 12)
            rcon("a", "setblock 9 80 12 air"); ok("l'appareil cassé sous lui : il est dans un autre", attendre(lambda: jeu("a")["tic"] not in ("", H), 12) and chez() == ["na"], detail()); rcon("a", cadre(9, 80, 12, pose("face_hologramme", 28, 0, 28)))
            # --- sécurité
            def post(cle, o):
                try: return json.loads(urllib.request.urlopen(urllib.request.Request(f"http://127.0.0.1:{JEU['na'][1]}/nid", json.dumps(o).encode(), {"X-Nid-Cle": cle}), timeout=5).read())
                except urllib.error.HTTPError as e: return e.code
            ok("sans la clé, le jeu ne répond pas", post("x" * 40, {}) == 403)
            # --- d'un univers à l'autre
            antenne("b", "voisin"); rcon("b", cadre(6, 80, 12, pose("bion_interface", 28, 0, 28))); attendre(lambda: "ouverte" in rcon("b", f"execute in {M} positioned 8 80 8 run nexus porte tablette atelier {M} 8 80 8"), 40); v.ferme("b"); time.sleep(1)
            veut("na", LABAS); ok("pas de porte : il n'y va pas", reste("na", 6), detail()); ok("une porte entre les deux univers", porte(), a.porte()); ok("sans rien régler ni installer, il passe la porte", visite(), detail()); ok("il est dans un appareil de là-bas", attendre(lambda: jeu("b")["tic"], 10), detail())
            attendre(lambda: "Tic est dans l'univers" in rcon("a", "nexus tic"), 10); t = rcon("a", "nexus tic"); ok("chez nous, on sait où il est", "Tic est dans l'univers" in t and "voisin" in t.lower(), t); ok("et il revient par la porte", rentre(), detail()); ok("il y retourne", visite() and attendre(lambda: jeu("b")["tic"], 10), detail())
            v.ferme("a"); v.ferme("b"); time.sleep(4); programme("na", FIN); rcon("b", cadre(10, 80, 12, pose("bion_interface", 28, 0, 28))); ok("porte fermée derrière lui : il vit là-bas", reste("nb", 10), detail()); ok("porte rouverte : il rentre", porte() and ici("na", 45), detail())
            # --- univers banni pendant qu'il y est
            ok("il y est encore", porte() and visite(), detail()); rcon("a", "nexus multivers bloquer voisin"); time.sleep(3); rcon("b", cadre(10, 80, 12, pose("bion_interface", 28, 0, 28))); programme("na", FIN); ok("banni pendant qu'il y est : entier, là-bas", reste("nb", 8), detail()); rcon("a", "nexus multivers debloquer voisin"); time.sleep(2); ok("le ban levé, il rentre", attendre(lambda: "ouverte" in a.porte(), 40) and ici("na", 45), detail())
            rcon("a", "nexus multivers bloquer voisin"); veut("na", LABAS); a.porte(); ok("un univers banni ne le reçoit pas", reste("na", 8), detail()); rcon("a", "nexus multivers debloquer voisin"); v.ferme("a"); v.ferme("b"); veut("na", '"aller" "dehors"'); ok("et il retourne dehors", ici("dehors", 45), detail())
        # --- les pannes
        if PART == ["pannes"]: veut("na", '"aller" "dehors"'); ici("dehors", 30); antenne("b", "voisin"); rcon("b", cadre(6, 80, 12, pose("bion_interface", 28, 0, 28))); attendre(lambda: "ouverte" in rcon("b", f"execute in {M} positioned 8 80 8 run nexus porte tablette atelier {M} 8 80 8"), 40); v.ferme("b")
        if PART != ["chemins"]:
            veut("dehors", '"aller" "na"'); ok("il revient dans le jeu", ici("na", 30) and attendre(lambda: jeu("a")["tic"], 10), detail()); rcon("a", "setblock 12 87 4 air"); t1 = time.time(); attendre(lambda: not any(x["net"] for x in jeu("a")["lieux"]), 25); print(f"   coupée en {time.time() - t1:.1f} s"); time.sleep(2.5); veut("na", '"aller" "dehors"'); ok("grande antenne coupée : il reste, vivant", reste("na", 8), detail()); ok("puis il sort quand même", ici("dehors", 45), detail()); rcon("a", parabole())
            veut("dehors", '"aller" "na"'); ok("de retour", ici("na", 40), detail()); rcon("a", "save-all flush"); shutil.copytree(v.D / "a/world", tmp / "world"); veut("na"); v.tuer("a"); ok("serveur tué net : il sort sain et sauf", ici("dehors", 45), detail())
            shutil.rmtree(v.D / "a/world"); shutil.copytree(tmp / "world", v.D / "a/world"); (v.D / "a/world/session.lock").unlink(missing_ok=True); v.lancer("a"); v.pret("a"); time.sleep(8); ok("vieux monde restauré (sauvé quand il y était) : toujours un seul, dehors", reste("dehors", 6) and not jeu("a")["ici"], detail())
            ok("rien de lui dans le monde sauvegardé", subprocess.run(["grep", "-rlE", "TIC 3|propre 0|premier ouverts", str(tmp / "world")], capture_output=True).stdout == b"")
            veut("dehors", '"aller" "na"'); ok("le jeu relancé l'accueille", ici("na", 40), detail()); veut("na"); NP["na"].kill(); NP["na"].wait(); time.sleep(3); ok("nid tué net : le jeu ne le montre plus", attendre(lambda: not jeu("a")["ici"], 15), jeu("a")); nid("na"); ok("nid relancé : il y est encore, une fois", ici("na", 20) and attendre(lambda: jeu("a")["tic"], 10), detail())
            NP["na"].send_signal(signal.SIGTERM); NP["na"].wait(20); ok("nid arrêté proprement : il est sorti d'abord", ici("dehors", 10), detail()); nid("na"); veut("dehors", '"aller" "na"'); ok("il revient", ici("na", 40), detail())
            # --- entre deux univers, au pire moment
            L = lambda: (W / "na.log").read_text(); passe = lambda k: attendre(lambda: L().count("passe la porte") > k, 40)
            rcon("b", "save-all flush"); ok("la porte se rouvre", porte()); k = L().count("passe la porte"); programme("na", f'(si (dans "univers-voisin" ouverts) (fait {LABAS}))\n' + FIN); r = passe(k); v.tuer("b"); time.sleep(3); ok("l'autre univers tué pendant le passage : éveillé nulle part ou à un seul endroit", r and len(chez()) <= 1, detail()); programme("na", FIN); v.lancer("b"); v.pret("b"); rcon("b", "forceload add 0 0 15 15"); ok("relancé : il est d'un seul côté", attendre(lambda: len(chez()) == 1, 60), detail()); print("   il est chez", chez())
            if chez() == ["nb"]: ok("et il rentre", porte() and rentre(60), detail())
            ok("la porte tient", porte()); k = L().count("passe la porte"); programme("na", f'(si (dans "{RENTRE}" lieux) (fait "aller" "na"))\n(si (dans "univers-voisin" ouverts) (fait {LABAS}))\n' + FIN); rcon("b", "setblock 10 80 12 air"); passe(k); NP["na"].kill(); NP["na"].wait(); time.sleep(2); nid("na"); ok("son nid tué pendant le passage : un seul, là-bas ou ici", attendre(lambda: len(chez()) == 1, 40), detail()); ok("il y est", ici("nb", 45), detail())
            v.tuer("b"); v.lancer("b"); v.pret("b"); rcon("b", "forceload add 0 0 15 15"); ok("l'autre univers planté pendant qu'il y est : il s'y réveille", ici("nb", 30) and attendre(lambda: jeu("b")["ici"], 40), detail()); ok("et rentre", porte() and rentre(60), detail())
            ok("il y retourne", porte() and visite(), detail()); programme("na", FIN); ok("il y est quand l'univers s'arrête", porte() and chez() == ["nb"], detail()); rcon("b", "stop"); v.P["b"].wait(60); ok("l'autre univers s'arrête, porte ouverte : il rentre d'abord", ici("na", 25), detail()); v.lancer("b"); v.pret("b")
            veut("na"); rcon("a", "stop"); v.P["a"].wait(60); ok("serveur arrêté proprement : il sort", ici("dehors", 45), detail())
        else: NP["na"].send_signal(signal.SIGTERM); NP["na"].wait(20); ici("dehors", 10)
        n = [str(p.relative_to(W)) for p in W.rglob("variantes/*.tic")]; ok("aucune variante : jamais été double", not n, n); ok("à aucun moment deux Tic", MAX[0] == 1, MAX); time.sleep(2); f = [str(p.relative_to(W)) for p in W.rglob("tic.tic")]; ok("un seul fichier de lui", f == ["dehors/tic.tic"], f)
        e = [l for l in (v.D / "a/sortie.log").read_text().splitlines() if ("/ERROR]" in l or "Exception" in l) and "No key layers" not in l and "[nexus] toile" not in l and not re.search("ggdrasil|authlib|UnknownHost", l)]; ok("journal du jeu sans erreur", not e, "\n".join(e[:6])); e = [l for n in PORTS for l in (W / f"{n}.log").read_text().splitlines() if "raté" in l or "jeu :" in l or "Traceback" in l]; ok("journal des nids sans erreur", not e, "\n".join(e[:6]))
    finally:
        for p in NP.values(): p.kill()
        for p in v.P.values(): p.kill()
        shutil.rmtree(tmp)
    print(f"{len(v.FAUTES)} échec(s), {time.time() - t0:.0f} s"); sys.exit(bool(v.FAUTES))
