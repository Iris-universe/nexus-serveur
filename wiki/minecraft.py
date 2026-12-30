"""Les ingrédients de Minecraft : leur nom en français, et une petite forme dessinée ici (aucune image de Mojang)."""
G = {  # forme, couleur
 "lingot": lambda c, d: [[-44, -14, -22, 44, 14, 22, c, 0], [-36, 14, -16, 36, 18, 16, d, 0]],
 "pepite": lambda c, d: [[-18, -14, -14, 14, 12, 14, c, 0], [-6, 12, -8, 18, 20, 8, d, 0]],
 "poudre": lambda c, d: [[-40, -20, -30, 40, -8, 30, c, 0], [-26, -8, -20, 26, 4, 20, d, 0], [-10, 4, -10, 12, 14, 8, c, 0]],
 "bloc": lambda c, d: [[-46, -46, -46, 46, 46, 46, c, 0], [-38, -38, -47, 38, 38, -46, d, 0], [-47, -38, -38, -46, 38, 38, d, 0], [-38, 46, -38, 38, 47, 38, d, 0]],
 "gemme": lambda c, d: [[-16, -40, -16, 16, 40, 16, c, 0], [-28, -22, -10, 28, 20, 10, d, 0]],
 "plaque": lambda c, d: [[-46, -46, -5, 46, 46, 5, c, 0], [-38, -38, -6, 38, 38, -5, d, 0]],
 "feuille": lambda c, d: [[-36, -46, -2, 36, 46, 2, c, 0], [-26, 24, -3, 26, 28, -2, d, 0], [-26, 8, -3, 26, 12, -2, d, 0], [-26, -8, -3, 10, -4, -2, d, 0]],
 "baton": lambda c, d: [[-6, -50, -6, 6, 50, 6, c, 0], [-7, 30, -7, 7, 50, 7, d, 0]],
 "boule": lambda c, d: [[-26, -34, -26, 26, 34, 26, c, 0], [-34, -26, -26, 34, 26, 26, c, 0], [-26, -26, -34, 26, 26, 34, d, 0]],
 "barres": lambda c, d: [[x, -46, -4, x + 8, 46, 4, c if i % 2 else d, 0] for i, x in enumerate((-46, -24, -4, 16, 38))],
 "outil": lambda c, d: [[-5, -50, -5, 5, 34, 5, "#8a6238", 0], [-40, 26, -7, 40, 40, 7, c, 0], [-48, 14, -7, -36, 30, 7, d, 0], [36, 14, -7, 48, 30, 7, d, 0]],
 "coffre": lambda c, d: [[-46, -46, -46, 46, 40, 46, c, 0], [-47, 8, -47, 47, 14, 47, "#3a2616", 0], [-8, 2, -52, 8, 20, -46, d, 0]],
 "fiole": lambda c, d: [[-28, -40, -28, 28, 10, 28, c, 0], [-12, 10, -12, 12, 36, 12, d, 0]],
 "habit": lambda c, d: [[-34, -40, -14, 34, 34, 14, c, 0], [-52, 4, -12, -34, 34, 12, d, 0], [34, 4, -12, 52, 34, 12, d, 0]],
}
def _t(nom, forme, c, d): return nom, G[forme](c, d)
TEINTES = {"white": ("blanc", "#e9ecef"), "orange": ("orange", "#f07613"), "magenta": ("magenta", "#bd44b3"), "light_blue": ("bleu clair", "#3aafd9"), "yellow": ("jaune", "#f8c627"), "lime": ("vert clair", "#70b919"), "pink": ("rose", "#ed8dac"), "gray": ("gris", "#4a5054"),
           "light_gray": ("gris clair", "#a3a39c"), "cyan": ("cyan", "#158991"), "purple": ("violet", "#792aac"), "blue": ("bleu", "#353a9e"), "brown": ("marron", "#72472a"), "green": ("vert", "#546d1b"), "red": ("rouge", "#a12722"), "black": ("noir", "#1d1e22")}
OBJETS = {
 "copper_ingot": _t("Lingot de cuivre", "lingot", "#c8693f", "#e79a72"), "iron_ingot": _t("Lingot de fer", "lingot", "#c4c8ce", "#eef0f3"), "gold_ingot": _t("Lingot d'or", "lingot", "#e0a82c", "#ffe07a"), "iron_nugget": _t("Pépite de fer", "pepite", "#c4c8ce", "#eef0f3"), "gold_nugget": _t("Pépite d'or", "pepite", "#e0a82c", "#ffe07a"),
 "sugar": _t("Sucre", "poudre", "#dfe3ea", "#ffffff"), "quartz": _t("Quartz du Nether", "gemme", "#d8cfc6", "#f6f0ea"), "redstone": _t("Poudre de redstone", "poudre", "#a11212", "#e8302a"), "glowstone_dust": _t("Poudre de pierre lumineuse", "poudre", "#c98f2c", "#ffd970"), "blaze_powder": _t("Poudre de Blaze", "poudre", "#e07a1c", "#ffc64a"),
 "paper": _t("Papier", "feuille", "#eef0ea", "#c9ccc2"), "book": _t("Livre", "feuille", "#7a4a26", "#e8e2d0"), "glass_pane": _t("Vitre", "plaque", "#a9d3dc", "#d5eef3"), "white_stained_glass_pane": _t("Vitre blanche", "plaque", "#dfe5ea", "#f7f9fa"), "glass": _t("Verre", "bloc", "#a9d3dc", "#cdeaf0"), "amethyst_shard": _t("Éclat d'améthyste", "gemme", "#8a62c8", "#c9a4f2"),
 "echo_shard": _t("Éclat d'écho", "gemme", "#0d3a48", "#2f8fa0"), "diamond": _t("Diamant", "gemme", "#36c5c0", "#a4f5ee"), "emerald": _t("Émeraude", "gemme", "#17a34a", "#6ff0a0"), "lapis_lazuli": _t("Lapis-lazuli", "gemme", "#2547a8", "#5b84e8"), "oak_planks": _t("Planches de chêne", "bloc", "#a8824c", "#bd9861"), "stick": _t("Bâton", "baton", "#8a6238", "#a97c4a"),
 "ender_pearl": _t("Perle de l'Ender", "boule", "#0f5a50", "#2fa08c"), "ender_eye": _t("Œil de l'Ender", "boule", "#4f9a5a", "#c6e87a"), "string": _t("Ficelle", "baton", "#dfe3ea", "#ffffff"), "stone_button": _t("Bouton en pierre", "pepite", "#85888d", "#a4a7ac"), "leather": _t("Cuir", "plaque", "#a85c32", "#c4743f"), "honeycomb": _t("Rayon de miel", "plaque", "#e08e1c", "#f7bd4a"),
 "dried_kelp": _t("Algue séchée", "plaque", "#39422a", "#55603c"), "feather": _t("Plume", "baton", "#e6e9ee", "#ffffff"), "spyglass": _t("Longue-vue", "baton", "#c8793f", "#7a5ac0"), "brick": _t("Brique", "lingot", "#a5533c", "#c47058"), "clay_ball": _t("Boule d'argile", "boule", "#98a0b0", "#b4bcca"), "copper_block": _t("Bloc de cuivre", "bloc", "#b85f3a", "#d98358"),
 "iron_block": _t("Bloc de fer", "bloc", "#c9ccd1", "#e6e8eb"), "gold_block": _t("Bloc d'or", "bloc", "#e0a82c", "#ffd95c"), "diamond_block": _t("Bloc de diamant", "bloc", "#4bcfca", "#8eeee8"), "redstone_block": _t("Bloc de redstone", "bloc", "#9c1410", "#cc2a20"), "furnace": _t("Four", "bloc", "#6f7277", "#8a8d92"), "lever": _t("Levier", "baton", "#8a6238", "#85888d"),
 "white_wool": _t("Laine blanche", "bloc", "#dfe2e6", "#f1f3f5"), "iron_bars": _t("Barreaux de fer", "barres", "#9a9ea6", "#c4c8ce"), "copper_grate": _t("Grille de cuivre", "barres", "#b85f3a", "#e79a72"), "compass": _t("Boussole", "boule", "#8a8d92", "#d0402c"), "note_block": _t("Bloc musical", "bloc", "#6e4630", "#86583e"), "redstone_torch": _t("Torche de redstone", "baton", "#8a6238", "#ff4a30"),
 "crying_obsidian": _t("Obsidienne pleureuse", "bloc", "#241040", "#5a1fb0"), "green_carpet": _t("Tapis vert", "plaque", "#4a6018", "#5f7a22"), "glass_bottle": _t("Fiole", "fiole", "#a9d3dc", "#d5eef3"), "chest": _t("Coffre", "coffre", "#a06a2c", "#d8dce2"), "bucket": _t("Seau", "fiole", "#b4b8be", "#dfe2e6"), "wheat_seeds": _t("Graines de blé", "pepite", "#4c8a22", "#7abf3c"), "dispenser": _t("Distributeur", "bloc", "#74777c", "#8f9297"),
 "leather_leggings": _t("Pantalon en cuir", "habit", "#a85c32", "#8a4724"), "leather_helmet": _t("Casque en cuir", "habit", "#a85c32", "#8a4724"), "leather_chestplate": _t("Tunique en cuir", "habit", "#a85c32", "#8a4724"), "flint": _t("Silex", "pepite", "#33353a", "#55585e"), "diamond_pickaxe": _t("Pioche en diamant", "outil", "#36c5c0", "#a4f5ee"), "iron_pickaxe": _t("Pioche en fer", "outil", "#c4c8ce", "#eef0f3"),
 "daylight_detector": _t("Capteur de lumière", "plaque", "#8a6f4c", "#d9c79c"), "charcoal": _t("Charbon de bois", "pepite", "#3a3128", "#574a3c"), "coal": _t("Charbon", "pepite", "#1c1d21", "#3a3c42"), "ink_sac": _t("Poche d'encre", "pepite", "#1a1b22", "#34363f"), "comparator": _t("Comparateur", "plaque", "#a4a7ac", "#c83028"), "packed_ice": _t("Glace compactée", "bloc", "#88aef0", "#a9c8fb"),
 "tripwire_hook": _t("Crochet", "baton", "#8a6238", "#a4a7ac"), "sand": _t("Sable", "bloc", "#d9cc98", "#e6dcb0"), "stone": _t("Pierre", "bloc", "#7e8084", "#8c8e92"), "copper_ore": _t("Minerai de cuivre", "bloc", "#7e8084", "#c8693f"), "raw_copper": _t("Cuivre brut", "pepite", "#c8693f", "#5a9a80"), "raw_iron": _t("Fer brut", "pepite", "#d8af93", "#eccab4"),
 **{k + "_dye": _t("Colorant " + n, "poudre", c, c) for k, (n, c) in TEINTES.items()}}
OBJETS |= {
 "cobblestone": _t("Pierre brute", "bloc", "#707276", "#8c8e92"), "written_book": _t("Livre écrit", "feuille", "#7a2a8a", "#e8e2d0"), "music_disc_cat": ("Disque", [[-40, -40, -4, 40, 40, 4, "#1d1e22", 0], [-14, -14, -5, 14, 14, 5, "#6fc83c", 0], [-3, -3, -6, 3, 3, 6, "#101114", 0]]),
}
def _briques(c, joint, l, h):
    """Un bloc maçonné : des rangées décalées, les joints en creux."""
    b = [[-508, -512, -508, 508, 512, 508, joint, 0]]; H = 1024 / h
    for r in range(h):
        y = -512 + r * H; L = 1024 / l; x = -512 - (L / 2 if r % 2 else 0)
        while x < 512:
            a, z = max(-512, x), min(512, x + L)
            if z - a > 40: b += [[a + 14, y + 14, -512, z - 14, y + H - 14, 512, c, 0], [-512, y + 14, a + 14, 512, y + H - 14, z - 14, c, 0]]
            x += L
    return b
def _minerai(c, d): return [[-512, -512, -512, 512, 512, 512, c, 0]] + [[x if a != 0 else -516, y, x if a != 1 else -516, (x if a != 0 else 0) + (150 if a != 0 else 516), y + 130, (x if a != 1 else 0) + (150 if a != 1 else 516), d, 0] for a in (0, 1) for x, y in ((-380, 180), (120, 250), (-120, -90), (240, -300), (-360, -340))]
def _porte(haut):
    """facing=north : le battant est au bord sud du bloc."""
    b = [[-512, -512, 320, 512, 512, 512, "#a8824c", 0]]; P = [(-400, -40), (40, 400)]
    for x, z in P: b.append([x, -300 if haut else -380, 312, z, 380 if haut else 400, 520, "#a9d3dc" if haut else "#8a6a3a", 0])
    return b + ([] if haut else [[380, 380, 280, 450, 470, 552, "#d8dce2", 0]])
# les blocs posés dans une scène qui ne sont pas de simples cubes : en mm, le milieu du bloc à zéro
BLOCS = {
 "oak_door[half=lower,facing=north]": _porte(False), "oak_door[half=upper,facing=north]": _porte(True), "oak_slab": [[-512, -512, -512, 512, 0, 512, "#a8824c", 0], [-500, 0, -500, 500, 4, 500, "#bd9861", 0]],
 "redstone_lamp": [[-512, -512, -512, 512, 512, 512, "#4a3120", 0], [-430, -430, -518, 430, 430, 518, "#6e4527", 0], [-518, -430, -430, 518, 430, 430, "#6e4527", 0], [-430, -430, -430, 430, 518, 430, "#6e4527", 0]],
 "redstone_lamp[lit=true]": [[-512, -512, -512, 512, 512, 512, "#a8703a", 0], [-430, -430, -518, 430, 430, 518, "#ffd98a", 0], [-518, -430, -430, 518, 430, 430, "#ffd98a", 0], [-430, -430, -430, 430, 518, 430, "#ffe6ae", 0]],
 "stone_bricks": _briques("#7f8286", "#55585c", 2, 2), "bricks": _briques("#a05642", "#8d857c", 4, 4), "iron_ore": _minerai("#7e8084", "#d8af93"),
 "hay_block": [[-512, -512, -512, 512, 512, 512, "#c9a227", 0], [-518, -230, -518, 518, -110, 518, "#8f3b22", 0], [-518, 110, -518, 518, 230, 518, "#8f3b22", 0], [-440, 512, -440, 440, 518, 440, "#dcbc48", 0]],
}
# les étiquettes communes : n'importe quel objet qui la porte ; on montre le plus courant
ETIQUETTES = {"ingots/copper": "copper_ingot", "ingots/iron": "iron_ingot", "nuggets/iron": "iron_nugget", "nuggets/gold": "gold_nugget", "dusts/redstone": "redstone", "gems/quartz": "quartz", "sands": "sand", "glass_blocks/cheap": "glass", "dyes/green": "green_dye",
 "silicon": "nexus:silicium", "ingots/tin": "nexus:lingot_etain", "ingots/lithium": "nexus:lingot_lithium", "ingots/neodymium": "nexus:lingot_neodyme", "ores/tin": "nexus:minerai_etain", "ores/lithium": "nexus:minerai_lithium", "ores/neodymium": "nexus:minerai_neodyme", "raw_materials/tin": "nexus:etain_brut", "raw_materials/lithium": "nexus:lithium_brut", "raw_materials/neodymium": "nexus:neodyme_brut"}
