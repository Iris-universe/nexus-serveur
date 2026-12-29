#!/usr/bin/env python3
"""Choisir d'abord, charger ensuite (docs/ARCHITECTURE.md §6) : ce qu'on voit quand le portail s'ouvre, dans un vrai jeu, sur Hibou.
  nexus-banc prendre 30 hibou, banc.py libre, puis :
  essai-charge.py lancer MOD.jar                     deux serveurs, leurs portails, le jeu ; tout passe par lenteur.py (10 min : le terrain des arrivées se fabrique) ; ensuite, relancer MOD.jar : un autre jar, le même terrain
  essai-charge.py mesurer dim|serveur rapide|lent avant|apres [N]   N ouvertures (3) vers un endroit jamais vu, on passe dès l'ouverture ; « avant » : il s'ouvre d'abord, comme jusqu'à la 0.83
  essai-charge.py tableau                            tout ce qui a été mesuré
  essai-charge.py photo NOM ; essai-charge.py journal ; essai-charge.py arreter
lent : 120 ms aller-retour, 500 ko/s."""
import importlib.util, json, os, re, subprocess, sys, time
from pathlib import Path
A = Path(__file__).resolve().parent; s = importlib.util.spec_from_file_location("p", A / "essai-portes.py"); P = importlib.util.module_from_spec(s); s.loader.exec_module(P); B = P.B; J, Y, BOB = P.J, B.Y, P.BOB
RES = B.T / "mesures-charge.json"; X0, Z0 = 700, 300   # la place du portail
LENT = f"{B.L}/lenteur.txt"; JEU, WEB, JEU2 = B.PORT + 100, 26797, B.RC + 104   # les entrées du réseau lent
etat = lambda: B.rcon(f"nexus portail {PUP} etat")[0]
PUP = f"{X0} {Y - 1} {Z0}"
def lieux(q): return [((3000 + 400 * i) if q == "dim" else 200 + 160 * i, (3000 if q == "dim" else 200)) for i in range(14)]
def lancer(jar):
    Path(jar).stat(); e = subprocess.run(["nexus-banc", "etat"], capture_output=True, text=True).stdout.splitlines()[0]
    if str(A.parents[1]) not in e: sys.exit(f"le banc n'est pas à nous : {e}")   # sinon on arrête l'essai d'un autre
    if B.la("systemctl is-active neutrino-banc").strip() == "active": sys.exit("un autre essai mesure sur Hibou (neutrino-banc) : attendre")
    B.la(f"pkill -f '[l]enteur.py'; echo 0 0 > {LENT}; rm -f {B.L}/serveur/sans-preparer"); subprocess.run(["portable", "envoyer", str(A / "lenteur.py"), f"{B.L}/outils/lenteur.py"], check=True, capture_output=True)
    B.la(f"nohup setsid python3 {B.L}/outils/lenteur.py {LENT} {JEU}:{B.PORT} {WEB}:26697 {JEU2}:{B.RC + 4} >/dev/null 2>&1 &")
    subprocess.run([sys.executable, A / "banc.py", "servir", "monde"], env={**os.environ, "JAR_SERVEUR": os.path.abspath(jar), "AUTRE": "1", "SOL_BOB": "normal", "WEB_BOB": str(WEB), "PUBLIC_BOB": str(JEU2)}, check=True)
    for _ in range(90):
        try: B.rcon("list", port=BOB); break
        except Exception: time.sleep(1)
    # le terrain des arrivées existe déjà, mais n'est plus chargé
    for i in range(0, 14, 7):
        for q, port in (("dim", None), ("serveur", BOB)): B.rcon(*[f"forceload add {x - 80} {z - 80} {x + 80} {z + 80}" for x, z in lieux(q)[i:i + 7]], port=port)
        time.sleep(20)
    for port in (None, BOB): B.rcon("forceload remove all", "gamerule doDaylightCycle false", "gamerule doMobSpawning false", "gamerule doWeatherCycle false", "time set noon", "gamerule sendCommandFeedback false", port=port)
    B.rcon("forceload add 690 280 720 320"); time.sleep(2); B.rcon(*P.sol(X0, Z0, "smooth_stone", r=14))
    B.rcon(f"fill {X0 - 2} {Y - 1} {Z0} {X0 + 2} {Y - 1} {Z0 + 1} air")   # le bas du cadre est dans le sol
    print(B.rcon(f"execute positioned {X0 - 2} {Y - 1} {Z0} run nexus ensemble atelier:portail-electrique")[0]); time.sleep(3)
    print(etat()); jouer(jar)
def relancer(jar):   # un autre jar, le même terrain
    import shutil; shutil.copy(jar, B.T / "serveur.jar"); subprocess.run(["portable", "envoyer", str(jar), f"{B.L}/neuf.jar"], check=True, capture_output=True); shutil.copy(jar, B.T / "monde/mods/nexus-neoforge-banc.jar")
    B.rcon("save-all flush"); B.rcon("save-all flush", port=BOB); B.la(f"docker rm -f {B.C}; docker stop -t 60 {B.C}s {B.C}b; for d in serveur autre; do cp {B.L}/neuf.jar {B.L}/$d/mods/nexus-neoforge-banc.jar; done; docker start {B.C}s {B.C}b")
    for port in (None, BOB):
        for _ in range(90):
            try: B.rcon("list", port=port); break
            except Exception: time.sleep(1)
    jouer(jar)
def jouer(jar):   # le jeu seul, les serveurs tournent déjà
    os.environ["JOINDRE"] = str(JEU)
    r = subprocess.run([sys.executable, A / "banc.py", "jeu", "charge", "--jar", os.path.abspath(jar), "--garder", "--mem", "3072", "--scenes", "vide", "--jvm=-Dnexus.essai.voyage=1", "--options", "renderDistance:8"], capture_output=True, text=True); r.returncode and sys.exit(r.stdout + r.stderr); print("prêt")

def journal(motif, depuis=0): return [l for l in B.la(f"grep -aE '{motif}' {J}/logs/latest.log").splitlines()][depuis:]
def loin(): P.tp(X0, Y + 40, Z0 + 260); P.ordre("vole"); time.sleep(7)   # la connexion d'avance se lâche au bout de 6 s
def ligne(motif, n): l = journal(motif); return l[-1] if len(l) > n else ""
def mesurer(q, reseau, mode, n=3, gestes="voir,passer"):
    B.rcon(f"nexus portail {PUP} fermer", "gamemode creative Essai"); B.la(f"{'touch' if mode == 'avant' else 'rm -f'} {B.L}/serveur/sans-preparer; echo {'60 500' if reseau == 'lent' else '0 0'} > {LENT}")
    VUE, PASSE, PRET = f"Première vue .* depuis {X0}, {Y}, {Z0} ", "Passage chez", "Préparer .* 100 %"
    for geste in gestes.split(",") * int(n):   # voir : on reste devant ; passer : on avance dès qu'il s'ouvre
        fait = json.loads(RES.read_text()) if RES.exists() else []; x, z = lieux(q)[sum(o["q"] == q for o in fait) % 14]; loin(); P.tp(X0 + .5, Y, Z0 + 4.2); P.ordre("regard 180 0"); time.sleep(3); d, d2, d3, d4 = (len(journal(m)) for m in (VUE, PASSE, PRET, "Depuis l.ouverture"))
        # avant : la réserve pleine, on choisit et il s'ouvre ; après : on choisit, il se charge
        t0 = time.time(); c = f"nexus portail {PUP} ouvrir {'ici' if q == 'dim' else 'bob'} minecraft:overworld {x}.5 -9999 {z}.5"; r = B.rcon(*([f"nexus portail {PUP} remplir", c] if mode == "avant" else [c]))[-1]
        while "ouvert" not in (e := etat()):
            if time.time() - t0 > 60: print("pas ouvert :", r, e); break
            time.sleep(.1)
        duree = time.time() - t0
        if geste == "passer": P.ordre("tenir avant"); time.sleep(1.6); P.ordre("lacher avant")
        time.sleep(7 if reseau == "rapide" else 10); v, p, a = ligne(VUE, d), ligne(PASSE, d2), ligne(PRET, d3)
        m = re.search(r": (?:complète (\d+) ms|jamais).*pire image (\d+) ms, (\d+) au-dessus de 50 ms, médiane ([\d.]+)", v); i = re.search(r"pire image (\d+) ms, (\d+) au", ligne("Depuis l.ouverture", d4)); passe = P.chez_bob() if q == "serveur" else abs(float(re.findall(r"-?\d+\.\d+", B.rcon("data get entity Essai Pos")[0])[0]) - x) < 60
        o = dict(q=q, reseau=reseau, mode=mode, geste=geste, ouvre_s=round(duree, 1), vue_ms=int(m[1]) if m and m[1] else None, pire=int(i[1]) if i else int(m[2]) if m else None, longues=int(i[2]) if i else int(m[3]) if m else None, pret_ms=int(re.search(r"après (\d+) ms", a)[1]) if a else None, passe=passe, passage=p.split("Passage chez ")[1][:330] if p else None)
        print({k: w for k, w in o.items() if k != "passage"}, *(["\n   ", p.split("Passage chez ")[1][:420]] if p else []), flush=True); fait.append(o); RES.write_text(json.dumps(fait, indent=1, ensure_ascii=False)); B.rcon(f"nexus portail {PUP} fermer")
        if q == "serveur" and P.chez_bob():
            B.rcon(f"transfer 127.0.0.1 {JEU} Essai", port=BOB)
            for _ in range(40):
                if "Essai" in B.rcon("list")[0]: break
                time.sleep(.5)
            time.sleep(3)
def tableau():
    f = json.loads(RES.read_text()); med = lambda l: f"{sorted(l)[len(l) // 2]} ({max(l)})" if l else "—"; print("médiane (pire essai), en ms")
    print(f"{'vers':9}{'réseau':8}{'':7}{'essais':>7}{'prêt':>15}{'vue finie':>15}{'image, devant':>15}{'image, passage':>16}")
    for q in ("dim", "serveur"):
        for r in ("rapide", "lent"):
            for m in ("avant", "apres"):
                l = [x for x in f if (x["q"], x["reseau"], x["mode"]) == (q, r, m)]; g = lambda k, *w: med([x[k] for x in l if x[k] is not None and x["geste"] in w])
                if l: print(f"{q:9}{r:8}{m:7}{len(l):>7}{g('pret_ms', 'voir', 'passer'):>15}{g('vue_ms', 'voir'):>15}{g('pire', 'voir'):>15}{g('pire', 'passer'):>16}   jamais finie : {sum(x['vue_ms'] is None for x in l if x['geste'] == 'voir')}")
def photo(n): P.photo(n)
if __name__ == "__main__":
    q, a = (sys.argv[1:2] or ["aide"])[0], sys.argv[2:]
    if q in ("lancer", "relancer", "jouer", "mesurer", "tableau", "photo"): globals()[q](*a)
    elif q == "journal": print("\n".join(journal("Préparer|Première vue|Passage chez|Prêt à|raté|ERROR")[-60:]))
    elif q == "arreter": B.la("pkill -f '[l]enteur.py'"); subprocess.run([sys.executable, A / "banc.py", "arreter"])
    else: print(__doc__)
