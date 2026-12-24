#!/usr/bin/env python3
"""Scanner 3D et laser de découpe : deux têtes qui regardent devant elles (Scan.java), et leurs ensembles.
  pieces-scan.py DOSSIER_UNIVERS
Aucun plan derrière : « idée ». Le scanner vient de l'outil scan3d (une vidéo d'un objet, une forme), le laser du ploxion laser-cubion (les faces d'un cubion en SVG)."""
import sys
from boites import *
if len(sys.argv) != 2: raise SystemExit(__doc__)
V = Univers(sys.argv[1]); p = V.p
def scanner():
    """Deux yeux et une ligne laser entre eux."""
    l, c = boitier(64, 64, 32, ["sud"], 6); l += disque(15, 38, 8, 2, 4, GRIS, 7) + disque(49, 38, 8, 2, 4, GRIS, 7) + disque(15, 38, 5, .8, 1.2, "#223a7a", 5) + disque(49, 38, 5, .8, 1.2, "#223a7a", 5) + [b(27, 28, 3, 10, 20, 3, NOIR), b(31, 30, 2, 2, 16, 1, ROUGE, 1), b(20, 12, 5, 24, 4, 1, ORANGE)]
    return bion("Scanner 3D", "120 g, 8 W. Clique : il passe une ligne de lumière sur l'objet ou la maison d'en face. Une imprimante à moins de 8 blocs t'en propose la copie.", {"watts": 8, "geste": "scan"}, l, c, [64, 64, 32])
def laser():
    """Un module à diode : radiateur à ailettes, ventilateur, buse."""
    l = [b(4, 4, 40, 40, 40, 22, NUIT)] + [b(4 + 5.3 * k, 6, 14, 2.4, 36, 26, GRIS) for k in range(8)] + [b(6, 8, 16, 36, 32, 22, BORD)] + disque(24, 24, 9, 6, 10, ORANGE, 7) + disque(24, 24, 5, 0, 6, CLAIR, 5) + [b(20, 42, 44, 8, 2, 8, "#4aa3ff", 1), b(16, 16, 62, 16, 16, 2, BORD)]
    return bion("Laser de découpe", "310 g, 40 W. Pose des planches devant : il y découpe le dessin d'une face branchée avec lui, sinon le côté d'un cubion. Ce qui ne tient à rien tombe.", {"watts": 40, "geste": "laser"}, l, [{"vers": "sud", "ou": [24, 24, 64], "taille": 16}], [48, 48, 64])
V.pieces({"scanner-3d": (scanner(), i("coque", "amethyst_shard", "glass", "glass", "redstone", "xiao_s3"), 1), "laser-decoupe": (laser(), i("coque", "amethyst_shard", "redstone_torch", "copper_ingot", "copper_ingot", "iron_ingot", "glass"), 1)})
V.ensembles({
 "poste-scan": {"nom": "Scanner sur cubion", "effet": "Mets quelque chose devant, clique sur le scanner. Puis ouvre une imprimante juste à côté : la copie y est.", "mots": "scan, scanner, copier, 3d, miniature, maquette, objet", "blocs": [{"o": [0, 0, 0], "pieces": [p("cubion", 28, 0, 28), p("pile-18650", 31, 1, 31, 8, "{J:44000}"), p("scanner-3d", 30, 2, 26, 8, "{arret:1b}")]}]},
 "poste-laser": {"nom": "Poste de découpe laser", "effet": "Un coffre de planches devant, clique sur le laser : il en sort des plaques à ton dessin. Peins la face pour le changer.", "mots": "laser, découpe, bois, plaque, façade, dessin, svg", "blocs": [{"o": [0, 0, 0], "pieces": [p("cubion", 28, 0, 28), p("pile-lifepo4", 30, 0, 30, 8, "{J:28000}"), p("laser-decoupe", 30, 2, 24, 8, "{arret:1b}"), p("face-dessin", 28, 8, 28, 4)]}]},
}, 84)
V.requis("scan@1")
