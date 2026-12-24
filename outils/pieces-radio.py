#!/usr/bin/env python3
"""Les bions qui font voyager des données : radios (Bluetooth, Wi-Fi, LoRa, 5G, UWB, xion), GPS, face sans fil, mémoire, clé USB, prise et dock de clés. Écrits dans un univers avec leurs recettes.
  pieces-radio.py DOSSIER_UNIVERS
Portées et débits : ordres de grandeur utiles des vraies puces (docs/ARCHITECTURE.md, « Les données »). Dessins à l'échelle, sans plan derrière : « idée » ; la face sans fil a son programme, simulé : « essai »."""
import sys
from pathlib import Path
if len(sys.argv) != 2: raise SystemExit(__doc__)
sys.path.insert(0, str(Path(__file__).resolve().parent)); from formes import *
U = Path(sys.argv[1]); onde = lambda c: CAT["composants"][c]["liaison"]["ondes"][0]
def radio(nom, effet, comp, watts, h, dessin, cotes=("nord", "sud", "est", "ouest", "bas"), plus=None):
    def f():
        l, c = coque(64, 64, 64, cotes); li = {"ondes": [onde(k) for k in comp]} if comp else {}; li.update(plus or {})
        return {"nom": nom, "mm": [64, h, 64], "effet": effet, "connecteurs": c, "machine": {"watts": watts}, "liaison": li, "boites": l + dessin}
    return f
def tige(x, z, y, h, r=3, c=NUIT): return rond(x, z, y, 5, r + 1.6, OR, 2) + rond(x, z, y + 5, h - 5, r, c, 2)
def onglet(c, y=52): return [b(8, y, .6, 20, 4, 1.4, c), b(50, y, .4, 5, 4, 1.6, VERT, 1)]
PUCE = lambda x, z, l, p, c=GRIS: [b(x, 62, z, l, 3, p, PCB), b(x + 2, 65, z + 2, l - 4, 2.6, p - 4, c)]
def gps():
    l, c = coque(64, 64, 64, ("nord", "sud", "est", "ouest", "bas")); l += [b(14, 62, 14, 36, 4, 36, PCB), b(16, 66, 16, 32, 6, 32, "#d6c09a"), b(24, 72, 24, 16, .8, 16, CLAIR)] + onglet(CLAIR)
    return {"nom": "Bion GPS", "mm": [64, 80, 64], "effet": "Sa place à 2 m près, s'il voit le ciel. Monté avec une radio, il la donne aux autres.", "connecteurs": c, "machine": {"watts": 1}, "liaison": {"gps": True}, "boites": l}
def face():
    l = [b(0, 0, 2, 64, 64, 12, NUIT)] + [b(x, 0, 0, 4, 64, 16, BORD) for x in (0, 60)] + [b(4, y, 0, 56, 4, 16, BORD) for y in (0, 60)] + [b(24, 24, z, 16, 16, 2, BORD) for z in (0, 14)]
    l += [b(8, 52, .8, 10, 3, 1.2, CYAN, 1), b(46, 52, .8, 10, 3, 1.2, CYAN, 1), b(8, 52, 14, 10, 3, 1.2, CYAN, 1), b(46, 52, 14, 10, 3, 1.2, CYAN, 1), b(8, 9, .8, 12, 3, 1.2, OR), b(44, 9, .8, 12, 3, 1.2, OR)]
    return {"nom": "Face sans fil", "etat": "essai", "mm": [64, 64, 16], "effet": "Colle-la une fois à une autre : elles restent reliées. Ce qui est sur l'une croit toucher l'autre.", "connecteurs": [clip("nord", 32, 32, 0), clip("sud", 32, 32, 16)],
        "machine": {"watts": 1}, "liaison": {"paire": {"genre": "espnow", "portee": 100, "mur": 5, "bits": 214000, "ms": 50}}, "boites": l}
def memoire():
    l, c = coque(64, 64, 64, ("nord", "sud", "est", "ouest", "bas")); l += [b(18, 60, 12, 28, 3, 40, "#2454aa"), b(22, 63, 16, 20, 1, 26, NUIT), b(24, 64, 19, 16, .8, 9, CLAIR)] + [b(23 + 4 * i, 64, 36, 2.4, .6, 5, OR) for i in range(5)] + onglet(BLEU)
    return {"nom": "Bion mémoire", "mm": [64, 80, 64], "effet": "Garde 16 livres, cartes ou plans. Tends-lui un document ; il l'envoie aux mémoires qu'il atteint.", "connecteurs": c, "liaison": {"stock": 32_000_000_000}, "boites": l}
def cle():
    l = [b(0, 0, 4, 20, 10, 44, ORANGE), b(1, 1, 3, 18, 8, 46, "#b9622a"), b(4, 2.5, 0, 12, 5, 4, CLAIR), b(5, 10, 14, 10, .8, 18, CLAIR), b(8, 10, 40, 4, .8, 3, CYAN, 1)]
    return {"nom": "Clé USB", "mm": [20, 12, 50], "effet": "9 g, 64 Go. Se branche à une prise USB-A ou au dock, et part dans la poche avec ses fichiers.", "prises": [{"type": "usb-a", "ou": [10, 5, 0], "vers": "nord"}], "liaison": {"stock": 64_000_000_000}, "boites": l}
def port(x, y, z, haut):
    """Une embase USB-A : un cadre de métal et sa langue blanche."""
    return [b(x - 8, y - 1.6, z - 4, 16, 1.6, 8, CLAIR), b(x - 6, y - .9, z - 2.4, 12, .9, 1.8, "#f4f6fb"), b(x - 6, y - .8, z - .4, 12, .8, 2.4, NUIT)] if haut else [b(x - 8, y - 4, z, 16, 8, 1.6, CLAIR), b(x - 6, y + .4, z - .1, 12, 1.8, .8, "#f4f6fb"), b(x - 6, y - 2.4, z - .1, 12, 2.4, .7, NUIT)]
def prise():
    l, c = coque(64, 64, 64, ("sud", "est", "ouest", "haut", "bas")); l += [[max(0, v) if i < 3 else v for i, v in enumerate(q)] for q in port(32, 32, .1, False)]
    return {"nom": "Prise USB-A", "mm": 64, "effet": "Une clé USB s'y branche. Elle rejoint alors tout ce qui est monté avec.", "connecteurs": c, "accroches": [{"type": "usb-a", "ou": [32, 32, 0], "vers": "nord"}], "boites": l}
def dock():
    l, c = coque(128, 48, 64, ("nord", "sud", "est", "ouest", "bas")); X = (18, 49, 79, 110)
    for x in X: l += [b(x - 13, 46, 10, 26, 2, 44, "#2a2e3c")] + port(x, 48, 32, True) + [b(x - 3, 46.2, 13, 6, 1.8, 3, VERT, 1)]
    return {"nom": "Dock de clés USB", "mm": [128, 48, 64], "effet": "Quatre clés debout, toujours au même endroit. Avec une radio, leurs fichiers se prennent de loin.", "connecteurs": c, "ossature": False, "accroches": [{"type": "usb-a", "ou": [x, 48, 32], "vers": "haut"} for x in X], "boites": l}
PIECES = {
  "bluetooth": (radio("Bion Bluetooth", "30 m, un mur en mange 5. 1,3 Mbit/s et presque pas de courant. Un signal ou un fichier, sur son canal.", ["nrf52840"], 1, 80, PUCE(18, 14, 28, 34) + [b(24, 67.6, 40, 16, .8, 5, OR)] + onglet(BLEU)), [N + "nrf52840", N + "coque", N + "pogo"]),
  "wifi": (radio("Bion Wi-Fi", "60 m, un mur en mange 5. 20 Mbit/s tout près, dix fois moins au bord.", ["xiao_c6"], 1, 112, PUCE(18, 10, 28, 30) + tige(14, 52, 62, 50, 3) + tige(50, 52, 62, 50, 3) + onglet(OR)), [N + "xiao_c6", N + "coque", N + "pogo", M + "copper_ingot"]),
  "lora": (radio("Bion LoRa", "2 km, les murs ne lui font presque rien. Mais 5 kbit/s au mieux : un signal passe, une carte prend du temps.", ["sx1262"], 1, 192, PUCE(18, 10, 28, 30, CLAIR) + tige(32, 50, 62, 130, 4) + onglet(ORANGE)), [N + "sx1262", N + "xiao_c3", N + "coque", N + "pogo", M + "copper_ingot"]),
  "modem-5g": (radio("Bion 5G", "Partout où une antenne du jeu couvre, même par une porte ouverte. 100 Mbit/s. 3 W.", ["modem_5g"], 3, 96, [b(10, 62, 8, 44, 3, 48, PCB), b(13, 65, 12, 38, 3, 38, GRIS)] + [b(x, 62, 54, 8, 34, 4, NUIT) for x in (6, 22, 34, 50)] + onglet(CYAN)), [N + "modem_5g", N + "xiao_s3", N + "coque", N + "pogo"]),
  "uwb": (radio("Bion UWB", "Mesure la distance à 10 cm près. Une balise UWB dans ta poche, à moins de 3 m : il allume ce qui le touche.", ["dwm3000"], 1, 80, PUCE(12, 18, 40, 24, CLAIR) + [b(14, 67.6, 20, 10, .8, 18, OR)] + onglet("#e664f0")), [N + "dwm3000", N + "xiao_c3", N + "coque", N + "pogo"]),
  "xion": (radio("Bion xion", "Bluetooth, Wi-Fi, LoRa et 5G dans un seul bion : il prend la plus rapide qui arrive jusque là-bas.", ["nrf52840", "xiao_c6", "sx1262", "modem_5g"], 4, 192, [b(8, 62, 8, 48, 6, 48, "#2c2350"), b(14, 68, 14, 36, 1.4, 24, "#9a8cff", 1)] + tige(12, 50, 62, 50) + tige(52, 50, 62, 50) + tige(32, 50, 62, 130, 4) + onglet("#9a8cff")), [N + k for k in ("nrf52840", "xiao_c6", "sx1262", "modem_5g", "xiao_s3", "coque", "coque", "pogo")]),
  "gps": (gps, [N + "gps_m10", N + "xiao_c3", N + "coque", N + "pogo"]),
  "face-sans-fil": (face, [N + "xiao_s3", N + "coque", N + "connecteur", N + "connecteur"]),
  "memoire": (memoire, [N + "microsd", N + "xiao_c3", N + "coque", N + "pogo"]),
  "cle-usb": (cle, [N + "microsd", N + "coque", M + "iron_nugget"]),
  "prise-usb-a": (prise, [M + "iron_ingot", M + "copper_ingot", N + "coque", N + "pogo"]),
  "dock-cles": (dock, [M + "iron_ingot"] * 2 + [M + "copper_ingot"] * 2 + [N + "pico", N + "coque", N + "coque", N + "pogo"]),
}
ecrire(U, PIECES); requis(U, "liaison@1")
