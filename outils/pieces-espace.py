#!/usr/bin/env python3
"""La famille espace : propulseurs, magnétocoupleur, viseur d'étoiles, antenne et panneau qui se déplient, face d'amarrage ; l'engin et sa station ; et l'orbite où ils volent.
  pieces-espace.py DOSSIER_UNIVERS
Tailles du catalogue du xerboxion (bions-physiques, catégorie « espace ») quand elles tiennent un connecteur ; aucun plan derrière : « idée ». La roue de réaction et le bouclier thermique viennent de pieces-energie.py."""
import gzip, random, sys
from boites import *
import ruines as R
if len(sys.argv) != 2: raise SystemExit(__doc__)
V = Univers(sys.argv[1]); p = V.p

def propulseur():
    """Une cartouche de gaz, une valve, une tuyère."""
    l = [b(4, 4, 10, 24, 24, 20, NUIT)] + disque(16, 16, 11, 9, 3, GRIS, 7) + disque(16, 16, 5, 5, 4, CLAIR, 5) + disque(16, 16, 7.5, 2.4, 2.8, CLAIR, 7) + disque(16, 16, 9.5, 0, 2.4, GRIS, 7) + disque(16, 16, 7, 0, .1, NOIR, 5)
    l = [x for x in l if x[3] > x[0]] + [b(x, y, 10, 4, 4, 20, BORD) for x in (0, 28) for y in (0, 28)] + [b(0, 12, 14, 4, 8, 12, ORANGE), b(28, 12, 14, 4, 8, 12, ORANGE), b(8, 8, 30, 16, 16, 2, BORD)]
    return bion("Propulseur", "60 g, gaz froid, 60 bouffées. Il souffle, l'engin part à l'opposé, et file sans rien dépenser. Trop faible pour décoller du sol.", {"appui": {"type": "gaz", "watts": 1}}, l, [{"vers": "sud", "ou": [16, 16, 32], "taille": 16}], [32, 32, 32])
def ionique():
    """Un anneau de Hall : le canal brille, la cathode est à côté."""
    l = [b(6, 6, 10, 52, 52, 20, NUIT)] + [b(x, y, 6, 8, 8, 24, BORD) for x in (0, 56) for y in (0, 56)] + disque(32, 32, 27, 6, 4, GRIS, 11) + disque(32, 32, 22, 4.6, 1.4, "#5ad1ff", 11, 1) + disque(32, 32, 13, 3, 1.6, NUIT, 7) + disque(32, 32, 9, 1.6, 1.4, CLAIR, 5) + [b(50, 28, 0, 6, 8, 12, CUIVRE), b(24, 24, 30, 16, 16, 2, BORD)]
    return bion("Propulseur ionique", "300 g, 10 W, sans gaz. Il pousse à peine, mais sans arrêt : lent au départ, le plus rapide ensuite. Dans l'espace seulement.", {"appui": {"type": "ion", "watts": 10}}, l, [{"vers": "sud", "ou": [32, 32, 32], "taille": 16}], [64, 64, 32])
def coupleur():
    """Une bobine de cuivre sur un noyau."""
    l = [b(1, 1, 2, 14, 14, 1.5, BORD), b(1, 1, 28.5, 14, 14, 1.5, BORD), b(6, 6, 0, 4, 4, 32, GRIS)] + [b(2 + .5 * (k % 2), 2 + .5 * (k % 2), 3.5 + 2.5 * k, 12 - (k % 2), 12 - (k % 2), 2.5, CUIVRE if k % 2 else "#b07a3a") for k in range(10)] + [b(2, 0, 10, 12, 2, 12, BORD)]
    return bion("Magnétocoupleur", "30 g, 1 W. Une bobine qui s'appuie sur le champ d'une planète : elle fait tourner l'engin, lentement, sans gaz et sans roue.", {"appui": {"type": "coupleur", "watts": 1}}, l, [{"vers": "bas", "ou": [8, 0, 16], "taille": 16}], [16, 16, 32])
def viseur():
    """Un petit objectif dans un pare-soleil noir."""
    l = [b(2, 2, 16, 28, 28, 14, NUIT)] + [b(x, y, 14, 4, 4, 16, BORD) for x in (0, 28) for y in (0, 28)] + [b(5, 5, 0, 22, 2, 16, NOIR), b(5, 25, 0, 22, 2, 16, NOIR), b(5, 7, 0, 2, 18, 16, NOIR), b(25, 7, 0, 2, 18, 16, NOIR)] + disque(16, 16, 7, 10, 6, BORD, 7) + disque(16, 16, 5, 9.4, .6, "#223a7a", 5) + [b(18, 18, 9, 2, 2, .4, BLANC, 1), b(8, 8, 30, 16, 16, 2, BORD)]
    return bion("Viseur d'étoiles", "40 g. Il lit sa position dans les étoiles : l'engin sait enfin s'arrêter quand tu lâches. Au sol, il donne le cap les nuits claires.", None, l, [{"vers": "sud", "ou": [16, 16, 32], "taille": 16}], [32, 32, 32], mesure={"genre": "etoiles"})
def antenne():
    """Une face, et quatre rubans d'acier roulés sous un cache."""
    l = [b(0, 0, 8, 128, 128, 8, NUIT)] + [b(*q, BORD) for q in ((0, 0, 4, 128, 6, 4), (0, 122, 4, 128, 6, 4), (0, 6, 4, 6, 116, 4), (122, 6, 4, 6, 116, 4))] + disque(64, 64, 20, 5, 3, GRIS, 9) + disque(64, 64, 13, 3, 2, BORD, 7) + [b(x, y, 6, 12, 12, 2, OR) for x in (22, 94) for y in (22, 94)] + [b(58, 100, 6.4, 12, 4, 1.6, VERT, 1)]
    l += [b(0, 0, 0, 122, 5, .6, "#d8c070", 3), b(116, 0, .6, 6, 5, .5, ORANGE, 3)]
    return bion("Antenne déployable", "90 g, 1 W. Quatre rubans pliés sous un cache. Sous tension ils s'ouvrent, et ta manette porte à 256 blocs.", {"watts": 1, "deplie": "tiges"}, l, [{"vers": "sud", "ou": [64, 64, 16], "taille": 64}], [128, 128, 16], face=True)
def panneau():
    """Un panneau et deux ailes à charnières, pliées dessus."""
    def cellules(z, x0, x1, m): return [b(x0 + 4 + k * (x1 - x0 - 6) / 3, y, z, (x1 - x0 - 6) / 3 - 2, 38, .5, "#1c2f6e", m) for k in range(3) for y in (5, 45, 85)]
    l = [b(0, 0, 8, 128, 128, 8, NUIT), b(0, 0, 6, 128, 128, 2, CLAIR)] + cellules(5.5, 0, 128, 0) + [b(x, y, 3, 6, 14, 3, GRIS) for x in (0, 122) for y in (10, 104)]
    l += [b(1, 0, 1.6, 126, 128, 1.4, CLAIR, 3)] + cellules(1.1, 1, 127, 3) + [b(8, 62, .8, 112, 1.4, .3, "#9aa6c4", 3)]
    return bion("Panneau dépliant", "380 g, deux ailes pliées dessus. Au soleil elles s'ouvrent : 12 W, trois fois une face. À plat au sol, tourné n'importe où en orbite.", {"produit": 12, "soleil": True, "deplie": "ailes"}, l, [{"vers": "sud", "ou": [64, 64, 16], "taille": 64}], [128, 128, 16], face=True)
def port():
    """L'anneau androgyne du papier « cubion-docking », réduit à une face de 128 : trois pétales, trois creux, quatre contacts."""
    l = [b(0, 0, 8, 128, 128, 8, NUIT)] + [b(*q, BORD) for q in ((0, 0, 2, 128, 8, 6), (0, 120, 2, 128, 8, 6), (0, 8, 2, 8, 112, 6), (120, 8, 2, 8, 112, 6))]
    n = 28
    for k in range(n):
        a = 2 * math.pi * k / n; x, y = 64 + 42 * math.cos(a), 64 + 42 * math.sin(a); haut = (k * 6 // n) % 2 == 0; l.append(b(x - 5, y - 5, 0 if haut else 4, 10, 10, 8 if haut else 4, CLAIR if haut else GRIS))
    l += disque(64, 64, 30, 7, 1, NOIR, 9) + [b(x, y, .5, 8, 8, 7.5, OR) for x in (14, 106) for y in (14, 106)] + [b(60, 112, 1.2, 8, 4, .8, VERT, 1), b(60, 12, 1.2, 8, 4, .8, ROUGE, 1)]
    return bion("Face d'amarrage", "210 g. Face à une autre, elle s'y cale au millimètre : courant, données et gaz passent. Bouge, et elle lâche. Au sol aussi.", {"amarrage": True}, l, [{"vers": "sud", "ou": [64, 64, 16], "taille": 64}], [128, 128, 16], face=True)
V.pieces({"propulseur": (propulseur(), i("coque", "copper_ingot", "iron_nugget", "charcoal"), 2), "propulseur-ionique": (ionique(), i("coque", "aimant", "aimant", "copper_ingot", "amethyst_shard", "redstone"), 1), "magnetocoupleur": (coupleur(), i("copper_ingot", "iron_nugget", "redstone"), 1),
 "viseur-etoiles": (viseur(), i("coque", "glass", "xiao_c3", "amethyst_shard"), 1), "antenne-deployable": (antenne(), i("coque", "radio_tx", "iron_ingot", "gold_nugget"), 1), "panneau-depliant": (panneau(), i("coque", "glass", "lapis_lazuli", "lapis_lazuli", "quartz", "copper_ingot", "iron_ingot"), 1), "face-amarrage": (port(), i("coque", "aimant", "aimant", "pogo", "iron_ingot"), 1)})

# l'engin : tout sur un cubion au milieu du bloc. 8 vers le nord, 12 le sud, 16 l'ouest, 20 l'est, 4 le haut, 0 le bas
ENGIN = [p("cubion", 28, 28, 28), p("face-amarrage", 28, 28, 27), p("panneau-depliant", 28, 36, 28, 4), p("antenne-deployable", 28, 27, 28, 0), p("pile-18650", 33, 29, 32, 8, "{J:44000}"), p("roue-reaction", 29, 30, 29, 8, "{arret:1b}"),
 p("propulseur-ionique", 30, 30, 36, 12), p("propulseur", 26, 34, 28), p("propulseur", 26, 34, 34, 12), p("propulseur", 26, 31, 31, 16), p("propulseur", 36, 31, 31, 20), p("propulseur", 36, 34, 31, 4), p("propulseur", 36, 28, 31, 0), p("viseur-etoiles", 26, 28, 28, 16)]
STATION = [p("cubion", 28, 28, 1), p("face-amarrage", 28, 28, 0), p("panneau-depliant", 28, 36, 1, 4), p("cubion", 28, 28, 9), p("panneau-depliant", 28, 28, 17, 12), p("pile-lifepo4", 30, 29, 3, 8, "{J:28000}"), p("face-bouclier", 28, 28, 16, 12), p("mat", 28, 0, 1)]
V.ensembles({
 "engin-spatial": {"nom": "Engin spatial", "effet": "En orbite, clique sur un propulseur : tes touches, saut et accroupi le conduisent. Approche un port, il s'y amarre.", "mots": "espace, spatial, fusée, vaisseau, satellite, cubesat, orbite, voler, propulseur, amarrer, space-cubion", "blocs": [{"o": [0, 0, 0], "pieces": ENGIN}]},
 "borne-amarrage": {"nom": "Borne d'amarrage", "effet": "Un port et des panneaux : un engin s'y amarre et refait le plein.", "mots": "espace, amarrage, dock, station, recharge, port, orbite", "blocs": [{"o": [0, 0, 0], "pieces": [x for x in STATION if not x["id"].endswith(":mat")]}]},
}, 80)

# --- l'orbite : rien, une station, une planète dessous ----------------------------------------------------------------------------------------
D = V.U / f"data/{V.ID}"; O = f"{V.ID}:orbite"
def js(f, o): f.parent.mkdir(parents=True, exist_ok=True); f.write_text(json.dumps(o, ensure_ascii=False, indent=1) + "\n")
js(D / "dimension_type/orbite.json", {"ultrawarm": False, "natural": False, "piglin_safe": False, "respawn_anchor_works": False, "bed_works": False, "has_raids": False, "has_skylight": True, "has_ceiling": False, "coordinate_scale": 1.0, "ambient_light": .25, "fixed_time": 2500, "logical_height": 256, "effects": "minecraft:the_end", "infiniburn": "#minecraft:infiniburn_end", "min_y": 0, "height": 256, "monster_spawn_light_level": 0, "monster_spawn_block_light_limit": 0})
js(D / "worldgen/biome/orbite.json", {"has_precipitation": False, "temperature": -1.5, "downfall": 0, "effects": {"sky_color": 0, "fog_color": 0, "water_color": 4159204, "water_fog_color": 329011}, "spawners": {}, "spawn_costs": {}, "carvers": {}, "features": []})
js(D / "dimension/orbite.json", {"type": O, "generator": {"type": "minecraft:flat", "settings": {"biome": O, "layers": [], "features": False, "lakes": False, "structure_overrides": []}}})
def station():
    """Un cubion de quinze blocs dont il ne reste que la charpente, un pont dedans, et deux bornes d'amarrage à son bord."""
    B, S = R.B, 15; t = {}; bord = lambda v: v in (0, S - 1)
    for x in range(S):
        for y in range(S):
            for z in range(S):
                if sum(map(bord, (x, y, z))) >= 2: t[x, y, z] = B("quartz_block") if (x + y + z) % 7 else B("sea_lantern")
    for x in range(1, S - 1):
        for z in range(1, S - 1): t[x, 0, z] = B("light_blue_stained_glass") if 5 <= x <= 9 and 5 <= z <= 9 else B("polished_andesite" if (x + z) % 2 else "smooth_stone")
    pose = lambda q: R.pose(q["id"], *q["c"], q["rot"]) | ({"r": {"arret": 1} if "arret" in q["r"] else {"J": 28000 if "lifepo4" in q["id"] else 44000}} if "r" in q else {})
    borne = [pose(q) for q in STATION]
    for x in (4, 10): t[x, 1, 0] = ("nexus:cadre", {}, {"id": "nexus:cadre", "liens": 2, "poses": borne}); 
    t[7, 1, 1] = ("minecraft:oak_sign", {"rotation": "0", "waterlogged": "false"}, {"id": "minecraft:sign", "front_text": {"messages": [json.dumps(x, ensure_ascii=False) for x in ("Saut : monter", "Accroupi : descendre", "Tout en bas :", "tu rentres chez toi")], "color": "black"}})
    t[1, 1, 13] = ("minecraft:barrel", {"facing": "up", "open": "false"}, {"id": "minecraft:barrel", "LootTable": f"{V.ID}:orbite", "LootTableSeed": ("l", 0)}); t = {(x, y, z + 4): v for (x, y, z), v in t.items()}; t[10, 1, 0] = ("nexus:cadre", {}, {"id": "nexus:cadre", "liens": 2, "poses": [pose(q) for q in ENGIN]}); return (S, S, S + 4), t   # l'engin attend, trois blocs devant son port, le dos tourné
taille, blocs = station(); pal, l = [], []
for (x, y, z), (nom, props, nbt) in sorted(blocs.items()):
    e = {"Name": nom, **({"Properties": props} if props else {})}
    if e not in pal: pal.append(e)
    l.append({"pos": [x, y, z], "state": pal.index(e), **({"nbt": nbt} if nbt else {})})
q = D / "structure/orbite.nbt"; q.parent.mkdir(parents=True, exist_ok=True); q.write_bytes(gzip.compress(b"\x0a\0\0" + R.tag({"DataVersion": 3955, "size": list(taille), "palette": pal, "blocks": l, "entities": []})[1], mtime=0))
def piece(k, n): return {"type": "minecraft:item", "name": "nexus:piece", "functions": [{"function": "minecraft:set_components", "components": {"nexus:piece": f"{V.ID}:{k}"}}, {"function": "minecraft:set_count", "count": n}]}
js(D / "loot_table/orbite.json", {"type": "minecraft:chest", "pools": [{"rolls": 1, "entries": [piece("propulseur", 4)]}, {"rolls": 1, "entries": [piece("face-amarrage", 1)]}, {"rolls": 1, "entries": [piece("viseur-etoiles", 1)]}, {"rolls": 2, "entries": [{"type": "minecraft:item", "name": "minecraft:amethyst_shard", "functions": [{"function": "minecraft:set_count", "count": {"type": "minecraft:uniform", "min": 2, "max": 5}}]}]}]})
def planete():
    """Une boule en 48 boîtes au plus : mers, terres, glaces."""
    r = random.Random(4); l = []; n = 11; e = 100
    for k in range(n):
        y = -e + 2 * e * (k + .5) / n; c = math.sqrt(e * e - y * y); h = e / n
        for a, f in ((.92, .38), (.707, .707), (.38, .92)): l.append([round(-c * a, 1), round(y - h, 1), round(-c * f, 1), round(c * a, 1), round(y + h, 1), round(c * f, 1), "#dfeef8" if k in (0, n - 1) else ("#2b62b8", "#2f6cc4", "#2558a8")[k % 3]])
    while len(l) < 48:
        a, y = r.random() * 6.283, r.uniform(-60, 88); c = math.sqrt(e * e - y * y) * .93; x, z = c * math.cos(a), c * math.sin(a); s = r.uniform(10, 24); l.append([round(v, 1) for v in (x - s, y - s * .5, z - s, x + s, y + s * .5, z + s)] + [r.choice(("#4c9a5a", "#6fae5c", "#b9a467", "#e8f1f7"))])
    return l
NOIRS = {"haut": "#010207", "horizon": "#03060f", "bas": "#04070f", "nuage": "#ffffff", "lueur": "#5aa0ff", "force": .12}
def regle(u):
    u["requis"] += [c for c in ("vol@1",) if c not in u["requis"]]; u.setdefault("dimensions", {})[O] = "Orbite"; u.setdefault("espace", {})[O] = {"champ": True, "quai": [5, 64, 5], "station": {"structure": O, "ou": [0, 63, -4]}}
    u.setdefault("rendus", {})[O] = {"ciel": {"nom": "Orbite", "vide": True, "haut": "#010207", "horizon": "#03060f", "bas": "#04070f", "etoiles": 1800, "etoile": "#f4f8ff", "nuages": False, "heures": {"jour": NOIRS, "nuit": NOIRS}, "soleil": {"couleur": "#fff6dc", "taille": 9}, "formes": {"planete": planete()}, "silhouettes": [{"forme": "planete", "ou": [260, -640, -420], "taille": 600, "tour": .25, "penche": 18}]}}
if V.ID == "essai": V.requis("vol@1")
else: V.regler(regle)
