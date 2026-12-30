#!/usr/bin/env python3
"""La première heure à DEUX : deux vrais jeux, deux robots, une seule partie, en survie, monstres allumés. Rien n'est donné ni posé par commande.
  nexus-banc prendre 90 hibou ; essai-heure.py neuf MOD.jar ; essai-heure.py ami ; puis a-deux.py     (tourne là-bas ; mémoire : MEM_SERVEUR=1500 MEM_JEU=1700 VUE_JEU=5 MODS_MOINS=mcef)
Ensemble sur un plateau, chacun le sien pour le même contrat, puis chacun de son côté, puis le portail à deux. Vérifie la paie partagée, les contrats de chacun, et que personne ne reste coincé derrière."""
import importlib.util, os, subprocess, sys, threading, time, traceback
from pathlib import Path
A_ = Path(__file__).resolve().parent
if not os.environ.get("ICI"): sys.exit(subprocess.run([sys.executable, A_ / "partie-contrats.py", *sys.argv[1:]], env={**os.environ, "PARTIE": "a-deux"}).returncode)
def main_de(qui, plateau):
    """Les gestes de partie-contrats.py, tenus par ce joueur-là : tout est chargé une fois par personne."""
    os.environ.update(QUI=qui, PLATEAU=plateau); sys.modules.pop("joueur", None); s = importlib.util.spec_from_file_location("partie_" + qui, A_ / "partie-contrats.py"); m = importlib.util.module_from_spec(s); s.loader.exec_module(m); m.A_DEUX = True; return m
A, B = main_de("Essai", "73 64 -10"), main_de("Ami", "91 63 -17"); RATES = []
def ensemble(*l):
    """Chacun fait la sienne, en même temps."""
    e = []
    def fil(f):
        try: f()
        except BaseException: e.append(traceback.format_exc()); print(e[-1], flush=True)
    t = [threading.Thread(target=fil, args=(f,)) for f in l]; [x.start() for x in t]; [x.join() for x in t]
    if e: raise SystemExit("arrêté : " + e[0].splitlines()[-1])
def verifie(vrai, quoi): print(f"      {'oui ' if vrai else 'NON '} {quoi}", flush=True); vrai or RATES.append(quoi)
def bilan(quoi): a, b = A.credits(), B.credits(); print(f"{(A.tick() - T0) / 1200:5.1f} min  {quoi} : {a} et {b} cr ; livrés {len(A.faits())} et {len(B.faits())}", flush=True); return a, b
def chez(m, plateau, f):
    """Il va jouer sur le plateau de l'autre."""
    k = m.OX, m.OY, m.OZ; m.OX, m.OY, m.OZ = plateau.OX, plateau.OY, plateau.OZ
    try: return f()
    finally: m.OX, m.OY, m.OZ = k
def attendre_offre(m, id, secondes=420):
    """L'autre prépare ce qu'il faut avant."""
    t = time.time()
    while id not in m.offres():
        if id in m.FAITS_ or time.time() - t > secondes: return id not in m.FAITS_
        m.veille(); time.sleep(3)
    return True
def suite(m, *noms):
    for n in noms:
        if not attendre_offre(m, n): print(f"{m.B.QUI:5}   « {n} » : déjà livré par l'autre", flush=True); continue
        if not getattr(m, n)(): raise SystemExit(f"{m.B.QUI} : « {n} » raté")
def installer():
    B.colis(40); B.etape("premier colis ouvert : " + ", ".join(B.sac().values())); B.aller(*B.ici(.5, 0, -2.5)); B.degager([B.ici(x, y, z) for x in range(-5, 4) for y in (0, 1, 2) for z in range(-5, 4) if B.nom(*B.ici(x, y, z)).endswith("leaves")]); B.poser(B.ici(-4, 0, -2), "magasin"); B.poser(B.ici(0, 0, 0), "plateau"); B.etape("borne et plateau posés")
def veilleuse():
    """Une machine à deux : l'un pose la cage et le capteur, l'autre la face, et c'est l'autre qui lance."""
    ensemble(lambda: (A.prendre("nuit"), A.avoir(("cubion", "ambiante", "face_rgb"))), lambda: (B.prendre("nuit"), B.avoir(("cubion", "ambiante", "face_rgb"))))
    a, b = bilan("tous les deux ont pris « nuit »"); A.cubion(); A.clip("ambiante", *A.CAPTEUR); A.aller(*A.ici(-1.8, 0, -2.6))
    def pendant():   # on touche au plateau pendant l'épreuve de l'autre : rien ne doit casser
        time.sleep(4); A.main_vide(); A.H.vers(A.OX + .3, A.OY + .6, A.OZ + .02); time.sleep(.2); A.o("utilise"); time.sleep(.5); A.photo("a-deux-occupe"); verifie(A.ecran() == "jeu", "cliquer le plateau pendant l'épreuve de l'autre n'ouvre rien"); A.H.vers(A.OX + .5, A.OY + 1.3, A.OZ)
    def finir(): B.clip("face_rgb", *B.FACE); ensemble(lambda: B.essayer("nuit"), pendant)
    chez(B, A, finir); time.sleep(.6); A.photo("a-deux-paie"); B.photo("a-deux-paie"); c, d = bilan("la veilleuse"); verifie((c - a, d - b) == (75, 75), f"la paie est partagée : {c - a} et {d - b}"); verifie("nuit" in A.faits() and "nuit" in B.faits(), "le contrat compte pour les deux"); verifie(A.choix() == "" == B.choix(), "plus rien en cours chez l'un ni l'autre")
def meme():
    """Le même contrat, chacun sa machine, en même temps : la deuxième ne doit pas repartir pour rien."""
    a, b = bilan("chacun « presence »"); L = (("cubion", 0), ("bion-radar", A.CAPTEUR), ("face_rgb", A.FACE))
    def prete(m):
        if m.machine(): return   # reprise : elle est déjà montée
        m.prendre("presence"); m.acheter("radar"); m.avoir(("cubion", "bion-radar", "face_rgb")); [m.cubion() if q == "cubion" else m.clip(q, *o) for q, o in L]; m.aller(*m.ici(1.6, 0, -2))
    ensemble(lambda: prete(A), lambda: prete(B))
    def lance(m): m.main_vide(); m.H.vers(m.OX + .7, m.OY + .6, m.OZ + .02); time.sleep(.15); m.o("utilise"); time.sleep(3); m.photo("a-deux-meme")
    ensemble(lambda: lance(A), lambda: lance(B)); t = time.time()
    while (A.machine() or B.machine()) and time.time() - t < 60: time.sleep(.5)
    time.sleep(1); A.photo("a-deux-meme-fin"); B.photo("a-deux-meme-fin"); verifie(not A.machine() and not B.machine(), "les deux machines sont parties")
    for m in (A, B): m.zone(m.OX - 2, m.OX + 2, m.OY, m.OY + 3, m.OZ - 2, m.OZ + 2)
    c, d = bilan("deux fois « presence »"); verifie(c - a == d - b == 300 - 110, f"chacun a touché 300 pour un radar de 110 : {c - a:+d} et {d - b:+d}")
def portail():
    a, b = A.credits(), B.credits(); B.aller(*A.ici(7.5, 0, -4.5)); B.H.vers(A.OX + 10, A.OY + 2, A.OZ); 
    if not A.portail(): raise SystemExit("portail raté")
    c, d = bilan("le portail"); verifie("portail" in B.faits(), "celui qui aide a le portail aussi"); verifie(d - b == 1000, f"et sa moitié : {d - b:+d}")
    A.aller(*A.ici(10, 0, -4)); B.aller(*A.ici(9, 0, -5)); 
    for m in (A, B): m.H.vers(A.OX + 10, A.OY + 2, A.OZ)
    time.sleep(.5); A.photo("a-deux-portail"); B.photo("a-deux-portail")
    for m, x in ((A, 10), (B, 9.6)):   # l'un derrière l'autre
        m.o(f"va {A.OX + x} {A.OZ + 1.5} .3"); t = time.time()
        while time.time() - t < 8 and "overworld" in m.r1("data get entity Essai Dimension"): time.sleep(.05)
        p = m.ou(); m.o(f"va {p[0] + (.8 if m is B else -.3)} {p[2] + (1.6 if m is B else 2.6)} .3"); time.sleep(2); m.o("va")   # il continue tout droit : arrêté dans le cadre, on voit encore d'où l'on vient
    time.sleep(6); A.photo("a-deux-ailleurs"); B.photo("a-deux-ailleurs")
    for m in (A, B): verifie("overworld" not in m.r1("data get entity Essai Dimension") and m.vivant() > 0, f"{m.B.QUI} est passé, vie {m.vivant():.0f}, à {[round(v) for v in m.ou()]}")
ETAPES = [("arriver", lambda: ensemble(A.arriver, installer)), ("veilleuse", veilleuse), ("meme", meme),
          ("partage", lambda: ensemble(lambda: suite(A, "porte", "courant", "ranger", "mine"), lambda: suite(B, "gardien", "givre", "veilleur", "invention"))), ("portail", portail)]
def garde_memoire():
    """Cette machine sert à d'autres : s'il n'y a plus de place, c'est la partie qui s'arrête."""
    while True:
        m = {l.split(":")[0]: int(l.split()[1]) // 1024 for l in open("/proc/meminfo")}
        if m["MemAvailable"] + m["SwapFree"] < 700: print("arrêté : plus de mémoire ici", flush=True); subprocess.run(["docker", "rm", "-f", A.B.C, B.H.CJ]); os._exit(3)
        time.sleep(2)
if __name__ == "__main__":
    threading.Thread(target=garde_memoire, daemon=True).start()
    T0 = A.T0 = B.T0 = A.tick(); de = sys.argv[sys.argv.index("--de") + 1] if "--de" in sys.argv else ETAPES[0][0]; A.lire(-20, 125, -70, 30); [m.film(True) for m in (A, B)]; print("à deux :", A.r1("list").strip(), flush=True)
    for m in (A, B): m.DERNIER[0] = m.credits(); m.FAITS_[:] = m.faits()
    try:
        for n, f in ETAPES[[e[0] for e in ETAPES].index(de):]: print(f"--- {n}", flush=True); f()
    finally:
        bilan("fin"); print("livrés :", len(A.faits()), "et", len(B.faits()), "· aides :", (A.AIDES + B.AIDES) or "aucune", "· remontées :", (A.REPRISES + B.REPRISES) or "aucune", "· morts :", A.FAITS["morts"] + B.FAITS["morts"], "· ratés :", RATES or "aucun"); [m.film(False) for m in (A, B)]
