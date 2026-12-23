#!/usr/bin/env python3
"""Envoyer au Néant et remettre une zone à l'origine, sur un monde neuf : rien ne se perd, rien ne se double. Environ 1 min chacun ; BANC=1, 2… pour les lancer ensemble.
  essai-neant.py          le bâton, une maison garnie (coffre, machines câblées, cubion, cadre, porte à cheval sur le bord), puis annuler
  essai-neant.py panne    tué en pleine onde, puis juste après la fin : après redémarrage, tout y est une seule fois
  essai-neant.py fidele [MONDE]   terrain normal jamais touché (ou une copie de ce monde) : ce que la comparaison trouve de différent"""
import importlib.util, re, shutil, sys, time
from pathlib import Path
R = Path(__file__).resolve().parent; s = importlib.util.spec_from_file_location("v", R / "essai-voyage.py"); v = importlib.util.module_from_spec(s); s.loader.exec_module(v); rc = lambda *c: v.rcon("a", *c); ok, attendre = v.ok, v.attendre
QUOI = sys.argv[1] if len(sys.argv) > 1 else "maison"; M, N = "minecraft:overworld", "neant:neant"; D = v.D / "a"; F = D / "world/nexus_deplacements"; t0 = time.time()
journal = lambda: (D / "sortie.log").read_text(errors="replace")
def preparer(normal):
    v.preparer(); (D / "voisins.json").unlink(); f = D / "server.properties"; t = f.read_text()
    if normal: f.write_text(t.replace("level-type=minecraft\\:flat", "level-type=minecraft\\:normal\nlevel-seed=nexus").replace("generate-structures=false", "generate-structures=true"))
def lancer(): v.lancer("a"); v.pret("a")
def dit(cmd, dim=M): return "passed" in rc(f"execute in {dim} {cmd}").lower()
def nb(dim, sel): r = rc(f"execute in {dim} if entity @e[{sel},distance=0..]"); m = re.search(r"count: (\d+)", r); return int(m[1]) if m else 0
def en_attente(): return [p for p in F.glob("*.nbt") if p.name != "places.nbt"]
def zone(x, y, z, r, n):
    a = rc(f"nexus remise zone {x} {y} {z} {r} {N}"); ok(f"la remise n° {n} part", "parti" in a, a); return attendre(lambda: re.search(rf"n° {n} : (\d+) partent.*?(\d+) reviennent.*?(\d+) objets.*?en (\d+) ms", journal()) or re.search(rf"en {x}, {y}, {z} : (Rien n'a changé)", journal()), 60)
CUB = "{poses:[{id:cubion,c:[B;28b,0b,28b,8b]},{id:bion_micro,c:[B;30b,2b,30b,8b]}]}"
def maison(x, z):
    """9 × 9, posée sur le sol plat (herbe en -61), avec une cave creusée dessous et une porte à cheval sur le bord de la bulle de rayon 9."""
    B = lambda a, b, c: f"{x + a} {-60 + b} {z + c}"
    rc(f"fill {B(-4, 0, -4)} {B(4, 4, 4)} oak_planks hollow", f"fill {B(-2, -3, -2)} {B(2, -2, 2)} air", f"setblock {B(1, 1, 1)} chest{{Items:[{{Slot:0b,id:diamond,count:33}},{{Slot:5b,id:\"nexus:piece\",count:2,components:{{\"nexus:piece\":\"atelier:balise\"}}}}]}}",
       f"setblock {B(-2, 1, 2)} nexus:generateur", f"setblock {B(2, 1, 2)} nexus:lampe", f"setblock {B(-2, 1, -2)} nexus:cadre{CUB}", f"summon item_frame {B(0, 2, 3)} {{Facing:2b,Item:{{id:clock,count:1}}}}", f"summon armor_stand {B(2, 1, -2)} {{Tags:[\"mannequin\"]}}",
       f"summon cow {B(0, 1, -2)} {{Tags:[\"vache\"],NoAI:1b,PersistenceRequired:1b}}", f"summon item {B(-1, 1, 0)} {{Item:{{id:emerald,count:7}},Age:-32768s}}", f"setblock {B(9, 0, 0)} oak_door[half=lower,facing=east]", f"setblock {B(9, 1, 0)} oak_door[half=upper,facing=east]")
    time.sleep(.6); r = rc(f"nexus essai cable {B(-2, 1, 2)} {B(2, 1, 2)}"); return B
def trouver(dim, x, y, z, quoi): return dit(f"if block {x} {y} {z} {quoi}", dim)
def bilan(dim, dx, dy, dz, x, z):
    """Ce qui est là, au décalage donné : tout doit y être (True) ou rien (False)."""
    P = lambda a, b, c: (x + a + dx, -60 + b + dy, z + c + dz); c = {}
    c["coffre et diamants"] = trouver(dim, *P(1, 1, 1), 'chest{Items:[{Slot:0b,id:"minecraft:diamond",count:33}]}'); c["balises dedans"] = trouver(dim, *P(1, 1, 1), 'chest{Items:[{id:"nexus:piece",count:2,components:{"nexus:piece":"atelier:balise"}}]}')
    c["murs"] = trouver(dim, *P(4, 2, 2), "oak_planks") and trouver(dim, *P(-4, 0, -4), "oak_planks"); c["générateur"] = trouver(dim, *P(-2, 1, 2), "nexus:generateur"); c["lampe"] = trouver(dim, *P(2, 1, 2), "nexus:lampe"); c["cubion garni"] = trouver(dim, *P(-2, 1, -2), "nexus:cadre{poses:[{id:bion_micro}]}")
    c["porte entière"] = trouver(dim, *P(9, 0, 0), "oak_door[half=lower]") and trouver(dim, *P(9, 1, 0), "oak_door[half=upper]"); return c
def partout(c, voulu, quand): f = [k for k, y in c.items() if y != voulu]; ok(quand, not f, ", ".join(f))
def objets(dim): return nb(dim, "type=item_frame"), nb(dim, "type=armor_stand,tag=mannequin"), nb(dim, 'type=item,nbt={Item:{id:"minecraft:emerald",count:7}}')
def origine(x, z): return all(trouver(M, x + a, y, z + c, b) for a, y, c, b in ((0, -61, 0, "grass_block"), (1, -62, 1, "dirt"), (2, -63, -2, "dirt"), (0, -60, 0, "air"), (4, -58, 2, "air"), (1, -59, 1, "air"), (9, -60, 0, "air"), (9, -59, 0, "air")))
def fin():
    if v.P["a"].poll() is None: rc("stop"); v.P["a"].wait(60)
    e = [l for l in journal().splitlines() if re.search(r"/(ERROR|FATAL)\]|Exception", l) and "Miroir" not in l and "No key layers" not in l]; ok("aucune erreur au journal", not e, "\n".join(e[:6])); print(f"{len(v.FAUTES)} échec(s), {time.time() - t0:.0f} s"); sys.exit(bool(v.FAUTES))
def calme(): rc("gamerule doMobSpawning false", "gamerule doDaylightCycle false", "gamerule randomTickSpeed 0", "forceload add -16 -16 47 47", f"execute in {N} run forceload add -32 -32 63 63")
if QUOI == "maison":
    preparer(False); lancer(); print(f"prêt en {time.time() - t0:.0f} s"); calme(); X = Z = 8
    # --- le bâton (par la commande : le même chemin que le clic, sans joueur)
    rc("setblock 30 -60 30 chest[type=left,facing=north]{Items:[{Slot:0b,id:apple,count:5}]}", "setblock 31 -60 30 chest[type=right,facing=north]", "summon pig 30 -60 34 {Tags:[\"cochon\"],NoAI:1b}", "summon item 34 -60 30 {Item:{id:emerald,count:3},Age:-32768s}", "setblock 36 -60 36 stone", "setblock 36 -59 36 torch")
    r = rc("nexus envoyer bloc 30 -60 30 " + N); ok("un grand coffre part", "Envoyé" in r, r); ok("en entier, il n'est plus là", attendre(lambda: trouver(M, 30, -60, 30, "air") and trouver(M, 31, -60, 30, "air"), 20))
    m = re.search(r"envoie .*? de minecraft:overworld 30, -60, 30 vers Le Néant (-?\d+), (-?\d+), (-?\d+)", journal()); y = int(m[2]) if m else 0; ok("il est au Néant, plein", trouver(N, 30, y, 30, 'chest[type=left]{Items:[{id:"minecraft:apple",count:5}]}') and trouver(N, 31, y, 30, "chest[type=right]"), m and m[0])
    rc("nexus envoyer bloc 36 -60 36 " + N); ok("ce qui tenait dessus tombe, comme d'habitude", attendre(lambda: nb(M, 'type=item,nbt={Item:{id:"minecraft:torch"}}') == 1, 10)); ok("un bloc incassable reste", "ne bouge pas" in rc("nexus envoyer bloc 20 -64 20 " + N))
    rc("nexus envoyer entites @e[tag=cochon] " + N, "nexus envoyer entites @e[type=item,nbt={Item:{id:\"minecraft:emerald\"}}] " + N); ok("un mob et un objet partent, et y arrivent", attendre(lambda: nb(N, "type=nexus:corps") + nb(N, "type=pig") == 1 and nb(N, "type=item") == 1, 10) and nb(M, "tag=cochon") == 0); rc("kill @e[type=item]", f"execute in {N} run kill @e[type=item]")
    # --- la zone
    B = maison(X, Z); r = zone(X, -60, Z, 9, 3); ok("tout est compté", r and int(r[1]) > 200 and r[3] == "3", r and r[0]); print("  ", r and r[0]); ok("c'est fini", attendre(lambda: F.joinpath("3.fait").exists(), 40))
    ok("le terrain est celui d'origine", origine(X, Z)); ok("la vache est restée, au sec", nb(M, "tag=vache") == 1);
    pl = re.search(r"n° 3, .*?Le Néant : X (-?\d+), Z (-?\d+)", journal()); ok("on sait où c'est parti", pl, rc("nexus remise liste"))
    o = rc(f"execute in {N} run data get entity @e[type=armor_stand,tag=mannequin,limit=1] Pos"); q = [float(k) for k in re.findall(r"(-?[\d.]+)d", o)]; ok("le mannequin y est", len(q) == 3, o); dx, dy, dz = round(q[0] - (X + 2.5)), round(q[1] + 59), round(q[2] - (Z - 1.5))
    partout(bilan(N, dx, dy, dz, X, Z), True, "la maison entière est au Néant, garnie"); partout(bilan(M, 0, 0, 0, X, Z), False, "rien n'est resté ni doublé ici"); ok("cadre, mannequin et objet par terre aussi, une seule fois", objets(N) == (1, 1, 1) and objets(M) == (0, 0, 0), (objets(N), objets(M)))
    ok("le câble est encore branché là-bas", "Déjà" in rc(f"execute in {N} run nexus essai cable {X - 2 + dx} {-59 + dy} {Z + 2 + dz} {X + 2 + dx} {-59 + dy} {Z + 2 + dz}")); B2 = maison(X, Z); r = zone(X, -60, Z, 9, 4); ok("une deuxième zone trouve une autre place", attendre(lambda: F.joinpath("4.fait").exists(), 40)); partout(bilan(N, dx, dy, dz, X, Z), True, "sans abîmer la première")
    # --- annuler, après que quelqu'un s'est servi là-bas
    rc(f"execute in {N} run setblock {X + 4 + dx} {-58 + dy} {Z + 2 + dz} air", f"execute in {N} run item replace block {X + 1 + dx} {-59 + dy} {Z + 1 + dz} container.0 with diamond 30"); r = rc("nexus remise annuler 3"); ok("annuler part", "revient" in r, r); ok("il revient", attendre(lambda: trouver(M, X + 1, -59, Z + 1, "chest"), 30)); time.sleep(3)
    ok("avec ce qui reste vraiment dans le coffre", trouver(M, X + 1, -59, Z + 1, 'chest{Items:[{id:"minecraft:diamond",count:30}]}')); ok("la cave est de nouveau creusée", trouver(M, X, -62, Z, "air")); ok("ce qui a été pris là-bas ne revient pas", trouver(M, X + 4, -58, Z + 2, "grass_block") or trouver(M, X + 4, -58, Z + 2, "air")); ok("et plus rien là-bas", not trouver(N, X + 1 + dx, -59 + dy, Z + 1 + dz, "chest")); ok("le câble est rebranché ici", "Déjà" in rc(f"nexus essai cable {X - 2} -59 {Z + 2} {X + 2} -59 {Z + 2}")); fin()
elif QUOI == "panne":
    preparer(False); lancer(); print(f"prêt en {time.time() - t0:.0f} s"); calme(); rc("save-all flush")
    for n, (nom, X, Z, r) in enumerate((("en pleine onde", 8, 8, 24), ("juste après la fin", 8, 8, 9)), 1):
        maison(X, Z); rc("setblock 30 -60 8 stone", "save-all flush") if n == 1 else None; zone(X, -60, Z, r, n)
        if n == 1: ok("l'onde passait encore", bool(en_attente()))
        else: attendre(lambda: F.joinpath(f"{n}.fait").exists(), 40)
        v.tuer("a"); lancer(); calme(); ok(f"tué {nom} : fini après redémarrage", attendre(lambda: not en_attente() and F.joinpath(f"{n}.fait").exists(), 40)); time.sleep(1.5); ok("le terrain est celui d'origine", origine(X, Z))
        partout(bilan(M, 0, 0, 0, X, Z), False, "rien ici"); q = [[float(k) for k in re.findall(r"(-?[\d.]+)d", l)] for l in [rc(f"execute in {N} as @e[tag=mannequin,sort=arbitrary] run data get entity @s Pos")]]; ok(f"{n} de chaque au Néant, pas un de plus", objets(N) == (n, n, n) and objets(M) == (0, 0, 0), (objets(N), objets(M)))
        o = rc(f"execute in {N} run data get entity @e[type=armor_stand,tag=mannequin,tag=!vu,limit=1] Pos"); q = [float(k) for k in re.findall(r"(-?[\d.]+)d", o)]; rc(f"execute in {N} run tag @e[tag=mannequin] add vu"); partout(bilan(N, round(q[0] - (X + 2.5)), round(q[1] + 59), round(q[2] - (Z - 1.5)), X, Z), True, "la maison entière est au Néant")
    fin()
else:
    preparer(True)
    if len(sys.argv) > 2 and sys.argv[2]: shutil.copytree(sys.argv[2], D / "world", symlinks=False); shutil.rmtree(D / "world/nexus_voyages", ignore_errors=True)
    lancer(); print(f"prêt en {time.time() - t0:.0f} s"); rc("gamerule doMobSpawning false", "gamerule randomTickSpeed 0"); L = [tuple(map(int, a.split(","))) for a in sys.argv[3:]] or [(300, 70, 300), (-400, 70, 200), (500, 30, -500)]
    for x, y, z in L:
        n = len(list(F.glob("*.fait"))) + 1; rc(f"forceload add {x - 48} {z - 48} {x + 48} {z + 48}"); attendre(lambda: dit(f"if loaded {x + 40} 0 {z + 40}") and dit(f"if loaded {x - 40} 0 {z - 40}"), 40); t = time.time(); r = zone(x, y, z, 24, n); print("  ", (x, y, z), r and r[0], f"· calcul {time.time() - t:.1f} s"); exact = r and r[1].startswith("Rien"); exact or attendre(lambda: F.joinpath(f"{n}.fait").exists(), 60)
        ok("presque rien ne part d'un terrain jamais touché (moins de 0,5 %)", exact or r and int(r[1]) < 290, r and r[1])
    print(rc("tick query")[-200:]); fin()
