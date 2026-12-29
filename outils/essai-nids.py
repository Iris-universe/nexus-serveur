#!/usr/bin/env python3
"""Le nid-jeu, le nid à quatre dimensions et le cubion porte, avec un Tic D'ESSAI. Réseau coupé du monde (sinon il refuse de partir), environ 2 min.
  sudo unshare -n sh -c 'ip link set lo up; exec su claude -c "python3 outils/essai-nids.py"'     mêmes conditions que essai-voyage.py"""
import importlib.util, json, shutil, subprocess, sys, tempfile, threading, time
from pathlib import Path
s = importlib.util.spec_from_file_location("n", Path(__file__).with_name("essai-nid.py")); n = importlib.util.module_from_spec(s); s.loader.exec_module(n)
v, ok, rcon, attendre = n.v, n.ok, n.rcon, n.attendre
def poser(u, nom, x, y, z):
    for b in json.loads((u / f"ensembles/{nom}.json").read_text())["blocs"]:
        l = ",".join('{id:"%s",c:[B;%db,%db,%db,%db]%s}' % (p["id"], *p["c"], p["rot"], ",r:" + p["r"] if p.get("r") else "") for p in b["pieces"]); rcon("a", f"setblock {x + b['o'][0]} {y + b['o'][1]} {z + b['o'][2]} nexus:cadre{{poses:[{l}]}}")
def la(): return n.jeu("a")
def nomme(x, y, z): return next((l["nom"] for l in la()["lieux"] if (p := l["nom"].split("-", 1)) and (c := [int(q) for q in n.re.findall(r"-(-?\d+)", "-" + p[1])]) and [k // 64 for k in c[:3]] == [x, y, z]), None)
def sens(): return {q[0]: q[1] for q in la().get("sens", [])}
def pos(a, d=-1): return (la().get("pos") or {}).get(a, d)
def va(l): n.veut("na", f'"lieu" "{l}"'); return attendre(lambda: la()["tic"] == l, 12)
if __name__ == "__main__":
    t0 = time.time(); tmp = Path(tempfile.mkdtemp())
    try:
        v.preparer(); v.S.pop("b"); u = tmp / "atelier"; shutil.copytree(v.R.parent / "univers-atelier", u, ignore=shutil.ignore_patterns(".git"))
        for c in (["pieces-nids.py", u], ["pieces-energie.py", u], ["ensembles-xerboxion.py", u], ["univers.py", "poser", u, v.D / "a"]): subprocess.run([sys.executable, v.R / "outils" / c[0], *c[1:]], check=True, stdout=subprocess.DEVNULL)
        (v.D / "a/nexus").mkdir(exist_ok=True); (v.D / "a/nexus/nid.json").write_text(json.dumps({"port": n.JEU["na"][1], "cle": n.CLE["na"]}))
        n.appareils("a"); n.W.mkdir(); (n.W / "dehors").mkdir(); (n.W / "dehors/tic.tic").write_text("TIC 3\ng 1\nne 1796209200\npropre 0\nfuseau 3600\n%%\n" + n.FIN)
        v.lancer("a"); v.pret("a"); threading.Thread(target=n.veiller, daemon=True).start(); rcon("a", "gamerule doMobSpawning false", "forceload add 0 0 15 15"); [n.nid(x) for x in n.PORTS]
        poser(u, "nid-a-jouer", 8, 80, 13); poser(u, "nid-quatre-dimensions", 11, 80, 13); poser(u, "cubion-porte", 14, 80, 13); n.antenne("a", "atelier"); n.grande(); n.veut("dehors", '"aller" "na"'); ok("il vient", n.ici("na", 40), n.detail()); J, Q, P = nomme(8, 80, 13), nomme(11, 80, 13), nomme(14, 80, 13); ok("trois nids", J and Q and P and len({J, Q, P}) == 3, la())
        # --- jouer
        ok("il va dans le nid-jeu", va(J) and attendre(lambda: la().get("ecran") == 5 and la().get("axes") == "x,y", 8), la()); ok("personne ne joue : il le sent aussi", sens().get("jeu") == 0, la()); attendre(lambda: pos("x") >= 0, 8); avant = pos("x")
        n.veut("na", '"bouge" (liste (liste "x" 40))'); ok("il s'y déplace", attendre(lambda: pos("x") > avant >= 0, 10), (avant, la())); rcon("a", "nexus essai balle"); ok("la balle le touche : le nid sent qu'on joue", attendre(lambda: sens().get("jeu", 0) > 20, 8), la()); ok("et qu'il y a quelqu'un", sens().get("personnes", 0) >= 2, sens())
        # --- quatre dimensions
        ok("il va dans les quatre dimensions", va(Q) and attendre(lambda: la().get("axes") == "x,y,z,w" and la().get("ecran") == 6, 8), la()); attendre(lambda: pos("w") >= 0, 8); w = pos("w"); n.veut("na", '"bouge" (liste (liste "w" 60))'); ok("il avance dans la quatrième", attendre(lambda: pos("w") > w >= 0, 10), (w, la()))
        # --- plus aucune antenne : seulement ce que les cubions savent faire entre eux
        rcon("a", "setblock 4 80 8 air", "setblock 4 80 4 air", *[f"setblock 12 {80 + i} 4 air" for i in range(8)], "setblock 12 80 0 air", "setblock 8 80 1 air"); time.sleep(3); ok("sans antenne, le Bluetooth le mène au cubion porte", va(P), n.detail()); ok("et le ramène au nid-jeu", va(J), n.detail())
        rcon("a", "setblock 14 80 13 air", "setblock 11 80 13 air"); time.sleep(3); ok("tout seul, il reste entier", n.chez() == ["na"] and la()["tic"] == J, n.detail())
        n.antenne("a", "atelier"); n.grande(); time.sleep(2); v.tuer("a"); ok("serveur tué net pendant qu'il joue : il sort sain et sauf", n.ici("dehors", 45), n.detail())
        time.sleep(1); f = [str(p.relative_to(n.W)) for p in n.W.rglob("tic.tic")]; ok("un seul fichier de lui, jamais deux", f == ["dehors/tic.tic"] and n.MAX[0] == 1, (f, n.MAX)); e = [l for x in n.PORTS for l in (n.W / f"{x}.log").read_text().splitlines() if "raté" in l or "Traceback" in l] + [l for l in (v.D / "a/sortie.log").read_text().splitlines() if "Nid :" in l]; ok("journaux propres", not e, "\n".join(e[:6]))
    finally:
        for p in n.NP.values(): p.kill()
        for p in v.P.values(): p.kill()
        shutil.rmtree(tmp)
    print(f"{len(v.FAUTES)} échec(s), {time.time() - t0:.0f} s"); sys.exit(bool(v.FAUTES))
