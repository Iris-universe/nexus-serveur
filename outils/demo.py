#!/usr/bin/env python3
"""Écrit une commande par ligne : une vitrine du mod, à la vraie taille (1 bloc = 1024 mm), à Y=-60 d'un monde plat."""
NORD, SUD, OUEST, EST, HAUT, BAS = 8, 12, 16, 20, 4, 0
def pose(i, x, y, z, r=NORD, on=0): return '{id:"%s",c:[B;%db,%db,%db,%db]%s}' % (i, x, y, z, r, ",on:1b,b:1b" if on else "")
def cadre(x, y, z, poses): return f'setblock {x} {y} {z} nexus:cadre{{poses:[{",".join(poses)}]}}'
Y = -60
o = ["gamerule doDaylightCycle false", "gamerule doMobSpawning false", "gamerule doWeatherCycle false", "time set 6000", "kill @e[type=!player]",
     "fill -8 -61 -8 12 -61 8 minecraft:smooth_stone", f"fill -8 {Y} -8 12 -40 8 air", f"fill 0 {Y} 0 3 {Y} 0 minecraft:quartz_block"]
def cubion(x, y, z, dedans, on=0): return [pose("cubion", x, y, z, NORD, on)] + [pose(i, x + a, y + b, z + c, r, on) for i, a, b, c, r in dedans]
T = Y + 1   # sur la table
o.append(cadre(0, T, 0, cubion(8, 0, 2, [("bion_interface", 0, 0, 0, NORD), ("bion_gyro", 3, 0, 0, NORD), ("bion_micro", 5, 0, 0, NORD), ("bion_nfc", 0, 2, 4, NORD)]) + cubion(16, 0, 2, [("face_rgb", 0, 0, 0, NORD), ("face_rgb", 0, 7, 0, HAUT)], 1)
   + cubion(24, 0, 2, [("face_batterie", 0, 0, 0, NORD)]) + [pose("nid", 32, 0, 2)]))
o.append(cadre(1, T, 0, [pose("bion_interface", 6, 0, 4), pose("bion_gyro", 10, 0, 4), pose("bion_micro", 14, 0, 4), pose("bion_nfc", 19, 0, 4), pose("bion_radio", 25, 0, 4), pose("bion_interface", 32, 0, 4, NORD, 1), pose("face_batterie", 40, 0, 6, NORD)]))
o.append(cadre(2, T, 0, sum((cubion(16 + 8 * a, 8 * c, 8 + 8 * b, []) for a in range(4) for b in range(4) for c in range(4 - max(a, b))), [])))
o += [f"setblock 5 {Y} 0 nexus:magasin[facing=north]", f'setblock 6 {Y} 0 nexus:etal{{nom:"Iris",a:[I;1,2,3,4],article:{{id:"nexus:bion_micro",count:1}},stock:12,prix:120L}}', f"setblock 7 {Y} 0 nexus:colis"]
P = [(x, 1, 3) for x in range(0, 6)] + [(5, 0, 3), (0, 1, 4), (0, 1, 5), (1, 1, 5), (3, 2, 3), (3, 3, 3), (2, 1, 5), (2, 1, 4)]
E = {(0, 0, -1): "north", (0, 0, 1): "south", (1, 0, 0): "east", (-1, 0, 0): "west", (0, 1, 0): "up", (0, -1, 0): "down"}; COUPE = {frozenset(((2, 1, 4), (2, 1, 3)))}
for p in P: v = {n: tuple(a + b for a, b in zip(p, d)) for d, n in E.items()}; o.append(f"setblock {p[0]} {Y + p[1]} {p[2]} nexus:tuyau[{','.join(n + '=' + ('coupe' if frozenset((p, q)) in COUPE else 'true') for n, q in v.items() if q in P)}]")
o.append(f"summon nexus:cubion_tuyau 1.5 {Y + 1.44:.2f} 3.5 {{ici:{((1 & 0x3FFFFFF) << 38 | (3 & 0x3FFFFFF) << 12 | ((Y + 1) & 0xFFF))}L,e:4,s:5,d:5,fait:0.5d,marche:0b}}")
print("\n".join(o))
