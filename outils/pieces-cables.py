#!/usr/bin/env python3
"""Les prises et leurs câbles (USB-C, Ethernet, HDMI, I2C), le testeur de câbles, la bobine, et les deux moitiés d'un sens unique. Écrits dans un univers avec leurs recettes.
  pieces-cables.py DOSSIER_UNIVERS        (après pieces-radio.py)
Un câble, ce sont ses deux bouts : posés, ils se trouvent, et gardent leur clé même débranchés. Longueurs et débits : ceux des normes (docs/ARCHITECTURE.md, « Les données »)."""
import sys
from pathlib import Path
if len(sys.argv) != 2: raise SystemExit(__doc__)
sys.path.insert(0, str(Path(__file__).resolve().parent)); from formes import *
U = Path(sys.argv[1])
# type → (nom, large, haut du trou, métal, longueur m, bits/s, teinte de la fiche, effet du câble)
TYPES = {
  "usb-c": ("USB-C", 9, 3.2, CLAIR, 3, 5_000_000_000, NUIT, "3 m au plus, 5 Gbit/s. Deux bouts par câble : branche l'un, puis l'autre."),
  "rj45": ("Ethernet", 12, 8, "#c9a24a", 100, 1_000_000_000, BLEU, "100 m au plus, 1 Gbit/s, et les murs n'y changent rien. Deux bouts par câble."),
  "hdmi": ("HDMI", 14, 4.4, CLAIR, 10, 18_000_000_000, NUIT, "10 m au plus. Une image, donc un signal, mais pas de fichiers. Deux bouts par câble."),
  "i2c": ("I2C", 6, 3, "#f4f6fb", 1, 400_000, OR, "1 m au plus, 400 kbit/s : fait pour des capteurs. Deux bouts par câble."),
}
def prise(k):
    nom, l, h, metal, *_ = TYPES[k]
    def f():
        o, c = coque(64, 64, 64, ("sud", "est", "ouest", "haut", "bas")); x, y = 32 - l / 2, 32 - h / 2
        o += [b(x - 2, y - 2, 0, l + 4, 2, 2, metal), b(x - 2, y + h, 0, l + 4, 2, 2, metal), b(x - 2, y, 0, 2, h, 2, metal), b(x + l, y, 0, 2, h, 2, metal), b(x, y, 1, l, h, 1, "#05060a")] + [b(26 + 4 * i, y - 5, .8, 2.4, 1.6, 1.4, OR) for i in range(4)]
        return {"nom": f"Prise {nom}", "mm": 64, "effet": f"Un câble {nom} s'y branche : ce qui est monté avec elle parle à l'autre bout.", "connecteurs": c, "accroches": [{"type": k, "ou": [32, 32, 0], "vers": "nord"}], "boites": o}
    return f
def cable(k, tiroir=False):
    nom, l, h, metal, long, bits, teinte, effet = TYPES[k]; teinte = CLAIR if tiroir else teinte
    def f():
        L, H = l + 4, h + 4; o = [b(2.3, 2.3, 0, l - .6, h - .6, 7, metal), b(0, 0, 7, L, H, 18, teinte), b(1, 1, 25, L - 2, H - 2, 5, BORD), b(L / 2 - 1.6, H, 12, 3.2, .6, 6, metal)]
        return {"nom": "Câble du tiroir" if tiroir else f"Câble {nom}", "mm": [math.ceil(L), math.ceil(H + .6), 30], "effet": "Un USB-C retrouvé au fond d'un tiroir. Données, charge seulement, cassé ? Le testeur le dit." if tiroir else effet, "prises": [{"type": k, "ou": [L / 2, H / 2, 0], "vers": "nord"}],
            "liaison": {"paire": {"genre": k, "portee": long, "bits": bits, "ms": 50}, **({"tiroir": True} if tiroir else {})}, "boites": o}
    return f
def testeur():
    l, c = coque(128, 64, 64, ("sud", "est", "ouest", "bas")); a = []
    for x, k in ((22, "usb-c"), (49, "usb-c"), (79, "rj45"), (106, "rj45")):
        nom, w, h, metal, *_ = TYPES[k]; l += [b(x - w / 2 - 2, 32 - h / 2 - 2, 0, w + 4, h + 4, 2, metal), b(x - w / 2, 32 - h / 2, 0, w, h, .4, "#05060a")]; a.append({"type": k, "ou": [x, 32, 0], "vers": "nord"})
    l += [b(46, 61, 14, 36, 2, 36, BORD)] + [b(62.8 + 12 * math.sin(i * math.pi / 6), 62.6, 30.8 - 12 * math.cos(i * math.pi / 6), 2.4, 1, 2.4, "#2a2e3c") for i in range(12)]
    return {"nom": "Testeur de câbles", "etat": "essai", "mm": [128, 64, 64], "effet": "Les deux bouts d'un câble dans ses prises. Vert : les données passent. Rouge : non. Plus il y a de LED, mieux il charge.", "connecteurs": c, "machine": {"watts": 1}, "accroches": a, "liaison": {"testeur": True}, "boites": l}
def bobine():
    l = [b(0, 0, 4, 64, 64, 12, NUIT)] + [b(x, 0, 2, 4, 64, 14, BORD) for x in (0, 60)] + [b(4, y, 2, 56, 4, 14, BORD) for y in (0, 60)] + [b(24, 24, 14, 16, 16, 2, BORD)]
    for i in range(12):   # l'anneau de fil, Ø 25,6
        a = i * math.pi / 6; l.append(b(32 + 12.8 * math.sin(a) - 3.4, 32 + 12.8 * math.cos(a) - 3.4, .4 + i % 2 * .1, 6.8, 6.8, 3.8, CUIVRE))
    l += [b(29, 29, 1, 6, 6, 3, CLAIR), b(8, 52, 3, 10, 3, 1.2, CYAN, 1), b(46, 52, 3, 10, 3, 1.2, CYAN, 1)]
    return {"nom": "Bobine d'induction", "etat": "essai", "mm": [64, 64, 16], "effet": "Contacts derrière, bobine devant. Deux face à face, à moins de 8 cm, se parlent sans se toucher : 10 kbit/s.", "connecteurs": [clip("sud", 32, 32, 16)], "machine": {"watts": 1},
        "liaison": {"ondes": [{"genre": "bobine", "portee": .08, "bits": 10000, "ms": 50}]}, "boites": l}
def sens(envoie):
    def f():
        z = 0 if envoie else 14; l = [b(0, 0, 0 if not envoie else 2, 64, 64, 14, NUIT)] + [b(x, 0, 1, 4, 64, 14, BORD) for x in (0, 60)] + [b(4, y, 1, 56, 4, 14, BORD) for y in (0, 60)]
        dos, face = (0, 14.4) if envoie else (14, .4); l += [b(24, 24, dos, 16, 16, 2, BORD)]
        t = ROUGE if envoie else GRIS; l += [b(26, 26, face, 12, 12, 1.2, t, 1), b(29, 29, face + (.2 if envoie else -.4), 6, 6, 1.4, CLAIR if envoie else "#05060a", 0)]
        for i in range(5): l.append(b(8 + i * 1.6, 12 + i * 1.6, face, 3, 40 - 3.2 * i, 1.2, OR))   # la flèche : le côté où ça va
        return {"nom": "Sens unique, envoi" if envoie else "Sens unique, arrivée", "etat": "essai", "mm": [64, 64, 16], "effet": "Une LED qui regarde son récepteur : ce qui entre ici ressort là-bas, et rien ne revient, ni données ni courant." if envoie else "Un œil contre la LED de l'envoi. Il reçoit, et n'a aucun moyen de répondre.",
            "connecteurs": [clip("nord", 32, 32, 0) if envoie else clip("sud", 32, 32, 16)], "machine": {"watts": 1}, "liaison": {"ondes": [{"genre": "lumiere", "portee": .04, "bits": 1000000, "ms": 50, "sens": 1 if envoie else 2}]}, "boites": l}
    return f
PLAQUE = [M + "copper_ingot", N + "coque", N + "pogo"]
PIECES = {}
for i, k in enumerate(TYPES):
    PIECES[f"prise-{k}"] = (prise(k), [M + "iron_nugget"] * (i + 1) + PLAQUE)
    PIECES[f"cable-{k}"] = (cable(k), [M + "copper_ingot"] * (i + 1) + [M + "iron_nugget", M + "string"], 2)
PIECES |= {"cable-tiroir": (cable("usb-c", True), [M + "copper_ingot", M + "string", M + "string"], 2),
  "testeur-cables": (testeur, [N + "pico", N + "anneau_led", N + "coque", N + "pogo"]), "bobine-induction": (bobine, [M + "copper_ingot"] * 2 + [N + "xiao_c3", N + "coque", N + "pogo"]),
  "sens-envoi": (sens(True), [M + "redstone", N + "xiao_c3", N + "coque", N + "pogo"]), "sens-arrivee": (sens(False), [M + "quartz", N + "xiao_c3", N + "coque", N + "pogo"])}
ecrire(U, PIECES)
