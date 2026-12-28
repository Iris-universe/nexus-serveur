#!/usr/bin/env python3
"""La face projecteur est un nid : un Tic D'ESSAI s'y pose sur les vraies surfaces, y va vers le joueur, et en repart sain et sauf. Réseau coupé du monde (sinon il refuse de partir), environ 2 min.
  sudo unshare -n sh -c 'ip link set lo up; exec su claude -c "python3 outils/essai-projecteur.py"'     mêmes conditions que essai-voyage.py
  La dernière mesure prend le vrai programme « un but » (NID/but/noel-but.tic) ; ses secondes sont dix fois plus courtes. TOURS=400 : ses tours à chaque passage."""
import importlib.util, json, math, os, shutil, subprocess, sys, tempfile, threading, time
from pathlib import Path
s = importlib.util.spec_from_file_location("n", Path(__file__).with_name("essai-nid.py")); n = importlib.util.module_from_spec(s); s.loader.exec_module(n)
v, ok, rcon, attendre, cadre, pose = n.v, n.ok, n.rcon, n.attendre, n.cadre, n.pose
n.LANCEUR = "import time, threading; vrai, E = time.sleep, threading.Event\nclass Vite(E):\n def wait(s, t=None): return E.wait(s, t and t / 10)\nthreading.Event, time.sleep = Vite, lambda t: vrai(t / 10)\n" + n.LANCEUR
MUR, P, TOURS = 8, "8 80 13", int(os.environ.get("TOURS", "400"))
def projecteur(courant=True, tuyau=""): return f"setblock {P} nexus:cadre{{poses:[{pose('cubion', 24, 0, 24)},{pose('atelier:face-projecteur', 24, 0, 24)}" + (',{id:"atelier:batterie",c:[B;32b,0b,24b,8b],r:{J:400000}}' if courant else "") + "]}"
def la(): return n.jeu("a")
def place(): return la().get("place")
def loin(q, p): return math.dist(q[:2], p[:2])
def suivre(t, points, dire):
    """La distance moyenne, le long du mur, entre lui et quelqu'un qui change de place (sans les 60 premiers tours de chaque : il traverse)."""
    l = []
    for i in range(t // 200 * 2):
        p = points[i % len(points)]; rcon("a", "nexus essai quelquun" + (" %s %s %s" % p if dire else "")); time.sleep(6)
        for _ in range(8): q = place(); q and l.append(loin(q, (p[0], p[1] + .9))); time.sleep(.5)
    return sum(l) / max(1, len(l))
if __name__ == "__main__":
    t0 = time.time(); tmp = Path(tempfile.mkdtemp())
    try:
        v.preparer(); v.S.pop("b"); u = tmp / "atelier"; shutil.copytree(v.R.parent / "univers-atelier", u, ignore=shutil.ignore_patterns(".git"))
        for c in (["pieces-machines.py", u], ["univers.py", "poser", u, v.D / "a"]): subprocess.run([sys.executable, v.R / "outils" / c[0], *c[1:]], check=True, stdout=subprocess.DEVNULL)
        (v.D / "a/nexus").mkdir(exist_ok=True); (v.D / "a/nexus/nid.json").write_text(json.dumps({"port": n.JEU["na"][1], "cle": n.CLE["na"]}))
        n.appareils("a")   # seulement les appareils : dehors, il se promène (essai-tic-univers.py)
        n.W.mkdir(); (n.W / "dehors").mkdir(); (n.W / "dehors/tic.tic").write_text("TIC 3\ng 1\nne 1796209200\npropre 0\nfuseau 3600\n%%\n" + n.FIN)
        v.lancer("a"); v.pret("a"); threading.Thread(target=n.veiller, daemon=True).start(); rcon("a", "gamerule doMobSpawning false", "forceload add 0 0 15 15", "time set midnight"); [n.nid(x) for x in n.PORTS]
        rcon("a", f"fill 0 78 {MUR} 15 88 {MUR} stone", f"fill 0 78 9 15 78 15 stone", f"setblock 9 80 9 stone", projecteur()); n.antenne("a", "atelier"); n.grande(); n.veut("dehors", '"aller" "na"'); ok("il vient", n.ici("na", 40), n.detail()); L = attendre(lambda: n.lieu("a", "cubion"), 12); n.veut("na", f'"lieu" "{L}"'); ok("il va dans le projecteur", L and attendre(lambda: la()["tic"] == L, 12), n.detail())
        ok("il est posé sur une vraie surface", attendre(place, 10) and la()["ecran"] == 4 and abs(place()[2] - (MUR + 1)) < .01 and la()["cote"] == "south", la()); print("  ", place(), la()["cote"])
        # --- il se déplace : de côté sur le bloc qui dépasse, en bas sur le sol
        n.veut("na", '"bouge" (liste (liste "x" 0) (liste "y" 100))'); vus = set(); f = time.time() + 7
        while time.time() < f: q = la(); q.get("cote") and vus.add(q["cote"]); time.sleep(.2)
        ok("du mur au sol, sans rien au milieu", vus == {"south", "up"} and abs(place()[1] - 79) < .01, (vus, la()))
        # --- quelqu'un
        ici = [(6.6, 79, 11.5), (10.4, 79, 11.5)]; n.programme("na", '(si suit (fait "bouge" suit))\n' + n.FIN)
        for p, cote in zip(ici, (-1, 1)): rcon("a", "nexus essai quelquun %s %s %s" % p); time.sleep(6); q = place(); ok("il va du côté de quelqu'un, " + ("à droite" if cote < 0 else "à gauche"), q and (q[0] - 8.44) * cote > .7, (q, p))
        rcon("a", "nexus essai quelquun"); time.sleep(1); q = place(); time.sleep(2); ok("personne : rien ne l'attire", place() == q, (q, place()))
        # --- le vrai programme « un but »
        (n.W / "na/g.tmp").write_text((n.NID / "but/noel-but.tic").read_text().replace('(fait "aller" cible)', '(fait "rester" cible)'));   # sans l'envie de partir : on mesure s'il suit
        (n.W / "na/g.tmp").rename(n.W / "na/greffe.tic"); attendre(lambda: not (n.W / "na/greffe.tic").exists(), 10)
        if TOURS: sans = suivre(TOURS, ici, False); avec = suivre(TOURS, ici, True); fin = suivre(200, ici, True); print(f"   loin de quelqu'un : {sans:.2f} m quand on ne lui dit rien, {avec:.2f} m puis {fin:.2f} m quand il le sait"); ok("avec son but, il se rapproche vraiment", n.chez() == ["na"] and min(avec, fin) < sans * .85, (sans, avec, fin))
        n.veut("na", f'"lieu" "{L}"'); rcon("a", f"setblock {P} air", projecteur(False)); ok("projecteur sans courant : plus rien ne le montre, il est entier", attendre(lambda: "ecran" not in la() and la()["tic"], 10) and n.chez() == ["na"], n.detail()); rcon("a", f"setblock {P} air", projecteur()); ok("rallumé : il est sur le mur", attendre(place, 10), n.detail())
        rcon("a", f"setblock {P} air"); time.sleep(2); ok("cubion démonté : il est entier, toujours un", n.chez() == ["na"] and "ecran" not in la(), n.detail()); rcon("a", projecteur()); n.veut("na", f'"lieu" "{L}"'); ok("remonté : il peut y revenir", attendre(place, 12), n.detail())
        v.tuer("a"); ok("serveur tué net pendant qu'il est projeté : il sort sain et sauf", n.ici("dehors", 45), n.detail())
        time.sleep(1); f = [str(p.relative_to(n.W)) for p in n.W.rglob("tic.tic")]; ok("un seul fichier de lui, jamais deux", f == ["dehors/tic.tic"] and n.MAX[0] == 1, (f, n.MAX)); e = [l for x in n.PORTS for l in (n.W / f"{x}.log").read_text().splitlines() if "raté" in l or "Traceback" in l] + [l for l in (v.D / "a/sortie.log").read_text().splitlines() if "Nid :" in l or "Exception" in l and not n.re.search("ggdrasil|authlib|UnknownHost", l)]; ok("journaux sans erreur", not e, "\n".join(e[:6]))
    finally:
        for p in n.NP.values(): p.kill()
        for p in v.P.values(): p.kill()
        shutil.rmtree(tmp)
    print(f"{len(v.FAUTES)} échec(s), {time.time() - t0:.0f} s"); sys.exit(bool(v.FAUTES))
