#!/usr/bin/env python3
"""Rien ne se perd dans un trou de ver : objets lancés de huit côtés, cochons poussés dedans. Cochons invulnérables et sol de verre le temps de l'essai : la bouche du Nether est au bord d'une falaise, et ce qui ressort avec son élan finit dans la lave, 45 m plus bas. essai-faille.py lancer d'abord ; une demi-minute."""
import importlib.util, math, re, time
from pathlib import Path
s = importlib.util.spec_from_file_location("faille", Path(__file__).with_name("essai-faille.py")); F = importlib.util.module_from_spec(s); s.loader.exec_module(F); B = F.B
compte = lambda dim, sel: int((re.findall(r"\d+", B.rcon(f"execute in {dim} run execute if entity {sel}")[0]) or ["0"])[-1])
F.ici(); B.rcon("kill @e[tag=ver-essai]"); r = F.jouer(*F.vers("nether"), "attends 1", t=30); F.ok("elle s'ouvre", "ouverte en" in r)
SOL = "execute in minecraft:the_nether run fill 588 81 190 620 81 222 "; B.rcon(SOL + "glass replace air"); p = [float(x) for x in re.findall(r"(-?[\d.]+)d", B.rcon("data get entity @e[type=nexus:porte,x=590,y=140,z=202,dx=30,dy=20,dz=12,limit=1] Pos")[0])]; l = []
for i in range(8):
    a = i * math.pi / 4; c, z = math.cos(a), math.sin(a); l.append(f"summon item {p[0] + 2.6 * c:.2f} {p[1] + 1.3:.2f} {p[2] + 2.6 * z:.2f} {{Tags:[\"ver-essai\"],PickupDelay:32767,Motion:[{-.42 * c:.3f},0.12,{-.42 * z:.3f}],Item:{{id:\"minecraft:diamond\",count:1}}}}")
for i in range(3): a = .4 + i * 2.1; l.append(f"summon pig {p[0] + 2.4 * math.cos(a):.2f} {p[1]:.2f} {p[2] + 2.4 * math.sin(a):.2f} {{Invulnerable:1b,Tags:[\"ver-essai\"],Motion:[{-1.1 * math.cos(a):.3f},0.25,{-1.1 * math.sin(a):.3f}]}}")
B.rcon(*["execute in minecraft:overworld run " + x for x in l]); time.sleep(4); F.G.photo("objets"); N, O = "minecraft:the_nether", "minecraft:overworld"; n = {d: [compte(d, f"@e[type={t},tag=ver-essai,x=0,dx=0]".replace(",x=0,dx=0", ",distance=0..")) for t in ("item", "pig")] for d in (N, O)}
print("      Nether", n[N], "ici", n[O]); F.ok("des objets passent", n[N][0] >= 4); F.ok("aucun objet perdu", n[N][0] + n[O][0] == 8, n); F.ok("aucun cochon perdu", n[N][1] + n[O][1] == 3, n); F.ok("des cochons passent", n[N][1] >= 1)
F.jouer("touche p", "attends 1.5", t=8); n = sum(compte(d, "@e[type=item,tag=ver-essai,distance=0..]") for d in (N, O)); F.ok("refermée : toujours tous là", n == 8, n)
B.rcon("kill @e[tag=ver-essai]", SOL + "air replace glass")
