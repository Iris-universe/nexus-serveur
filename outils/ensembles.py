#!/usr/bin/env python3
"""Les ensembles de base, écrits dans un univers (ensembles/ID.json) : des pièces déjà à leur place, qu'on achète, tient et pose d'un coup.
  ensembles.py DOSSIER_UNIVERS        (après les outils/pieces-*.py : toutes les pièces citées doivent exister)
Places en cases de 16 mm dans leur bloc (64 par bloc), ou au mm. Le devant regarde le nord (z 0). « r » : le réglage de la pièce, écrit comme dans une commande du jeu.
Pour en faire un nouveau, le plus simple est de le monter en jeu, de cliquer dessus avec la clé, puis « Exporter » : le fichier a cette forme-ci."""
import json, sys
from pathlib import Path
if len(sys.argv) != 2: raise SystemExit(__doc__)
U = Path(sys.argv[1]); F = U / "univers.json"; O = json.loads(F.read_text()); ID = O["id"]; NORD, SUD, OUEST, EST = 8, 12, 16, 20
def p(id, x, y, z, rot=NORD, r=None, mm=False): return {"id": id if id in MOD else f"{ID}:{id}", "mm" if mm else "c": [x, y, z], "rot": rot, **({"r": r} if r else {})}
MOD = {"cubion", "face_batterie", "face_tuyau_a", "face_tuyau_b", "bion_interface", "bion_radio"}
def bloc(x, y, z, *l): return {"o": [x, y, z], "pieces": list(l)}
def tuyau(x, y, z): return {"o": [x, y, z], "genre": "tuyau"}
def cadre(x, y, z): return {"o": [x, y, z], "genre": "anneau"}
def batterie(x, y, z, rot=NORD): return p("batterie", x, y, z, rot, "{J:408000}")
FACE = "{J:26640}"; FACES = [p("face_tuyau_a", 0, 0, 0), p("face_tuyau_b", 0, 0, 7, SUD)]
def pont(n):
    """Un tuyau sur deux pieds, long de n blocs."""
    return [tuyau(0, 0, 0), *(tuyau(x, 1, 0) for x in range(n)), tuyau(n - 1, 0, 0)]
def tapis(x, y, z, cote=4):
    """Un cubion et le tapis de son dessus. cote : 4 vers le sud, 5 l'ouest, 6 le nord, 7 l'est."""
    return [p("cubion", x, y, z), p("face-tapis", x, y + 7, z, cote)]
def machine(x, z, tete):
    """Un châssis de 384 mm garni : plateau, portique, et ce qui travaille dessous. Les pièces montées se placent au mm, sur leurs accroches."""
    a, b = 16 * x, 16 * z; return [p("chassis-384", x, 0, z), p("plateau-256", a + 64, 16, b + 64, mm=True), p("portique-352", a + 16, 336, b + 16, mm=True), p(tete, a + 160, 304, b + 160, mm=True)]
E = {
 "poste-a-souder": {"nom": "Poste à souder", "effet": "Un fer, son tapis, de l'étain et du courant : pose tes composants et soude.", "mots": "souder, soudure, braser, fer à souder, étain, électronique",
  "blocs": [bloc(0, 0, 0, p("tapis", 24, 0, 23), p("fer", 24, 0, 35), p("etain", 30, 0, 35), batterie(32, 0, 35))]},
 "imprimante-tuyau": {"nom": "Imprimante 3D sur tuyau", "effet": "Un cubion qui roule sur son tuyau et imprime sur le plateau dessous.", "mots": "imprimer, impression 3d, filament, plastique, bobine",
  "blocs": [*pont(3), bloc(1, 0, 0, p("plateau-256", 24, 0, 24))],
  "roulants": [{"o": [1, 1, 0], "vers": "est", "pieces": [p("tete", 2, 0, 2), p("bobine", 6, 1, 1, EST), p("face_batterie", 0, 0, 0, OUEST, FACE), *FACES]}]},
 "graveuse-pcb": {"nom": "Graveuse de circuits", "effet": "Une fraise sur portique, qui taille un circuit dans une plaque de cuivre.", "mots": "graver, pcb, circuit imprimé, fraiseuse, cnc, cuivre",
  "blocs": [bloc(0, 0, 0, *machine(20, 20, "fraise"), p("plaque-cuivre", 29, 2, 29), batterie(29, 0, 44))]},
 "ligne-fabrication": {"nom": "Petite ligne de fabrication", "effet": "Montre un bion à la régie : elle en refait à la chaîne.", "mots": "usine, chaîne, production, automatique, convoyeur, bras, robot",
  "blocs": [bloc(0, 0, 0, *(p("convoyeur", 16 * i, 0, 18) for i in range(4)), p("regie", 0, 0, 14, r='{modele:{bion:"bion_interface"}}'), p("fer", 4, 0, 12), p("bras", 10, 0, 14), batterie(14, 0, 14), batterie(20, 0, 14), p("bras", 30, 0, 14), p("bras", 50, 0, 14), p("prise-test", 54, 0, 14), p("caisse", 58, 0, 12), *machine(20, 26, "tete"))]},
 "portail-electrique": {"nom": "Portail électrique", "effet": "Un cadre et ses batteries : laisse-le se charger, clique dessus, choisis où aller.", "mots": "téléporter, voyager, porte, monde, dimension, ailleurs, cadre",
  "blocs": [*(cadre(x, y, 0) for y in range(5) for x in range(5) if x in (0, 4) or y in (0, 4)), *(bloc(x, y, 1, batterie(29, 30, 0)) for x, y in ((0, 0), (4, 0), (0, 1), (4, 1)))]},
 "antenne": {"nom": "Antenne sur mât", "effet": "Le réseau autour d'elle, pour les téléphones et les bions. Plus haut, elle porte plus loin.", "mots": "réseau, téléphone, internet, signal, wifi, relais, mât",
  "blocs": [bloc(0, 0, 0, p("mat", 28, 0, 28), batterie(29, 0, 36)), bloc(0, 1, 0, p("antenne", 30, 0, 30))]},
 "cubion-tuyau": {"nom": "Cubion sur tuyau", "effet": "Il roule sur son tuyau et tourne autour. Clique dessus pour la télécommande.", "mots": "rouler, train, robot, rail, télécommande, véhicule",
  "blocs": pont(5), "roulants": [{"o": [2, 1, 0], "vers": "est", "pieces": FACES}]},
 "coin-energie": {"nom": "Coin énergie", "effet": "Un moteur sur son foyer, un câble, une batterie et sa lampe. Remets du bois ou du charbon.", "mots": "électricité, courant, générateur, batterie, lampe, lumière, câble, charbon",
  "blocs": [bloc(0, 0, 0, p("foyer", 24, 0, 24, r="{J:2560000}"), p("moteur-stirling", 26, 16, 26), p("secteur", 40, 0, 30)), bloc(2, 0, 0, p("secteur", 28, 0, 28), batterie(32, 0, 28), p("lampe", 33, 4, 28))], "cables": [[0, 2, 1, 0]]},
 "petite-mine": {"nom": "Petite mine", "effet": "Mets sa foreuse contre la roche, un coffre au bout du tapis : ce qu'elle casse s'y range.", "mots": "miner, foreuse, tapis roulant, automatique, pierre, minerai, coffre, usine",
  "blocs": [bloc(0, 0, 0, *(q for i in range(8) for q in tapis(24, 0, 8 * i)), p("face-foreuse", 24, 0, 0), batterie(32, 0, 0), batterie(32, 0, 4))]},
 "mine-qui-trie": {"nom": "Mine qui trie", "effet": "Un coffre au bout, un coffre à gauche en regardant la roche : la pierre part de côté, le reste va tout droit.", "mots": "miner, trier, trieuse, foreuse, tapis roulant, automatique, pierre, minerai, coffre, usine",
  "blocs": [bloc(0, 0, 0, *(q for i in range(8) if i != 4 for q in tapis(24, 0, 8 * i)), p("cubion", 24, 0, 32), p("face-trieuse", 24, 7, 32, 4, '{tri:["minecraft:cobblestone","minecraft:cobbled_deepslate"]}'), *(q for i in range(3) for q in tapis(16 - 8 * i, 0, 32, 5)), p("face-foreuse", 24, 0, 0), batterie(32, 0, 0), batterie(32, 0, 4))]},
 "foreuse-de-galerie": {"nom": "Foreuse de galerie", "effet": "Elle creuse, pose son tuyau et avance. Un coffre plein de tuyaux contre son départ, et elle s'y vide toute seule.", "mots": "miner, tunnel, galerie, foreuse, taupe, tuyau, automatique, creuser, mine",
  "blocs": [tuyau(0, 0, 0), tuyau(1, 0, 0)], "roulants": [{"o": [0, 0, 0], "vers": "est", "pieces": [p("face-foreuse", 0, 0, 0), *FACES]}]},
 "projecteur": {"nom": "Projecteur", "effet": "Pose-le devant un mur, dans le noir. Relié au réseau, Tic peut venir s'y promener.", "mots": "projeter, image, lumière, vidéoprojecteur, écran, mur, tic, beamer, face projecteur",
  "blocs": [bloc(0, 0, 0, p("cubion", 24, 0, 24), p("face-projecteur", 24, 0, 24), batterie(32, 0, 26))]},
}
D = U / "ensembles"; D.mkdir(exist_ok=True)
for i, (k, e) in enumerate(E.items()): (D / f"{k}.json").write_text(json.dumps({"rang": i + 1, **e}, ensure_ascii=False, separators=(",", ":")).replace('{"o":', '\n {"o":').replace('],"roulants"', '],\n "roulants"') + "\n")
if "ensemble@1" not in O["requis"]: O["requis"].append("ensemble@1"); F.write_text(json.dumps(O, ensure_ascii=False, indent=1) + "\n")
print(f"✓ {len(E)} ensembles dans {D}")
