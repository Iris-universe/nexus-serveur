"""Les minerais du nexus : étain, lithium, néodyme, et le silicium qu'on fond. Textures, modèles, étiquettes c:, butin, recettes et place sous terre. Appelé par ressources.py.
Où : « place » = [par chunk, taille du filon, y le plus bas, y le plus haut] ; en triangle, le plus au milieu. Vrai pour les chunks neufs seulement."""
import random
from PIL import Image, ImageDraw
# couleur sombre, moyenne, claire, éclat ; le nom de l'étiquette c: ; où ; l'outil qu'il faut ; ce qu'on fond ; ce qui sort de la fonte
M = {
 "etain": {"fr": "étain", "en": "Tin", "c": "tin", "t": ((92, 104, 118), (150, 168, 184), (206, 220, 230), (240, 250, 255)), "place": [(10, 9, -16, 96)], "outil": "stone", "vrai": "Cassitérite. La soudure, c'est surtout de l'étain."},
 "lithium": {"fr": "lithium", "en": "Lithium", "c": "lithium", "t": ((130, 60, 104), (206, 112, 160), (244, 176, 206), (255, 226, 240)), "place": [(6, 6, -40, 48)], "outil": "iron", "vrai": "Spodumène rose. Ce qui voyage dans une batterie."},
 "neodyme": {"fr": "néodyme", "en": "Neodymium", "c": "neodymium", "t": ((44, 92, 100), (52, 168, 160), (96, 230, 208), (206, 255, 246)), "place": [(5, 5, -80, 16)], "outil": "iron", "vrai": "Avec du fer et du bore : les aimants les plus forts."},
}
def faire(js, sauver, A, D, fr, en, S):
    C = S / "data/c/tags"; MC = S / "data/minecraft/tags"; tags = {}
    def tag(p, *v): tags.setdefault(p, []).extend(v)
    # la pierre d'origine reste celle du jeu : on ne dessine que le minerai, par-dessus son modèle, en deux couches (mate, et les éclats qui se voient dans le noir)
    for k, m in M.items():
        s, y, c, e = m["t"]; r = random.Random(k); mat = Image.new("RGBA", (16, 16), (0, 0, 0, 0)); vif = mat.copy(); a, v = ImageDraw.Draw(mat), ImageDraw.Draw(vif)
        for cx, cz in {"etain": ((3, 3), (11, 2), (6, 9), (13, 11), (2, 13)), "lithium": ((4, 4), (12, 5), (7, 11), (13, 13)), "neodyme": ((4, 3), (11, 6), (4, 11), (11, 13))}[k]:
            if k == "etain":   # des grains ronds
                a.rectangle((cx - 1, cz - 1, cx + 1, cz + 1), fill=y); a.line((cx - 1, cz + 2, cx + 1, cz + 2), fill=s); a.line((cx + 2, cz, cx + 2, cz + 1), fill=s); a.point(((cx, cz - 1), (cx - 1, cz)), fill=c); v.point((cx, cz), fill=e); v.point((cx - 1, cz - 1), fill=c)
            elif k == "lithium":   # des lames couchées
                for i in range(-2, 3): a.line((cx + i, cz - i // 2 - 1, cx + i, cz - i // 2 + 1), fill=y); a.point((cx + i, cz - i // 2 + 1), fill=s); a.point((cx + i, cz - i // 2 - 1), fill=c)
                v.line((cx - 1, cz, cx + 1, cz - 1), fill=c); v.point((cx, cz), fill=e)
            else:   # des cubes, comme de petits aimants
                a.rectangle((cx - 2, cz - 2, cx + 1, cz + 1), fill=y); a.line((cx - 2, cz + 1, cx + 1, cz + 1), fill=s); a.line((cx + 1, cz - 2, cx + 1, cz + 1), fill=s); a.line((cx - 2, cz - 2, cx + 1, cz - 2), fill=c); v.rectangle((cx - 1, cz - 1, cx, cz), fill=c); v.point((cx - 1, cz - 1), fill=e)
        sauver(mat, f"minerai_{k}_mat"); sauver(vif, f"minerai_{k}_vif")
        F = ("north", "south", "west", "east", "down", "up")
        for suffixe, dessous, bout, nf, ne in (("", "minecraft:block/stone", "minecraft:block/stone", "Minerai de ", " ore"), ("_profond", "minecraft:block/deepslate", "minecraft:block/deepslate_top", "Minerai profond de ", " deepslate ore")):
            n = f"minerai_{k}{suffixe}"; cube = lambda t, **x: {"from": [0, 0, 0], "to": [16, 16, 16], "faces": {f: {"texture": t if not (t == "#r" and f in ("up", "down")) else "#b", "uv": [0, 0, 16, 16], "cullface": f} for f in F}, **x}
            js(A / f"models/block/{n}.json", {"parent": "minecraft:block/block", "render_type": "minecraft:cutout_mipped", "textures": {"r": dessous, "b": bout, "m": f"nexus:block/minerai_{k}_mat", "v": f"nexus:block/minerai_{k}_vif", "particle": dessous}, "elements": [cube("#r"), cube("#m"), cube("#v", shade=False, neoforge_data={"block_light": 9, "sky_light": 9})]})
            js(A / f"blockstates/{n}.json", {"variants": {"": {"model": f"nexus:block/{n}"}}}); js(A / f"models/item/{n}.json", {"parent": f"nexus:block/{n}"})
            nom = m["fr"]; fr[f"block.nexus.{n}"] = (nf[:-3] + "d'" if nom[0] in "éaeiou" else nf) + nom; en[f"block.nexus.{n}"] = ("Deepslate " if suffixe else "") + m["en"] + " Ore"
            soie = {"condition": "minecraft:match_tool", "predicate": {"predicates": {"minecraft:enchantments": [{"enchantments": "minecraft:silk_touch", "levels": {"min": 1}}]}}}
            js(D / f"loot_table/blocks/{n}.json", {"type": "minecraft:block", "pools": [{"rolls": 1, "entries": [{"type": "minecraft:alternatives", "children": [{"type": "minecraft:item", "name": f"nexus:{n}", "conditions": [soie]}, {"type": "minecraft:item", "name": f"nexus:{k}_brut", "functions": [{"function": "minecraft:apply_bonus", "enchantment": "minecraft:fortune", "formula": "minecraft:ore_drops"}, {"function": "minecraft:explosion_decay"}]}]}]}]})
            for g in ("block", "item"): tag(f"c:{g}/ores/{m['c']}", f"nexus:{n}"); tag(f"c:{g}/ores_in_ground/{'deepslate' if suffixe else 'stone'}", f"nexus:{n}"); tag(f"c:{g}/ore_rates/singular", f"nexus:{n}")
            tag("minecraft:block/mineable/pickaxe", f"nexus:{n}"); tag(f"minecraft:block/needs_{m['outil']}_tool", f"nexus:{n}")
        for g in ("block", "item"): tag(f"c:{g}/ores", f"#c:ores/{m['c']}")
        # le brut et le lingot
        b = Image.new("RGBA", (16, 16), (0, 0, 0, 0)); d = ImageDraw.Draw(b); d.polygon(((3, 6), (6, 3), (11, 3), (13, 7), (12, 12), (7, 13), (3, 11)), fill=y, outline=s); d.polygon(((5, 6), (7, 4), (10, 4), (9, 7), (6, 8)), fill=c); d.point(((7, 5), (8, 5), (10, 9)), fill=e); d.line((6, 11, 10, 11), fill=s); sauver(b, f"{k}_brut", "item")
        b = Image.new("RGBA", (16, 16), (0, 0, 0, 0)); d = ImageDraw.Draw(b); d.polygon(((1, 10), (4, 5), (14, 3), (14, 8), (11, 12), (2, 13)), fill=y, outline=s); d.polygon(((2, 9), (5, 5), (13, 4), (11, 8)), fill=c); d.line((4, 7, 11, 5), fill=e); d.line((11, 8, 11, 11), fill=s); sauver(b, f"lingot_{k}", "item")
        for n, f, x, t in ((f"{k}_brut", ("Étain" if k == "etain" else m["fr"].capitalize()) + " brut", "Raw " + m["en"], "raw_materials"), (f"lingot_{k}", "Lingot " + ("d'" if k == "etain" else "de ") + m["fr"], m["en"] + " Ingot", "ingots")):
            js(A / f"models/item/{n}.json", {"parent": "minecraft:item/generated", "textures": {"layer0": f"nexus:item/{n}"}}); fr[f"item.nexus.{n}"] = f; en[f"item.nexus.{n}"] = x; tag(f"c:item/{t}/{m['c']}", f"nexus:{n}"); tag(f"c:item/{t}", f"#c:{t}/{m['c']}")
        for sorte, temps in (("smelting", 200), ("blasting", 100)):
            for quoi in ("raw_materials", "ores"): js(D / f"recipe/{sorte}_{k}_{quoi}.json", {"type": f"minecraft:{sorte}", "category": "misc", "group": f"lingot_{k}", "ingredient": {"tag": f"c:{quoi}/{m['c']}"}, "result": {"id": f"nexus:lingot_{k}"}, "experience": .7, "cookingtime": temps})
        for i, (n, taille, bas, haut) in enumerate(m["place"]):
            js(D / f"worldgen/configured_feature/minerai_{k}.json", {"type": "minecraft:ore", "config": {"size": taille, "discard_chance_on_air_exposure": 0, "targets": [{"target": {"predicate_type": "minecraft:tag_match", "tag": "minecraft:stone_ore_replaceables"}, "state": {"Name": f"nexus:minerai_{k}"}}, {"target": {"predicate_type": "minecraft:tag_match", "tag": "minecraft:deepslate_ore_replaceables"}, "state": {"Name": f"nexus:minerai_{k}_profond"}}]}})
            js(D / f"worldgen/placed_feature/minerai_{k}.json", {"feature": f"nexus:minerai_{k}", "placement": [{"type": "minecraft:count", "count": n}, {"type": "minecraft:in_square"}, {"type": "minecraft:height_range", "height": {"type": "minecraft:trapezoid", "min_inclusive": {"absolute": bas}, "max_inclusive": {"absolute": haut}}}, {"type": "minecraft:biome"}]})
    js(D / "neoforge/biome_modifier/minerais.json", {"type": "neoforge:add_features", "biomes": "#minecraft:is_overworld", "features": [f"nexus:minerai_{k}" for k in M], "step": "underground_ores"})
    # le silicium : du sable ou du quartz, au haut fourneau
    b = Image.new("RGBA", (16, 16), (0, 0, 0, 0)); d = ImageDraw.Draw(b); d.ellipse((1, 2, 14, 13), fill=(70, 76, 104), outline=(40, 44, 64)); [d.line((x, 4, x, 11), fill=(96, 104, 140)) for x in (4, 7, 10)]; [d.line((3, z, 12, z), fill=(96, 104, 140)) for z in (5, 8, 11)]; d.line((4, 6, 8, 3), fill=(176, 150, 236)); d.line((5, 8, 11, 4), fill=(110, 214, 220)); sauver(b, "silicium", "item")
    js(A / "models/item/silicium.json", {"parent": "minecraft:item/generated", "textures": {"layer0": "nexus:item/silicium"}}); fr["item.nexus.silicium"] = "Plaquette de silicium"; en["item.nexus.silicium"] = "Silicon wafer"; tag("c:item/silicon", "nexus:silicium")
    js(D / "recipe/silicium_quartz.json", {"type": "minecraft:blasting", "category": "misc", "ingredient": {"tag": "c:gems/quartz"}, "result": {"id": "nexus:silicium", "count": 2}, "experience": .3, "cookingtime": 200}); js(D / "recipe/silicium_sable.json", {"type": "minecraft:blasting", "category": "misc", "ingredient": {"tag": "c:sands"}, "result": {"id": "nexus:silicium"}, "experience": .1, "cookingtime": 300})
    # ce qu'on en fait : les composants, sans passer par le magasin
    I = {"etain": {"tag": "c:ingots/tin"}, "lithium": {"tag": "c:ingots/lithium"}, "neodyme": {"tag": "c:ingots/neodymium"}, "si": {"tag": "c:silicon"}, "cuivre": {"tag": "c:ingots/copper"}, "fer": {"tag": "c:ingots/iron"}, "pfer": {"tag": "c:nuggets/iron"}, "por": {"tag": "c:nuggets/gold"}, "red": {"tag": "c:dusts/redstone"}, "verre": {"tag": "c:glass_blocks/cheap"}, "papier": {"item": "minecraft:paper"}, "vert": {"tag": "c:dyes/green"}, "noir": {"tag": "c:dyes/black"}}
    for n, ing, nb in (("aimant", "neodyme fer red", 8), ("batterie", "lithium cuivre fer papier", 2), ("xiao_c3", "si cuivre etain red pfer", 1), ("xiao_s3", "si si cuivre etain red pfer por", 1), ("pico", "si cuivre etain red vert", 1), ("esp32", "si cuivre etain red pfer pfer", 1), ("led", "si cuivre etain verre", 1), ("pogo", "etain cuivre por", 2)):
        js(D / f"recipe/matiere_{n}.json", {"type": "minecraft:crafting_shapeless", "category": "misc", "ingredients": [I[x] for x in ing.split()], "result": {"id": f"nexus:{n}", "count": nb}})
    for p, v in tags.items():
        ns, r = p.split(":"); js((C if ns == "c" else MC) / f"{r}.json", {"values": list(dict.fromkeys(v))})
