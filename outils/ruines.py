"""Les ruines du nexus dans le monde de base : antenne abandonnée, atelier en ruine, cubion géant à demi enterré, portail éteint. Écrites en .nbt, appelées par ressources.py.
Rares, posées sur la surface des chunks neufs ; seulement des pièces du mod, donc pareil en solo et sur tous les serveurs. Chacune a de quoi servir : à réparer, à démonter, ou dans son tonneau."""
import gzip, math, random, struct
NORD, SUD, OUEST, EST, HAUT, BAS = 8, 12, 16, 20, 4, 0
def st(x): b = x.encode(); return struct.pack(">H", len(b)) + b
def tag(v):
    if isinstance(v, tuple) and v[0] == "o": return 7, struct.pack(">i", len(v[1])) + bytes(x & 255 for x in v[1])   # des octets
    if isinstance(v, tuple) and v[0] == "i": return 11, struct.pack(f">i{len(v[1])}i", len(v[1]), *v[1])   # des entiers
    if isinstance(v, tuple) and v[0] == "b": return 1, bytes([v[1] & 255])
    if isinstance(v, tuple) and v[0] == "l": return 4, struct.pack(">q", v[1])
    if isinstance(v, int): return 3, struct.pack(">i", v)
    if isinstance(v, str): return 8, st(v)
    if isinstance(v, dict): return 10, b"".join(bytes([tag(x)[0]]) + st(k) + tag(x)[1] for k, x in v.items()) + b"\0"
    t = [tag(x) for x in v]; return 9, bytes([t[0][0] if t else 0]) + struct.pack(">i", len(t)) + b"".join(x[1] for x in t)
def B(n, **p): return ("minecraft:" + n if ":" not in n else n, {k: str(v).lower() for k, v in p.items()}, None)
def tonneau(t): return ("minecraft:barrel", {"facing": "up", "open": "false"}, {"id": "minecraft:barrel", "LootTable": "nexus:ruines/" + t, "LootTableSeed": ("l", 0)})
def pose(i, x, y, z, r=NORD): return {"id": i, "c": ("o", [x, y, z, r])}
def cadre(*p): return ("nexus:cadre", {}, {"id": "nexus:cadre", "poses": list(p)})
def cubion(x, y, z, *dedans): return [pose("cubion", x, y, z)] + [pose(i, x + a, y + b, z + c, r) for i, a, b, c, r in dedans]

def antenne(r):
    """Un pylône en treillis, plié en haut ; à son pied, la radio qui marchait."""
    b = {}
    for x in range(7):
        for z in range(7):
            if r.random() < .82 and (x - 3) ** 2 + (z - 3) ** 2 < 13: b[x, 0, z] = B(r.choice(("stone_bricks", "cracked_stone_bricks", "mossy_stone_bricks", "polished_andesite")))
    for y in range(1, 17):
        for x, z in ((2, 2), (4, 2), (2, 4), (4, 4)):
            if y < 13 or (x, z) in ((2, 2), (4, 2)) and y < 15: b[x, y, z] = B("iron_bars", north=z == 4 and y % 4 == 0, south=z == 2 and y % 4 == 0, east=x == 2 and y % 4 == 0, west=x == 4 and y % 4 == 0, waterlogged=False)
        if y % 4 == 0:
            for x, z in ((3, 2), (3, 4)): b[x, y, z] = B("iron_bars", east=True, west=True, north=False, south=False, waterlogged=False)
            for x, z in ((2, 3), (4, 3)): b[x, y, z] = B("iron_bars", north=True, south=True, east=False, west=False, waterlogged=False)
            if y < 12: b[3, y, 3] = B(("exposed_copper_grate", "weathered_copper_grate")[y // 4 % 2], waterlogged=False)
    b[3, 12, 3] = B("weathered_cut_copper"); b[3, 13, 3] = B("lightning_rod", facing="up", powered=False, waterlogged=False); b[3, 14, 3] = B("lightning_rod", facing="up", powered=False, waterlogged=False)
    for x in (0, 1, 5, 6): b[x, 10, 3] = B("lightning_rod", facing="west" if x < 3 else "east", powered=False, waterlogged=False)
    for p in ((2, 10, 3), (4, 10, 3)): b[p] = B("weathered_cut_copper")
    b[5, 1, 5] = tonneau("antenne"); b[5, 1, 1] = cadre(*cubion(28, 0, 28, ("bion_radio", 2, 0, 2, NORD)), pose("bion_radio", 14, 0, 10, OUEST)); b[1, 1, 5] = B("weathered_cut_copper_slab", type="bottom", waterlogged=False); b[0, 1, 3] = B("exposed_copper_bulb", lit=False, powered=False)
    return (7, 17, 7), b
def atelier(r):
    """Quatre murs mangés, un établi, des bions restés là."""
    b = {}; mur = ("light_gray_concrete", "light_gray_concrete", "polished_andesite", "cracked_stone_bricks", "mossy_stone_bricks"); L, P = 10, 8
    for x in range(L):
        for z in range(P):
            b[x, 0, z] = B(r.choice(("smooth_stone", "smooth_stone", "polished_andesite", "coarse_dirt", "mossy_cobblestone")))
            if x in (0, L - 1) or z in (0, P - 1):
                h = 4 if (x in (0, L - 1)) and (z in (0, P - 1)) else r.choice((1, 2, 3, 3, 4)) if x < 6 else r.choice((0, 1, 1, 2))
                for y in range(1, h + 1): b[x, y, z] = B(r.choice(mur))
    for y in (1, 2): b.pop((4, y, 0), 0); b.pop((5, y, 0), 0)
    for x, z in ((2, 7), (3, 7)): b[x, 2, z] = B("orange_stained_glass_pane", east=True, west=True, north=False, south=False, waterlogged=False); b[x, 1, z] = B("light_gray_concrete"); b[x, 3, z] = B("light_gray_concrete")
    for x in range(1, 5): b[x, 1, 5 + (x == 4)] = B("smooth_quartz_slab", type="top", waterlogged=False)
    b[4, 1, 6] = tonneau("atelier"); b[4, 1, 5] = B("smooth_quartz_slab", type="top", waterlogged=False)
    b[1, 2, 5] = cadre(*cubion(18, 0, 24, ("bion_interface", 1, 0, 0, NORD)), pose("bion_gyro", 40, 0, 22)); b[2, 2, 5] = cadre(pose("bion_micro", 12, 0, 20, OUEST), pose("bion_lumiere", 34, 0, 30), pose("face_batterie", 44, 0, 10, NORD)); b[3, 2, 5] = cadre(pose("bion_nfc", 20, 0, 20))
    b[1, 1, 1] = B("crafting_table"); b[7, 1, 5] = cadre(*cubion(10, 0, 30), *cubion(32, 0, 18, ("bion_ir", 2, 0, 2, NORD))); b[8, 1, 3] = B("chiseled_copper"); b[2, 1, 2] = B("exposed_copper_grate", waterlogged=False)
    for x in range(1, 6): b[x, 4, 3] = B("spruce_log", axis="x")
    b[3, 3, 3] = B("exposed_copper_bulb", lit=False, powered=False)
    return (L, 5, P), b
def geant(r):
    """Un cubion de quinze blocs tombé du ciel, penché et planté dans la terre : douze barres claires, des faces sombres, une matrice qui luit encore. Une brèche au sud, au ras du sol, et dedans un plancher de terre."""
    b = {}; N, S, R = 21, 8, 7.5; m = (N - 1) / 2; ax, az = math.radians(17), math.radians(13); sol = S - 1
    for x in range(N):
        for y in range(N):
            for z in range(N):
                X, Y, Z = x - m, y - m, z - m; Y, Z = Y * math.cos(ax) + Z * math.sin(ax), Z * math.cos(ax) - Y * math.sin(ax); X, Y = X * math.cos(az) + Y * math.sin(az), Y * math.cos(az) - X * math.sin(az)
                d = sorted(R - abs(v) for v in (X, Y, Z))
                if d[0] < 0: continue
                if d[1] < 2: b[x, y, z] = B("quartz_block" if r.random() < .8 else "calcite" if r.random() < .6 else "diorite")
                elif d[0] < 1.25:
                    u, v = X + 5, Y + 5
                    if Z < 0 and R + Z < 1.25 and u % 3 < 1.9 and v % 3 < 1.9 and 0 <= u < 11 and 0 <= v < 11: b[x, y, z] = B("ochre_froglight" if (u // 3 + v // 3) % 4 == 1 else "verdant_froglight", axis="y") if (u // 3 * 5 + v // 3 * 3) % 7 else B("gray_stained_glass")
                    else: b[x, y, z] = B(r.choice(("gray_concrete", "gray_concrete", "gray_concrete", "cyan_terracotta", "deepslate_tiles")))
                elif y <= sol: b[x, y, z] = B(r.choice(("coarse_dirt", "rooted_dirt", "gravel", "moss_block")) if y == sol else "dirt")
                else: b[x, y, z] = B("air")
    M = int(m)
    for x in range(M - 2, M + 3):   # la brèche
        for y in range(sol + 1, sol + 5):
            for z in range(M + 3, N):
                if (x, y, z) in b and abs(x - M) + (y - sol - 1) < 4 + (z % 2): b[x, y, z] = B("air")
    for x, z in ((M - 3, M + 2), (M + 3, M - 2)): b[x, sol, z] = B("verdant_froglight", axis="y")
    f = sol + 1; b[M - 3, f, M - 3] = tonneau("geant"); b[M + 3, f, M - 3] = tonneau("geant"); b[M, f, M - 3] = B("chiseled_copper"); b[M, f + 1, M - 3] = cadre(*cubion(28, 0, 28, ("bion_interface", 1, 0, 0, NORD), ("bion_radio", 2, 0, 4, NORD))); b[M - 2, f, M] = cadre(pose("face_matrice_16", 16, 0, 20))
    return (N, N, N), b, S
def portail(r):
    """Un cadre de portail 3 × 3 dont il manque des blocs. Complété, et branché, il se rallume comme un neuf."""
    b = {}
    for x in range(9):
        for z in range(5):
            if (x - 4) ** 2 / 17 + (z - 2) ** 2 / 5 <= 1: b[x, 0, z] = B(r.choice(("polished_deepslate", "deepslate_tiles", "cracked_deepslate_tiles", "smooth_stone")))
    A = ("nexus:anneau", {"lumiere": "0"}, {"id": "nexus:cadre", "poses": []})
    for x in range(2, 7):
        for y in range(1, 6):
            if (x in (2, 6) or y in (1, 5)) and (x, y) not in ((6, 4), (6, 5), (5, 5), (2, 5)): b[x, y, 2] = A
    b[7, 1, 3] = A; b[8, 1, 1] = B("exposed_copper_bulb", lit=False, powered=False); b[1, 1, 3] = tonneau("portail"); b[0, 1, 2] = B("amethyst_cluster", facing="up", waterlogged=False); b[6, 1, 1] = B("small_amethyst_bud", facing="up", waterlogged=False)
    return (9, 6, 5), b
RUINES = {"antenne": (antenne, 30, 12, 0), "atelier": (atelier, 34, 14, 0), "geant": (geant, 44, 18, -8), "portail": (portail, 40, 16, 0)}   # espacement, écart, décalage en hauteur
def it(n, bas=1, haut=1, poids=1): return {"type": "minecraft:item", "name": n if ":" in n else "nexus:" + n, "weight": poids, "functions": [{"function": "minecraft:set_count", "count": {"type": "minecraft:uniform", "min": bas, "max": haut}}]}
BUTIN = {
 "antenne": [(1, [it("radio_rx"), it("radio_tx")]), (3, [it("etain_brut", 2, 5, 3), it("minecraft:copper_ingot", 3, 8, 3), it("cable", 2, 6, 2), it("xiao_c3", 1, 1, 1)])],
 "atelier": [(2, [it("xiao_s3"), it("xiao_c3", 1, 2, 2), it("pico"), it("led", 1, 3, 2), it("micro"), it("gyro")]), (3, [it("coque", 2, 6, 3), it("aimant", 2, 8, 3), it("lingot_etain", 1, 4, 2), it("vis_m2", 4, 12, 2), it("minecraft:bread", 1, 3)])],
 "geant": [(2, [it("lingot_neodyme", 2, 5, 2), it("lingot_lithium", 2, 5, 2), it("silicium", 2, 6, 2), it("batterie", 1, 2)]), (1, [it("face_matrice"), it("face_rgb"), it("bion_lumiere"), it("cubion")])],
 "portail": [(1, [it("anneau", 2, 4)]), (2, [it("minecraft:ender_pearl", 1, 2, 2), it("batterie", 1, 2, 2), it("neodyme_brut", 1, 4, 2), it("minecraft:amethyst_shard", 2, 6, 2), it("cable", 2, 6, 2)])]}
def structure(p, taille, blocs):
    """Un fichier de structure de Minecraft."""
    pal, l = [], []
    for (x, y, z), (nom, props, nbt) in sorted(blocs.items()):
        e = {"Name": nom, **({"Properties": props} if props else {})}
        if e not in pal: pal.append(e)
        l.append({"pos": [x, y, z], "state": pal.index(e), **({"nbt": nbt} if nbt else {})})
    p.parent.mkdir(parents=True, exist_ok=True); p.write_bytes(gzip.compress(b"\x0a\0\0" + tag({"DataVersion": 3955, "size": list(taille), "palette": pal, "blocks": l, "entities": []})[1], mtime=0))
def faire(js, D):
    for i, (n, (f, espace, ecart, dy)) in enumerate(RUINES.items()):
        for v in range(1 if n == "geant" else 2): structure(D / f"structure/ruines/{n}_{v}.nbt", *f(random.Random(f"{n}{v}"))[:2])   # deux usures différentes
        V = range(1 if n == "geant" else 2)
        js(D / f"worldgen/template_pool/ruines/{n}.json", {"name": f"nexus:ruines/{n}", "fallback": "minecraft:empty", "elements": [{"weight": 1, "element": {"element_type": "minecraft:single_pool_element", "location": f"nexus:ruines/{n}_{v}", "projection": "rigid", "processors": "minecraft:empty"}} for v in V]})
        js(D / f"worldgen/structure/{n}.json", {"type": "minecraft:jigsaw", "biomes": "#nexus:ruines", "step": "surface_structures", "spawn_overrides": {}, "terrain_adaptation": "none" if n == "geant" else "beard_thin", "start_pool": f"nexus:ruines/{n}", "size": 1, "start_height": {"absolute": dy}, "project_start_to_heightmap": "WORLD_SURFACE_WG", "max_distance_from_center": 32, "use_expansion_hack": False})
        js(D / f"worldgen/structure_set/{n}.json", {"structures": [{"structure": f"nexus:{n}", "weight": 1}], "placement": {"type": "minecraft:random_spread", "spacing": espace, "separation": ecart, "salt": 41017 + 977 * i, "exclusion_zone": {"other_set": "minecraft:villages", "chunk_count": 5}}})
        js(D / f"loot_table/ruines/{n}.json", {"type": "minecraft:chest", "pools": [{"rolls": k, "entries": e} for k, e in BUTIN[n]]})
    js(D / "tags/worldgen/biome/ruines.json", {"values": [f"minecraft:{b}" for b in "plains sunflower_plains snowy_plains desert savanna savanna_plateau meadow forest birch_forest flower_forest taiga snowy_taiga old_growth_birch_forest windswept_hills windswept_gravelly_hills badlands stony_shore cherry_grove".split()] + [{"id": "#c:is_plains", "required": False}]})
    js(D / "tags/worldgen/structure/ruines.json", {"values": [f"nexus:{n}" for n in RUINES]})
