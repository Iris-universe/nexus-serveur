#!/usr/bin/env python3
"""Le sol d'un AUTRE serveur vu par une porte a ses vraies couleurs, avec le vrai mod (noir de la 0.73 à la 0.81). Sur Hibou, DYSNO ou la tour (« nexus-banc sur … »).
  essai-sol.py lancer MOD.jar    deux serveurs et le jeu (2 min) ; SOL_BOB=normal : Bob a du relief
  essai-sol.py voir [BIOME…]     une porte par biome posé chez Bob, le sol par chacune (40 s) ; puis passer : par celle de la taïga, la même teinte après (15 s)
  essai-sol.py photo NOM ; essai-sol.py arreter"""
import importlib.util, os, re, subprocess, sys, time
from pathlib import Path
from PIL import Image
A = Path(__file__).resolve().parent; s = importlib.util.spec_from_file_location("couloir", A / "essai-couloir.py"); K = importlib.util.module_from_spec(s); s.loader.exec_module(K); G, B, ok, BOB = K.G, K.B, K.ok, K.BOB; X, Z = 604.5, 206.5
def lancer(jar):
    jar = os.path.abspath(jar); subprocess.run([sys.executable, A / "banc.py", "servir", "monde"], env={**os.environ, "JAR_SERVEUR": jar, "AUTRE": "1"}, check=True)
    B.rcon("fill 585 149 185 630 149 235 smooth_stone", "fill 585 150 185 630 158 235 air", "time set noon", "gamerule doDaylightCycle false"); K.jusqua(lambda: B.rcon("time set noon", "gamerule doDaylightCycle false", "gamerule doWeatherCycle false", "weather clear", "gamerule sendCommandFeedback false", "forceload add -48 -48 48 48", port=BOB), 120); K.jeu(jar)
def couleur(nom, boite):
    """La couleur moyenne d'un rectangle de l'image, en parts de l'écran."""
    i = Image.open(B.T / f"jeu-{nom}.png").convert("RGB"); l, h = i.size; p = i.crop((int(boite[0] * l), int(boite[1] * h), int(boite[2] * l), int(boite[3] * h))).resize((1, 1), Image.BOX).getpixel((0, 0)); return p
def devant(x=X, z=Z): B.rcon("gamemode creative Essai", f"execute in minecraft:overworld run tp Essai {x} {B.Y} {z} 180 0")
def voir(*biomes):
    """Une porte par biome, toutes prêtes ensemble : l'attente ne se paie qu'une fois."""
    biomes = biomes or ("plains", "taiga", "swamp", "desert"); B.rcon("kill @e[type=nexus:porte]"); devant(604.5, 212); y = "-60" if os.environ.get("SOL_BOB", "flat") == "flat" else "-9999"; ou = [(592.5 + 8 * i, 100 * i) for i in range(len(biomes))]
    B.rcon(*[f"forceload add {b - 32} -32 {b + 32} 32" for _, b in ou], port=BOB); time.sleep(4)
    if y == "-60": print(*[r[:80] for r in B.rcon(*[f"fillbiome {b - 28} -64 -28 {b + 28} -57 28 minecraft:{n}" for n, (_, b) in zip(biomes, ou)], port=BOB)], sep="\n")
    for x, b in ou: r = B.rcon(f"execute positioned {x} {B.Y} {Z - 4} rotated 0 0 run nexus porte simple bob minecraft:overworld {b}.5 {y} 0.5")[0]; "ouverte" in r or print(r)
    time.sleep(16)
    for n, (x, _) in zip(biomes, ou): devant(x); time.sleep(3); G.photo(f"sol-{n}"); p = couleur(f"sol-{n}", (.47, .60, .53, .64)); ok(f"{n} : le sol n'est pas noir {p}", max(p) > 30, p)
def passer(x="600.5"):
    """À travers une porte de « voir » (la taïga) : le sol d'avant et celui d'après ont la même teinte."""
    devant(float(x)); time.sleep(4); G.photo("sol-avant"); a = couleur("sol-avant", (.47, .60, .53, .64)); K.jouer("mc 180", t=12); la = K.jusqua(lambda: "Essai" in B.rcon("list", port=BOB)[0], 15); ok("arrivé chez Bob", la)
    if la: time.sleep(5); B.rcon("tp Essai 100.5 -60 0.5 180 0", port=BOB); time.sleep(3); G.photo("sol-apres"); b = couleur("sol-apres", (.47, .60, .53, .64)); ok(f"même teinte des deux côtés : {a} puis {b}", max(abs(p / sum(a) - q / sum(b)) for p, q in zip(a, b)) < .02)
if __name__ == "__main__":
    q, a = (sys.argv[1:2] or ["aide"])[0], sys.argv[2:]
    if q in ("lancer", "voir", "passer"): globals()[q](*a)
    elif q == "photo": G.photo(*a)
    elif q == "arreter": subprocess.run([sys.executable, A / "banc.py", "arreter"])
    else: print(__doc__)
    sys.exit(len(K.RATE))
