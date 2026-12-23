#!/usr/bin/env python3
"""De quoi monter une ligne de fabrication : régie, bras, prise de test, convoyeur, caisse ; écrits dans un univers avec leurs recettes.
  pieces-chaine.py DOSSIER_UNIVERS        (après pieces-braser.py : la régie sait quelle forme imprimée sert de coque à chaque bion)
Formes à l'échelle, sans vrai plan derrière : « idée ». Repère : mm depuis le coin, Y en haut, nord = z 0. Dernier nombre d'une boîte : 1 s'allume."""
import json, sys
from pathlib import Path
if len(sys.argv) != 2: raise SystemExit(__doc__)
U = Path(sys.argv[1]); ID = json.loads((U / "univers.json").read_text())["id"]; N, M = "nexus:", "minecraft:"
CAT = json.loads((Path(__file__).resolve().parent.parent / "mod/src/main/resources/catalogue.json").read_text())
NUIT, BORD, GRIS, CLAIR, ORANGE, CUIVRE, CYAN, OR, VERT = "#1e212c", "#3a3f52", "#8f98b4", "#dfe4f0", "#e07a2c", "#d68e4e", "#40d0e2", "#f0c850", "#46be78"
def b(x, y, z, l, h, p, c, m=0): return [round(v, 1) for v in (x, y, z, x + l, y + h, z + p)] + [c] + ([m] if m else [])
def coques():
    """Quelle pièce imprimée, et combien, pour chaque bion du mod (le même choix que pieces-braser.py)."""
    r = {}
    for k, v in CAT["bions"].items():
        n = v["recette"].get("coque", 0)
        if not n or v.get("ancien"): continue
        c = "dock-plat" if k == "dock" else ("plaque-64" if v["mm"] == 64 else "plaque-128") if v.get("face") else "coque-bion" if v["mm"] == 48 or k.startswith("bion_") else None
        if c and (U / f"pieces/{c}.json").exists(): r[k] = [f"{ID}:{c}", 1 if c == "dock-plat" else n]
    return r
def regie():
    """Un pupitre : un écran penché en deux marches, trois touches, une prise de chaque côté. Son dessus dit où elle en est."""
    l = [b(0, 0, 0, 64, 40, 64, NUIT), b(0, 40, 14, 64, 12, 50, NUIT), b(0, 52, 28, 64, 10, 36, BORD), b(4, 62, 32, 56, 1.4, 28, "#2b2f3f"), b(4, 8, -0. + 0, 56, 28, 1, "#0b1a22"), b(4, 43, 13, 56, 7, 1.2, "#0b1a22")]
    l[4] = b(4, 8, 0, 56, 28, .8, "#0b1a22"); l[0] = b(0, 0, .8, 64, 40, 63.2, NUIT)
    l += [b(8 + 10 * i, 12, 0.0, 7, h, .8, c, 1) for i, (h, c) in enumerate(((20, CYAN), (12, CYAN), (17, ORANGE), (8, CYAN), (14, CYAN)))]; l[4] = b(4, 8, .4, 56, 28, .4, "#0b1a22")
    l += [b(10 + 16 * i, 40, 4, 10, 2.5, 7, c) for i, c in enumerate((VERT, CLAIR, ORANGE))] + [b(8 + 6 * i, 45, 12.6, 4, 3, .4, CYAN, 1) for i in range(8)] + [b(x, 14, 24, 1, 16, 16, CUIVRE) for x in (0, 63)]
    return {"nom": "Bion régie", "etat": "idee", "mm": [64, 64, 64], "effet": "Montre-lui un bion : ce qui est monté avec elle en refait à la chaîne.", "puce": "radio", "machine": {"watts": 10, "chaine": "regie", "coques": coques()}, "boites": l}
def bras():
    """Le socle et la tourelle d'un bras ; le reste, qui bouge, est dessiné par le jeu."""
    l = [b(0, 0, 0, 64, 10, 64, NUIT), b(4, 10, 4, 56, 3, 56, BORD), b(12, 13, 12, 40, 6, 40, GRIS), b(16, 19, 16, 32, 52, 32, CLAIR), b(14, 34, 22, 36, 22, 20, ORANGE), b(20, 71, 20, 24, 8, 24, BORD), b(24, 79, 24, 16, 17, 16, NUIT), b(22, 84, 28, 20, 8, 8, ORANGE)]
    l += [b(x, 10, z, 8, 5, 8, CUIVRE) for x in (2, 54) for z in (2, 54)] + [b(26, 40, 15.2, 12, 4, .8, CYAN, 1), b(26, 26, 15.2, 12, 1.6, .8, BORD), b(26, 60, 15.2, 12, 1.6, .8, BORD)]
    return {"nom": "Bion bras", "etat": "idee", "mm": [64, 96, 64], "effet": "Près d'un fer il brase, près d'une prise de test il essaie, seul il assemble.", "puce": "fil", "machine": {"watts": 40, "chaine": "bras"}, "boites": l}
def test():
    l = [b(0, 0, 0, 64, 44, 64, NUIT), b(3, 44, 3, 58, 4, 58, BORD), b(12, 48, 12, 40, 2, 40, "#1c5c46"), b(8, 14, -0. + 0, 30, 18, .8, "#0b1a22"), b(46, 18, 0, 8, 8, .8, VERT, 1)]
    l[0] = b(0, 0, .8, 64, 44, 63.2, NUIT); l += [b(16 + 9 * i, 50, 18 + 12 * j, 2.4, 10, 2.4, OR) for i in range(4) for j in range(3)] + [b(12, 18 + 3 * k, 0.0, 22 - 6 * k, 1.4, .4, CYAN, 1) for k in range(3)] ; l[3] = b(8, 14, .4, 30, 18, .4, "#0b1a22")
    return {"nom": "Prise de test", "etat": "idee", "mm": [64, 64, 64], "effet": "Ses pointes touchent les contacts d'un bion. À côté d'un bras, elle vérifie ce qui sort de la ligne.", "machine": {"watts": 10, "chaine": "test"}, "boites": l}
def convoyeur():
    L, P = 256, 128; l = [b(0, 8, 0, L, 24, 8, BORD), b(0, 8, P - 8, L, 24, 8, BORD), b(0, 14, 8, L, 15, P - 16, NUIT)] + [b(x, 0, z, 14, 8, 14, ORANGE) for x in (10, L - 24) for z in (2, P - 16)] + [b(12 + 29 * i, 17, z, 8, 8, .6, CUIVRE) for i in range(9) for z in (0, P - .6)]
    for q in l[-18:]: q[2], q[5] = (0, .6) if q[2] < 60 else (P - .6, P)
    for i, q in enumerate(l[:2]): l[i] = b(0, 8, .6 if i == 0 else P - 8, L, 24, 7.4, BORD)
    return {"nom": "Convoyeur", "etat": "idee", "mm": [L, 32, P], "effet": "Porte les bions d'un poste à l'autre. Mis bout à bout, ils ne font qu'un chemin.", "machine": {"watts": 5, "chaine": "convoyeur"}, "boites": l}
def caisse():
    T = 96; l = [b(0, 0, 0, T, 4, T, NUIT), b(4, 4, 4, T - 8, 1, T - 8, "#2b2f3f")] + [b(0, 4, z, T, 64, 4, GRIS) for z in (0, T - 4)] + [b(x, 4, 4, 4, 64, T - 8, GRIS) for x in (0, T - 4)]
    l += [b(0, 68, z, T, 5, 6, ORANGE) for z in (0, T - 6)] + [b(x, 68, 6, 6, 5, T - 12, ORANGE) for x in (0, T - 6)] + [b(x, 4, z, 7, 60, 7, BORD) for x in (4, T - 11) for z in (4, T - 11)]
    return {"nom": "Caisse", "etat": "idee", "mm": [T, 80, T], "effet": "Un entonnoir y verse les composants, un autre y prend les bions finis.", "machine": {"chaine": "caisse"}, "boites": [q for q in l]}
PIECES = {"regie": (regie, [N + "xiao_s3", N + "ecran", N + "coque", N + "aimant", N + "pogo"]), "bras": (bras, [N + "nema17", N + "nema17", N + "pico", N + "coque", N + "galet", M + "iron_ingot"]),
  "prise-test": (test, [N + "pico", N + "pogo", N + "pogo", N + "coque", N + "led_rgb"]), "convoyeur": (convoyeur, [N + "nema17", N + "galet", N + "galet", M + "iron_ingot", M + "leather"]), "caisse": (caisse, [N + "coque", N + "coque", M + "iron_ingot"])}
for nom, (f, r) in PIECES.items():
    d = f(); t = d["mm"]
    for x in d["boites"]: assert all(0 <= x[i] < x[i + 3] <= t[i] for i in range(3)), (nom, x)
    assert len(d["boites"]) <= 256; (U / f"pieces/{nom}.json").write_text(json.dumps({"etiquettes": [], **d}, ensure_ascii=False) + "\n"); assert all(i[len(N):] in CAT["composants"] for i in r if i.startswith(N)), r
    q = U / f"data/{ID}/recipe/{nom}.json"; q.parent.mkdir(parents=True, exist_ok=True); q.write_text(json.dumps({"type": M + "crafting_shapeless", "category": "misc", "ingredients": [{"item": i} for i in r], "result": {"id": N + "piece", "count": 1, "components": {N + "piece": f"{ID}:{nom}"}}}, indent=1) + "\n"); print(f"✓ {nom} : {len(d['boites'])} boîtes")
print("coques :", ", ".join(f"{k} {v[1]}×{v[0]}" for k, v in coques().items()))
u = json.loads((U / "univers.json").read_text())
if "chaine@1" not in u["requis"]: u["requis"].append("chaine@1"); (U / "univers.json").write_text(json.dumps(u, ensure_ascii=False, indent=1) + "\n")
