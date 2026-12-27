#!/usr/bin/env python3
"""Regarder et passer une porte par ses deux faces, et revoir Minecraft depuis l'autre monde, dans un vrai jeu.
  nexus-banc prendre 30 hibou, puis : essai-deux-faces.py MOD.jar usine|freedoom|librequake     (3 min ; code 1 si un point rate)
  (nexus-banc prendre 30 tour, puis nexus-banc sur tour outils/banc-pc/essai-deux-faces.py … : en même temps, sur l'autre machine)
Devant chaque face, un grand mur de Minecraft. On photographie, on le repeint, on photographie encore : ce qui passe du magenta au jaune est du Minecraft, rien d'autre."""
import importlib.util, os, re, subprocess, sys, time
from pathlib import Path
A = Path(__file__).resolve().parent; s = importlib.util.spec_from_file_location("jeu", A / "essai-jeu.py"); E = importlib.util.module_from_spec(s); s.loader.exec_module(E); B, J, RATE = E.B, E.J, []
def ok(q, v, d=""): print("✓" if v else "✗", q, d, flush=True); v or RATE.append(q)
def mur(z, c): B.rcon(f"execute in minecraft:overworld run fill 598 {B.Y} {z} 623 {B.Y + 9} {z} {c}_concrete")
def suivre(*l, fin=40):
    B.la(f": > {J}/pilote.txt.journal"); subprocess.run(["portable", f"cat > {J}/p.tmp && mv {J}/p.tmp {J}/pilote.txt"], input="\n".join(l), text=True); t = time.time() + fin
    while time.time() < t and "FINI" not in (r := B.la(f"cat {J}/pilote.txt.journal")): time.sleep(.7)
    return r
def image(n):
    from PIL import Image; import numpy as np
    E.photo(n); return np.asarray(Image.open(B.T / f"jeu-{n}.png").convert("RGB")).astype(int)
def minecraft(n, z):
    """La part de l'image où l'on voit le mur de Minecraft."""
    mur(z, "magenta"); time.sleep(1.5); a = image(n); mur(z, "yellow"); time.sleep(1.5); b = image(n + "-jaune"); r, v, u = a[..., 0], a[..., 1], a[..., 2]; m = (r > 1.6 * v) & (u > 1.6 * v) & (r > 50); r, v, u = b[..., 0], b[..., 1], b[..., 2]
    return m & (r > 2 * u) & (v > 1.3 * u) & (r > 50)
def main(jar, quoi):
    jar = os.path.abspath(jar)
    if not os.environ.get("SUITE"): os.environ["LEQUEL"] = quoi; E.lancer(jar, *(["--triche", "2"] if quoi != "usine" else []))
    B.rcon("damage Essai 0.1"); time.sleep(1); B.rcon("time set noon", "gamerule doDaylightCycle false", "weather clear", f"execute in minecraft:overworld run fill 598 {B.Y - 1} 187 623 {B.Y - 1} 214 smooth_stone", f"execute in minecraft:overworld run fill 598 {B.Y} 187 623 {B.Y + 9} 199 air", f"execute in minecraft:overworld run fill 598 {B.Y} 202 623 {B.Y + 9} 214 air")
    # la face de devant (au sud, on la regarde vers le nord), puis celle de derrière
    for face, z, lacet, ici, la in (("devant", 205, 180, 215, 186), ("derrière", 196, 0, 186, 215)):
        # par le côté : d'une face à l'autre en ligne droite, on passerait la porte
        B.rcon("execute in minecraft:the_end run tp Essai 500.5 80 500.5 0 0"); time.sleep(2); B.rcon(f"execute in minecraft:overworld run tp Essai 622.5 {B.Y} 208.5 0 0"); time.sleep(2); B.rcon(f"execute in minecraft:overworld run tp Essai 622.5 {B.Y} 192.5 0 0"); time.sleep(1); k = quoi + "-" + ("devant" if lacet else "derriere"); E.poser(z) if lacet else B.rcon(f"execute in minecraft:overworld run tp Essai 610.5 {B.Y} {z} 0 0"); time.sleep(6)
        m = minecraft(k + "-dehors", la); h, l = m.shape; c = m[int(h * .47):int(h * .53), int(l * .47):int(l * .53)].mean(); ok(f"{quoi}, {face} : la porte montre l'autre monde", c < .1 < m.mean() * 10, f"(le mur se voit dans {m.mean():.0%} de l'image, {c:.0%} au milieu de la porte)")
        r = suivre("attends 0.5", f"mc {lacet}", "attends 0.6", f"face {(lacet + 180) % 360} 1.6"); passe = ": passé" in r; ok(f"{quoi}, {face} : on passe", passe, "" if passe else r)
        if not passe: continue
        m = minecraft(k + "-dedans", ici); ok(f"{quoi}, {face} : en se retournant, on revoit Minecraft par la porte", .002 < m.mean() < .9, f"({m.mean():.1%} de l'image)")
        r = suivre("sort", fin=14); ok(f"{quoi}, {face} : on ressort par la même face", "revenu dans Minecraft" in r, "" if "revenu" in r else r)
    l = B.la(f"docker logs {B.C} 2>&1"); f = re.findall(r".*(?:nexus-scene\]|image inconnue|n'arrive pas).*", l); ok(f"{quoi} : rien de faux au journal", not f, "\n".join(f[:5])); print(f"{len(RATE)} raté(s) ; photos {B.T}/jeu-{quoi}-*.png"); sys.exit(bool(RATE))
if __name__ == "__main__":
    if len(sys.argv) != 3: sys.exit(__doc__)
    main(*sys.argv[1:])
