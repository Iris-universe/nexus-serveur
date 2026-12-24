#!/usr/bin/env python3
"""ciel.py : écrit mod/src/main/resources/ciel.json, le ciel que le mod donne au monde de base (docs/ARCHITECTURE.md, « Un ciel qui vit avec les heures »).
Trois directions : nexus (le tuyau et les cubions géants, celle de départ), trame (un filet sur tout le ciel), anneau (de grands anneaux et leurs mondes)."""
import json
from pathlib import Path
SARCELLE, ORANGE, VIOLET, GRIS, CLAIR = "#4fe3d0", "#ff9a3d", "#9b7bff", "#3b4256", "#c9d2de"
def cubion(led, second):
    """Un cubion de 128, vu de loin : douze barres, six faces en retrait, deux matrices allumées et un bion à découvert."""
    R, B, P = 64, 11, 58; b = []
    for a in range(3):
        for s in (-1, 1):
            for t in (-1, 1):
                lo, hi = [0] * 3, [0] * 3; lo[a], hi[a] = -R, R; u, v = (a + 1) % 3, (a + 2) % 3
                lo[u], hi[u] = (R - B, R) if s > 0 else (-R, -R + B); lo[v], hi[v] = (R - B, R) if t > 0 else (-R, -R + B); b.append([*lo, *hi, CLAIR])
    b.append([-P, -P, -P, P, P, P, GRIS])
    for i in range(4):   # une matrice sur la face nord et la face sud
        for j in range(4):
            if (i, j) in ((0, 0), (3, 0), (0, 3), (3, 3)): continue
            x, y = -36 + 20 * i, -36 + 20 * j; c = led if (i + j) % 3 else second
            b.append([x, y, P, x + 12, y + 12, P + 2, c, 1])
    b += [[-40, -40, -P - 2, 40, -28, -P, led, 1], [-40, 28, -P - 2, 40, 40, -P, second, 1], [P, -34, -34, P + 2, 34, 34, "#2a3040"], [P + 2, -10, -10, P + 3, 10, 10, led, 1], [-P - 2, -34, -34, -P, 34, 34, "#2a3040"], [-P - 3, -10, -10, -P - 2, 10, 10, led, 1], [-30, P, -30, 30, P + 2, 30, "#2a3040"], [-8, P + 2, -8, 8, P + 3, 8, second, 1]]
    return b
def h(haut, horizon, bas, nuage, lueur, force): return {"haut": haut, "horizon": horizon, "bas": bas, "nuage": nuage, "lueur": lueur, "force": force}
def heures(jour, soir, nuit, aube): return {"jour": h(*jour), "soir": h(*soir), "nuit": h(*nuit), "aube": h(*aube)}
SOLEIL, LUNE = {"couleur": "#ffb25e", "taille": 13}, {"couleur": "#a8fff0", "taille": 12}
AMBIANCE = {"lueurs": [SARCELLE, SARCELLE, ORANGE, VIOLET], "nombre": 1, "sons": [
    {"id": "minecraft:block.beacon.ambient", "force": .10, "grave": .6, "toutes": 70, "quand": "tout"},
    {"id": "minecraft:block.amethyst_block.chime", "force": .16, "grave": .6, "toutes": 45, "quand": "nuit"},
    {"id": "minecraft:block.conduit.ambient", "force": .12, "grave": .7, "toutes": 120, "quand": "nuit"}]}
BASE = heures(("#5b58c8", "#a6e4dc", "#7fb9bd", "#f4f6ff", "#ffd9a8", .10), ("#4a3796", "#8f6fae", "#3c3560", "#ffc79d", ORANGE, .95), ("#0d0a2b", "#1b4a5c", "#0a1c28", "#9fd8e6", "#2f8f94", .0), ("#3f3f9c", "#6f9fb8", "#33506a", "#ffd3ae", "#ffa04d", .95))
nexus = {"nom": "Le tuyau et les cubions géants", "haut": "#5b58c8", "horizon": "#a6e4dc", "nuages": True, "heures": BASE, "soleil": SOLEIL, "lune": LUNE, "etoiles": 1300, "etoile": "#e6f4ff", "liens": 130, "lien": "#6fe0d6", "voile": ["#2fb3b0", "#7a4fd0"],
    "formes": {"cubion": cubion(SARCELLE, ORANGE), "cubion-violet": cubion(VIOLET, SARCELLE)},
    "tuyaux": [{"de": [-1700, 330, -900], "a": [1700, 330, -300], "rayon": 26, "couleur": "#8fa0b8", "lampe": SARCELLE}],
    "silhouettes": [{"forme": "cubion", "tuyau": 0, "taille": 150, "place": .36, "vitesse": 5, "tour": .6}, {"forme": "cubion-violet", "tuyau": 0, "taille": 150, "place": .62, "vitesse": 5, "tour": .6}, {"forme": "cubion", "tuyau": 0, "taille": 150, "place": .86, "vitesse": 5, "tour": .6},
        {"forme": "cubion", "ou": [430, 210, 700], "taille": 210, "tour": .5, "penche": 14, "cap": 30}, {"forme": "cubion-violet", "ou": [-720, 170, 470], "taille": 230, "tour": -.4, "penche": -10, "cap": 60}, {"forme": "cubion", "ou": [900, 260, 120], "taille": 190, "tour": .35, "penche": 22}],
    "univers": True, "ambiance": AMBIANCE}
trame = {"nom": "La trame", "haut": "#3d62c4", "horizon": "#a8ebe0", "nuages": True, "heures": heures(("#3f6fc9", "#a8ebe0", "#7fb9bd", "#f4f6ff", "#ffd9a8", .10), ("#37409a", "#7f7fc0", "#3c3560", "#ffc79d", ORANGE, .9), ("#070d28", "#14505a", "#0a1c28", "#9fd8e6", "#2f8f94", 0), ("#33509c", "#6fb0b8", "#33506a", "#ffd3ae", "#ffa04d", .9)),
    "soleil": SOLEIL, "lune": LUNE, "etoiles": 700, "etoile": "#e6f4ff", "trame": {"couleur": "#7af0e2", "maille": 3, "jour": .30, "nuit": .62}, "univers": True, "ambiance": AMBIANCE}
anneau = {"nom": "Les anneaux", "haut": "#6d4fc0", "horizon": "#b9dfe6", "nuages": True, "heures": heures(("#6a55c4", "#b9dfe6", "#8bb4c2", "#f4f6ff", "#ffd9a8", .10), ("#53308c", "#a46fa0", "#3c3560", "#ffc79d", ORANGE, .95), ("#120828", "#2c3a6a", "#0f1630", "#b7c6ee", "#2f8f94", 0), ("#4d3a98", "#8a94bc", "#33506a", "#ffd3ae", "#ffa04d", .95)),
    "soleil": SOLEIL, "lune": LUNE, "etoiles": 1500, "etoile": "#f1eaff", "voile": ["#7a4fd0", "#ff8a4a"], "arches": [{"couleur": "#dfe9ff", "azimut": 200, "hauteur": 34, "rayon": 82, "large": 15, "jour": .42, "nuit": .55}, {"couleur": "#9b7bff", "azimut": 215, "hauteur": 40, "rayon": 70, "large": 3, "jour": .5, "nuit": .7}],
    "univers": True, "ambiance": AMBIANCE}
ciel = {"ciel": nexus, "variantes": {"trame": trame, "anneau": anneau}, "brouillard": {"couleur": "#a6e4dc", "part": .62}, "lumiere": {"nuit": "#2c3f52"}}
p = Path(__file__).resolve().parent.parent / "mod/src/main/resources/ciel.json"; t = json.dumps(ciel, ensure_ascii=False, separators=(",", ":")); p.write_text(t + "\n"); print(p.name, len(t.encode()), "octets (16384 au plus)")
