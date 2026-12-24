#!/usr/bin/env python3
"""Baby-foot : une moitié de table (deux font un jeu, BabyFoot.java), et l'ensemble.
  pieces-baby.py DOSSIER_UNIVERS
Terrain de 1200 x 680 mm, huit barres : les cotes courantes d'une table de café. Les barres, les joueurs, la balle et les boules de score bougent : client/Baby.java les dessine."""
import sys
from boites import *
if len(sys.argv) != 2: raise SystemExit(__doc__)
V = Univers(sys.argv[1]); p = V.p; BOIS, SOMBRE, PRE, LIGNE = "#9a6236", "#6f4424", "#2f8a4a", "#dfeee0"
def moitie():
    L = 752; l = [b(20, 0, 24, 72, 620, 72, SOMBRE), b(L - 92, 0, 24, 72, 620, 72, SOMBRE), b(92, 180, 48, L - 184, 40, 24, SOMBRE)]
    l += [b(0, 620, 0, L, 118, 704, BOIS), b(8, 612, 8, L - 16, 8, 688, SOMBRE), b(36, 738, 104, 680, 16, 600, PRE), b(271, 738, 24, 210, 16, 80, NOIR)]
    l += [b(x, 738, 0, 36, 146, 704, BOIS) for x in (0, 716)] + [b(x, 884, 0, 36, 12, 704, SOMBRE) for x in (0, 716)]
    l += [b(36, 738, 80, 235, 146, 24, BOIS), b(481, 738, 80, 235, 146, 24, BOIS), b(271, 836, 80, 210, 48, 24, BOIS), b(36, 738, 0, 680, 146, 24, BOIS), b(36, 884, 0, 680, 12, 104, SOMBRE)]
    l += [b(371, 754, 104, 10, 1, 600, LIGNE), b(36, 754, 698, 680, 1, 6, LIGNE), b(186, 754, 314, 185, 1, 6, LIGNE), b(381, 754, 314, 185, 1, 6, LIGNE), b(186, 754, 104, 6, 1, 210, LIGNE), b(560, 754, 104, 6, 1, 210, LIGNE)]
    l += [b(x, 832, 163 + 150 * j, 2, 32, 32, GRIS) for x in (36, 714) for j in range(4)]
    return bion("Moitié de baby-foot", "24 kg. Deux face à face : un baby-foot. Clique pour jouer, seul ou à deux. Un but envoie un signal à son bout. Du milieu, il ne compte pas.", {"jeu": "baby-foot"}, l, [{"vers": "nord", "ou": [384, 704, 0], "taille": 16}, {"vers": "sud", "ou": [376, 680, 704], "taille": 16}], [L, 896, 704])
V.pieces({"baby-foot": (moitie(), i("oak_planks", "oak_planks", "oak_planks", "green_carpet", "iron_ingot", "iron_ingot", "iron_ingot", "iron_ingot", "white_wool"), 1)})
V.ensembles({"baby-foot": {"nom": "Baby-foot", "effet": "Clique : la souris fait coulisser, un clic tire. Premier à dix. Un compteur à chaque bout garde les buts.", "mots": "baby, foot, jeu, table, balle, score, ralenti", "blocs": [
    {"o": [0, 0, 0], "pieces": [p("baby-foot", 8, 0, 20), p("cubion", 28, 40, 12), p("bion-compteur", 30, 43, 10)]},
    {"o": [0, 0, 1], "pieces": [p("baby-foot", 8, 0, 0, 12), p("cubion", 27, 40, 44), p("bion-compteur", 29, 43, 52, 12)]}]}}, 86)
V.requis("baby@1")
