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
MOD = {"cubion", "face_matrice", "face_rgb", "face_batterie", "face_tuyau_a", "face_tuyau_b", "bion_interface", "bion_radio", "bion_nfc", "bion_lumiere"}
def bloc(x, y, z, *l): return {"o": [x, y, z], "pieces": list(l)}
def tuyau(x, y, z): return {"o": [x, y, z], "genre": "tuyau"}
def cadre(x, y, z): return {"o": [x, y, z], "genre": "anneau"}
def batterie(x, y, z, rot=NORD): return p("batterie", x, y, z, rot, "{J:408000}")
FACE = "{J:26640}"; FACES = [p("face_tuyau_a", 0, 0, 0), p("face_tuyau_b", 0, 0, 7, SUD)]
PILES = [p("face_batterie", 0, 0, 0, OUEST, FACE), p("face_batterie", 7, 0, 0, EST, FACE), p("face_batterie", 0, 7, 0, 4, FACE)]
def pont(n):
    """Un tuyau sur deux pieds, long de n blocs."""
    return [tuyau(0, 0, 0), *(tuyau(x, 1, 0) for x in range(n)), tuyau(n - 1, 0, 0)]
def tapis(x, y, z, cote=4):
    """Un cubion et le tapis de son dessus. cote : 4 vers le sud, 5 l'ouest, 6 le nord, 7 l'est."""
    return [p("cubion", x, y, z), p("face-tapis", x, y + 7, z, cote)]
def machine(x, z, tete):
    """Un châssis de 384 mm garni : plateau, portique, et ce qui travaille dessous. Les pièces montées se placent au mm, sur leurs accroches."""
    a, b = 16 * x, 16 * z; return [p("chassis-384", x, 0, z), p("plateau-256", a + 64, 16, b + 64, mm=True), p("portique-352", a + 16, 336, b + 16, mm=True), p(tete, a + 160, 304, b + 160, mm=True)]
COTE = {4: (8, 1, 8), 0: (8, 1, 8), 8: (8, 8, 1), 12: (8, 8, 1), 16: (1, 8, 8), 20: (1, 8, 8)}
def taille(q):
    """Ce que prend une pièce, comme elle est tournée : en cases, ou en mm si elle est placée au mm."""
    if (q["id"].startswith("face") or ":face" in q["id"]) and not q["id"].endswith("face-sans-fil"): return COTE[q["rot"] // 4 * 4]
    m = [128] * 3 if q["id"] == "cubion" else json.loads((U / f"pieces/{q['id'].split(':')[1]}.json").read_text())["mm"]; m = m if isinstance(m, list) else [m] * 3
    if "mm" not in q: m = [-(-i // 16) for i in m]
    return (m[2], m[1], m[0]) if q["rot"] >= 16 else tuple(m)
def quart(blocs, large):
    """Tout d'un quart de tour : ce qui regardait l'ouest regarde le nord. large : la profondeur (z) en blocs."""
    r = []
    for o in blocs:
        x, y, z = o["o"]; n = {**o, "o": [large - 1 - z, y, x]}
        if "pieces" in o:
            n["pieces"] = []
            for q in o["pieces"]:
                k = "mm" if "mm" in q else "c"; a = q[k]; t = taille(q); c = q["rot"]; n["pieces"].append({**q, k: [(1024 if k == "mm" else 64) - a[2] - t[2], a[1], a[0]], "rot": (4 + (c + 1) % 4) if 4 <= c < 8 else {8: 20, 20: 12, 12: 16, 16: 8}[c // 4 * 4] + c % 4})
        r.append(n)
    return r
def usine():
    """Vue de dessus, la roche à l'ouest : le tuyau, le quai (tri, four, comptoir, foyer), la ligne. Un coffre va devant la pince du bout."""
    quai = bloc(1, 0, 0, *tapis(0, 0, 18, 7), *tapis(8, 0, 18, 7), p("cubion", 16, 0, 18), p("face-trieuse", 16, 7, 18, 7, '{tri:["minecraft:raw_iron","minecraft:raw_copper","minecraft:raw_gold"]}'), *(q for i in (24, 32, 40, 48) for q in tapis(i, 0, 18, 7)),
        *tapis(16, 0, 10, 7), *tapis(24, 0, 10, 7), p("cubion", 32, 0, 10), p("face-four", 32, 7, 10, 7), *tapis(40, 0, 10, 7), *tapis(48, 0, 10, 4), p("comptoir", 58, 0, 19, r='{tri:["nexus:tuyau","minecraft:coal"]}'),
        p("cubion", 56, 0, 26), p("face-pince", 56, 7, 26, 4, '{tri:["minecraft:coal","minecraft:charcoal"]}'), p("cubion", 48, 0, 26), p("foyer", 48, 0, 34, r="{J:2560000}"), p("moteur-stirling", 50, 16, 36), p("panneau-solaire", 32, 36, 32), *(batterie(i, 0, 26) for i in (0, 6, 12, 18, 24, 30)))
    ligne = bloc(2, 0, 0, *(p("convoyeur", 16 * i, 0, 18) for i in range(4)), p("regie", 0, 0, 14, r='{modele:{bion:"bion_interface"}}'), p("fer", 4, 0, 12), p("bras", 10, 0, 14), p("bras", 30, 0, 14), p("bras", 50, 0, 14), p("prise-test", 54, 0, 14), p("caisse", 58, 0, 12), *machine(20, 26, "tete"),
        batterie(44, 0, 14), p("cubion", 44, 0, 6), p("cubion", 52, 0, 3), p("face-pince", 59, 0, 3, EST + 1))
    return quart([tuyau(0, 0, 0), quai, ligne], 1)
def montees(base, l):
    """Des pièces montées à leur place. l : (nom, pièce, sur quoi (nom), quelle accroche, réglage). base : les pièces posées sur la grille, (pièce, coin de sa case en mm)."""
    lire = lambda n: json.loads((U / f"pieces/{n}.json").read_text()); r, ou = [], {k: [c + (-m % 16) / 2 for c, m in zip(v, lire(n)["mm"])] for k, (n, v) in base.items()}   # posée sur la grille, elle est au milieu de ses cases
    for nom, piece, (sur, quoi), i, reglage in l:
        d = lire(piece); q = d["prises"][0]; a = [x for x in lire(quoi)["accroches"] if x["type"] == q["type"]][i]; c = [int((ou[sur][k] + a["ou"][k] - q["ou"][k] + .5) // 1) for k in range(3)]; ou[nom] = c; r.append(p(piece, *c, r=reglage, mm=True))
    return r
def usb(sur, quoi, i, n): return (f"{sur}{i}", "cable-usb-c", (sur, quoi), i, '{paire:"*%d"}' % n)
def ordinateur():
    """La tour à gauche de qui s'assoit (à l'est), son écran, son clavier et sa souris à côté, deux batteries derrière. Le devant regarde le nord."""
    T, E_, C, S = (256, 0, 400), (240, 0, 640), (288, 0, 304), (176, 0, 320); g = lambda n, c: p(n, *(v // 16 for v in c)); t = ("t", "tour-boitier"); m = ("m", "carte-mere"); v = ("g", "carte-graphique")
    tour = [g("tour-boitier", T), *montees({"t": ("tour-boitier", T)}, [("m", "carte-mere", t, 0, None), ("a", "alimentation", t, 0, None), ("d", "ssd-64", t, 0, None), ("v", "ventilateur-120", t, 0, None), ("c", "processeur-50", m, 0, None), ("r", "ventirad", ("c", "processeur-50"), 0, None), ("r1", "memoire-32", m, 0, None), ("r2", "memoire-32", m, 1, None), ("g", "carte-graphique", m, 0, None), ("w", "carte-wifi", m, 0, None), ("p", "tour-panneau", t, 0, None), usb(*v, 0, 1)])]
    bureau = [g("ecran-24", E_), g("clavier-ordi", C), g("souris-ordi", S), *montees({"e": ("ecran-24", E_), "k": ("clavier-ordi", C), "s": ("souris-ordi", S)}, [usb("e", "ecran-24", 0, 1), usb("e", "ecran-24", 1, 2), usb("k", "clavier-ordi", 0, 2), usb("e", "ecran-24", 2, 3), usb("s", "souris-ordi", 0, 3)])]
    return {"blocs": [bloc(0, 0, 0, *bureau), bloc(1, 0, 0, *tour, p("secteur", 40, 0, 30), batterie(44, 0, 30), batterie(50, 0, 30))], "cables": [[1, 13, 1, 2]]}
E = {
 "ordinateur-complet": {"nom": "Ordinateur complet", "effet": "Une tour montée, un écran, un clavier, une souris. Un clic sur la façade l'allume, un clic sur l'écran : tu écris.", "mots": "ordinateur, pc, tour, linux, écran, clavier, souris, terminal, programmer, informatique",
  **ordinateur()},
 "poste-a-souder": {"nom": "Poste à souder", "effet": "Un fer, son tapis, de l'étain et du courant : pose tes composants et soude.", "mots": "souder, soudure, braser, fer à souder, étain, électronique",
  "blocs": [bloc(0, 0, 0, p("tapis", 24, 0, 23), p("fer", 24, 0, 35), p("etain", 30, 0, 35), batterie(32, 0, 35))]},
 "imprimante-tuyau": {"nom": "Imprimante 3D sur tuyau", "effet": "Un cubion qui roule sur son tuyau et imprime sur le plateau dessous.", "mots": "imprimer, impression 3d, filament, plastique, bobine",
  "blocs": [*pont(3), bloc(1, 0, 0, p("plateau-256", 24, 0, 24))],
  "roulants": [{"o": [1, 1, 0], "vers": "est", "pieces": [p("tete", 2, 0, 2), p("bobine", 6, 1, 1, EST), p("face_batterie", 0, 0, 0, OUEST, FACE), *FACES]}]},
 "graveuse-pcb": {"nom": "Graveuse de circuits", "effet": "Une fraise sur portique, qui taille un circuit dans une plaque de cuivre.", "mots": "graver, pcb, circuit imprimé, fraiseuse, cnc, cuivre",
  "blocs": [bloc(0, 0, 0, *machine(20, 20, "fraise"), p("plaque-cuivre", 29, 2, 29), batterie(29, 0, 44))]},
 "ligne-fabrication": {"nom": "Petite ligne de fabrication", "effet": "Montre un bion à la régie : elle en refait à la chaîne.", "mots": "usine, chaîne, production, automatique, convoyeur, bras, robot",
  "blocs": [bloc(0, 0, 0, *(p("convoyeur", 16 * i, 0, 18) for i in range(4)), p("regie", 0, 0, 14, r='{modele:{bion:"bion_interface"}}'), p("fer", 4, 0, 12), p("bras", 10, 0, 14), batterie(14, 0, 14), batterie(20, 0, 14), p("bras", 30, 0, 14), p("bras", 50, 0, 14), p("prise-test", 54, 0, 14), p("caisse", 58, 0, 12), *machine(20, 26, "tete"))]},
 "portail-electrique": {"nom": "Portail électrique", "effet": "Un cadre et ses batteries : clique dessus, choisis où aller : il se charge, puis s’ouvre seul.", "mots": "téléporter, voyager, porte, monde, dimension, ailleurs, cadre",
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
 "foreuse-de-galerie": {"nom": "Foreuse de galerie", "effet": "Elle creuse, pose son tuyau et avance. Un coffre plein de tuyaux contre son départ : elle s'y vide, se recharge à la batterie du dessus et repart.", "mots": "miner, tunnel, galerie, foreuse, taupe, tuyau, automatique, creuser, mine",
  "blocs": [tuyau(0, 0, 0), tuyau(1, 0, 0), bloc(0, 1, 0, batterie(29, 0, 30))], "roulants": [{"o": [0, 0, 0], "vers": "est", "pieces": [p("face-foreuse", 0, 0, 0), *PILES, *FACES]}]},
 "projecteur": {"nom": "Projecteur", "effet": "Pose-le devant un mur, dans le noir. Relié au réseau, Tic peut venir s'y promener.", "mots": "projeter, image, lumière, vidéoprojecteur, écran, mur, tic, beamer, face projecteur",
  "blocs": [bloc(0, 0, 0, p("cubion", 24, 0, 24), p("face-projecteur", 24, 0, 24), batterie(32, 0, 26))]},
 "camera": {"nom": "Caméra et son écran", "effet": "L'écran montre ce que voit la caméra, en 8 × 8. Clic sur la caméra : qui guetter.", "mots": "caméra, surveillance, image, capteur, alarme, guet, sécurité, matrice",
  "blocs": [bloc(0, 0, 0, p("cubion", 28, 0, 28), p("face_matrice", 30, 2, 28), p("bion-camera", 30, 8, 30))]},
 "lampe-presence": {"nom": "Lampe qui te sent", "effet": "Elle s'allume quand quelqu'un est à 5 m, même derrière un mur.", "mots": "présence, détecteur, mouvement, radar, lampe, lumière, capteur, automatique",
  "blocs": [bloc(0, 0, 0, p("cubion", 28, 0, 28), p("face_rgb", 28, 0, 28), p("bion-radar", 30, 8, 30))]},
 "lampe-variable": {"nom": "Lampe et son curseur", "effet": "Clique sur le curseur, ou roule la molette dessus : la lampe suit.", "mots": "variateur, lumière, lampe, curseur, molette, potentiomètre, dimmer",
  "blocs": [bloc(0, 0, 0, batterie(22, 2, 30), p("cubion", 28, 0, 28), p("bion-curseur", 29, 3, 26), p("lampe", 36, 2, 30))]},
 "pupitre-pilotage": {"nom": "Pupitre de pilotage", "effet": "Un joystick, sa radio et un écran. Il pilote les cubions sur tuyau qui ont une radio, à 128 blocs.", "mots": "joystick, manette, piloter, télécommande, radio, cubion, tuyau",
  "blocs": [bloc(0, 0, 0, p("cubion", 28, 0, 28), p("bion-joystick", 30, 2, 26), p("bion_radio", 36, 2, 30), p("face_matrice", 30, 7, 30, 4))]},
 "coffre-a-carte": {"nom": "Serrure à carte", "effet": "Pose-la, un coffre ou une porte contre son pêne. Accroupi avec ta carte NFC sur le lecteur : lui seul l'ouvrira.", "mots": "cadenas, serrure, coffre, porte, carte, nfc, badge, fermer, voler, sécurité",
  "blocs": [bloc(0, 0, 0, p("cubion", 28, 0, 2), p("cadenas", 30, 3, 0), p("bion_nfc", 30, 8, 4, SUD))]},
 "usine": {"nom": "Usine complète", "effet": "Sa foreuse contre la roche, un coffre devant la pince du bout : elle mine, trie, fond, vend, achète et range des bions finis.", "mots": "usine, automatique, chaîne, production, miner, mine, minerai, trier, fondre, four, lingot, magasin, vendre, ligne, robot",
  "blocs": usine(), "roulants": [{"o": [0, 0, 0], "vers": "nord", "pieces": [p("face-foreuse", 0, 0, 0), *PILES, *FACES]}]},
 "faces-sans-fil": {"nom": "Deux faces reliées sans fil", "effet": "Clique sur l'une, l'autre s'allume. Emporte-la jusqu'à 100 m, elles restent reliées.", "mots": "sans fil, radio, distance, télécommande, bouton, lumière, face, paire",
  "blocs": [bloc(0, 0, 0, batterie(24, 0, 30), p("face-sans-fil", 25, 0, 29, r='{paire:"*"}'), p("bion_interface", 30, 1, 31)), bloc(3, 0, 0, batterie(24, 0, 30), p("face-sans-fil", 25, 0, 29, r='{paire:"*"}'), p("bion_lumiere", 30, 1, 31))]},
 "stockage-wifi": {"nom": "Stockage en Wi-Fi", "effet": "Une mémoire, un dock de clés, une radio. Poses-en deux : elles s'envoient livres, cartes et plans.", "mots": "mémoire, fichier, clé usb, stockage, wifi, livre, carte, plan, copier, envoyer, données, dock",
  "blocs": [bloc(0, 0, 0, batterie(24, 0, 30), p("wifi", 30, 0, 30), p("memoire", 34, 0, 30), p("dock-cles", 16, 0, 30))]},
 "coffre-sens-unique": {"nom": "Coffre à sens unique", "effet": "Deux mémoires : celle de devant envoie à celle de derrière, et rien n'en ressort jamais.", "mots": "diode, sécurité, sauvegarde, mémoire, sens unique, coffre, copie, espion",
  "blocs": [bloc(0, 0, 0, p("memoire", 25, 0, 18), batterie(24, 0, 22), p("sens-envoi", 25, 0, 26), p("sens-arrivee", 25, 0, 27), batterie(24, 0, 28), p("memoire", 25, 0, 32))]},
 "agents": {"nom": "Agent à quatre cerveaux", "effet": "Écris-lui : quand il fait nuit, allume. À quatre cerveaux, il compte aussi le temps. Tout est simulé.", "mots": "ia, agent, intelligence, robot, cerveau, npu, parler, écrire, lumière, règle",
  "blocs": [bloc(0, 0, 0, p("bion_lumiere", 9, 1, 25), p("bion-agent", 11, 0, 24), p("cerveau-pi", 19, 0, 24), p("cerveau-pi", 27, 0, 24), p("cerveau-pi", 35, 0, 24), p("npu", 43, 0, 24), batterie(12, 0, 28))]},
 "poste-testeur": {"nom": "Testeur de câbles", "effet": "Branche les deux bouts d'un câble. Vert : les données passent. Rouge : non.", "mots": "câble, usb, tester, rouge, vert, charge, données, ethernet, tiroir",
  "blocs": [bloc(0, 0, 0, p("testeur-cables", 24, 0, 30), batterie(32, 0, 30))]},
 "mur-de-led": {"nom": "Mur de LED", "effet": "Huit matrices, une seule image : le ciel de tous les bions. Clic : l'heure, un mot, un dessin…", "mots": "matrice, led, mur, écran, géant, étoiles, ciel, texte, affichage, panneau",
  "blocs": [bloc(0, 0, 0, *(q for y in range(2) for x in range(4) for q in (p("cubion", 16 + 8 * x, 8 * y, 28), p("face-matrice-64", 16 + 8 * x, 8 * y, 28))))]},
 "lampe-ecran": {"nom": "Lampe-écran", "effet": "Un écran d'une seule couleur. Le curseur la dose, un clic sur l'écran change la couleur.", "mots": "lampe, écran, lumière, couleur, ambiance, variateur, curseur",
  "blocs": [bloc(0, 0, 0, p("cubion", 28, 0, 28), p("face-ecran", 28, 0, 28, r='{sc:0b,cl:16757575}'), p("bion-curseur", 29, 8, 30, 4))]},
 "courbe-lumiere": {"nom": "Écran et son capteur", "effet": "La lumière qu'il fait ici, en courbe. Remplace le capteur, la courbe change.", "mots": "écran, capteur, courbe, graphique, mesure, valeur, lumière, tableau de bord",
  "blocs": [bloc(0, 0, 0, p("cubion", 28, 0, 28), p("face-ecran", 28, 0, 28, r='{sc:9b}'), p("bion-lumiere-ambiante", 30, 8, 30))]},
 "cinema": {"nom": "Petit cinéma", "effet": "Ce que montre l'écran part en grand sur le mur d'en face. Dans le noir.", "mots": "cinéma, projecteur, écran, image, mur, film, projeter, beamer",
  "blocs": [bloc(0, 0, 0, p("cubion", 28, 0, 28), p("face-projecteur", 28, 0, 28), p("face-ecran", 28, 0, 35, SUD, '{sc:5b}'), batterie(36, 0, 30))]},
 "cubion-sur-socle": {"nom": "Cubion et son socle", "effet": "Reprends le cubion, repose-le sur son socle : regarde.", "mots": "socle, dock, animation, énergie, lumière, cubion, charge, aimant, rgb",
  "blocs": [bloc(0, 0, 0, p("socle-lumineux", 27, 0, 27), p("cubion", 28, 1, 28), p("face-couleur", 28, 1, 28), p("face-dessin", 35, 1, 28, EST), p("face-couleur", 28, 1, 35, SUD), p("face-dessin", 28, 1, 28, OUEST))]},
 "guirlandes": {"nom": "Guirlande de trois mètres", "effet": "Quarante-huit ampoules. Clic : scintille, vague, arc-en-ciel, une couleur.", "mots": "guirlande, noël, sapin, ampoule, led, lumière, fête, décoration",
  "blocs": [bloc(x, 0, 0, p("guirlande", 0, 0, 0)) for x in range(3)]},
 "chaine-hifi": {"nom": "Chaîne et son mur de musique", "effet": "Tends un disque au bion musique. Les LED montrent ce que tu entends, des graves aux aigus.", "mots": "musique, son, enceinte, haut-parleur, disque, égaliseur, spectre, caisson, jukebox, led",
  "blocs": [bloc(0, 0, 0, p("caisson", 16, 0, 28), p("cubion", 24, 0, 28), p("face-hp", 24, 0, 28), p("cubion", 32, 0, 28), p("face-hp", 32, 0, 28), p("caisson", 40, 0, 28), *(q for x in range(4) for q in (p("cubion", 16 + 8 * x, 8, 28), p("face-matrice-64", 16 + 8 * x, 8, 28, r='{sc:11b,cl:10509567}'))), p("bion-musique", 30, 16, 30))]},
 "calcul-optique": {"nom": "Calcul avec de la lumière", "effet": "Deux faisceaux, une porte, une lampe au bout. Clic sur un faisceau : l'allumer. Clic sur la porte : changer le calcul.", "mots": "logique, optique, laser, faisceau, porte, et, ou, ordinateur, calcul, lumière",
  "blocs": [bloc(0, 0, 0, p("cubion", 28, 0, 0), p("bion-oeil", 31, 0, 8, SUD), p("bion_lumiere", 30, 8, 2), p("porte-optique", 31, 0, 40), p("bion-faisceau", 8, 0, 40, EST), p("bion-faisceau", 54, 0, 40, OUEST))]},
 "message-lumiere": {"nom": "Message par lumière", "effet": "Tape un mot au clavier, puis entrée : l'écran d'en face l'écrit, lettre par lettre.", "mots": "message, lumière, morse, led, texte, clavier, écran, envoyer, laser",
  "blocs": [bloc(0, 0, 0, p("cubion", 28, 0, 0), p("bion-oeil", 31, 0, 8, SUD), p("petit-ecran", 31, 4, 8, SUD), p("cubion", 28, 0, 56), p("bion-message", 31, 0, 54), p("bion-clavier", 28, 4, 54))]},
 "presentoir": {"nom": "Présentoir qui tourne", "effet": "Tends-lui un objet. Le curseur règle sa vitesse.", "mots": "présentoir, lego, tourner, vitrine, montrer, plateau, moteur, exposition",
  "blocs": [bloc(0, 0, 0, p("cubion", 28, 0, 28), p("face-lego", 28, 7, 28, 4), p("bion-curseur", 29, 3, 26))]},
}
D = U / "ensembles"; D.mkdir(exist_ok=True)
for i, (k, e) in enumerate(E.items()): (D / f"{k}.json").write_text(json.dumps({"rang": i + 1, **e}, ensure_ascii=False, separators=(",", ":")).replace('{"o":', '\n {"o":').replace('],"roulants"', '],\n "roulants"') + "\n")
if "ensemble@1" not in O["requis"]: O["requis"].append("ensemble@1"); F.write_text(json.dumps(O, ensure_ascii=False, indent=1) + "\n")
print(f"✓ {len(E)} ensembles dans {D}")
