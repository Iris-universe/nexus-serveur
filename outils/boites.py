"""Ce que les pieces-*.py ont en commun : des boîtes en mm, une pièce avec sa recette, un ensemble. Repère : mm depuis le coin, Y en haut, le devant regarde le nord (z 0). Dernier nombre d'une boîte : 1 s'allume, 2 prend la teinte du filament, 3 bouge à part."""
import json, math
from pathlib import Path
N, M = "nexus:", "minecraft:"
CAT = json.loads((Path(__file__).resolve().parent.parent / "mod/src/main/resources/catalogue.json").read_text())
NUIT, BORD, GRIS, CLAIR, ORANGE, CUIVRE, CYAN, OR, VERT, ROUGE, BLEU, BLANC, NOIR = "#1e212c", "#3a3f52", "#8f98b4", "#dfe4f0", "#e07a2c", "#d68e4e", "#40d0e2", "#f0c850", "#58e88c", "#d84a4a", "#3c7ad0", "#eef1f8", "#16181f"
def b(x, y, z, l, h, p, c, m=0): return [round(v, 2) for v in (x, y, z, x + l, y + h, z + p)] + [c] + ([m] if m else [])
def disque(cx, cy, r, z, p, c, n=7, m=0):
    """Un rond vu de face, en n tranches."""
    l = []
    for i in range(n): y = -r + 2 * r * i / n; h = 2 * r / n; k = math.sqrt(max(0, r * r - (y + h / 2) ** 2)); l.append(b(cx - k, cy + y, z, 2 * k, h, p, c, m))
    return l
def boitier(l, h, p, cotes, fond=2, corps=NUIT, bord=BORD):
    """Corps en retrait, arêtes claires, une cale au ras sous chaque connecteur."""
    e = 4 if min(l, h, p) > 24 else 2; o = [b(2, 2, fond, l - 4, h - 4, p - 2 - fond, corps)] + [b(x, 0, z, e, h, e, bord) for x in (0, l - e) for z in (0, p - e)]
    for y in (0, h - e): o += [b(e, y, z, l - 2 * e, e, e, bord) for z in (0, p - e)] + [b(x, y, e, e, e, p - 2 * e, bord) for x in (0, l - e)]
    c = 32 if h >= 64 else h / 2; t = min(16, l, h, p); s = t / 2; X, Y, Z = l / 2 - s, c - s, p / 2 - s
    q = {"nord": ((X, Y, 0, t, t, 2), (l / 2, c, 0)), "sud": ((X, Y, p - 2, t, t, 2), (l / 2, c, p)), "ouest": ((0, Y, Z, 2, t, t), (0, c, p / 2)), "est": ((l - 2, Y, Z, 2, t, t), (l, c, p / 2)), "bas": ((X, 0, Z, t, 2, t), (l / 2, 0, p / 2)), "haut": ((X, h - 2, Z, t, 2, t), (l / 2, h, p / 2))}
    return o + [b(*q[k][0], bord) for k in cotes], [{"vers": k, "ou": list(q[k][1]), "taille": 16} for k in cotes]
def bion(nom, effet, machine, boites, cn, mm, **k): return {"nom": nom, "etat": "idee", "mm": mm, "effet": effet, **({"connecteurs": cn} if cn else {}), **({"machine": machine} if machine else {}), "boites": boites, **k}
def i(*l): return [(N if k in CAT["composants"] else M) + k for k in l]
class Univers:
    def __init__(self, d): self.U = Path(d); self.ID = json.loads((self.U / "univers.json").read_text())["id"]
    def pieces(self, P):
        """nom → (pièce, ce qu'il faut, combien)"""
        for nom, (d, r, n) in P.items():
            t = d["mm"] if isinstance(d["mm"], list) else [d["mm"]] * 3
            for x in d["boites"]: assert all(0 <= x[i] < x[i + 3] <= t[i] for i in range(3)), (nom, x, t)
            assert len(d["boites"]) <= 256 and len(d["effet"]) <= 160, (nom, len(d["boites"]), len(d["effet"])); (self.U / f"pieces/{nom}.json").write_text(json.dumps({"etiquettes": [], **d}, ensure_ascii=False) + "\n")
            q = self.U / f"data/{self.ID}/recipe/{nom}.json"; q.parent.mkdir(parents=True, exist_ok=True); q.write_text(json.dumps({"type": M + "crafting_shapeless", "category": "misc", "ingredients": [{"item": k} for k in r], "result": {"id": N + "piece", "count": n, "components": {N + "piece": f"{self.ID}:{nom}"}}}, indent=1) + "\n"); print(f"✓ {nom} : {len(d['boites'])} boîtes, {len(d['effet'])} signes")
    def p(self, id, x, y, z, rot=8, r=None): return {"id": id if id == "cubion" or id.startswith(("bion_", "face_")) else f"{self.ID}:{id}", "c": [x, y, z], "rot": rot, **({"r": r} if r else {})}
    def ensembles(self, E, rang):
        (self.U / "ensembles").mkdir(exist_ok=True)
        for n, (k, e) in enumerate(E.items()): (self.U / f"ensembles/{k}.json").write_text(json.dumps({"rang": rang + n, **e}, ensure_ascii=False, separators=(",", ":")).replace('{"o":', '\n {"o":') + "\n"); print(f"✓ ensemble {k}")
    def regler(self, f): q = self.U / "univers.json"; u = json.loads(q.read_text()); f(u); q.write_text(json.dumps(u, ensure_ascii=False, indent=1) + "\n")
    def requis(self, *c): self.regler(lambda u: u["requis"].extend(x for x in c if x not in u["requis"]))
