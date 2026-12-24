#!/usr/bin/env python3
"""L'énergie, la chaleur et les gestes : accus, supercondensateur, 12 V, Seebeck, Peltier, ventilateur, servo, moteur… écrits dans un univers avec leurs recettes et leurs ensembles.
  pieces-energie.py DOSSIER_UNIVERS        (après pieces-courant.py et ensembles.py)
Chiffres de vraies pièces du commerce (docs/IDEES.md dit lesquelles) ; coques à l'échelle, sans plan derrière : « idée ».
Repère : mm depuis le coin, Y en haut ; le devant regarde le nord (z 0). Dernier nombre d'une boîte : 1 s'allume."""
import json, math, sys
from pathlib import Path
if len(sys.argv) != 2: raise SystemExit(__doc__)
U = Path(sys.argv[1]); ID = json.loads((U / "univers.json").read_text())["id"]; N, M = "nexus:", "minecraft:"
CAT = json.loads((Path(__file__).resolve().parent.parent / "mod/src/main/resources/catalogue.json").read_text())
NUIT, BORD, GRIS, CLAIR, ORANGE, CUIVRE, CYAN, OR, VERT, ROUGE, BLEU, BLANC = "#1e212c", "#3a3f52", "#8f98b4", "#dfe4f0", "#e07a2c", "#d68e4e", "#40d0e2", "#f0c850", "#58e88c", "#d84a4a", "#3c7ad0", "#eef1f8"
def b(x, y, z, l, h, p, c, m=0): return [round(v, 2) for v in (x, y, z, x + l, y + h, z + p)] + [c] + ([m] if m else [])
def disque(cx, cy, r, z, p, c, n=7, m=0):
    """Un rond vu de face, en n tranches."""
    l = []
    for i in range(n): y = -r + 2 * r * i / n; h = 2 * r / n; k = math.sqrt(max(0, r * r - (y + h / 2) ** 2)); l.append(b(cx - k, cy + y, z, 2 * k, h, p, c, m))
    return l
def tube(cx, cz, y, h, r, c, n=3, m=0):
    """Un cylindre debout."""
    l = []
    for i in range(n): a, d = r * math.cos((i + .5) * math.pi / 2 / n), r * math.sin((i + .5) * math.pi / 2 / n); l.append(b(cx - a, y + i * .02, cz - d, 2 * a, h - i * .04, 2 * d, c, m))
    return l
def boitier(l, h, p, cotes, fond=2):
    """Corps en retrait, arêtes claires, une cale au ras sous chaque connecteur. Ceux de côté sont à 32 mm de haut, ou au milieu d'un bion plus bas."""
    o = [b(2, 2, fond, l - 4, h - 4, p - 2 - fond, NUIT)] + [b(x, 0, z, 4, h, 4, BORD) for x in (0, l - 4) for z in (0, p - 4)]
    for y in (0, h - 4): o += [b(4, y, z, l - 8, 4, 4, BORD) for z in (0, p - 4)] + [b(x, y, 4, 4, 4, p - 8, BORD) for x in (0, l - 4)]
    c = 32 if h >= 64 else h / 2; X, Y, Z = l / 2 - 8, c - 8, p / 2 - 8
    q = {"nord": ((X, Y, 0, 16, 16, 2), (l / 2, c, 0)), "sud": ((X, Y, p - 2, 16, 16, 2), (l / 2, c, p)), "ouest": ((0, Y, Z, 2, 16, 16), (0, c, p / 2)), "est": ((l - 2, Y, Z, 2, 16, 16), (l, c, p / 2)), "bas": ((X, 0, Z, 16, 2, 16), (l / 2, 0, p / 2)), "haut": ((X, h - 2, Z, 16, 2, 16), (l / 2, h, p / 2))}
    return o + [b(*q[k][0], BORD) for k in cotes], [{"vers": k, "ou": list(q[k][1]), "taille": 16} for k in cotes]
SIX, CINQ = ("nord", "sud", "est", "ouest", "haut", "bas"), ("sud", "est", "ouest", "haut", "bas")
def face(ep): return [{"vers": "sud", "ou": [64, 64, ep], "taille": 64}]
def bion(nom, effet, machine, boites, cn, mm=64, **k): return {"nom": nom, "etat": "idee", "mm": mm, "effet": effet, "connecteurs": cn, "machine": machine, "boites": boites, **k}

# --- garder -------------------------------------------------------------------------------------------------------------------------------
def accu(nom, effet, gaine, reserve, plus=OR):
    """Une cellule 18650 debout dans une cage de 32 × 80 × 32, sa gaine de couleur derrière deux fenêtres."""
    l, c = boitier(32, 80, 32, ("nord", "sud", "est", "ouest", "haut", "bas"), 6); l = [q for q in l if q[:6] != [2, 2, 6, 30, 78, 30]] + tube(16, 16, 7, 65, 9.2, gaine, 4) + tube(16, 16, 72, 3, 4, plus, 2) + [b(6, 40, .4, 20, 5, 1.2, VERT, 1)]
    return bion(nom, effet, {"reserve": reserve}, l, c, [32, 80, 32])
def pile18650(): return accu("Bion 18650", "70 g, une cellule de 3400 mAh : 12 Wh. Donne 36 W. Il gèle : moitié moins de force.", "#2f8f6a", {"joules": 44000, "sort": 36, "entre": 6})
def lifepo4(): return accu("Bion LiFePO4", "62 g, 3,6 Wh seulement, mais 99 W et deux fois plus vite plein. La chaleur ne le gêne pas.", "#d8a030", {"joules": 13000, "sort": 99, "entre": 13, "chimie": "fer"})
def supercondo():
    l, c = boitier(32, 64, 32, SIX, 6); l = [q for q in l if q[:6] != [2, 2, 6, 30, 62, 30]] + tube(16, 16, 6, 46, 11, BLEU, 4) + tube(16, 16, 52, 3, 9, GRIS, 3) + [b(15, 10, 4.6, 5, 38, .6, CLAIR), b(6, 46, .4, 20, 4, 1.2, CYAN, 1)]
    return bion("Bion supercondensateur", "45 g, 100 farads : 360 J. Il encaisse les pics de 200 W pour les autres, puis se remplit sur eux. Le froid ne lui fait rien.", {"reserve": {"joules": 360, "sort": 200, "entre": 200, "chimie": "condo"}}, l, c, [32, 64, 32])

# --- donner -------------------------------------------------------------------------------------------------------------------------------
def solaire():
    """Neuf cellules sous verre ; se clipse sur le dessus d'un cubion."""
    l = [b(0, 0, 2, 128, 128, 6, NUIT)] + [b(0, y, 0, 128, 4, 2, CLAIR) for y in (0, 124)] + [b(x, 4, 0, 4, 120, 2, CLAIR) for x in (0, 124)]
    for i in range(3):
        for j in range(3): x, y = 6 + 39 * i, 6 + 39 * j; l += [b(x, y, 1, 38, 38, 1, "#16264a"), b(x + 12, y, .8, 1.2, 38, .2, "#9aa6c4"), b(x + 25, y, .8, 1.2, 38, .2, "#9aa6c4")]
    return {"nom": "Face solaire", "etat": "idee", "face": True, "mm": [128, 128, 8], "effet": "160 g. 5 W en plein jour, clipsée sur le dessus d'un cubion.", "connecteurs": face(8), "machine": {"produit": 5, "soleil": True}, "boites": l}
def teg():
    """Un module Seebeck de 40 mm entre une plaque de cuivre (devant) et un radiateur (derrière)."""
    l, c = boitier(64, 64, 32, ("est", "ouest", "haut", "bas"), 10); l += [b(6, 6, 0, 52, 52, 4, CUIVRE), b(12, 12, 4, 40, 40, 2, BLANC), b(12, 12, 6, 40, 40, 4, "#30343f")] + [b(8 + 7 * i, 6, 30, 3, 52, 2, GRIS) for i in range(7)]
    return bion("Bion Seebeck", "150 g. 10 W, jour et nuit, sa plaque de cuivre contre de la lave ou un feu. Un ventilateur monté avec lui : un quart de plus.", {"chaud": {"watts": 10, "pour": 250, "cote": "nord"}}, l, c, [64, 64, 32])

# --- 5 V et 12 V -----------------------------------------------------------------------------------------------------------------------------
def pd():
    l, c = boitier(64, 64, 64, ("sud", "est", "ouest", "bas")); l += [b(20, 22, .6, 24, 12, 1.6, CLAIR), b(23, 25, .2, 18, 6, .6, "#0b0d14"), b(18, 44, .4, 8, 4, 1.6, CYAN, 1), b(38, 44, .4, 8, 4, 1.6, OR, 1), b(24, 64, 24, 16, 10, 16, CLAIR), b(28, 74, 28, 8, 4, 8, CUIVRE)]
    return bion("Bion USB-C PD", "95 g. Prend le câble, et négocie : 5 V pour tous, 12 V et 36 W pour les pièces qui le demandent.", {"secteur": True, "douze": 36}, l, c, [64, 78, 64])
def douze():
    l, c = boitier(64, 64, 64, CINQ); l += [b(12, 14, .8, 40, 36, 1.4, "#1d5a3c"), b(17, 20, .2, 13, 13, 1, "#30343f"), b(20, 23, 0, 7, 7, .4, CUIVRE), b(34, 20, .3, 8, 6, 1, NUIT), b(36, 32, .2, 11, 11, 1, BLEU), b(14, 40, .4, 14, 5, .8, OR, 1)]
    return bion("Bion 12 V", "70 g. Fabrique du 12 V avec le 5 V de sa machine : 18 W au plus. Ce qui veut du 5 V n'en reçoit jamais.", {"watts": 1, "douze": 18}, l, c)
def dock():
    """Le dock d'aujourd'hui, avec un anneau de plus : le 12 V n'arrive que là, et seulement si on le demande."""
    l = [b(0, 0, 4, 128, 128, 12, NUIT)] + [b(x, y, 1, 26, 26, 3, BORD) for x in (0, 102) for y in (0, 102)] + disque(64, 64, 44, 2, 2, BORD, 9) + disque(64, 64, 34, 1.4, .6, OR, 9) + disque(64, 64, 28, .9, .5, BORD, 9) + disque(64, 64, 20, .5, .4, CUIVRE, 7) + disque(64, 64, 14, .2, .3, BORD, 7) + disque(64, 64, 6, 0, .2, CUIVRE, 5) + [b(56, 4, .6, 16, 5, .8, OR, 1), b(48, 0, 2, 32, 3, 2, GRIS)]
    return {"nom": "Dock 5 + 12 V", "etat": "idee", "face": True, "mm": [128, 128, 16], "effet": "390 g. Le câble arrive dedans. 5 V pour tout ce qui est posé dessus, et 60 W de 12 V seulement pour ce qui le demande.", "connecteurs": [{"vers": "nord", "ou": [64, 64, 0], "taille": 64}], "machine": {"secteur": True, "douze": 60}, "boites": l}
def prise():
    l, c = boitier(64, 64, 64, CINQ); l += disque(32, 32, 22, .8, 1.2, CLAIR, 7) + disque(32, 32, 17, .5, .3, GRIS, 7) + [b(23, 30, .2, 5, 5, .3, "#0b0d14"), b(36, 30, .2, 5, 5, .3, "#0b0d14"), b(29.5, 23, .2, 5, 5, .3, "#0b0d14"), b(50, 50, .4, 6, 6, 1.6, VERT, 1)]
    return bion("Bion prise commandée", "110 g. Coupe et remet sa machine de loin : monte-le avec un bion infrarouge ou radio, ou clique.", {"interrupteur": True, "telecommande": True}, l, c)

# --- chaleur ----------------------------------------------------------------------------------------------------------------------------------
def peltier():
    l = [b(0, 0, 12, 128, 128, 4, GRIS), b(6, 6, 6, 116, 116, 6, NUIT)] + [b(x, y, 0, 26, 26, 12, BORD) for x in (0, 102) for y in (0, 102)] + [b(30, 30, 3, 68, 68, 3, BLANC), b(34, 34, .6, 60, 60, 2.4, "#bfe6f5")] + [b(42 + 14 * i, 42, 0, 2, 44, .6, "#7cc8e6") for i in range(4)] + [b(56, 8, 4, 7, 6, 2, ROUGE), b(65, 8, 4, 7, 6, 2, "#20242f"), b(52, 112, 4, 24, 5, 2, CYAN, 1)]
    return {"nom": "Face Peltier", "etat": "idee", "face": True, "mm": [128, 128, 16], "effet": "420 g, 30 W en 12 V. Gèle l'eau devant elle en dix secondes, fait fondre la glace derrière. Garde les accus au tiède.", "connecteurs": face(16), "machine": {"watts": 30, "volts": 12, "geste": "froid"}, "boites": l}
def ventilo():
    """Un ventilateur de 120 mm : sept pales dans leur cadre."""
    l = [b(0, y, 0, 128, 6, 16, NUIT) for y in (0, 122)] + [b(x, 6, 0, 6, 116, 16, NUIT) for x in (0, 122)] + [b(x, y, 0, 14, 14, 16, NUIT) for x in (6, 108) for y in (6, 108)] + disque(64, 64, 19, 3, 11, BORD, 7) + disque(64, 64, 12, 2.4, .6, ORANGE, 5) + [b(62, 6, 13, 4, 116, 3, NUIT), b(6, 62, 13, 116, 4, 3, NUIT)]
    for i in range(7):
        a = 2 * math.pi * i / 7
        for r in (24, 32, 40, 48): l.append(b(64 + r * math.cos(a + r * .008) - 6, 64 + r * math.sin(a + r * .008) - 6, 5 + (r - 24) / 12, 12, 12, 3, GRIS))
    return {"nom": "Face ventilateur", "etat": "idee", "face": True, "mm": [128, 128, 16], "effet": "150 g, 2 W. Pousse les objets à cinq blocs devant, les aspire à trois derrière. Aide un moteur Stirling ou un bion Seebeck.", "connecteurs": face(16), "machine": {"watts": 2, "geste": "souffle"}, "boites": l}
def emetteur():
    l, c = boitier(64, 64, 64, CINQ, 10); l += [b(4, 4, 6, 56, 56, 4, GRIS)] + [b(10, 10 + 9 * i, 2, 44, 6, 4, "#e8d8c8" if i % 2 else "#ff7a3a", 0 if i % 2 else 1) for i in range(5)] + [b(8 + 12 * i, 6, 0, 2, 52, 1.4, BORD) for i in range(5)]
    return bion("Bion chauffant", "130 g, 18 W en 12 V. Fait fondre neige et glace, réchauffe les gens et les accus, cuit doucement ce qu'on pose devant.", {"watts": 18, "volts": 12, "geste": "chaud"}, l, c)
def bouclier():
    """Dix feuilles d'aluminium froissées dans un cadre."""
    l = [b(0, 0, 6, 128, 128, 6, NUIT)] + [b(0, y, 0, 128, 5, 6, BORD) for y in (0, 123)] + [b(x, 5, 0, 5, 118, 6, BORD) for x in (0, 123)]
    for i in range(6):
        for j in range(6): k = (i * 7 + j * 5) % 4; l.append(b(5 + 19.6 * i, 5 + 19.6 * j, 1 + k * .9, 19.6, 19.6, 5 - k * .9, ("#e8c060", "#d9ad48", "#f2d07a", "#c99a38")[k]))
    return {"nom": "Face bouclier thermique", "etat": "idee", "face": True, "mm": [128, 128, 12], "effet": "95 g, sans courant. Garde les accus de sa machine à 20 °C, du Nether à la banquise. Son bloc ne craint plus les explosions.", "connecteurs": face(12), "machine": {"abri": True}, "boites": l}
def aimant():
    l = [b(0, 0, 8, 128, 128, 8, NUIT)] + [b(x, y, 2, 26, 26, 6, BORD) for x in (0, 102) for y in (0, 102)] + disque(64, 64, 40, 3, 5, GRIS, 9)
    for i in range(8): a = 2 * math.pi * i / 8 + .39; l += [b(64 + 29 * math.cos(a) - 6, 64 + 29 * math.sin(a) - 6, .6, 12, 12, 2.4, CLAIR), b(64 + 29 * math.cos(a) - 3, 64 + 29 * math.sin(a) - 3, 0, 6, 6, .6, ROUGE if i % 2 else BLEU)]
    return {"nom": "Face aimant", "etat": "idee", "face": True, "mm": [128, 128, 16], "effet": "480 g, sans courant. Attire tout ce qui est en fer à trois blocs, laisse le reste. Range sur le tapis ou dans le coffre d'à côté.", "connecteurs": face(16), "machine": {"geste": "aimant"}, "boites": l}

# --- gestes -------------------------------------------------------------------------------------------------------------------------------------
def servo():
    l, c = boitier(64, 64, 64, CINQ, 14); l += [b(18, 12, 6, 28, 40, 8, "#2f5fc0"), b(10, 28, 9, 44, 8, 3, "#2f5fc0")] + disque(32, 40, 8, 3, 3, BLANC, 5) + [b(29, 16, 1, 6, 30, 2, BLANC), b(30.5, 18, .6, 3, 3, .4, GRIS), b(50, 52, 12, 6, 6, 2, VERT, 1)]
    return bion("Bion servo", "95 g, 2 W. Un bras : ouvre et ferme la porte, la trappe, le levier ou le bouton devant lui. En marche il ouvre, arrêté il ferme.", {"watts": 2, "geste": "servo"}, l, c)
def moteur():
    l, c = boitier(64, 64, 64, CINQ, 12); l += disque(32, 32, 21, 7, 5, GRIS, 7) + disque(32, 32, 9, 4, 3, CUIVRE, 5) + [b(30, 30, 0, 4, 4, 4, CLAIR), b(24, 30.5, 1.5, 16, 3, 1.5, CLAIR), b(50, 52, 10, 6, 6, 2, VERT, 1)]
    return bion("Bion moteur", "160 g, 12 W en 12 V. À chaque ordre, tourne d'un quart le bloc devant son arbre : piston, entonnoir, rail, escalier, bûche…", {"watts": 12, "volts": 12, "geste": "moteur"}, l, c)
def roue():
    """Une roue lourde sur un moteur plat, vue à travers sa cage."""
    l, c = boitier(64, 64, 64, SIX, 12); l = [q for q in l if q[:6] != [2, 2, 12, 62, 62, 62]] + [b(4, 4, 4, 56, 6, 56, NUIT)] + tube(32, 32, 10, 10, 12, CUIVRE, 3) + tube(32, 32, 22, 16, 27, GRIS, 5) + tube(32, 32, 38, 4, 20, BORD, 4) + tube(32, 32, 42, 4, 6, ORANGE, 2)
    return bion("Bion roue de réaction", "210 g, 15 W. Dans un cubion libre : à chaque ordre, il pivote d'un quart sur lui-même avec tout ce qu'il porte.", {"watts": 15, "geste": "roue"}, l, c)
def pompe():
    """Un corps rond, sa buse devant, son tuyau d'aspiration dessous."""
    l, c = boitier(64, 64, 64, CINQ, 14); l += disque(32, 32, 22, 9, 6, GRIS, 5) + disque(32, 32, 16, 6, 3.4, "#3a7bff", 5) + disque(32, 32, 6, 0, 6.2, CUIVRE, 4)
    return bion("Bion pompe", "300 g, 6 W. Contre une source d'eau, elle arrose la terre labourée devant elle : six blocs de long, sept de large.", {"watts": 6, "geste": "eau"}, l, c, reel="pompe à eau à courant continu, 5 V")
def vibreur():
    l, c = boitier(32, 32, 32, CINQ, 4); l += disque(16, 16, 9, 1, 3, GRIS, 5) + disque(16, 16, 5, .4, .6, CUIVRE, 5)
    return bion("Bion vibreur", "18 g, 1 W. Secoue ce qu'il touche : les fruits mûrs tombent. Un capteur sculk ou un bion micro le sent sans fil.", {"watts": 1, "geste": "vibreur"}, l, c, 32)
def air():
    """Seize émetteurs à ultrasons de 10 mm."""
    l, c = boitier(64, 64, 64, CINQ, 6)
    for i in range(4):
        for j in range(4): x, y = 7 + 13 * i, 7 + 13 * j; l += [b(x, y, 1, 11, 11, 5, GRIS), b(x + 3, y + 3, .4, 5, 5, .6, "#0b0d14")]
    return bion("Bion haptique", "85 g, 10 W en 12 V. Un bouton dans l'air : passe la main devant, tu le sens, et sa machine reçoit un signal.", {"watts": 10, "volts": 12, "geste": "air"}, l, c)
def structure():
    """Un bion vide : une cage ajourée et ses six connecteurs."""
    l, c = boitier(64, 64, 64, SIX); l = [q for q in l if q[:6] != [2, 2, 2, 62, 62, 62]] + [b(28, 4, 28, 8, 56, 8, BORD), b(4, 28, 28, 56, 8, 8, BORD), b(28, 28, 4, 8, 8, 56, BORD)]
    d = bion("Bion de structure", "30 g. Rien dedans : il tient et relie ce qui le touche, par ses six côtés.", None, l, c); d.pop("machine"); return d
def i(*l): return [(N if k in CAT["composants"] else M) + k for k in l]
PIECES = {
  "pile-18650": (pile18650, i("batterie", "coque", "copper_ingot"), 1), "pile-lifepo4": (lifepo4, i("batterie", "coque", "iron_ingot"), 1), "supercondo": (supercondo, i("condo", "condo", "condo", "coque", "amethyst_shard"), 1),
  "face-solaire": (solaire, i("coque", "glass", "lapis_lazuli", "quartz", "copper_ingot"), 1), "teg": (teg, i("coque", "copper_ingot", "copper_ingot", "quartz", "quartz", "redstone"), 1),
  "usb-pd": (pd, i("xiao_c3", "coque", "pogo", "copper_ingot", "copper_ingot"), 1), "bion-12v": (douze, i("condo", "coque", "diode", "transistor", "copper_ingot"), 1), "dock-12v": (dock, i("pico", "coque", "coque", "aimant", "pogo", "copper_ingot", "gold_ingot"), 1), "prise": (prise, i("transistor", "coque", "pogo", "lever"), 1),
  "face-peltier": (peltier, i("coque", "aimant", "copper_ingot", "quartz", "quartz", "packed_ice"), 1), "face-ventilo": (ventilo, i("coque", "aimant", "copper_ingot", "feather"), 1), "chauffant": (emetteur, i("coque", "brick", "brick", "copper_ingot", "redstone"), 1), "face-bouclier": (bouclier, i("coque", "aimant", "gold_ingot", "iron_ingot", "white_wool", "white_wool"), 1), "face-aimant": (aimant, i("coque", "aimant", "aimant", "aimant", "iron_ingot"), 1),
  "servo": (servo, i("coque", "aimant", "redstone", "copper_ingot", "stick"), 1), "moteur": (moteur, i("coque", "nema17", "pogo"), 1), "roue-reaction": (roue, i("coque", "nema17", "gyro", "iron_block"), 1), "vibreur": (vibreur, i("coque", "aimant", "copper_ingot"), 2), "haptique": (air, i("xiao_c3", "coque", "buzzer", "buzzer", "buzzer", "buzzer"), 1), "structure": (structure, i("coque"), 2), "pompe": (pompe, i("coque", "xiao_c3", "copper_ingot", "copper_ingot", "bucket"), 1)}
for nom, (f, r, n) in PIECES.items():
    d = f(); t = d["mm"] if isinstance(d["mm"], list) else [d["mm"]] * 3
    for x in d["boites"]: assert all(0 <= x[i] < x[i + 3] <= t[i] for i in range(3)), (nom, x, t)
    assert len(d["boites"]) <= 256 and len(d["effet"]) <= 160, (nom, len(d["boites"]), len(d["effet"])); (U / f"pieces/{nom}.json").write_text(json.dumps({"etiquettes": [], **d}, ensure_ascii=False) + "\n")
    q = U / f"data/{ID}/recipe/{nom}.json"; q.parent.mkdir(parents=True, exist_ok=True); q.write_text(json.dumps({"type": M + "crafting_shapeless", "category": "misc", "ingredients": [{"item": k} for k in r], "result": {"id": N + "piece", "count": n, "components": {N + "piece": f"{ID}:{nom}"}}}, indent=1) + "\n"); print(f"✓ {nom} : {len(d['boites'])} boîtes, {len(d['effet'])} signes")
# le moteur Stirling d'avant : sa tête chaude, en bas, vit aussi de la lave ou d'un feu
f = U / "pieces/moteur-stirling.json"
if f.exists(): d = json.loads(f.read_text()); d["effet"] = "25 kg. 500 W sur un foyer allumé. Sans foyer, 200 W posé au-dessus de la lave, moins sur un feu."; d["machine"]["chaud"] = {"watts": 200, "pour": 1000, "cote": "bas"}; f.write_text(json.dumps(d, ensure_ascii=False) + "\n")
u = json.loads((U / "univers.json").read_text()); u["requis"] += [c for c in ("chaleur@1", "tension@1", "geste@1", "eau@1") if c not in u["requis"]]; (U / "univers.json").write_text(json.dumps(u, ensure_ascii=False, indent=1) + "\n")

# les ensembles : rang 50 et plus, sans toucher à ceux d'ensembles.py. Places en cases de 16 mm ; 8 : vers le nord, 12 : vers le sud, 7 : à plat, vers l'est… (Rot)
def p(id, x, y, z, rot=8, r=None): return {"id": id if id == "cubion" else f"{ID}:{id}", "c": [x, y, z], "rot": rot, **({"r": r} if r else {})}
def accus(x, y, z): return p("batterie", x, y, z, 8, "{J:408000}")
E = {
 "veilleuse-de-lave": {"nom": "Veilleuse de lave", "effet": "Sa plaque de cuivre contre de la lave : elle éclaire jour et nuit, sans rien brûler.", "mots": "lampe, lumière, lave, chaleur, seebeck, électricité, gratuit, nether",
  "blocs": [{"o": [0, 0, 0], "pieces": [p("teg", 30, 0, 1), p("lampe", 34, 0, 0), p("pile-lifepo4", 28, 0, 1)]}]},
 "machine-a-glace": {"nom": "Machine à glace", "effet": "De l'eau devant sa face bleue : dix secondes plus tard, de la glace.", "mots": "glace, froid, geler, peltier, congélateur, frigo, eau",
  "blocs": [{"o": [0, 0, 0], "pieces": [p("cubion", 24, 0, 0), p("face-peltier", 24, 0, 0), accus(32, 0, 2), p("usb-pd", 38, 0, 2)]}]},
 "porte-sans-poignee": {"nom": "Porte sans poignée", "effet": "Colle son bras à une porte en bois. Passe devant l'autre bout : elle s'ouvre. Repasse : elle se ferme.", "mots": "porte, automatique, ouvrir, fermer, servo, capteur, main, haptique, trappe",
  "blocs": [{"o": [0, 0, 0], "pieces": [p("servo", 30, 0, 0), accus(29, 0, 4), p("usb-pd", 25, 0, 4), p("haptique", 30, 0, 8, 12)]}]},
 "aimant-a-fer": {"nom": "Aimant à fer", "effet": "Il attire le fer qui traîne à trois blocs et laisse le reste. Un coffre au bout du tapis le range.", "mots": "aimant, fer, trier, ramasser, tapis roulant, coffre, ferme à golems, magnétique",
  "blocs": [{"o": [0, 0, 0], "pieces": [*(q for i in range(8) for q in (p("cubion", 24, 0, 8 * i), p("face-tapis", 24, 7, 8 * i, 4))), p("face-aimant", 24, 0, 0), accus(32, 0, 2)]}]},
}
(U / "ensembles").mkdir(exist_ok=True)
for n, (k, e) in enumerate(E.items()): (U / f"ensembles/{k}.json").write_text(json.dumps({"rang": 50 + n, **e}, ensure_ascii=False, separators=(",", ":")).replace('{"o":', '\n {"o":') + "\n"); print(f"✓ ensemble {k}")
