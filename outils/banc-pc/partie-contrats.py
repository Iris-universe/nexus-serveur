#!/usr/bin/env python3
"""La première partie, jouée d'une traite par un robot : arriver, ouvrir le colis, couper du bois, livrer les onze contrats, ouvrir un portail. Vrai jeu, survie, monstres allumés. Rien n'est donné ni posé par commande : il marche, coupe, creuse, fabrique, achète.
  nexus-banc prendre 90 hibou ; essai-heure.py neuf MOD.jar ; puis partie-contrats.py [--de NOM]     (envoie les outils là-bas et y joue ; --de : reprendre à ce contrat, pour mettre au point)
Écrit chaque étape : temps de jeu, crédits gagnés et dépensés ; à la fin, ce qui a été aidé. Des photos dans photos/. Le monde est toujours celui de la graine « nexus » : le plat, les arbres et la mare de lave sont à soixante-dix blocs du départ."""
import json, os, subprocess, sys, time
from pathlib import Path
A = Path(__file__).resolve().parent
if not os.environ.get("ICI"):   # d'ici : tout envoyer là-bas, et y jouer
    e, h = (subprocess.run(["portable", q], capture_output=True, text=True).stdout.strip() for q in ("ssh-cmd", "hote")); d = "nexus-banc/heure-outils"; subprocess.run(["portable", f"mkdir -p {d}/outils/banc-pc {d}/contrats"], check=True)
    subprocess.run(["rsync", "-a", "-e", e, *[str(A / f"{n}.py") for n in ("banc", "essai-heure", "joueur", "partie-contrats")], f"{h}:{d}/outils/banc-pc/"], check=True); subprocess.run(["rsync", "-a", "--delete", "-e", e, str(Path(os.environ.get("UNIVERS", A.parents[2] / "univers-atelier")) / "contrats") + "/", f"{h}:{d}/contrats/"], check=True)
    sys.exit(subprocess.run(["portable", f"cd {d} && ICI=1 python3 -u outils/banc-pc/partie-contrats.py {' '.join(sys.argv[1:])} 2>&1 | tee partie.log"]).returncode)
sys.path.insert(0, str(A)); from joueur import *; import joueur as J, gzip
OX, OY, OZ = 73, 64, -10   # le plateau d'essai ; tout le reste est placé par rapport à lui
def ici(x, y, z): return (OX + x, OY + y, OZ + z)
CONTRATS = sorted((dict(json.loads(f.read_text()), id=f.stem) for f in (A.parents[1] / "contrats").glob("*.json")), key=lambda c: (c.get("rang", 100), c["id"]))
FAITS_, T0, DERNIER = [], 0, [500, 0]
def credits():
    """Ce qu'il a en banque, lu dans la sauvegarde."""
    r("save-all"); time.sleep(.3); t = nbt(gzip.decompress((Path(B.L) / "serveur/world/data/nexus_banque.dat").read_bytes())); return next(iter(t["data"]["comptes"]), {}).get("s", 500)
def etape(n): c = credits(); print(f"{(tick() - T0) / 1200:5.1f} min  {n}   [{c} cr, {c - DERNIER[0]:+d} ; vie {vivant():.0f}]", flush=True); DERNIER[0] = c
def photo(n): H.photo(n)
def borne(): veille(); aller(*ici(-2.4, 0, -1.5)); main_vide(); H.vers(OX - 3, OY + .5, OZ - 1.5); time.sleep(.15); o("utilise"); time.sleep(.5)
def offres(): return [c["id"] for c in CONTRATS if c["id"] not in FAITS_ and all(a in FAITS_ for a in c.get("apres", []))]
def prendre(id): borne(); o(f"clic 810 {410 + 86 * offres().index(id)}"); time.sleep(.3); photo(f"{id}-pris"); o("clic 1186 682"); time.sleep(.4); sortir(); etape(f"« {id} » pris")
def acheter(*noms, ensemble=None):
    borne(); o("clic 755 342"); time.sleep(.3)
    for n in noms: o("clic 750 382"); H.x("xdotool key --clearmodifiers ctrl+a; xdotool type " + repr(n).replace("'", '"')); time.sleep(.4); o("clic 730 465"); time.sleep(.15)
    if ensemble: o("clic 886 342"); time.sleep(.3); o("clic 750 382"); H.x("xdotool key --clearmodifiers ctrl+a; xdotool type " + repr(ensemble[0]).replace("'", '"')); time.sleep(.4); o(f"clic {ensemble[1]} 485"); time.sleep(.2)
    photo("panier-" + (noms or ensemble)[0].replace(" ", "-")); o("clic 1186 628"); time.sleep(.4); sortir(); etape("commandé : " + ", ".join((*noms, *(ensemble or ())[:1])))
def colis(secondes=60):
    """Il attend le vaisseau, va au colis et l'ouvre."""
    p = pied(); l = [(p[0] + a, p[1] + b, p[2] + c) for a in range(-7, 8) for b in range(-3, 4) for c in range(-7, 8)]; t = time.time()
    while time.time() - t < secondes:
        k = [c for c, v in zip(l, oui(*[f"execute if block {a} {b} {c} nexus:colis" for a, b, c in l])) if v]
        if k:
            c = min(k, key=lambda c: math.dist(c, ou())); M[c] = "colis"; v = tuple(i + .5 for i in c); q = next((q for q in places(c, 2) if math.dist(oeil(q), v) < 4 and rayon(oeil(q), v)[0] == c), None)
            if q: aller(*q, .3)
            avant = tout(); main_vide(); H.vers(*v); time.sleep(.15); o("utilise"); time.sleep(.5); relire(c)
            if passe(c): ramasser(4); return True
        veille(); time.sleep(.5)
    print("   pas de colis"); return False
def avoir(quoi, *acheter_):
    """Tant qu'il ne l'a pas : attendre les colis."""
    for _ in range(4):
        if all(any(v.endswith(q) for v in sac().values()) for q in quoi): return True
        colis(45)
    raise SystemExit(f"il n'a jamais reçu {quoi} : {sac()}")
def clip(quoi, x, y, z, d=(.5, 0, -1.6)):
    """Aimanter une pièce, en visant ce point de la machine."""
    veille(); aller(*ici(*d)); case(quoi); H.vers(OX + x, OY + y, OZ + z); time.sleep(.2); o("utilise"); time.sleep(.35)
def machine(cases=((0, 1, 0), (1, 1, 0), (-1, 1, 0))): return any("poses" in d for d in r(*["data get block %d %d %d" % ici(*c) for c in cases]))
def cubion(): clip("cubion", .5, 1, .5); M[ici(0, 1, 0)] = "cubion"
CAPTEUR, SECOND, FACE = (.55, 1.125, .07), (.56, 1.125, .503), (.508, 1.06, .5)
def essayer(id, secondes=40, de=(1.6, 0, -2)):
    aller(*ici(*de)); main_vide(); H.vers(OX + .7, OY + .6, OZ + .02); time.sleep(.15); o("utilise"); H.vers(OX + .5, OY + 1.3, OZ); t = time.time(); n = 0
    while time.time() - t < secondes:
        time.sleep(.5); n += 1
        if n in (4, 10): photo(f"{id}-{n}")
        if not machine(): break
        veille(4)
    else: photo(f"{id}-rate"); zone(OX - 1, OX + 2, OY, OY + 2, OZ - 1, OZ + 1); etape(f"« {id} » PAS livré"); return False
    time.sleep(.5); photo(f"{id}-livre"); FAITS_.append(id); zone(OX - 2, OX + 2, OY, OY + 3, OZ - 2, OZ + 2); etape(f"« {id} » livré"); r1("list"); ranger_plans(); return True
def ranger_plans():
    """Les plans gardés vont au fond du sac, comme on fait."""

# --- les contrats, un par un -----------------------------------------------------------------------------------------------------------------------------------
def arriver():
    colis(40); etape("premier colis ouvert : " + ", ".join(sac().values())); aller(*ici(.5, 0, -2.5)); etape("arrivé au plat")
    bois(8); etape(f"{combien('_log')} troncs coupés"); aller(*ici(.5, 0, -2.5)); poser(ici(-4, 0, -2), "magasin"); poser(ici(0, 0, 0), "plateau"); etape("borne et plateau posés")
def nuit(): prendre("nuit"); avoir(("cubion", "ambiante", "face_rgb")); cubion(); clip("ambiante", *CAPTEUR); clip("face_rgb", *FACE); return essayer("nuit")
def presence(): prendre("presence"); acheter("radar"); avoir(("cubion", "bion-radar", "face_rgb")); cubion(); clip("radar", *CAPTEUR); clip("face_rgb", *FACE); return essayer("presence")
def gardien(): prendre("gardien"); acheter("cubion 128", "radar", "buzzer"); avoir(("cubion", "bion-radar", "buzzer")); cubion(); clip("radar", *CAPTEUR); clip("buzzer", *SECOND); return essayer("gardien")
def menuiserie():
    """Un établi du jeu, une épée, une porte, un coffre : de ses huit troncs."""
    if combien("crafting_table") + combien("chest"): return
    aller(*ici(-3.5, 0, -3.5)); o("inventaire"); time.sleep(.3); i = next(k for k, v in sac().items() if v.endswith("_log")); n = tout()[i][1]; clic(*ecran_case(i)); time.sleep(.12); clic(98, 18); time.sleep(.3); clic(154, 28); time.sleep(.3)   # les troncs en planches
    for _ in range(n - 1): clic(154, 28); time.sleep(.3)
    v = sac(); j = next(k for k in range(9, 36) if k not in v and k != i); clic(*ecran_case(j)); time.sleep(.15); clic(*ecran_case(j)); time.sleep(.12)
    for a, b in ((98, 18), (116, 18), (98, 36), (116, 36)): clic(a, b, 1); time.sleep(.06)
    clic(*ecran_case(j)); time.sleep(.3); clic(154, 28); time.sleep(.2); k = next(k for k in range(35, 8, -1) if k not in v and k != j); clic(*ecran_case(k)); time.sleep(.2); sortir()
    t = ici(-4, 0, -6); poser(t, "crafting_table"); P = "_planks"; fabriquer(t, [None] * 4 + [P] + [None] * 2 + [P, None][:2], 1); fabriquer(t, [None, P, None, None, P, None, None, "stick", None]); fabriquer(t, [P, P, None] * 3); fabriquer(t, [P, P, P, P, None, P, P, P, P]); etape("fabriqué : " + ", ".join(sac().values()))
def porte():
    menuiserie(); prendre("porte"); acheter("cubion 128", "radar"); avoir(("cubion", "bion-radar")); cubion(); clip("radar", *CAPTEUR)
    poser(ici(1, 0, 0), "_planks"); aller(*ici(1.5, 0, -1.7)); case("_door"); H.vers(OX + 1.5, OY + 1, OZ + .5); time.sleep(.2); o("utilise"); time.sleep(.3); oui_ = essayer("porte"); reprendre_(ici(1, 1, 0), ici(1, 0, 0)); return oui_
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
    prendre("givre"); acheter("cubion 128", "bion air", "face rgb"); avoir(("cubion", "bion-air", "face_rgb")); cubion(); clip("bion-air", *CAPTEUR); clip("face_rgb", *FACE)
    aller(*ici(.5, 0, -1.6)); main_vide(); H.vers(OX + .55, OY + 1.13, OZ + .07); time.sleep(.3); o("utilise"); time.sleep(.6); o("clic 838 606"); time.sleep(.3); o("clic 889 553"); time.sleep(.4); photo("givre-regle"); sortir(); return essayer("givre", 60)
def courant(): prendre("courant"); acheter(ensemble=("coin", 840)); avoir(("ensemble",)); clip("ensemble", .5, 1, .4, (.5, 0, -2.2)); return essayer("courant", 60)
MOTTES = [ici(x, -1, z) for z in (5, 6, 7, 8) for x in range(-3, 5)]   # un coin où personne ne passe
def ranger():
    prendre("ranger"); acheter("face aimant", "cubion 128"); terre(3, MOTTES); avoir(("cubion", "face-aimant")); cubion(); clip("face-aimant", *FACE); poser(ici(0, 0, 1), "dirt"); poser(ici(0, 1, 1), "chest"); return essayer("ranger", 80)
def veilleur():
    prendre("veilleur"); acheter("cubion 128", "radar", "ambiante", "face rgb"); avoir(("cubion", "bion-radar", "ambiante", "face_rgb")); cubion(); clip("radar", *CAPTEUR); clip("ambiante", *SECOND); clip("face_rgb", *FACE)
    aller(*ici(.5, 0, -1.6)); main_vide(); H.vers(OX + .55, OY + 1.13, OZ + .07); time.sleep(.3); o("utilise"); time.sleep(.6); o("clic 1068 639"); time.sleep(.4); photo("veilleur-regle"); sortir(); return essayer("veilleur", 90)
def coffre(c, *noms):
    """Vider ces choses-là d'un coffre dans son sac."""
    v = [k + .5 for k in c]; q = next(q for q in places(c, 3) if math.dist(oeil(q), v) < 4 and rayon(oeil(q), v)[0] == c); aller(*q, .2); main_vide(); H.vers(*v); time.sleep(.15); o("utilise"); time.sleep(.6); t = r1("data get block %d %d %d Items" % c); pleines = sac()
    for x in re.findall(r"\{[^{}]*\}", t):
        k, n = int(re.search(r"Slot: (\d+)b", x)[1]), re.search(r'id: "([^"]+)"', x)[1]
        if n.endswith(noms): j = next(i for i in range(9, 36) if i not in pleines); pleines[j] = n; clic(8 + 18 * (k % 9), 17 + 18 * (k // 9)); time.sleep(.15); a, b = ecran_case(j); clic(a, b); time.sleep(.15)
    sortir()
# De la terre autour d'un canal : l'eau tombe dans un trou, la lave vient la toucher, et la pierre se refait devant la foreuse. (0, 1, -1) reste libre : c'est elle qu'on mine.
CANAL = [(-2, 0, -1), (-1, 0, -1), (0, 0, -1), (2, 0, -1), (3, 0, -1), (1, 0, 0), (-1, 0, 0), (2, 0, 0), (-1, 0, -2), (0, 0, -2), (1, 0, -2), (2, 0, -2), (-1, 1, 0), (1, 1, 0), (2, 1, 0), (-2, 1, -1), (3, 1, -1), (2, 1, -2), (1, 1, -2), (0, 1, -2), (-1, 1, -2), (0, 0, -3), (2, 0, -3)]
def mine():
    prendre("mine"); acheter("face foreuse", "bion batterie", "cubion 128"); fer = ici(0, 1, 1); coffre(fer, "iron_ingot"); I = "iron_ingot"; fabriquer(ici(-4, 0, -6), [I, None, I, None, I, None, None, None, None], 2); etape("deux seaux, avec le fer trié")
    avoir(("cubion", "face-foreuse", "batterie")); cubion(); clip("foreuse", .56, 1.06, .5); clip("batterie", .56, 1.125, .57); terre(len(CANAL), MOTTES); etape(f"{combien('dirt')} mottes de terre")
    for c in CANAL: veille(); poser(ici(*c), "dirt") or print("   pas posé", c)
    veille(); print("   eau", puiser("water", 60, 90, 61, 65, -45, -25)); print("   lave", puiser("lava", 60, 90, 60, 65, -32, -15)); etape("un seau d'eau, un seau de lave"); print("  ", poser(ici(2, 1, -1), "water_bucket"), poser(ici(-1, 1, -1), "lava_bucket")); photo("mine-canal")
    aller(*ici(-3.6, 0, .5)); main_vide(); H.vers(OX, OY + .55, OZ + .5); time.sleep(.2); o("utilise"); H.vers(OX, OY + 1.3, OZ - .5); t = time.time(); n = 0
    while machine(((0, 1, 0),)) and time.time() - t < 210:
        time.sleep(1); veille(4); n += 1
        if n in (4, 20): photo(f"mine-{n}")
    fini = not machine(((0, 1, 0),)); photo("mine-fin"); zone(OX - 3, OX + 4, OY, OY + 2, OZ - 3, OZ + 2)
    if fini: FAITS_.append("mine")
    etape("« mine » " + ("livré" if fini else "PAS livré")); return fini
SUITE = [nuit, presence, gardien, porte, givre, courant, ranger, veilleur, mine]
if __name__ == "__main__":
    T0 = tick(); lire(-20, 110, -70, 30); de = sys.argv[sys.argv.index("--de") + 1] if "--de" in sys.argv else None
    if de: FAITS_ += [f.__name__ for f in SUITE[:[f.__name__ for f in SUITE].index(de)]]
    else: print(f"(entré depuis {T0 / 1200:.1f} min ; {r1('difficulty').strip()})"); arriver()
    DERNIER[0] = credits()
    for f in SUITE[len(FAITS_):]:
        if not f(): break
    print("livrés :", len(FAITS_), "/", len(CONTRATS), "·", {k: round(v) for k, v in FAITS.items()}, "· aides :", AIDES or "aucune")
