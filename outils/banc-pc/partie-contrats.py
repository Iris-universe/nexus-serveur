#!/usr/bin/env python3
"""La première partie, jouée d'une traite par un robot : arriver, ouvrir le colis, couper du bois, livrer les onze contrats, ouvrir un portail. Vrai jeu, survie, monstres allumés. Rien n'est donné ni posé par commande : il marche, coupe, creuse, fabrique, achète.
  nexus-banc prendre 90 hibou ; essai-heure.py neuf MOD.jar ; puis partie-contrats.py [--de NOM]     (envoie les outils là-bas et y joue ; --de : reprendre à ce contrat, pour mettre au point)
Écrit chaque étape : temps de jeu, crédits gagnés et dépensés ; à la fin, ce qui a été aidé. Des photos dans photos/. Le monde est toujours celui de la graine « nexus » : le plat, les arbres et la mare de lave sont à soixante-dix blocs du départ."""
import json, os, subprocess, sys, time
from pathlib import Path
A = Path(__file__).resolve().parent
if not os.environ.get("ICI"):   # d'ici : tout envoyer là-bas, et y jouer
    e, h = (subprocess.run(["portable", q], capture_output=True, text=True).stdout.strip() for q in ("ssh-cmd", "hote")); d = "nexus-banc/heure-outils"; subprocess.run(["portable", f"mkdir -p {d}/outils/banc-pc {d}/contrats"], check=True)
    subprocess.run(["rsync", "-a", "-e", e, *[str(A / f"{n}.py") for n in ("banc", "essai-heure", "joueur", "partie-contrats", "a-deux")], f"{h}:{d}/outils/banc-pc/"], check=True); subprocess.run(["rsync", "-a", "--delete", "-e", e, str(Path(os.environ.get("UNIVERS", A.parents[2] / "univers-atelier")) / "contrats") + "/", f"{h}:{d}/contrats/"], check=True)
    sys.exit(subprocess.run(["portable", f"cd {d} && ICI=1 python3 -u outils/banc-pc/{os.environ.get('PARTIE', 'partie-contrats')}.py {' '.join(sys.argv[1:])} 2>&1 | tee partie.log"]).returncode)
sys.path.insert(0, str(A)); from joueur import *; import joueur as J, gzip, struct
OX, OY, OZ = map(int, os.environ.get("PLATEAU", "73 64 -10").split())   # le plateau d'essai ; tout le reste est placé par rapport à lui
def ici(x, y, z): return (OX + x, OY + y, OZ + z)
CONTRATS = sorted((dict(json.loads(f.read_text()), id=f.stem) for f in (A.parents[1] / "contrats").glob("*.json")), key=lambda c: (c.get("rang", 100), c["id"]))
FAITS_, T0, DERNIER, A_DEUX = [], 0, [500, 0], False
def garde(quoi, liste):
    """Ce que la partie garde de lui, et de lui seul."""
    for _ in range(5):
        r("save-all"); time.sleep(.3)
        try: t = nbt(gzip.decompress((Path(B.L) / f"serveur/world/data/{quoi}.dat").read_bytes())); return next((x for x in t["data"][liste] if tuple(x["u"]) == MOI), {})
        except (OSError, EOFError, struct.error): pass   # le serveur est en train de l'écrire
    return {}
def credits(): return garde("nexus_banque", "comptes").get("s", 500)
def faits(): return garde("nexus_contrats", "dossiers").get("faits", [])
def choix():
    """Le contrat qu'il a pris, lu dans la sauvegarde."""
    return garde("nexus_contrats", "dossiers").get("choix", "")
def etape(n): c = credits(); print((f"{B.QUI:5} " if A_DEUX else "") + f"{(tick() - T0) / 1200:5.1f} min  {n}   [{c} cr, {c - DERNIER[0]:+d} ; vie {vivant():.0f}]", flush=True); DERNIER[0] = c
def photo(n): H.photo(n if B.QUI == "Essai" else f"{B.QUI.lower()}-{n}")
def attendre(quoi, secondes=3):
    """Jusqu'à ce que ce soit vrai : la machine d'essai a ses lenteurs."""
    t = time.time()
    while not quoi():
        if time.time() - t > secondes: return False
        time.sleep(.1)
    return True
def borne():
    for _ in range(4):   # un clic se perd : il reclique
        veille(); aller(*ici(-2.4, 0, -1.5)); main_vide(); H.vers(OX - 3, OY + .5, OZ - 1.5); time.sleep(.2); o("utilise")
        if attendre(lambda: ecran() != "jeu", 8 if A_DEUX else 3): time.sleep(.3); return
    photo("borne-fermee"); raise SystemExit("la borne ne s'ouvre pas")
def offres():
    f = faits(); FAITS_[:] = f + [x for x in FAITS_ if x not in f]   # à deux, l'autre a pu en livrer un
    return [c["id"] for c in CONTRATS if c["id"] not in FAITS_ and all(a in FAITS_ for a in c.get("apres", []))]
def prendre(id):
    for _ in range(3):
        if choix() == id: etape(f"« {id} » pris"); return
        borne(); o(f"clic 810 {410 + 86 * offres().index(id)}"); time.sleep(.4); photo(f"{id}-pris"); o("clic 1186 682"); time.sleep(.5); sortir()
    assert choix() == id, f"{id} : pas pris"; etape(f"« {id} » pris")
DEMANDE = []   # les derniers achats, pour racheter ce qui n'est jamais venu
def acheter(*noms, ensemble=None):
    DEMANDE[:] = noms; borne(); o("clic 755 342"); time.sleep(.3)
    for n in noms: o("clic 750 382"); H.x("xdotool key --clearmodifiers ctrl+a; xdotool type --delay 45 " + repr(n).replace("'", '"')); time.sleep(.8); o("clic 730 465"); time.sleep(.15)
    if ensemble: o("clic 886 342"); time.sleep(.3); o("clic 750 382"); H.x("xdotool key --clearmodifiers ctrl+a; xdotool type --delay 45 " + repr(ensemble[0]).replace("'", '"')); time.sleep(.8); o(f"clic {ensemble[1]} 485"); time.sleep(.2)
    photo("panier-" + (noms or ensemble)[0].replace(" ", "-")); o("clic 1186 628"); time.sleep(.4); sortir(); etape("commandé : " + ", ".join((*noms, *(ensemble or ())[:1])))
def colis(secondes=60):
    """Il attend le vaisseau, va au colis et l'ouvre."""
    l = list({(p[0] + a, p[1] + b, p[2] + c) for p in (pied(), ici(-3, 0, -4)) if math.dist(p, pied()) < 40 for a in range(-6, 7) for b in range(-2, 4) for c in range(-6, 7)}); t = time.time()
    while time.time() - t < secondes:
        k = [c for c, v in zip(l, oui(*[f"execute if block {a} {b} {c} nexus:colis" for a, b, c in l])) if v]
        if k:
            k = [c for c in k if not A_DEUX or all(str(v) in r1("data get block %d %d %d a" % c) for v in MOI)]   # pas celui de l'autre
            if not k: time.sleep(.5); continue
            c = min(k, key=lambda c: math.dist(c, ou())); M[c] = "colis"; v = tuple(i + .5 for i in c); q = next((q for q in places(c, 2) if math.dist(oeil(q), v) < 4 and rayon(oeil(q), v)[0] == c), None)
            if q: aller(*q, .3)
            avant = tout(); main_vide(); H.vers(*v); time.sleep(.15); o("utilise"); time.sleep(.5); relire(c)
            if "passed" not in r1("execute if block %d %d %d nexus:colis" % c): ramasser(4); return True
        veille(); time.sleep(.5)
    print("   pas de colis"); return False
def avoir(quoi):
    """Tant qu'il ne l'a pas : attendre les colis. Le colis vidé et une pièce pas dedans : elle a été mal tapée, il la rachète."""
    for _ in range(5):
        l = [q for q in quoi if not any(v.endswith(q) for v in sac().values())]
        if not l: return True
        if not colis(45):
            n = [n for n in DEMANDE if any(re.sub(r"\W", "", n.split(" 1")[0]) in re.sub(r"\W|_", "", q) for q in l)]
            if n: print("   il manque", l, ": racheté", n, flush=True); photo("manque"); acheter(*n)
    raise SystemExit(f"il n'a jamais reçu {quoi} : {sac()}")
def clip(quoi, x, y, z, d=(.5, 0, -1.6)):
    """Aimanter une pièce, en visant ce point de la machine."""
    veille(); aller(*ici(*d)); case(quoi); H.vers(OX + x, OY + y, OZ + z); time.sleep(.2); o("utilise"); time.sleep(.35)
def machine(cases=((0, 1, 0), (1, 1, 0), (-1, 1, 0))): return any("poses" in d for d in r(*["data get block %d %d %d" % ici(*c) for c in cases]))
def cubion(): clip("cubion", .53, 1, .53); M[ici(0, 1, 0)] = "cubion"
def pieces(c=(0, 1, 0)): return [(i.split(":")[-1], tuple(int(v) / 64 for v in re.findall(r"(-?\d+)B", k)[:3])) for k, i in re.findall(r'\{c: \[B; ([^\]]*)\].*?\bid: "([^"]+)"', r1("data get block %d %d %d poses" % ici(*c)))]
REPRISES = []
def demonter():
    """Il reprend tout ce qui est monté sur le plateau, pièce par pièce."""
    main_vide()
    for _ in range(12):
        l = pieces()
        if not l: M[ici(0, 1, 0)] = "air"; ramasser(4); return
        n, (x, y, z) = l[-1]; aller(*ici(.5, 0, -1.6)); H.vers(OX + x + .01, OY + 1 + y + .02, OZ + z); time.sleep(.2); o("frappe"); time.sleep(.5)
def monter(id, l, secondes=40, regler=None):
    """Monter, régler, essayer ; ratée, il démonte et recommence, comme on fait."""
    for essai in range(3):
        for quoi, ou_ in l: cubion() if quoi == "cubion" else clip(quoi, *ou_)
        if regler: regler()
        if essayer(id, secondes): return True
        REPRISES.append(id); print("   ", pieces(), flush=True); demonter()
    return False
CAPTEUR, SECOND, FACE = (.55, 1.125, .07), (.56, 1.125, .503), (.508, 1.06, .5)
def essayer(id, secondes=40, de=(1.6, 0, -2)):
    aller(*ici(*de)); main_vide(); H.vers(OX + .7, OY + .6, OZ + .02); time.sleep(.15); o("utilise"); time.sleep(.3)
    if ecran() != "jeu": photo(f"{id}-ecran"); sortir(); print("   le plateau a ouvert un écran")
    H.vers(OX + .5, OY + 1.3, OZ); t = time.time(); n = 0
    while time.time() - t < secondes:
        time.sleep(.5); n += 1
        if n in (4, 10): photo(f"{id}-{n}")
        if not machine(): break
        veille(4)
    else: photo(f"{id}-rate"); zone(OX - 1, OX + 2, OY, OY + 2, OZ - 1, OZ + 1); etape(f"« {id} » PAS livré"); return False
    time.sleep(.5); photo(f"{id}-livre")
    if choix() == id: etape(f"« {id} » PAS livré : plus rien sur le plateau"); return False
    FAITS_.append(id); zone(OX - 2, OX + 2, OY, OY + 3, OZ - 2, OZ + 2); etape(f"« {id} » livré"); r1("list"); ranger_plans(); return True
def ranger_plans():
    """Les plans gardés vont au fond du sac, comme on fait."""

# --- les contrats, un par un -----------------------------------------------------------------------------------------------------------------------------------
def arriver():
    colis(40); etape("premier colis ouvert : " + ", ".join(sac().values())); aller(*ici(.5, 0, -2.5)); etape("arrivé au plat")
    bois(8); etape(f"{combien('_log')} troncs coupés"); aller(*ici(.5, 0, -2.5)); poser(ici(-4, 0, -2), "magasin"); poser(ici(0, 0, 0), "plateau"); etape("borne et plateau posés")
def nuit(): prendre("nuit"); avoir(("cubion", "ambiante", "face_rgb")); return monter("nuit", (("cubion", 0), ("ambiante", CAPTEUR), ("face_rgb", FACE)))
def presence(): prendre("presence"); acheter("radar"); avoir(("cubion", "bion-radar", "face_rgb")); return monter("presence", (("cubion", 0), ("bion-radar", CAPTEUR), ("face_rgb", FACE)))
def gardien(): prendre("gardien"); acheter("cubion 128", "radar", "buzzer"); avoir(("cubion", "bion-radar", "bion-buzzer")); return monter("gardien", (("cubion", 0), ("bion-radar", CAPTEUR), ("bion-buzzer", SECOND)))
def menuiserie():
    """Un établi du jeu, une épée, une porte, un coffre : de ses huit troncs."""
    if combien("crafting_table") + combien("chest"): return
    aller(*ici(-3.5, 0, -3.5)); o("inventaire"); time.sleep(.3); i = next(k for k, v in sac().items() if v.endswith("_log")); n = tout()[i][1]; clic(*ecran_case(i)); time.sleep(.12); clic(98, 18); time.sleep(.3); clic(154, 28); time.sleep(.3)   # les troncs en planches
    for _ in range(n - 1): clic(154, 28); time.sleep(.3)
    v = sac(); j = next(k for k in range(9, 36) if k not in v and k != i); clic(*ecran_case(j)); time.sleep(.15); clic(*ecran_case(j)); time.sleep(.12)
    for a, b in ((98, 18), (116, 18), (98, 36), (116, 36)): clic(a, b, 1); time.sleep(.06)
    clic(*ecran_case(j)); time.sleep(.3); clic(154, 28); time.sleep(.2); k = next(k for k in range(35, 8, -1) if k not in v and k != j); clic(*ecran_case(k)); time.sleep(.2); sortir()
    t = ici(-4, 0, -6); poser(t, "crafting_table"); P = "_planks"; fabriquer(t, [None] * 4 + [P] + [None] * 2 + [P, None][:2], 1); fabriquer(t, [None, P, None, None, P, None, None, "stick", None]); fabriquer(t, [P, P, None] * 3); fabriquer(t, [P, P, P, P, None, P, P, P, P]); case("_sword"); etape("fabriqué : " + ", ".join(sac().values()))
def porte():
    menuiserie(); prendre("porte"); acheter("cubion 128", "radar"); avoir(("cubion", "bion-radar")); poser(ici(1, 0, 0), "_planks"); aller(*ici(1.5, 0, -1.7)); case("_door"); H.vers(OX + 1.5, OY + 1, OZ + .5); time.sleep(.2); o("utilise"); time.sleep(.3); oui_ = monter("porte", (("cubion", 0), ("bion-radar", CAPTEUR))); reprendre_(ici(1, 1, 0), ici(1, 0, 0)); return oui_
def reprendre_(*cases):
    """Ce qu'il a posé lui-même, il le reprend."""
    zone(OX - 2, OX + 3, OY, OY + 2, OZ - 2, OZ + 2)
    for c in cases:
        if not plein(c): continue
        for p in places(c): 
            if any(math.dist(oeil(p), q) < 4.2 and rayon(oeil(p), q)[0] == c for q in points(c)): aller(*p, .2); break
        main_vide(); casser(c, 3)
    ramasser(4)
def givre():
    prendre("givre"); acheter("cubion 128", "bion air", "face rgb"); avoir(("cubion", "bion-air", "face_rgb")); 
    def regler(): aller(*ici(.5, 0, -1.6)); main_vide(); H.vers(OX + .55, OY + 1.13, OZ + .07); time.sleep(.3); o("utilise"); time.sleep(.6); o("clic 838 606"); time.sleep(.3); o("clic 889 553"); time.sleep(.4); photo("givre-regle"); sortir()
    return monter("givre", (("cubion", 0), ("bion-air", CAPTEUR), ("face_rgb", FACE)), 60, regler)
def courant(): prendre("courant"); acheter(ensemble=("coin", 840)); avoir(("ensemble",)); clip("ensemble", .5, 1, .4, (.5, 0, -2.2)); return essayer("courant", 60)
MOTTES = [ici(x, -1, z) for z in (5, 6, 7, 8) for x in range(-3, 5)] + [ici(x, -1, z) for z in (6, 7, 8, 9) for x in range(5, 14)]   # un coin où personne ne passe
def ranger():
    prendre("ranger"); acheter("face aimant", "cubion 128"); terre(3, MOTTES); avoir(("cubion", "face-aimant")); poser(ici(0, 0, 1), "dirt"); poser(ici(0, 1, 1), "chest"); return monter("ranger", (("cubion", 0), ("face-aimant", FACE)), 80)
def veilleur():
    prendre("veilleur"); acheter("cubion 128", "radar", "ambiante", "face rgb"); avoir(("cubion", "bion-radar", "ambiante", "face_rgb")); 
    def regler(): aller(*ici(.5, 0, -1.6)); main_vide(); H.vers(OX + .55, OY + 1.13, OZ + .07); time.sleep(.3); o("utilise"); time.sleep(.6); o("clic 1068 639"); time.sleep(.4); photo("veilleur-regle"); sortir()
    return monter("veilleur", (("cubion", 0), ("bion-radar", CAPTEUR), ("ambiante", SECOND), ("face_rgb", FACE)), 90, regler)
def coffre(c, *noms):
    """Vider ces choses-là d'un coffre dans son sac."""
    v = [k + .5 for k in c]; q = next(q for q in places(c, 3) if math.dist(oeil(q), v) < 4 and rayon(oeil(q), v)[0] == c); aller(*q, .2); main_vide(); H.vers(*v); time.sleep(.15); o("utilise"); time.sleep(.6); t = r1("data get block %d %d %d Items" % c); pleines = sac()
    for x in re.findall(r"\{[^{}]*\}", t):
        k, n = int(re.search(r"Slot: (\d+)b", x)[1]), re.search(r'id: "([^"]+)"', x)[1]
        if n.endswith(noms): j = next(i for i in range(9, 36) if i not in pleines); pleines[j] = n; clic(8 + 18 * (k % 9), 17 + 18 * (k // 9)); time.sleep(.15); a, b = ecran_case(j); clic(a, b); time.sleep(.15)
    sortir()
# De la terre autour d'un canal : l'eau tombe dans un trou, la lave vient la toucher, et la pierre se refait devant la foreuse. (0, 1, -1) reste libre : c'est elle qu'on mine.
CANAL = [(-2, 0, -1), (-1, 0, -1), (0, 0, -1), (2, 0, -1), (3, 0, -1), (1, 0, 0), (-1, 0, 0), (2, 0, 0), (-1, 0, -2), (0, 0, -2), (1, 0, -2), (2, 0, -2), (-1, 1, 0), (1, 1, 0), (2, 1, 0), (-2, 1, -1), (3, 1, -1), (2, 1, -2), (1, 1, -2), (0, 1, -2), (-1, 1, -2), (0, 0, -3), (2, 0, -3)]
VIDES = [(1, 0, -1), (-1, 1, -1), (0, 1, -1), (1, 1, -1), (2, 1, -1)]   # le lit du canal, et le trou où l'eau se perd
def mine():
    prendre("mine"); acheter("face foreuse", "bion batterie", "cubion 128"); fer = ici(0, 1, 1); coffre(fer, "iron_ingot"); I = "iron_ingot"; fabriquer(ici(-4, 0, -6), [I, None, I, None, I, None, None, None, None], 2); etape("deux seaux, avec le fer trié")
    avoir(("cubion", "face-foreuse", "batterie")); cubion(); clip("foreuse", .56, 1.06, .5); clip("batterie", .56, 1.125, .57); terre(len(CANAL), MOTTES); etape(f"{combien('dirt')} mottes de terre")
    zone(OX - 3, OX + 4, OY, OY + 4, OZ - 5, OZ + 1); degager([ici(x, y, z) for x in range(-2, 4) for y in (1, 2, 3, 4) for z in range(-4, 1) if nom(*ici(x, y, z)).endswith("leaves")])   # un sapin au-dessus : il ne pourrait pas monter
    for _ in range(3):
        for c in CANAL:
            if not plein(ici(*c)): veille(); poser(ici(*c), "dirt")
        relire(*[ici(*c) for c in CANAL + VIDES]); trous = [c for c in CANAL if not plein(ici(*c))]
        degager([ici(*c) for c in VIDES])
        if not trous and not any(plein(ici(*c)) for c in VIDES): break
        print("   trous dans le canal", trous); ramasser(5); terre(len(trous), MOTTES)
    else: etape("« mine » PAS livré : canal troué"); return False   # on ne verse pas de lave là-dedans
    veille(); print("   eau", puiser("water", 60, 90, 61, 65, -45, -25)); print("   lave", puiser("lava", 60, 90, 60, 65, -32, -15)); etape("un seau d'eau, un seau de lave"); print("  ", poser(ici(2, 1, -1), "water_bucket", haut=True), poser(ici(-1, 1, -1), "lava_bucket", haut=True)); photo("mine-canal")
    aller(*ici(1.3, 2, .4), .08); main_vide(); H.vers(OX + .2, OY + 1, OZ + .25); time.sleep(.2); o("utilise"); time.sleep(.5); t = time.time(); n = 0   # d'en haut : les murs cachent le plateau
    if ecran() != "jeu": photo("mine-ecran"); sortir()
    H.vers(OX + .5, OY + 1.2, OZ - .6)
    while machine(((0, 1, 0),)) and time.time() - t < 210:
        time.sleep(1); veille(4); n += 1
        if n in (4, 20): photo(f"mine-{n}")
    time.sleep(.5); fini = choix() != "mine"; photo("mine-fin"); zone(OX - 3, OX + 4, OY, OY + 2, OZ - 3, OZ + 2)
    if fini: FAITS_.append("mine")
    etape("« mine » " + ("livré" if fini else "PAS livré")); return fini
CADRE = [(9, 0), (10, 0), (8, 1), (8, 2), (8, 3), (11, 1), (11, 2), (11, 3), (9, 4), (10, 4)]   # x, y ; debout, sans les coins
def portail():
    """Dix anneaux prêtés, de la terre à trois coins et un escalier pour s'y tenir, une batterie collée dessus, et choisir où."""
    Z = -1; prendre("portail"); acheter("bion batterie"); avoir(("anneau", "batterie")); terre(10, MOTTES); aller(*ici(9.5, 0, Z - 2.5))
    zone(OX + 6, OX + 13, OY, OY + 5, OZ + Z - 3, OZ + Z + 3); degager([ici(x, y, z) for x in range(7, 13) for y in range(1, 6) for z in range(Z - 1, Z + 3) if nom(*ici(x, y, z)).endswith("leaves")])
    for x, y in ((8, 0), (11, 0)): poser(ici(x, y, Z), "dirt")
    pose = lambda c, quoi, mot: plein(ici(*c)) or poser(ici(*c), quoi) or print(f"   {mot} pas posé", *c)
    for x, y in CADRE: veille(); y < 3 and pose((x, y, Z), "anneau", "anneau")
    for x, y in ((10, 0), (9, 0), (9, 1), (8, 0), (8, 1), (8, 2)): pose((x, y, Z + 2), "dirt", "marche")   # trois marches, pour atteindre le haut
    for x in (8, 11): veille(); pose((x, 3, Z), "anneau", "anneau")
    pose((8, 4, Z), "dirt", "coin")
    for x in (9, 10): pose((x, 4, Z), "anneau", "anneau")
    manque = [c for c in CADRE if not plein(ici(*c, Z))]
    if manque: print("   cadre pas fini :", manque); photo("portail-cadre"); etape("« portail » PAS livré"); return False   # une batterie sur un trou s'y poserait
    aller(*ici(9.5, 0, Z - 2.5)); case("batterie"); H.vers(OX + 9.5, OY + .5, OZ + Z); time.sleep(.3); o("utilise"); time.sleep(.6); photo("portail-cadre"); main_vide(); aller(*ici(10.6, 0, Z - 2.5)); H.vers(OX + 10.5, OY + .5, OZ + Z); time.sleep(.3); o("utilise"); time.sleep(1.2); photo("portail-choix"); print("  ", ecran())
    o("clic 1147 595"); time.sleep(1); photo("portail-choisi"); sortir(); aller(*ici(10, 0, Z - 5)); H.vers(OX + 10, OY + 2, OZ + Z); t = time.time()
    while choix() == "portail" and time.time() - t < 60: time.sleep(1); veille(4)
    fini = choix() != "portail"; time.sleep(1); photo("portail-fin")
    if fini: FAITS_.append("portail")
    etape("« portail » " + ("livré" if fini else "PAS livré")); return fini
def ecran_etabli(*l):
    """Une suite de clics dans l'établi, au rythme d'une main."""
    for a in l: o(a if isinstance(a, str) else f"clic {a[0]} {a[1]}"); time.sleep(.35)
PLACE = (-4, 0, 3)   # l'établi à bions ; le fer est à côté
def invention():
    """L'établi à bions : deux composants, « Quand… » puis « Il fait », commander ce qui manque, monter à la main, souder."""
    prendre("invention"); acheter("etabli", "cubion 128", ensemble=("souder", 840)); avoir(("etabli", "ensemble", "cubion"))
    e = ici(*PLACE); x, y, z = e[0] + .5, e[1], e[2] + .5; aller(x, y, z - 2.1); case("etabli"); H.vers(x, y, z); time.sleep(.2); o("utilise"); time.sleep(.4); case("ensemble"); H.vers(x + 1.1, y, z); time.sleep(.3); o("utilise"); time.sleep(.6)
    def ouvrir(): aller(x, y, z - 1.5); main_vide(); H.vers(x, y + .02, z); time.sleep(.3); o("utilise"); time.sleep(.8)
    ouvrir(); bas = ["molette -1"] * 14; ecran_etabli((800, 211), (450, 500), *bas, (450, 632), (450, 676)); photo("invention-pieces")   # une puce, un bouton, un buzzer
    ecran_etabli((1115, 211), (460, 342), *bas, (460, 660)); photo("invention-programme"); ecran_etabli((1425, 211), (547, 781)); time.sleep(.4); photo("invention-commande"); sortir(); etape("bion dessiné : quand on appuie, il joue ; commandé")
    avoir(("coque", "xiao_s3", "bouton", "buzzer")); ouvrir(); ecran_etabli((1425, 211), (547, 781)); time.sleep(.5); sortir(); etape("fabriqué")
    aller(x + 1, y, z - 1.7); case(next(v for v in sac().values() if v.startswith("atelier:plan-"))); H.vers(x + 1.2, y, z); time.sleep(.3); H.x("xdotool key v"); time.sleep(1.2); o("clic 870 522"); time.sleep(1)
    ecran_etabli((836, 436), (902, 448), (790, 474), (948, 504), (790, 542), (948, 570), (836, 598), (902, 610))   # quatre aimants, quatre vis
    for a in ((902, 448), (790, 474), (948, 570), (836, 598)): o(f"appuie {a[0]} {a[1]}"); time.sleep(.6); o("lache"); time.sleep(.2)
    photo("invention-visse"); ecran_etabli((870, 522), (844, 518), (870, 564)); time.sleep(.8); photo("invention-livre"); sortir()   # trois fils, au fer
    fini = choix() != "invention"
    if fini: FAITS_.append("invention")
    etape("« invention » " + ("livré" if fini else "PAS livré")); return fini
SUITE = [nuit, presence, gardien, porte, givre, courant, ranger, veilleur, mine, invention, portail]
def film(debut):
    """Toute la partie en image, dix fois par seconde : photos/NOM.mkv."""
    B.la(f"docker exec -d {H.CJ} bash -c 'export DISPLAY=$(cat /tmp/ecran); nice ffmpeg -loglevel error -y -f x11grab -framerate 10 -window_id $(xdotool search --name Minecraft | tail -1) -i $DISPLAY -c:v libx264 -preset ultrafast -threads 2 -crf 24 -pix_fmt yuv420p /banc/photos/{B.QUI}.mkv'") if debut else H.x("pkill -INT ffmpeg")
if __name__ == "__main__":
    film(True)
    T0 = tick(); lire(-20, 110, -70, 30); de = sys.argv[sys.argv.index("--de") + 1] if "--de" in sys.argv else None
    if de: FAITS_ += [f.__name__ for f in SUITE[:[f.__name__ for f in SUITE].index(de)]]
    else: print(f"(entré depuis {T0 / 1200:.1f} min ; {r1('difficulty').strip()})"); arriver()
    DERNIER[0] = credits()
    try:
        for f in SUITE[len(FAITS_):]:
            if not f(): break
    except BaseException: film(False); raise
    if "portail" in FAITS_:   # et il y va
        aller(*ici(10, 0, -4)); H.vers(OX + 10, OY + 2, OZ); photo("portail-ouvert"); o(f"va {OX + 10} {OZ + 1.5} .3"); t = time.time()
        while time.time() - t < 5 and "overworld" in r1("data get entity Essai Dimension"): time.sleep(.05)
        o("va"); time.sleep(1); photo("ailleurs"); time.sleep(8); print("   passé :", r1("data get entity Essai Dimension").split()[-1], ", puis vie", r1("data get entity Essai Health").split()[-1], "à", [round(v) for v in ou()], flush=True); photo("ailleurs-apres")
    print("livrés :", len(FAITS_), "/", len(CONTRATS), "·", {k: round(v) for k, v in FAITS.items()}, "· remontées :", REPRISES or "aucune", "· aides :", AIDES or "aucune")
    film(False)
