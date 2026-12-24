#!/usr/bin/env python3
"""La salle des vieux ordinateurs : une ruine de l'univers, avec des tours et des portables usés à démonter.
  ruines-ordi.py DOSSIER_UNIVERS        (après pieces-ordi.py et ensembles.py)
Elle vit dans data/ de l'univers, pas dans le mod : ses pièces viennent de lui. Rien n'y marche tel quel : il manque toujours une pièce, qu'un autre a."""
import json, random, sys
from pathlib import Path
if len(sys.argv) != 2: raise SystemExit(__doc__)
sys.path.insert(0, str(Path(__file__).resolve().parent)); import ruines; from ruines import B, cadre
U = Path(sys.argv[1]); ID = json.loads((U / "univers.json").read_text())["id"]; D = U / f"data/{ID}"; I = lambda n: f"{ID}:{n}"
COMPLET = [q for q in json.loads((U / "ensembles/ordinateur-complet.json").read_text())["blocs"][1]["pieces"]]
def nbt(q, use=False):
    r = {"r": {"use": ("b", 1)}} if use else {}
    return {"id": q["id"], **({"mm": ("i", [*q["mm"], q["rot"]])} if "mm" in q else {"c": ("o", [*q["c"], q["rot"]])}), **r}
def tour(sans, usees=(), dx=0):
    """La tour de l'ensemble, sans certaines pièces ; elle n'a ni câble ni batterie."""
    l, vus = [], set()
    for q in COMPLET:
        n = q["id"].split(":")[1]
        if n in ("cable-usb-c", "secteur", "batterie", *sans) or n == "memoire-32" and n in vus: continue
        vus.add(n); q = dict(q)
        if n == "processeur-50": q["id"] = I("processeur-25")
        if n == "memoire-32": q["id"] = I("memoire-16"); q["mm"] = [q["mm"][0], q["mm"][1], q["mm"][2]]
        l.append(nbt(q, n in usees))
    return cadre(*l)
def pose(n, x, y, z, rot=8, use=False): return nbt({"id": I(n), "c": [x, y, z], "rot": rot}, use)
def salle(r):
    b = {}; L, P = 11, 8; mur = ("light_gray_concrete", "white_concrete", "light_gray_concrete", "cracked_stone_bricks", "polished_diorite")
    for x in range(L):
        for z in range(P):
            b[x, 0, z] = B(r.choice(("smooth_stone", "smooth_stone", "light_gray_concrete", "polished_andesite", "moss_block")))
            if x in (0, L - 1) or z in (0, P - 1):
                h = 4 if x in (0, L - 1) and z in (0, P - 1) else r.choice((2, 3, 4, 4)) if z else r.choice((0, 1, 1, 3))
                for y in range(1, h + 1): b[x, y, z] = B(r.choice(mur))
    for y in (1, 2): b.pop((5, y, 0), 0); b.pop((6, y, 0), 0)
    for x in range(1, L - 1): b[x, 1, 6] = B("smooth_quartz_slab", type="top", waterlogged=False)
    for x in (2, 6, 8): b[x, 1, 5] = B("light_gray_carpet")
    b[1, 2, 6] = cadre(pose("ecran-24", 15, 0, 36, use=False)); b[2, 2, 6] = tour(("ssd-64", "ventirad", "carte-wifi", "carte-graphique"), ("memoire-32", "processeur-50"))
    b[4, 2, 6] = cadre(pose("clavier-ordi", 18, 0, 19)); b[5, 2, 6] = tour(("memoire-32", "tour-panneau", "carte-graphique", "ventilateur-120"), ("processeur-50",))
    b[7, 2, 6] = cadre(pose("portable", 20, 0, 24, use=True)); b[8, 2, 6] = tour(("alimentation", "carte-wifi", "ssd-64"), ("carte-graphique", "memoire-32")); b[9, 2, 6] = cadre(pose("souris-ordi", 20, 0, 20), pose("memoire-16", 40, 0, 30, use=True))
    b[1, 1, 3] = cadre(pose("disque-dur-128", 20, 0, 20), pose("alimentation", 40, 0, 20)); b[9, 1, 2] = ("minecraft:barrel", {"facing": "up", "open": "false"}, {"id": "minecraft:barrel", "LootTable": I("salle-ordi"), "LootTableSeed": ("l", 0)})
    b[1, 3, 6] = B("cobweb"); b[9, 3, 6] = B("cobweb"); b[3, 1, 1] = B("cobweb"); b[5, 4, 6] = B("iron_bars", east=True, west=True, north=False, south=False, waterlogged=False)
    return (L, 5, P), b
def js(p, d): p.parent.mkdir(parents=True, exist_ok=True); p.write_text(json.dumps(d, ensure_ascii=False, indent=1) + "\n")
for v in range(2): ruines.structure(D / f"structure/salle-ordi_{v}.nbt", *salle(random.Random(f"ordi{v}")))
js(D / "worldgen/template_pool/salle-ordi.json", {"name": I("salle-ordi"), "fallback": "minecraft:empty", "elements": [{"weight": 1, "element": {"element_type": "minecraft:single_pool_element", "location": I(f"salle-ordi_{v}"), "projection": "rigid", "processors": "minecraft:empty"}} for v in range(2)]})
js(D / "worldgen/structure/salle-ordi.json", {"type": "minecraft:jigsaw", "biomes": "#nexus:ruines", "step": "surface_structures", "spawn_overrides": {}, "terrain_adaptation": "beard_thin", "start_pool": I("salle-ordi"), "size": 1, "start_height": {"absolute": 0}, "project_start_to_heightmap": "WORLD_SURFACE_WG", "max_distance_from_center": 32, "use_expansion_hack": False})
js(D / "worldgen/structure_set/salle-ordi.json", {"structures": [{"structure": I("salle-ordi"), "weight": 1}], "placement": {"type": "minecraft:random_spread", "spacing": 32, "separation": 13, "salt": 46901, "exclusion_zone": {"other_set": "minecraft:villages", "chunk_count": 5}}})
def it(n, poids=1, use=False): return {"type": "minecraft:item", "name": "nexus:piece", "weight": poids, "functions": [{"function": "minecraft:set_components", "components": {"nexus:piece": I(n), **({"nexus:donnees": {"r": {"use": True}}} if use else {})}}]}
js(D / "loot_table/salle-ordi.json", {"type": "minecraft:chest", "pools": [{"rolls": 1, "entries": [it("ssd-64", 3), it("disque-dur-128", 1), it("batterie-portable", 2)]}, {"rolls": 2, "entries": [it("memoire-16", 4, True), it("memoire-32", 2), it("memoire-portable-32", 2, True), it("carte-wifi", 1), it("ventirad", 2)]}, {"rolls": 2, "entries": [it("cable-usb-c", 3), it("souris-ordi", 1), {"type": "minecraft:item", "name": "minecraft:redstone", "weight": 2}]}]})
# démonter jusqu'au bout : des vieilles cartes, une puce ou de l'étain pour les bions
def recup(de, vers, n): js(D / f"recipe/recup-{de}.json", {"type": "minecraft:crafting_shapeless", "category": "misc", "ingredients": [{"type": "neoforge:components", "items": "nexus:piece", "components": {"nexus:piece": I(de)}, "strict": False}], "result": {"id": vers, "count": n}})
for de, vers, n in (("carte-mere", "nexus:pogo", 1), ("processeur-25", "nexus:xiao_c3", 1), ("processeur-50", "nexus:xiao_c3", 1), ("carte-graphique", "nexus:etain_brut", 2), ("carte-wifi", "nexus:xiao_c3", 1), ("alimentation", "minecraft:copper_ingot", 2)): recup(de, vers, n)
print("✓ salle des vieux ordinateurs, et six pièces à récupérer")
