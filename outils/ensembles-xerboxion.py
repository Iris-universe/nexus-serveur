#!/usr/bin/env python3
"""Les cubions et les structures du xerboxion, faits des pièces du mod : ensembles qu'on achète, pose et démonte.
  ensembles-xerboxion.py DOSSIER_UNIVERS        (après les outils/pieces-*.py et outils/ensembles.py)
Sources : cubions-types, structures et projets-phares du xerboxion ; docs/IDEES.md dit ce qui est fait, regroupé ou écarté. Rang 60 et plus.
Places en cases de 16 mm ; 8 regarde le nord, 12 le sud, 16 l'ouest, 20 l'est, 4 le haut."""
import json, sys
from pathlib import Path
if len(sys.argv) != 2: raise SystemExit(__doc__)
U = Path(sys.argv[1]); ID = json.loads((U / "univers.json").read_text())["id"]; NORD, SUD, OUEST, EST, HAUT = 8, 12, 16, 20, 4
MOD = {"cubion", "face_batterie", "bion_gyro", "bion_lumiere", "bion_micro", "bion_ir", "bion_nfc", "bion_radio", "bion_interface", "face_hologramme", "face_rgb", "nid"}
def p(id, x, y, z, rot=NORD, r=None): return {"id": id if id in MOD else f"{ID}:{id}", "c": [x, y, z], "rot": rot, **({"r": r} if r else {})}
def bloc(x, y, z, *l): return {"o": [x, y, z], "pieces": list(l)}
def accus(x, y, z): return p("batterie", x, y, z, NORD, "{J:408000}")
# où va une face sur le cubion posé là
PLACE = {NORD: (0, 0, 0), SUD: (0, 0, 7), OUEST: (0, 0, 0), EST: (7, 0, 0), HAUT: (0, 7, 0)}
def face(id, x, y, z, rot=NORD, r=None): a = PLACE[rot]; return p(id, x + a[0], y + a[1], z + a[2], rot, r)
XER = "{sc:12b,cl:4247778}"
def teinte(c): return "{cl:%d}" % int(c, 16)
ARC = "{sc:1b}"
E = {
 "grand-ecran": {"nom": "Grand écran du xerboxion", "effet": "Ses glyphes, un par un. Clic, puis « Page web » : la vraie page, si une grande antenne arrive jusque-là.", "mots": "écran, mur, géant, xerboxion, glyphe, koin, kion, xer, page, internet, web, télé",
  "blocs": [bloc(0, 0, 0, *(q for y in range(4) for x in range(7) for q in (p("cubion", 4 + 8 * x, 8 * y, 28), p("face-ecran", 4 + 8 * x, 8 * y, 28, NORD, XER))))]},
 "cubion-raspi": {"nom": "Cubion raspi", "effet": "Un cerveau, un agent, un écran. Écris-lui une règle : il la suit.", "mots": "raspberry, pi, cerveau, ordinateur, agent, règle, cubion, écran, xerboxion",
  "blocs": [bloc(0, 0, 0, p("cubion", 28, 0, 28), face("face-ecran", 28, 0, 28, NORD, XER), p("bion-agent", 28, 1, 30), p("cerveau-pi", 28, 8, 30), accus(29, 0, 36))]},
 "cubion-maximal": {"nom": "Cubion maximal", "effet": "Tout ce qu'un cubion sait porter : il voit à gauche et à droite, sent les secousses, parle et s'allume.", "mots": "cubion, complet, capteur, distance, gyroscope, écran, voix, batterie, robot, xerboxion",
  "blocs": [bloc(0, 0, 0, p("cubion", 28, 0, 28), face("face-ecran", 28, 0, 28, NORD, "{sc:8b}"), face("face_batterie", 28, 0, 28, SUD), p("bion-distance", 24, 2, 30, OUEST), p("bion-distance", 36, 2, 30, EST), accus(29, 1, 30), p("bion_gyro", 31, 5, 31), p("bion-buzzer", 29, 8, 31, HAUT), p("bion_lumiere", 33, 8, 31))]},
 "cubion-led": {"nom": "Cubion LED", "effet": "Quatre faces, quatre couleurs. Le curseur du dessus les dose ; clic sur une face : sa couleur.", "mots": "lampe, lumière, led, ledion, couleur, ambiance, cubion, curseur, variateur",
  "blocs": [bloc(0, 0, 0, p("cubion", 28, 0, 28), face("face-couleur", 28, 0, 28, NORD, teinte("ff3b5c")), face("face-couleur", 28, 0, 28, EST, teinte("ffb020")), face("face-couleur", 28, 0, 28, SUD, teinte("20d090")), face("face-couleur", 28, 0, 28, OUEST, teinte("3a7bff")), p("bion-curseur", 29, 8, 31, HAUT))]},
 "cubion-fractale": {"nom": "Cubion de cubions", "effet": "Huit cubions en font un deux fois plus grand, et les couleurs le traversent. Pose-en huit : ça recommence.", "mots": "fractale, cubion, échelle, emboîter, lumière, arc-en-ciel, cube, géant",
  "blocs": [bloc(0, 0, 0, *(q for x in (0, 1) for y in (0, 1) for z in (0, 1) for a in ((24 + 8 * x, 8 * y, 24 + 8 * z),) for q in (p("cubion", *a), face("face-couleur", *a, SUD if z else NORD, ARC), face("face-couleur", *a, EST if x else OUEST, ARC), *([face("face-couleur", *a, HAUT, ARC)] if y else []))))]},
 # les nids de Tic : seulement les lieux, il vient s'il en a envie
 "nid-a-jouer": {"nom": "Nid où jouer", "effet": "Quand Tic est là : balle, caresse, cookie. Une antenne ou un Cubion porte à 30 blocs lui ouvre le chemin.", "mots": "tic, nid, jeu, jouer, balle, cookie, caresse, bouton, écran, bluetooth",
  "blocs": [bloc(0, 0, 0, p("cubion", 28, 0, 28), face("nid-jeu", 28, 0, 28), accus(29, 1, 30), p("bluetooth", 30, 8, 30))]},
 "cubion-porte": {"nom": "Cubion porte", "effet": "Un passage pour Tic : ondes, bobine, infrarouge, son. Pose-en deux : il va de l'un à l'autre. Clic sur le nid : par où.", "mots": "tic, nid, porte, passage, relais, bluetooth, infrarouge, son, bobine, nfc, radio, cubion",
  "blocs": [bloc(0, 0, 0, p("nid", 20, 0, 28), p("cubion", 28, 0, 28), accus(29, 1, 30), p("haut-parleur", 29, 1, 26), p("bion_micro", 32, 1, 25), p("bobine-induction", 36, 2, 30, EST), p("bion_ir", 28, 8, 28), p("bluetooth", 32, 8, 28), p("bion_nfc", 28, 8, 32), p("bion_radio", 32, 8, 32))]},
 "nid-quatre-dimensions": {"nom": "Nid à quatre dimensions", "effet": "Tic y a une direction de plus. Une antenne ou un Cubion porte à 30 blocs lui ouvre le chemin.", "mots": "tic, nid, 4d, quatre, dimension, tesseract, hypercube, hologramme",
  "blocs": [bloc(0, 0, 0, p("cubion", 28, 0, 28), face("nid-4d", 28, 0, 28), accus(29, 1, 30), p("bluetooth", 30, 8, 30))]},
}
# la rétroaction : ce qu'elle mesure la commande
E["ferme-qui-boit"] = {"nom": "Ferme qui boit seule", "effet": "Contre une source, tournée vers le champ. La terre sèche : elle arrose. Assez d'eau : elle s'arrête.", "mots": "ferme, xerfarm, arroser, pompe, eau, champ, blé, potager, plante, sonde, automatique, rétroaction",
  "blocs": [bloc(0, 0, 0, p("cubion", 28, 0, 28), p("pompe", 30, 2, 24), p("bion-sonde", 30, 8, 30), accus(29, 1, 30))]}
D = U / "ensembles"; D.mkdir(exist_ok=True)
for n, (k, e) in enumerate(E.items()):
    assert len(e["effet"]) <= 160, k; (D / f"{k}.json").write_text(json.dumps({"rang": 60 + n, **e}, ensure_ascii=False, separators=(",", ":")).replace('{"o":', '\n {"o":') + "\n"); print(f"✓ ensemble {k} : {sum(len(b['pieces']) for b in e['blocs'])} pièces")
