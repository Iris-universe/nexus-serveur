#!/usr/bin/env python3
"""Ce qui calcule : cerveau Pi, accélérateur IA, bion agent ; et les broches : face à 64 places, plaque d'essai, LED et bouton à y planter. Écrits dans un univers avec leurs recettes.
  pieces-cerveaux.py DOSSIER_UNIVERS
Mémoires et vitesses : la vraie puce et les mesures des idées (docs/ARCHITECTURE.md, « Penser ensemble »)."""
import sys
from pathlib import Path
if len(sys.argv) != 2: raise SystemExit(__doc__)
sys.path.insert(0, str(Path(__file__).resolve().parent)); from formes import *
U = Path(sys.argv[1]); TOUS = ("nord", "sud", "est", "ouest", "haut", "bas")
def pi():
    l, c = coque(128, 64, 64, ("nord", "sud", "est", "ouest", "bas")); l += [b(31, 62, 17, 65, 1.6, 30, PCB), b(52, 63.6, 24, 15, 1.4, 15, CLAIR), b(74, 63.6, 26, 12, 1.2, 12, NUIT)] + [b(36 + i * 5.6, 63.6, 18.5, 3.4, .4, 3.4, OR) for i in range(10)] + [b(100, 60.5, 28, 14, 3, 3, VERT, 1), b(100, 60.5, 34, 14, 3, 3, VERT, 1)]
    return {"nom": "Cerveau Pi Zero 2 W", "mm": [128, 80, 64], "effet": "512 Mo de mémoire, 3 W. Collé à d'autres, ils pensent ensemble : un modèle plus gros, pas plus rapide.", "connecteurs": c, "machine": {"watts": 3}, "cerveau": {"ram": 512}, "boites": l}
def npu():
    l, c = coque(64, 64, 64, TOUS[:4] + ("bas",)); l += [b(12, 62, 12, 40, 1.6, 40, PCB), b(19, 63.6, 19, 26, 3, 26, CLAIR), b(24, 66.6, 24, 16, .4, 16, "#9a8cff", 1)] + [b(12, 63.6, 13 + i * 5, 3, .4, 3, OR) for i in range(7)]
    return {"nom": "Accélérateur IA", "mm": [64, 80, 64], "effet": "Un NPU, 3 W. Collé à un cerveau, il écrit à 10 mots par seconde au lieu de 4. Il n'ajoute pas de mémoire.", "connecteurs": c, "machine": {"watts": 3}, "cerveau": {"npu": True}, "boites": l}
def agent():
    l, c = coque(128, 64, 64, ("sud", "est", "ouest", "bas")); l += [b(20, 14, .4, 88, 36, 2, "#05060a"), b(44, 24, .2, 8, 16, 1.2, CYAN, 1), b(76, 24, .2, 8, 16, 1.2, CYAN, 1), b(56, 60.5, 28, 16, 3, 8, "#9a8cff", 1)]
    return {"nom": "Bion agent", "mm": [128, 64, 64], "effet": "Écris-lui : « allume », « quand il fait nuit, allume ». Des règles, pas une vraie IA. Avec d'autres cerveaux collés, il comprend plus.", "connecteurs": c, "machine": {"watts": 3}, "cerveau": {"ram": 512, "agent": True}, "boites": l}
def trous(n, x0, y0, pas): return [(x0 + pas * (i % n), y0 - pas * (i // n)) for i in range(n * n)]
def face():
    l = [b(0, 0, 1, 128, 128, 13, NUIT)] + [b(x, 0, .4, 5, 128, 15.6, BORD) for x in (0, 123)] + [b(5, y, .4, 118, 5, 15.6, BORD) for y in (0, 123)] + [b(32, 32, 14, 64, 64, 2, BORD)]; T = trous(8, 15, 113, 14)
    l += [b(x - 2, y - 2, .4, 4, 4, .8, OR) for x, y in T] + [b(8, 112 - 14 * i, .4, 2, 2, .8, CLAIR) for i in range(0, 8)]
    return {"nom": "Face 64 broches", "etat": "essai", "face": True, "mm": [128, 128, 16], "effet": "64 places pour des LED et des boutons, numérotées ligne par ligne. Un bion programmé collé au cubion les pilote toutes par un seul fil.", "connecteurs": [{"vers": "sud", "ou": [64, 64, 16], "taille": 64}], "accroches": [{"type": "broche", "ou": [x, y, 0], "vers": "nord"} for x, y in T], "boites": l}
def plaque():
    l, c = coque(64, 64, 64, ("nord", "sud", "est", "ouest", "bas")); T = [(11 + 14 * (i % 4), 11 + 14 * (i // 4)) for i in range(16)]; l += [b(4, 62, 4, 56, 2, 56, CLAIR)] + [b(x - 2, 63.6, z - 2, 4, .4, 4, NUIT) for x, z in T] + [b(6, 63.6, 3, 52, .4, .8, ROUGE), b(6, 63.6, 60, 52, .4, .8, BLEU)]
    return {"nom": "Bion plaque d'essai", "mm": 64, "effet": "16 broches sur le dessus, pour essayer une LED ou un bouton avant d'en faire un bion.", "connecteurs": c, "accroches": [{"type": "broche", "ou": [x, 64, z], "vers": "haut"} for x, z in T], "boites": l}
def led(): return {"nom": "LED sur broche", "mm": [10, 10, 12], "effet": "S'allume quand un programme allume sa broche.", "prises": [{"type": "broche", "ou": [5, 5, 0], "vers": "nord"}], "broche": "led", "boites": [b(3, 4.4, 0, 1, 1, 4, CLAIR), b(6, 4.4, 0, 1, 1, 4, CLAIR), b(1.5, 1.5, 4, 7, 7, 2, ROUGE, 1), b(2, 2, 6, 6, 6, 4, ROUGE, 1), b(3, 3, 10, 4, 4, 1.4, ROUGE, 1)]}
def bouton(): return {"nom": "Bouton sur broche", "mm": [12, 12, 10], "effet": "Appuie : le programme sait sur quelle broche. Sans programme, il allume son cubion.", "prises": [{"type": "broche", "ou": [6, 6, 0], "vers": "nord"}], "broche": "bouton", "boites": [b(1, 1, 1, 1, 1, 2, CLAIR), b(0, 0, 2, 12, 12, 4, NUIT), b(.5, .5, 6, 11, 11, .4, CLAIR), b(3, 3, 6.4, 6, 6, 3, ORANGE)]}
PIECES = {
  "cerveau-pi": (pi, [M + "redstone_block", M + "gold_ingot", M + "quartz", N + "coque", N + "coque", N + "pogo"]), "npu": (npu, [M + "diamond", M + "gold_ingot", M + "redstone", N + "coque", N + "pogo"]),
  "bion-agent": (agent, [N + "xiao_s3", N + "micro", N + "ecran", M + "redstone_block", M + "gold_ingot", N + "coque", N + "coque", N + "pogo"]),
  "face-broches": (face, [N + "pico"] + [N + "barrette_f"] * 4 + [N + "coque"] * 2 + [N + "connecteur"]), "plaque-essai": (plaque, [N + "barrette_f"] * 2 + [N + "rp2040_zero", N + "coque", N + "pogo"]),
  "led-broche": (led, [N + "led_5", N + "resistance"], 2), "bouton-broche": (bouton, [N + "bouton"], 1)}
ecrire(U, PIECES); requis(U, "cerveau@1", "broches@1")
