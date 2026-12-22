#!/usr/bin/env python3
"""Écrit une commande par ligne : une vitrine du mod à la hauteur Y=-60 d'un monde plat."""
import json
from pathlib import Path
C = json.loads((Path(__file__).resolve().parent.parent / "mod/src/main/resources/catalogue.json").read_text())["bions"]
def pose(i, x, y, z, d=2): return '{id:"%s",p:[B;%db,%db,%db,%db]}' % (i, x, y, z, d)
def cadre(x, y, z, poses, coque=1, on=0): return f'setblock {x} {y} {z} nexus:cadre{{coque:{coque}b,bascule:{on}b,poses:[{",".join(poses)}]}}'
o = ["gamerule doDaylightCycle false", "gamerule doMobSpawning false", "gamerule doWeatherCycle false", "time set 6000", "kill @e[type=!player]"]
Y = -60
o += [f"fill -8 -61 -8 12 -61 8 minecraft:smooth_stone", f"fill -8 {Y} -8 12 -40 8 air"]
o.append(cadre(0, Y, 0, [pose("bion_interface", 0, 0, 0), pose("bion_gyro", 3, 0, 0), pose("bion_micro", 0, 2, 0), pose("bion_nfc", 4, 4, 0), pose("bion_interface", 6, 0, 0)]))
o.append(cadre(1, Y, 0, [pose("face_rgb", 0, 0, 0, 2), pose("face_rgb", 0, 7, 0, 1)] ))
o.append(cadre(2, Y, 0, [pose("bion_radio", 0, 0, 0), pose("bion_micro", 4, 0, 0), pose("face_batterie", 7, 0, 0, 5)]))
o.append(cadre(3, Y, 0, [pose("bion_gyro", 3, 0, 3), pose("bion_interface", 0, 0, 0)], 0))
o += [f"setblock 5 {Y} 0 nexus:magasin[facing=north]", f"setblock 6 {Y} 0 nexus:nid", f'setblock 7 {Y} 0 nexus:etal{{nom:"Rémus",a:[I;1,2,3,4],article:{{id:"nexus:bion_micro",count:1}},stock:12,prix:120L}}', f"setblock 8 {Y} 0 nexus:colis"]
for x in range(0, 6): o.append(f"setblock {x} {Y+2} 3 nexus:tuyau")
for y in range(1, 3): o.append(f"setblock 5 {Y+2-y} 3 nexus:tuyau")
for z in range(4, 7): o.append(f"setblock 0 {Y+2} {z} nexus:tuyau")
o.append(f"summon nexus:cubion_tuyau 3.5 {Y+2} 3.5 {{ici:{((3 & 0x3FFFFFF) << 38 | (3 & 0x3FFFFFF) << 12 | ((Y+2) & 0xFFF)) }L,vers:5,avance:0d,marche:0b}}")
print("\n".join(o))
