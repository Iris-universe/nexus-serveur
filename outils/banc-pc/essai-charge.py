#!/usr/bin/env python3
"""Choisir d'abord, charger ensuite (docs/ARCHITECTURE.md §6) : ce qu'on voit quand le portail s'ouvre, dans un vrai jeu, sur Hibou.
  nexus-banc prendre 30 hibou, banc.py libre, puis :
  essai-charge.py lancer MOD.jar                     deux serveurs, leurs portails, le jeu ; tout passe par lenteur.py (3 min)
  essai-charge.py mesurer dim|serveur rapide|lent avant|apres [N]   N ouvertures (3) vers un endroit jamais vu, on passe dès l'ouverture ; « avant » : il s'ouvre d'abord, comme jusqu'à la 0.83
  essai-charge.py tableau                            tout ce qui a été mesuré
  essai-charge.py photo NOM ; essai-charge.py journal ; essai-charge.py arreter
lent : 120 ms aller-retour, 500 ko/s."""
import importlib.util, json, os, re, subprocess, sys, time
from pathlib import Path
A = Path(__file__).resolve().parent; s = importlib.util.spec_from_file_location("p", A / "essai-portes.py"); P = importlib.util.module_from_spec(s); s.loader.exec_module(P); B = P.B; J, Y, BOB = P.J, B.Y, P.BOB
RES = B.T / "charge.json"; X0, Z0 = 700, 300   # la place du portail
LENT = f"{B.L}/lenteur.txt"; JEU, WEB, JEU2 = B.PORT + 100, 26797, B.RC + 104   # les entrées du réseau lent
etat = lambda: B.rcon(f"nexus portail {PUP} etat")[0]
PUP = f"{X0} {Y} {Z0 - 1}"
def lieux(q): return [((3000 + 400 * i) if q == "dim" else 200 + 160 * i, (3000 if q == "dim" else 200)) for i in range(14)]
def lancer(jar):
    Path(jar).stat(); e = subprocess.run(["nexus-banc", "etat"], capture_output=True, text=True).stdout.splitlines()[0]
    if str(A.parents[1]) not in e: sys.exit(f"le banc n'est pas à nous : {e}")   # sinon on arrête l'essai d'un autre
    if B.la("systemctl is-active neutrino-banc").strip() == "active": sys.exit("un autre essai mesure sur Hibou (neutrino-banc) : attendre")
    B.la(f"pkill -f lenteur.py; echo 0 0 > {LENT}; rm -f {B.L}/serveur/sans-preparer"); subprocess.run(["portable", "envoyer", str(A / "lenteur.py"), f"{B.L}/outils/lenteur.py"], check=True, capture_output=True)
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
    print(B.rcon(f"execute positioned {X0 - 2} {Y - 1} {Z0} run nexus ensemble atelier:portail-electrique")[0]); time.sleep(3)
    print(etat()); os.environ["JOINDRE"] = str(JEU)
    r = subprocess.run([sys.executable, A / "banc.py", "jeu", "charge", "--jar", os.path.abspath(jar), "--garder", "--mem", "3072", "--scenes", "vide", "--jvm=-Dnexus.essai.voyage=1", "--options", "renderDistance:8"], capture_output=True, text=True); r.returncode and sys.exit(r.stdout + r.stderr); print("prêt")

def journal(motif, depuis=0): return [l for l in B.la(f"grep -aE '{motif}' {J}/logs/latest.log").splitlines()][depuis:]
def loin(): P.tp(X0, Y + 40, Z0 + 260); P.ordre("vole"); time.sleep(9)   # la connexion d'avance se lâche au bout de 6 s
def mesurer(q, reseau, mode, n=3):
    B.rcon(f"nexus portail {PUP} fermer", "gamemode creative Essai"); B.la(f"{'touch' if mode == 'avant' else 'rm -f'} {B.L}/serveur/sans-preparer; echo {'60 500' if reseau == 'lent' else '0 0'} > {LENT}")
    fait = json.loads(RES.read_text()) if RES.exists() else []; deja = sum(x["q"] == q for x in fait)
    for k in range(int(n)):
        x, z = lieux(q)[(deja + k) % 14]; loin(); P.tp(X0 + .5, Y, Z0 + 4.2); P.ordre("regard 180 0"); time.sleep(5); d, d2, d3 = (len(journal(m)) for m in ("Première vue", "Passage chez", "Préparer .* 100 %"))
        # avant : la réserve pleine, on choisit et il s'ouvre ; après : on choisit, il se charge
        t0 = time.time(); c = f"nexus portail {PUP} ouvrir {'ici' if q == 'dim' else 'bob'} minecraft:overworld {x}.5 -9999 {z}.5"; r = B.rcon(*([f"nexus portail {PUP} remplir", c] if mode == "avant" else [c]))[-1]
        while "ouvert" not in (e := etat()):
            if time.time() - t0 > 60: print("pas ouvert :", r, e); break
            time.sleep(.1)
        duree = time.time() - t0; P.ordre("tenir avant"); time.sleep(1.6); P.ordre("lacher avant"); time.sleep(6.5 if reseau == "rapide" else 9); B.rcon(f"nexus portail {PUP} fermer")
        v = journal("Première vue"); p = journal("Passage chez"); a = journal("Préparer .* 100 %"); m = re.search(r"(?:complète (\d+) ms|jamais) .*pire image (\d+) ms, (\d+) au-dessus de 50 ms, médiane ([\d.]+)", v[-1]) if len(v) > d else None
        o = dict(q=q, reseau=reseau, mode=mode, ouvre_s=round(duree, 1), vue_ms=int(m[1]) if m and m[1] else None, pire=int(m[2]) if m else None, longues=int(m[3]) if m else None, mediane=float(m[4]) if m else None, pret_ms=int(re.search(r"après (\d+) ms", a[-1])[1]) if len(a) > d3 else None, passage=p[-1].split("Passage chez ")[1][:400] if len(p) > d2 else None, passe=P.chez_bob() if q == "serveur" else "-" if not v else abs(float(re.findall(r"-?\d+\.\d+", B.rcon("data get entity Essai Pos")[0])[0]) - x) < 60)
        print({k: w for k, w in o.items() if k != "passage"}, "\n   ", o["passage"], flush=True); fait.append(o); RES.write_text(json.dumps(fait, indent=1, ensure_ascii=False))
        if q == "serveur" and P.chez_bob(): B.rcon("kick Essai", port=BOB)
        if q == "serveur": P.sortir()
def tableau():
    f = json.loads(RES.read_text()); med = lambda l: sorted(l)[len(l) // 2] if l else "—"
    print(f"{'vers':9}{'réseau':8}{'':7}{'essais':>7}{'prêt':>9}{'vue finie':>11}{'pire image':>12}{'>50 ms':>8}")
    for q in ("dim", "serveur"):
        for r in ("rapide", "lent"):
            for m in ("avant", "apres"):
                l = [x for x in f if (x["q"], x["reseau"], x["mode"]) == (q, r, m)]; g = lambda k: med([x[k] for x in l if x[k] is not None]); print(f"{q:9}{r:8}{m:7}{len(l):>7}{g('pret_ms'):>9}{g('vue_ms'):>11}{g('pire'):>12}{g('longues'):>8}")
def photo(n): P.photo(n)
if __name__ == "__main__":
    q, a = (sys.argv[1:2] or ["aide"])[0], sys.argv[2:]
    if q in ("lancer", "mesurer", "tableau", "photo"): globals()[q](*a)
    elif q == "journal": print("\n".join(journal("Préparer|Première vue|Passage chez|Prêt à|raté|ERROR")[-60:]))
    elif q == "arreter": B.la("pkill -f lenteur.py"); subprocess.run([sys.executable, A / "banc.py", "arreter"])
    else: print(__doc__)
