#!/usr/bin/env python3
"""Joue les premiers contrats du vaisseau dans le vrai jeu (essai-heure.py neuf MOD.jar d'abord) et chronomètre en temps de jeu. Tout passe par la main du joueur (clics, clavier) ;
trois choses seulement sont aidées, et dites à la fin : la place est aplanie, il se déplace d'un coup, une porte en bois et sa planche lui sont données. L'atelier est toujours au même endroit de la graine « nexus »."""
import importlib.util, re, sys, time
from pathlib import Path
s = importlib.util.spec_from_file_location("heure", Path(__file__).with_name("essai-heure.py")); H = importlib.util.module_from_spec(s); s.loader.exec_module(H); B, o = H.B, H.ordre
def r(*c): return B.rcon(*c)
def tick(): return int(re.findall(r"\d+", r("time query gametime")[0])[-1])
def sac(): return {int(m[0]): m[1] or m[2] or "plan" for m in re.findall(r'Slot: (\d+)b, (?:components: \{(?:"nexus:rot": \d+, )?"nexus:piece": "([^"]+)"|id: "([^"]+)"|components)', r("data get entity Essai Inventory")[0])}
def case(quoi): i = next((k for k, v in sac().items() if v.endswith(quoi) and k < 9), None); assert i is not None, f"pas de {quoi} : {sac()}"; o(f"case {i}")
def main_vide(): v = sac(); o(f"case {next(k for k in range(8, -1, -1) if k not in v)}")
def aller(x, y, z): r(f"tp Essai {x} {y} {z}"); time.sleep(.3)
def colis(attendre=90, ou=None):
    """Il ouvre le colis qui vient d'arriver près de lui."""
    for _ in range(attendre):
        lieux = [(ou[0] + a * n, ou[1] + y, ou[2] + b * n) for n in (5, 4, 3) for a, b in ((0, 1), (0, -1), (1, 0), (-1, 0)) for y in (0, 1, -1, 2, -2)] if ou else [(2, 68, -23), (2, 67, -23)]   # une commande passe là où il l'a passée
        for c in [lieux[i:i + 20] for i in range(0, len(lieux), 20)]:
            for p, m in zip(c, r(*[f"execute if block {a} {b} {d} nexus:colis" for a, b, d in c])):
                if "passed" in m: aller(p[0] + .5, p[1] + 1, p[2] + .5); main_vide(); H.ordre("regard 0 90"); time.sleep(.3); o("utilise"); time.sleep(.7); return
        time.sleep(1)
    sys.exit("pas de colis")
def etape(n): print(f"{(tick() - T0) / 1200:5.1f} min  {n}", flush=True)
def borne(): aller(2.5, 67, -20.6); main_vide(); H.vers(1.0, 67.5, -20.5); time.sleep(.3); o("utilise"); time.sleep(.8)
def fermer(): H.x("xdotool key Escape"); time.sleep(.3)
def prendre(n=0): borne(); o(f"clic 810 {410 + 86 * n}"); time.sleep(.4); o("clic 1186 682"); time.sleep(.6); fermer()
def acheter(*noms):
    borne(); o("clic 755 342"); time.sleep(.4)
    for n in noms: o("clic 750 382"); H.x("xdotool key --clearmodifiers ctrl+a; xdotool type " + repr(n).replace("'", '"')); time.sleep(.5); o("clic 730 465"); time.sleep(.2)
    H.photo("panier"); o("clic 1186 628"); time.sleep(.5); fermer()
def monter(*capteurs, face=True):
    """Le cubion sur le plateau, ses capteurs dedans, la face contre lui."""
    aller(2.5, 67, -20.6); case("cubion"); H.vers(2.5, 68, -18.5); time.sleep(.3); o("utilise"); time.sleep(.6)
    for i, c in enumerate(capteurs): case(c); H.vers(2.55, 68.125, -18.93) if i == 0 else H.vers(2.56, 68.125, -18.497); time.sleep(.3); o("utilise"); time.sleep(.6)
    if face: case("face_rgb"); H.vers(2.508, 68.06, -18.5); time.sleep(.3); o("utilise"); time.sleep(.6)
    print("        ", re.findall(r'id: "([^"]+)"', r("data get block 2 68 -19 poses")[0]))
def machine(): return any("poses" in d for d in r(*[f"data get block {x} {y} {z}" for x in range(0, 5) for y in (67, 68, 69, 70) for z in range(-21, -16)]))
def essayer(nom, secondes=30):
    aller(3.6, 67, -21); main_vide(); time.sleep(.8); H.vers(2.7, 67.6, -18.98); time.sleep(.2); o("utilise"); H.vers(2.5, 68.3, -19); t = time.time(); fini = False
    for i in range(2 * secondes):
        time.sleep(.5)
        if i in (3, 8, 14): H.photo(f"{nom}{i}")
        if not machine(): fini = True; break
    time.sleep(.6); H.photo(f"{nom}-fin"); etape(f"« {nom} » " + ("livré" if fini else "PAS livré")); return fini
if __name__ == "__main__":
    if "suite" in sys.argv: T0 = tick(); essayer("veilleuse")   # la première est montée
    else:
        r("difficulty peaceful", "gamerule doDaylightCycle false", "fill 0 66 -20 5 66 -14 snow_block", "fill -1 67 -17 6 71 -14 air", "fill -1 67 -20 6 71 -19 air", "fill 3 67 -18 6 71 -18 air", "fill -1 67 -18 1 71 -18 air"); T0 = tick(); print(f"(entré depuis {T0 / 1200:.1f} min)")
        import math; colis(ou=[math.floor(v) for v in H.ou()]); etape("premier colis ouvert : " + ", ".join(sac().values())); aller(2.5, 67, -21.5); r("fill 0 67 -24 6 71 -18 air")
        case("magasin"); H.ordre("regard 60 45"); time.sleep(.3); o("utilise"); time.sleep(.6); case("plateau"); H.vers(2.5, 67, -18.5); time.sleep(.3); o("utilise"); time.sleep(.6)
        prendre(); etape("première demande prise"); colis(); monter("ambiante"); essayer("veilleuse")
    prendre(); acheter("radar"); etape("deuxième prise, radar commandé"); colis(); sac_ = sac().values()
    if "atelier:bion-radar" not in sac_ or "nexus:cubion" not in sac_: colis()
    monter("radar"); essayer("quelqu-un")
    prendre(2); acheter("cubion 128", "radar", "buzzer"); etape("« Le portier » pris, trois pièces commandées"); colis(); monter("radar", "buzzer", face=False); essayer("portier")
    r("give Essai oak_door"); prendre(0); acheter("cubion 128", "radar"); etape("« Après vous » pris"); colis(); monter("radar", face=False)
    r("setblock 3 67 -19 oak_planks"); case("oak_door"); aller(3.5, 67, -21.5); H.vers(3.5, 68, -18.5); time.sleep(.3); o("utilise"); time.sleep(.5); essayer("porte")
