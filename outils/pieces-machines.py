#!/usr/bin/env python3
"""Les faces qui automatisent : tapis roulant et foreuses, à clipser sur un cubion. Écrites dans un univers avec leurs recettes.
  pieces-machines.py DOSSIER_UNIVERS
Formes à l'échelle, sans vrai plan derrière : « idée ». Repère d'une face : mm depuis le coin, elle regarde le nord (z 0), son dos est à z = épaisseur. Dernier nombre : 1 s'allume, 3 bouge à part."""
import json, math, sys
from pathlib import Path
if len(sys.argv) != 2: raise SystemExit(__doc__)
U = Path(sys.argv[1]); ID = json.loads((U / "univers.json").read_text())["id"]; N, M = "nexus:", "minecraft:"
CAT = json.loads((Path(__file__).resolve().parent.parent / "mod/src/main/resources/catalogue.json").read_text())
NUIT, BORD, GRIS, CLAIR, ORANGE, CUIVRE, CYAN, OR = "#1e212c", "#3a3f52", "#8f98b4", "#dfe4f0", "#e07a2c", "#d68e4e", "#40d0e2", "#f0c850"
def b(x, y, z, l, h, p, c, m=0): return [round(v, 2) for v in (x, y, z, x + l, y + h, z + p)] + [c] + ([m] if m else [])
def disque(r, z, p, c, n, m=0):
    """Un rond en n tranches, au milieu d'une face de 128."""
    l = []
    for i in range(n): y = -r + 2 * r * i / n; h = 2 * r / n; k = math.sqrt(max(0, r * r - (y + h / 2) ** 2)); l.append(b(64 - k, 64 + y, z, 2 * k, h, p, c, m))
    return l
DOS = [{"vers": "sud", "ou": [64, 64, 12], "taille": 64}]
def tapis():
    """Une bande de caoutchouc de 92 mm entre deux longerons, un rouleau à chaque bout, le moteur dans le rouleau du haut. Les flèches disent vers où."""
    l = [b(0, 0, 1, 10, 128, 11, BORD), b(118, 0, 1, 10, 128, 11, BORD), b(10, 6, 1.2, 108, 116, 6, NUIT), b(10, 0, 2, 108, 6, 8, GRIS), b(10, 122, 2, 108, 6, 8, CUIVRE), b(24, 14, 7.2, 80, 100, 4.8, "#2b2f3f")]
    l += [b(x, y, 0, 6, 10, 1, ORANGE) for x in (2, 120) for y in (12, 106)]
    for y in (24, 80):
        for i in range(5): l += [b(64 - 4 * (i + 1), y + 4 * (4 - i), .8, 4, 7, .5, "#6a728c"), b(64 + 4 * i, y + 4 * (4 - i), .8, 4, 7, .5, "#6a728c")]
    return {"nom": "Face tapis roulant", "etat": "idee", "face": True, "mm": [128, 128, 12], "effet": "380 g, 3 W. Porte ce qu'on y pose dans le sens de ses flèches. De cubion en cubion, un seul long tapis, qui tourne et qui monte.", "connecteurs": DOS, "machine": {"watts": 3, "tapis": {"dessus": "nord", "sens": "haut"}, "chaine": "convoyeur"}, "boites": l}
def foreuse(nom, effet, dent, corps, outil, vitesse, watts):
    """Une couronne plate de 112 mm et ses dents, sur un moteur-couple. Elle avance de quelques millimètres dans le bloc quand elle travaille."""
    def f():
        l = [b(0, 0, 10, 128, 128, 6, NUIT)] + [b(x, y, 2, 14, 14, 8, BORD) for x in (0, 114) for y in (0, 114)] + [b(x, y, 1, 6, 6, 1, CUIVRE) for x in (4, 118) for y in (4, 118)] + [b(14, y, 6, 100, 4, 4, BORD) for y in (0, 124)] + [b(x, 14, 6, 4, 100, 4, BORD) for x in (0, 124)] + [b(44, 118, 1, 40, 9, 5, BORD)]
        l += disque(52, 6, 4, GRIS, 9, 3) + disque(38, 3.5, 2.5, corps, 7, 3) + disque(12, 1.5, 2, BORD, 3, 3)
        for r, n, t in ((46, 14, 8), (30, 9, 7), (9, 4, 5)):
            for i in range(n): a = 2 * math.pi * i / n + r; l.append(b(64 + r * math.cos(a) - t / 2, 64 + r * math.sin(a) - t / 2, 0 if r != 46 else 2, t, t, 1.5 if r == 9 else 3.5 if r == 30 else 4, dent, 3))
        return {"nom": nom, "etat": "idee", "face": True, "mm": [128, 128, 16], "effet": effet, "connecteurs": [{"vers": "sud", "ou": [64, 64, 16], "taille": 64}], "machine": {"watts": watts, "foreuse": {"outil": outil, "vitesse": vitesse}}, "boites": l}
    return f
PIECES = {
  "face-tapis": (tapis, [N + "nema17", N + "galet", N + "galet", N + "coque", M + "leather"], 4),
  "face-foreuse": (foreuse("Face foreuse", "1,9 kg, 150 W. Mine le bloc devant elle comme une pioche en fer, et pose ce qui tombe sur le tapis ou dans le coffre d'à côté.", CLAIR, ORANGE, M + "iron_pickaxe", 2, 150), [N + "nema17", N + "nema17", N + "coque", M + "iron_pickaxe", M + "iron_ingot", M + "iron_ingot"], 1),
  "face-foreuse-diamant": (foreuse("Face foreuse diamant", "2 kg, 300 W. Deux fois plus vite, et l'obsidienne ne l'arrête pas.", "#6fe6dc", CUIVRE, M + "diamond_pickaxe", 4, 300), [N + "nema17", N + "nema17", N + "coque", M + "diamond_pickaxe", M + "iron_ingot", M + "iron_ingot"], 1),
}
for nom, (f, r, n) in PIECES.items():
    d = f(); t = d["mm"]
    for x in d["boites"]: assert all(0 <= x[i] < x[i + 3] <= t[i] for i in range(3)), (nom, x)
    assert len(d["boites"]) <= 256; (U / f"pieces/{nom}.json").write_text(json.dumps({"etiquettes": [], **d}, ensure_ascii=False) + "\n"); assert all(i[len(N):] in CAT["composants"] for i in r if i.startswith(N)), r
    q = U / f"data/{ID}/recipe/{nom}.json"; q.parent.mkdir(parents=True, exist_ok=True); q.write_text(json.dumps({"type": M + "crafting_shapeless", "category": "misc", "ingredients": [{"item": i} for i in r], "result": {"id": N + "piece", "count": n, "components": {N + "piece": f"{ID}:{nom}"}}}, indent=1) + "\n"); print(f"✓ {nom} : {len(d['boites'])} boîtes")
u = json.loads((U / "univers.json").read_text()); neuf = [c for c in ("chaine@1", "face@1", "tapis@1", "foreuse@1") if c not in u["requis"]]; u["requis"] += neuf
if any(i["univers"] == "neant" for i in u.get("inclus", [])): u["creuser"] = {**u.get("creuser", {}), "neant:neant": False}
(U / "univers.json").write_text(json.dumps(u, ensure_ascii=False, indent=1) + "\n")
