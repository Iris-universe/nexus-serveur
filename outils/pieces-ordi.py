#!/usr/bin/env python3
"""Les pièces d'un ordinateur, à leur vraie taille : boîtier de tour, carte mère, processeurs, ventirad, mémoire, disques, alimentation, carte graphique, carte Wi-Fi, ventilateur, écran, clavier, souris.
  pieces-ordi.py DOSSIER_UNIVERS        (après pieces-cables.py : écran, clavier et souris se branchent avec le câble USB-C)
Le jeu lit `ordi` (Ordi.java) : le rôle de chaque pièce, et ce qu'elle vaut. Repère d'une tour : le devant au nord (z 0), la carte mère à plat contre le côté ouest, le panneau qu'on retire à l'est."""
import sys
from pathlib import Path
if len(sys.argv) != 2: raise SystemExit(__doc__)
sys.path.insert(0, str(Path(__file__).resolve().parent)); from formes import *
U = Path(sys.argv[1]); requis(U, "ordi@1")
TOLE, FOND, NOIR, VERTPCB, DOR = "#2b2f3a", "#171a22", "#0b0d12", "#16463a", "#e2b450"
def a(type, x, y, z, vers, cran=None): return {"type": type, "ou": [x, y, z], "vers": vers, **({"cran": cran} if cran else {})}
def piece(nom, mm, effet, ordi, boites, etat="essai", **k): return {"nom": nom, "etat": etat, "mm": mm, "effet": effet, "etiquettes": ["ordinateur"], "ordi": ordi, "boites": boites, **k}
def usb(x, y, z, vers="sud"):
    """Une prise USB-C et son contour, au ras d'une face sud ou nord."""
    d = 1.2; return b(x - 5.5, y - 2.6, z - d if vers == "sud" else z, 11, 5.2, d, CLAIR)

# --- la tour : 208 × 416 × 400 mm. Le panneau est à l'est ; l'alimentation en bas derrière, les disques en bas devant
L, H, P = 208, 416, 400; CM = (6, 140, 146)   # le coin de la carte mère : 244 × 244 mm, à plat contre le fond, bord arrière à l'arrière
def boitier():
    o = [b(0, 0, 0, L, 3, P, TOLE), b(0, H - 3, 0, L, 3, P, TOLE), b(0, 3, 3, 3, H - 6, P - 6, TOLE)]                     # dessous, dessus, le côté fixe
    o += [b(0, 3, 0, L, H - 6, 3, FOND), b(8, 8, 0, 3, H - 16, 0.6, ORANGE)]                                               # la façade
    o += [b(3, 106, 6, L - 10, 2, P - 12, TOLE)]                                                                            # le plancher qui cache l'alimentation
    # l'arrière : ouvert en face des prises de la carte mère, de l'alimentation et des cartes
    z = P - 3; o += [b(3, 3, z, 20, 101, 3, TOLE), b(180, 3, z, L - 183, 101, 3, TOLE), b(3, 104, z, L - 6, 32, 3, TOLE), b(3, H - 24, z, L - 6, 21, 3, TOLE), b(52, 136, z, L - 55, 16, 3, TOLE), b(196, 152, z, 9, H - 176, 3, TOLE), b(52, 380, z, 144, 12, 3, TOLE)]
    o += [b(140, 152, z, 56, 90, 3, TOLE)]
    # les fentes d'aération et le bouton marche de la façade, son voyant autour
    o += [b(40 + 22 * i, 40, -0 + .2, 10, 250, 0.7, NOIR) for i in range(6)]
    o += [b(92, 352, 0, 24, 24, 1.4, GRIS), b(96, 356, 0, 16, 16, 1.8, FOND), b(102, 360, 0, 4, 8, 2.2, CYAN, 1), b(60, 361, 0, 6, 6, 1.4, VERT, 1)]
    o += [b(x, 0, y, 24, 2, 24, NOIR) for x in (10, L - 34) for y in (16, P - 40)]
    o += [b(x - 2, 3, z, 2, 70, 12, BORD) for x in (17, 60, 103) for z in (30, 112)]                       # la cage à disques
    acc = [a("ordi-carte", CM[0], CM[1] + 122, CM[2] + 122, "est", "haut"), a("ordi-panneau", L - 4, H / 2, P / 2, "est", "haut"), a("ordi-alim", 100, 3, P - 72, "haut", "sud"), a("ordi-ventilo", L / 2, 290, 3, "sud", "haut")]
    acc += [a("ordi-baie", x, 54, 78, "est", "nord") for x in (17, 60, 103)]
    return piece("Boîtier de tour", [L, H, P], "Ouvre le panneau, monte les pièces. Un clic sur la façade l'allume ou l'éteint ; accroupi, tu l'emportes entier.", {"role": "boitier"}, o, creux=True, parois=["nord", "ouest", "haut", "bas"], accroches=acc)
def panneau():
    h, p = H - 8, P - 8; o = [b(0, 0, 0, 3, h, p, TOLE), b(3, 6, 6, .8, h - 12, p - 12, FOND)] + [b(3, 60 + 14 * i, 60, 1, 6, 150, NOIR) for i in range(12)] + [b(3, h / 2 - 30, p - 26, 1, 60, 12, BORD)]
    return piece("Panneau de tour", [4, h, p], "Le côté de la tour : enlève-le pour voir dedans.", {"role": "panneau"}, o, prises=[a("ordi-panneau", 0, h / 2, p / 2, "ouest", "haut")])

# --- la carte mère, debout contre l'ouest : 10 mm d'épaisseur en x, ses prises vers le sud (l'arrière)
def carte():
    e = 2; o = [b(0, 0, 0, e, 244, 244, VERTPCB)] + [b(e, y, z, .4, 5, 5, DOR) for y in (4, 122, 235) for z in (4, 150)]
    o += [b(e, 146, 146, 5, 52, 52, CLAIR), b(e, 152, 152, 6, 40, 40, NOIR)]                                               # le socle du processeur
    for z in (103, 117): o += [b(e, 108, z - 3, 5, 134, 6, NOIR), b(e, 103, z - 3, 8, 5, 6, GRIS), b(e, 239, z - 3, 8, 5, 6, GRIS)]                # deux fentes de mémoire
    o += [b(e, 78, 79, 8, 8, 122, BLEU), b(e, 30, 176, 8, 8, 40, NOIR), b(e, 10, 176, 8, 6, 40, GRIS)]                                                 # la fente graphique, la petite, une de plus
    o += [b(e, 100, 226, 8, 90, 18, GRIS), b(e, 204, 226, 8, 30, 18, BORD)] + [b(e + 1.2, 112 + 22 * i - 5.5, 243, 5.4, 11, 1, CLAIR) for i in range(4)] + [b(e + 2.2, 112 + 22 * i - 4.2, 243.4, 3.2, 8.4, .6, NOIR) for i in range(4)]
    o += [b(e, 200, 140, 6, 12, 60, GRIS), b(e, 140, 204, 6, 60, 14, GRIS), b(e, 30, 30, 5, 34, 34, GRIS), b(e, 70, 20, 8, 50, 9, NOIR), b(e, 8, 60, 7, 6, 24, "#d84a4a"), b(e, 10, 12, 6, 14, 14, "#c9ccd6"), b(e, 230, 20, 1.6, 4, 4, VERT, 1), b(e, 222, 20, 1.6, 4, 4, ORANGE, 1)]
    o += [b(e, 206 + 4 * (i % 2), 150 + 12 * i, 7, 4, 7, "#20242e") for i in range(4)]
    acc = [a("ordi-cpu", 8, 172, 172, "est", "haut")] + [a("ordi-ram", 4, 175, z, "est", "haut") for z in (103, 117)] + [a("ordi-gpu", 4, 82, 143, "est", "sud"), a("ordi-wifi", 4, 34, 196, "est", "sud")] + [a("usb-c", 5, 112 + 22 * i, 244, "sud") for i in range(4)]
    return piece("Carte mère", [10, 244, 244], "Tout s'y branche : processeur, deux barrettes, carte graphique, Wi-Fi. Quatre USB-C derrière ; à elle seule, un écran en 640 × 400.", {"role": "carte-mere", "watts": 15}, o, prises=[a("ordi-carte", 0, 122, 122, "ouest", "haut")], accroches=acc)
def cpu(mhz, teinte):
    def f():
        o = [b(0, 0, 0, 1.4, 40, 40, "#1d5c3c"), b(1.4, 4, 4, 2.6, 32, 32, teinte), b(4, 8, 8, .5, 24, 24, "#f0f2f7"), b(1.4, 0, 0, .3, 4, 4, DOR)]
        return piece(f"Processeur {mhz} MHz", [5, 40, 40], "Un vrai jeu d'instructions, RISC-V 64 bits. Dans le socle de la carte mère, un ventirad par-dessus." if mhz > 25 else "RISC-V 64 bits, deux fois moins vite que le 50 MHz. Dans le socle de la carte mère, un ventirad par-dessus.", {"role": "cpu", "mhz": mhz, "watts": mhz}, o, prises=[a("ordi-cpu", 0, 20, 20, "ouest", "haut")], accroches=[a("ordi-ventirad", 5, 20, 20, "est", "haut")])
    return f
def ventirad():
    o = [b(0, 26, 26, 6, 40, 40, CUIVRE)] + [b(8 + 4.4 * i, 2, 2, 1.6, 88, 88, "#c4c9d6") for i in range(8)] + [b(6, 30, 30, 40, 6, 6, CUIVRE), b(6, 56, 56, 40, 6, 6, CUIVRE)]
    o += [b(46, 0, 0, 20, 92, 6, NOIR), b(46, 0, 86, 20, 92, 6, NOIR), b(46, 0, 6, 20, 6, 80, NOIR), b(46, 86, 6, 20, 6, 80, NOIR), b(48, 34, 34, 16, 24, 24, FOND)] + [b(54, 42, 10, 3, 8, 24, GRIS), b(54, 42, 58, 3, 8, 24, GRIS), b(54, 10, 42, 3, 24, 8, GRIS), b(54, 58, 42, 3, 24, 8, GRIS)]
    return piece("Ventirad", [66, 92, 92], "Il refroidit le processeur. Sans lui, l'ordinateur chauffe en quinze secondes et va quatre fois moins vite.", {"role": "ventirad", "watts": 2}, o, prises=[a("ordi-ventirad", 0, 46, 46, "ouest", "haut")])
def ram(mo, teinte):
    def f():
        n = {16: 4, 32: 8, 64: 8}[mo]; o = [b(0, 0, 1.2, 31, 133, 1.4, "#1a5a48"), b(0, 6, 1, 3, 121, 1.8, DOR)]
        o += [b(9, 8 + (120 / n) * i, 0, 14, 120 / n - 4, 1.3, "#14161d") for i in range(n)]
        if mo == 64: o += [b(9, 8 + 15 * i, 2.5, 14, 11, 1.3, "#14161d") for i in range(8)]
        o += [b(27, 40, .6, 3, 52, 2.6, teinte)]
        return piece(f"Mémoire {mo} Mo", [31, 133, 4], f"{mo} Mo de plus pour le système, qui les compte vraiment. Deux emplacements par carte mère.", {"role": "ram", "mo": mo, "watts": 2}, o, prises=[a("ordi-ram", 0, 66.5, 2, "ouest", "haut")])
    return f
def ssd():
    o = [b(0, 0, 0, 7, 70, 100, "#3a4050"), b(7 - .4, 8, 12, .8 - .4, 54, 60, "#e8ecf6"), b(6.8, 44, 14, .2, 8, 56, BLEU), b(1.4, 12, 99, 4, 40, 1, NOIR), b(6.8, 14, 14, .2, 14, 24, NOIR)]
    return piece("Disque SSD 64 Mo", [7, 70, 100], "Le système et tes fichiers sont dessus : mets-le dans un autre ordinateur, tout le suit.", {"role": "disque", "mo": 64, "watts": 3}, o, prises=[a("ordi-baie", 0, 35, 50, "ouest", "nord"), a("ordi-baie-mince", 0, 35, 50, "ouest", "nord")])
def dur():
    o = [b(0, 0, 0, 24, 100, 146, "#8a90a0"), b(24, 4, 4, 1.4, 92, 138, "#b9bfcd"), b(25.4, 22, 40, .6, 56, 56, "#d5d9e4"), b(25.4, 10, 108, .6, 30, 24, "#e8ecf6"), b(4, 20, 145.4, 10, 50, .6, NOIR), b(25.4, 84, 12, .6, 4, 4, ORANGE, 1)]
    return piece("Disque dur 128 Mo", [26, 100, 146], "Deux fois plus de place que le SSD, mais plus lent. Il porte aussi un système.", {"role": "disque", "mo": 128, "watts": 8, "lent": True}, o, prises=[a("ordi-baie", 0, 50, 73, "ouest", "nord")])
def alim():
    o = [b(0, 0, 0, 150, 86, 137, "#262a35"), b(6, 84, 6, 138, 2, 125, "#30343f")] + [b(8 + 9 * i, 12, 137, 4, 62, 2, NOIR) for i in range(9)] + [b(100, 14, 137, 30, 24, 2.4, NOIR), b(108, 20, 139, 14, 12, 1, CUIVRE), b(104, 48, 137, 16, 12, 2.4, ROUGE), b(130, 50, 137, 5, 5, 2, VERT, 1), b(20, 20, -0, 60, 30, 1.4, BORD)]
    return piece("Alimentation 300 W", [150, 86, 140], "Branche un câble électrique derrière : elle nourrit tout l'ordinateur. Rien ne démarre sans elle.", {"role": "alim", "watts": 5}, o, machine={"secteur": True}, prises=[a("ordi-alim", 75, 0, 70, "bas", "sud")], accroches=[a("secteur", 115, 26, 140, "sud")])
def gpu():
    # debout dans la fente : la fente à l'ouest, ses prises au sud ; épaisse vers le bas
    o = [b(0, 38, 0, 112, 2, 222, "#14382c"), b(0, 38.2, 62, 4, 1.6, 118, DOR), b(14, 6, 2, 96, 32, 214, "#20232d"), b(112 - 3, 4, 2, 3, 34, 214, "#3a3f4c")]
    for z in (12, 122): o += [b(24, 4, z, 80, 2, 84, NOIR), b(54, 2, z + 32, 20, 3, 20, GRIS), b(60, 2.6, z + 4, 8, 1.6, 28, "#4a5062"), b(60, 2.6, z + 52, 8, 1.6, 28, "#4a5062"), b(26, 2.6, z + 38, 28, 1.6, 8, "#4a5062"), b(74, 2.6, z + 38, 28, 1.6, 8, "#4a5062")]
    o += [b(6, 0, 222, 104, 40, 1.6, "#9aa1b2"), usb(40, 30, 224.6), usb(80, 30, 224.6), b(35.8, 28.6, 224, 8.4, 2.8, 1, NOIR), b(75.8, 28.6, 224, 8.4, 2.8, 1, NOIR), b(110, 16, 60, 1.6, 6, 90, CYAN, 1)]
    return piece("Carte graphique", [112, 40, 225], "Une image plus grande, 1024 × 640, et un deuxième écran : branche-les sur ses deux prises.", {"role": "gpu", "watts": 45}, o, prises=[a("ordi-gpu", 0, 39, 124, "ouest", "sud")], accroches=[a("usb-c", 40, 30, 225, "sud"), a("usb-c", 80, 30, 225, "sud")])
def wifi():
    o = [b(0, 8, 0, 56, 1.6, 60, "#14382c"), b(0, 8, 2, 3, 1.6, 36, DOR), b(16, 9.6, 12, 28, 3, 28, "#c4c9d6"), b(2, 0, 60, 54, 18, 1.4, "#9aa1b2"), b(14, 6, 61.4, 6, 6, 6, DOR), b(38, 6, 61.4, 6, 6, 6, DOR), b(16, 8, 66, 3, 3, 2, NOIR), b(48, 9.6, 50, 3, 1.4, 3, BLEU, 1)]
    return piece("Carte Wi-Fi", [56, 18, 68], "Le réseau de cet ordinateur : il voit les autres ordinateurs du monde qui en ont une. Jamais l'internet d'ici.", {"role": "wifi", "watts": 3}, o, prises=[a("ordi-wifi", 0, 9, 20, "ouest", "sud")])
def ventilo():
    o = [b(0, 0, 0, 120, 8, 25, NOIR), b(0, 112, 0, 120, 8, 25, NOIR), b(0, 8, 0, 8, 104, 25, NOIR), b(112, 8, 0, 8, 104, 25, NOIR), b(44, 44, 4, 32, 32, 17, FOND)] + [b(54, 76, 8, 14, 34, 5, GRIS), b(52, 10, 8, 14, 34, 5, GRIS), b(10, 54, 8, 34, 14, 5, GRIS), b(76, 52, 8, 34, 14, 5, GRIS)] + [b(56, 56, 21, 8, 8, 1, CYAN, 1)]
    return piece("Ventilateur 120", [120, 120, 25], "Derrière la façade : de l'air frais. Sans lui, un ordinateur qui tourne longtemps perd un quart de sa vitesse.", {"role": "ventilo", "watts": 2}, o, prises=[a("ordi-ventilo", 60, 60, 0, "nord", "haut")])

# --- ce qu'on branche
def ecran():
    l, h = 544, 432; bas = 96; o = [b(0, bas, 60, l, h - bas, 16, NOIR), b(60, bas + 40, 76, l - 120, h - bas - 90, 18, FOND), b(4, bas + 4, 59.4, l - 8, h - bas - 8, .8, "#05060a"), b(l - 30, bas + 6, 59, 6, 3, 1, CYAN, 1)]
    o += [b(l / 2 - 24, 12, 92, 48, bas + 90, 12, GRIS), b(l / 2 - 110, 0, 30, 220, 14, 139, TOLE), b(l / 2 - 104, 14, 36, 208, 1, 128, FOND)] + [b(l / 2 + dx - 6, 4, 169, 12, 6, 1, CLAIR) for dx in (-60, 0, 60)]
    z = [12, bas + 13, l - 12, bas + 13 + 325, 59]
    return piece("Écran 24 pouces", [l, h, 170], "Un câble USB-C jusqu'à la tour. Un clic dessus : tu es devant. Deux prises de plus au pied, pour le clavier et la souris.", {"role": "ecran", "watts": 0, "zone": z}, o, accroches=[a("usb-c", l / 2 + dx, 7, 170, "sud") for dx in (-60, 0, 60)])
def clavier():
    l, p = 440, 136; o = [b(0, 0, 0, l, 14, p, TOLE), b(4, 14, 4, l - 8, 1, p - 8, FOND), b(l - 40, 15, p - 10, 20, .6, 3, VERT, 1)]
    # devant (nord) : la barre d'espace, vers celui qui tape
    rang = [(10, 13), (28.5, 12), (47, 13), (65.5, 14), (84, 14)]
    for j, (z, n) in enumerate(rang):
        pas = 280 / n; o += [b(8 + pas * i, 15, z, pas - 2.4, 6 + j * .6, 15.6, CLAIR if (i + j) % 7 else GRIS) for i in range(n) if not (j == 0 and 3 <= i <= 8)]
    pas = 280 / 13; o += [b(8 + pas * 3, 15, 10, pas * 6 - 2.4, 6, 15.6, CLAIR)] + [b(8 + 23.3 * i, 15, 108, 20.6, 9, 13, GRIS) for i in range(12)]
    o += [b(300 + 19 * i, 15, z, 16.6, 6, 15.6, GRIS) for i, z in ((0, 10), (1, 10), (2, 10), (1, 28.5))] + [b(366 + 18 * i, 15, 10 + 18.5 * j, 15.6, 6 + j * .6, 15.6, CLAIR) for i in range(4) for j in range(5)]
    o += [b(l / 2 - 8, 2, p - 1, 16, 9, 1, CLAIR)]
    o = [[round(l - x[3], 1), *x[1:3], round(l - x[0], 1), *x[4:]] for x in o]   # devant lui, on regarde le sud : la gauche est à l'est
    return piece("Clavier", [l, 26, p], "Un câble USB-C, vers la tour ou l'écran. Un clic dessus et tu écris pour de vrai, dans la langue de ton clavier.", {"role": "clavier"}, o, accroches=[a("usb-c", l / 2, 6.5, p, "sud")])
def souris():
    o = [b(4, 0, 0, 56, 14, 112, TOLE), b(0, 2, 12, 64, 10, 88, TOLE), b(6, 14, 8, 52, 8, 96, FOND), b(10, 22, 24, 44, 8, 72, FOND), b(31, 22, 10, 2, 3, 44, NOIR), b(28, 24, 22, 8, 10, 18, ORANGE), b(16, 30, 40, 32, 4, 44, FOND), b(26, 34, 70, 12, .6, 4, CYAN, 1), b(26, 4, 111.4, 12, 6, .6, CLAIR)]
    return piece("Souris", [64, 36, 112], "Un câble USB-C, vers la tour, l'écran ou le clavier.", {"role": "souris"}, o, accroches=[a("usb-c", 32, 7, 112, "sud")])

# --- le portable : fermé 320 × 32 × 224 mm, ouvert 240 mm de haut. Tout se change par le dessous, retourné
LP, PP = 320, 224; PRISES = [a("ordi-sodimm", 60, 14, 42, "bas", "nord"), a("ordi-sodimm", 60, 14, 86, "bas", "nord"), a("ordi-baie-mince", 262, 14, 76, "bas", "nord"), a("ordi-accu", 160, 14, 182, "bas", "nord"), a("secteur", LP, 8, 186, "est"), a("usb-c", 0, 8, 60, "ouest"), a("usb-c", 0, 8, 90, "ouest")]
def base(teinte):
    """Le bas : un cadre ouvert dessous, ses emplacements, et le plateau du clavier."""
    o = [b(0, 14, 0, LP, 6, PP, teinte), b(0, 0, 0, 5, 14, PP, teinte), b(LP - 5, 0, 0, 5, 14, PP, teinte), b(5, 0, 0, LP - 10, 14, 5, teinte), b(5, 0, PP - 5, LP - 10, 14, 5, teinte)]
    o += [b(5, 0, 148, LP - 10, 13, 3, BORD), b(134, 0, 5, 3, 13, 143, BORD), b(205, 0, 5, 3, 13, 143, BORD), b(5, 13, 5, 129, 1, 143, VERTPCB), b(137, 9, 30, 68, 5, 70, CUIVRE), b(150, 5, 44, 42, 4, 42, NOIR)]
    o += [b(24, 10, z - 17, 72, 3.4, 2, CLAIR) for z in (42, 86)] + [b(LP - .8, 4, 181, .8, 9, 10, ORANGE)] + [b(0, 4.8, z - 5.5, .8, 6, 11, CLAIR) for z in (60, 90)]
    return o
COQUE = [[0, 14, 0, LP, 20, PP], [0, 0, 0, 5, 14, PP], [LP - 5, 0, 0, LP, 14, PP], [0, 0, 0, LP, 14, 5], [0, 0, PP - 5, LP, 14, PP]]
def portable(ouvert):
    def f():
        o = base("#3a4050")
        if ouvert:
            pas = 280 / 14; o += [b(16, 20, 84, 288, .4, 104, FOND), b(108, 20, 14, 104, .6, 60, FOND), b(110, 20.4, 16, 100, .4, 56, TOLE)]
            for j in range(5): o += [b(20 + pas * i, 20.4, 88 + 19.6 * j, pas - 2, 2.6, 17, GRIS if (i + j) % 7 == 0 else CLAIR) for i in range(14) if not (j == 0 and 4 <= i <= 9)]
            o += [b(20 + pas * 4, 20.4, 88, pas * 6 - 2, 2.6, 17, CLAIR), b(282, 20.4, 196, 12, 1.4, 8, CYAN, 1), b(20, 20, 208, 280, 5, 8, NOIR)]
            o += [b(0, 20, 214, LP, 212, 10, "#3a4050"), b(6, 24, 213, LP - 12, 202, 1, NOIR), b(156, 227, 212.6, 8, 2.4, 1, FOND)]
            return piece("Portable ouvert", [LP, 240, PP], "Un clic sur l'écran : tu écris. Pousse le dos de l'écran : il se ferme et s'endort.", {"role": "portable", "mhz": 25, "watts": 18, "zone": [16, 34, LP - 16, 214, 212], "autre": "@portable"}, o, creux=True, coque=COQUE + [[0, 20, 212, LP, 232, PP]], accroches=PRISES, machine={"secteur": True})
        o += [b(0, 20, 0, LP, 1, PP, NOIR), b(0, 21, 0, LP, 11, PP, "#3a4050"), b(146, 31.5, 100, 28, .5, 28, ORANGE)]
        return piece("Ordinateur portable", [LP, 32, PP], "Un clic l'ouvre. R en main le retourne : batterie, mémoire et disque se changent par le dessous. Fermé, il dort ; accroupi, tu l'emportes.", {"role": "portable", "mhz": 25, "watts": 18, "autre": "@portable-ouvert"}, o, creux=True, coque=[[0, 14, 0, LP, 32, PP], *COQUE[1:]], accroches=PRISES, machine={"secteur": True})
    def g(): d = f(); d["ordi"]["autre"] = ID_ + ":" + d["ordi"]["autre"][1:]; return d
    return g
def sodimm(mo, teinte):
    def f():
        n = mo // 8; o = [b(0, 1.4, 0, 68, 1.2, 30, "#1a5a48"), b(3, 1.2, 0, 62, 1.6, 2.4, DOR)] + [b(5 + 60 / n * i, 0, 7, 60 / n - 3, 1.4, 17, "#14161d") for i in range(n)] + [b(20, .8, 26, 28, .6, 3, teinte), b(0, 2.6, 0, 68, 1.4, 1, DOR)]
        return piece(f"Mémoire portable {mo} Mo", [68, 4, 30], "Une barrette courte, à plat sous un portable. Il en prend deux, et Linux les voit.", {"role": "ram", "mo": mo, "watts": 1}, o, prises=[a("ordi-sodimm", 34, 4, 15, "haut", "nord")])
    return f
def accu():
    o = [b(0, 0, 0, 200, 12, 56, "#20232d")] + [b(4 + 32.4 * i, 0, 4, 30, .6, 48, "#30343f") for i in range(6)] + [b(70, 0, 20, 60, .8, 16, ORANGE), b(90, 11, 0, 20, 1, 3, DOR), b(180, 0, 50, 3, .7, 3, VERT, 1)]
    return piece("Batterie de portable", [200, 12, 56], "50 Wh : près de trois heures. Elle se recharge dans le portable, un câble électrique sur son côté.", {"role": "accu"}, o, machine={"reserve": {"joules": 180000, "sort": 90, "entre": 45}}, prises=[a("ordi-accu", 100, 12, 28, "haut", "nord")])
import json as _j; ID_ = _j.loads((U / "univers.json").read_text())["id"]
FER, CU, OR_, RED, QZ = M + "iron_ingot", M + "copper_ingot", M + "gold_nugget", M + "redstone", M + "quartz"
P_ = {"tour-boitier": (boitier, [FER] * 6 + [M + "stone_button"], 180), "tour-panneau": (panneau, [FER] * 2, 30), "carte-mere": (carte, [CU, CU, OR_, OR_, RED, RED, QZ, N + "pogo", "@plaque-cuivre"], 320),
  "processeur-25": (cpu(25, "#9aa1b2"), [QZ, QZ, OR_, RED, N + "xiao_c3"], 160), "processeur-50": (cpu(50, "#d5d9e4"), [QZ, QZ, QZ, QZ, OR_, OR_, RED, N + "xiao_c3", M + "diamond"], 420), "ventirad": (ventirad, [CU, CU, FER, FER, RED], 60),
  "memoire-16": (ram(16, "#58e88c"), [QZ, QZ, OR_, N + "pogo"], 70), "memoire-32": (ram(32, "#40d0e2"), [QZ] * 4 + [OR_, N + "pogo"], 130), "memoire-64": (ram(64, "#e07a2c"), [QZ] * 6 + [OR_, OR_, N + "pogo"], 240),
  "portable": (portable(False), [FER, FER, FER, M + "glass_pane", QZ, QZ, OR_, N + "xiao_c3", "@plaque-cuivre"], 620), "portable-ouvert": (portable(True), None, 0), "memoire-portable-32": (sodimm(32, "#40d0e2"), [QZ] * 4 + [OR_, OR_, N + "pogo"], 140), "memoire-portable-64": (sodimm(64, "#e07a2c"), [QZ] * 7 + [OR_, N + "pogo"], 260), "batterie-portable": (accu, [CU, CU, FER, RED, RED, "@batterie"], 160),
  "ssd-64": (ssd, [QZ, QZ, QZ, FER, OR_, RED], 180), "disque-dur-128": (dur, [FER, FER, FER, RED, M + "compass"], 220), "alimentation": (alim, [FER, FER, CU, CU, CU, RED], 120), "carte-graphique": (gpu, [QZ, QZ, QZ, CU, CU, OR_, OR_, RED, M + "emerald"], 520),
  "carte-wifi": (wifi, [CU, QZ, OR_, N + "xiao_c3"], 90), "ventilateur-120": (ventilo, [FER, RED, M + "feather"], 40), "ecran-24": (ecran, [M + "glass_pane"] * 3 + [QZ, QZ, FER, FER, RED], 300), "clavier-ordi": (clavier, [M + "stone_button"] * 4 + [FER, RED, N + "pogo"], 70), "souris-ordi": (souris, [M + "stone_button"] * 2 + [RED, N + "pogo"], 40)}
def vendue(f, prix): return lambda: {**f(), **({"prix": prix} if prix else {})}
ecrire(U, {k: (vendue(f, prix), r) for k, (f, r, prix) in P_.items()})
