"""De quoi dessiner une pièce d'univers en boîtes, et l'écrire avec sa recette. Commun aux pieces-radio.py et suivants.
Repère : mm depuis le coin, Y en haut, nord = z 0. Dernier nombre d'une boîte : 1 s'allume."""
import json, math
from pathlib import Path
N, M = "nexus:", "minecraft:"
CAT = json.loads((Path(__file__).resolve().parent.parent / "mod/src/main/resources/catalogue.json").read_text())
NUIT, BORD, GRIS, CLAIR, ORANGE, CUIVRE, CYAN, VERT, ROUGE, OR, BLEU, PCB = "#1e212c", "#3a3f52", "#8f98b4", "#dfe4f0", "#e07a2c", "#d68e4e", "#40d0e2", "#58e88c", "#d84a4a", "#e2b450", "#3c6ae0", "#1c5c46"
def b(x, y, z, l, h, p, c, m=0): return [round(v, 1) for v in (x, y, z, x + l, y + h, z + p)] + [c] + ([m] if m else [])
def rond(cx, cz, y, h, r, c, n=4, m=0):
    """Un disque à plat en n bandes emboîtées."""
    l = []
    for i in range(n): a, d = r * math.cos((i + .5) * math.pi / 2 / n), r * math.sin((i + .5) * math.pi / 2 / n); l.append(b(cx - a, y + i * .02, cz - d, 2 * a, h - i * .04, 2 * d, c, m))
    return l
def clip(vers, x, y, z): return {"vers": vers, "ou": [x, y, z], "taille": 16}
def coque(l, h, p, cotes, c=32, teinte=NUIT):
    """Un boîtier de bion : corps en retrait de 2, arêtes claires, une cale au ras là où il a un connecteur, de côté toujours à 32 mm de haut."""
    o = [b(2, 2, 2, l - 4, h - 4, p - 4, teinte)] + [b(x, 0, z, 5, h, 5, BORD) for x in (0, l - 5) for z in (0, p - 5)]
    for y in (0, h - 5): o += [b(5, y, z, l - 10, 5, 5, BORD) for z in (0, p - 5)] + [b(x, y, 5, 5, 5, p - 10, BORD) for x in (0, l - 5)]
    X, Y, Z = l / 2 - 8, c - 8, p / 2 - 8
    pose = {"nord": ((X, Y, 0, 16, 16, 2), (l / 2, c, 0)), "sud": ((X, Y, p - 2, 16, 16, 2), (l / 2, c, p)), "ouest": ((0, Y, Z, 2, 16, 16), (0, c, p / 2)), "est": ((l - 2, Y, Z, 2, 16, 16), (l, c, p / 2)), "bas": ((X, 0, Z, 16, 2, 16), (l / 2, 0, p / 2)), "haut": ((X, h - 2, Z, 16, 2, 16), (l / 2, h, p / 2))}
    return o + [b(*pose[c][0], BORD) for c in cotes], [clip(c, *pose[c][1]) for c in cotes]
def requis(U, *caps):
    """L'univers a besoin de ces capacités du mod."""
    f = U / "univers.json"; u = json.loads(f.read_text()); n = [c for c in caps if c not in u["requis"]]
    if n: u["requis"] += n; f.write_text(json.dumps(u, ensure_ascii=False, indent=1) + "\n")
def ecrire(U, pieces):
    """pieces : nom → (fonction, ingrédients, combien) ; un ingrédient « @nom » est une pièce de l'univers."""
    ID = json.loads((U / "univers.json").read_text())["id"]
    def ing(i): return {"type": "neoforge:components", "items": N + "piece", "components": {N + "piece": f"{ID}:{i[1:]}"}, "strict": False} if i[0] == "@" else {"item": i}
    for nom, (f, r, *n) in pieces.items():
        d = f(); t = d["mm"] if isinstance(d["mm"], list) else [d["mm"]] * 3
        for x in d["boites"]:
            assert all(-.05 <= x[i] < x[i + 3] <= t[i] + .05 for i in range(3)), (nom, x)
            for i in range(3): x[i], x[i + 3] = max(0, x[i]), min(t[i], x[i + 3])
        assert len(d["boites"]) <= 256 and len(d["effet"]) <= 160, (nom, len(d["boites"]), len(d["effet"])); assert not r or len(r) <= 9 and all(i[len(N):] in CAT["composants"] for i in r if i.startswith(N)), r
        F = U / f"pieces/{nom}.json"; assert not F.exists() or json.loads(F.read_text())["nom"] == d["nom"], f"{nom} existe déjà : {json.loads(F.read_text())['nom']}"
        F.write_text(json.dumps({"etiquettes": [], "etat": "idee", **d}, ensure_ascii=False) + "\n")
        if not r: print(f"✓ {nom} : {len(d['boites'])} boîtes, sans recette"); continue
        q = U / f"data/{ID}/recipe/{nom}.json"; q.parent.mkdir(parents=True, exist_ok=True); q.write_text(json.dumps({"type": M + "crafting_shapeless", "category": "misc", "ingredients": [ing(i) for i in r], "result": {"id": N + "piece", "count": n[0] if n else 1, "components": {N + "piece": f"{ID}:{nom}"}}}, indent=1) + "\n")
        print(f"✓ {nom} : {len(d['boites'])} boîtes")
