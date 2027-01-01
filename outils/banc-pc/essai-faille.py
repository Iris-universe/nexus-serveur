#!/usr/bin/env python3
"""Déchirer la réalité avec le vrai mod (docs/FAILLES.md) : d'un Minecraft, d'une scène vers une autre, d'une scène vers un Minecraft. Sur DYSNO, la tour (« nexus-banc sur … ») ou Hibou.
  essai-faille.py lancer MOD.jar   serveur, Freedoom, l'usine et le jeu (2 min) ; USINE_BIN, JEU_BIN : leurs programmes
  essai-faille.py mc | regles | scenes | retours   une minute chacun
  essai-faille.py film NOM         la vidéo, avec le son ; essai-faille.py joue "ligne" "ligne"… ; photo NOM ; arreter"""
import importlib.util, os, re, subprocess, sys, time
from pathlib import Path
A = Path(__file__).resolve().parent; s = importlib.util.spec_from_file_location("couloir", A / "essai-couloir.py"); K = importlib.util.module_from_spec(s); s.loader.exec_module(K); G, B, ok, place, sac, jouer = K.G, K.B, K.ok, K.place, K.sac, K.jouer
SOL = f"execute in minecraft:overworld run tp Essai 604.5 {B.Y} 206.5 0 0"
def ici(mode="creative"):
    jouer("libre", "attends 0.7", t=6); B.rcon("kill @e[type=nexus:porte,x=590,y=140,z=202,dx=30,dy=20,dz=12]", f"gamemode {mode} Essai", SOL); time.sleep(1.5)
def vers(mot, t=20): return ["touche p", "attends 0.6", f"tape {mot}", "attends 0.4", "touche Return", f"perce {t}", "attends 0.3"]
def lancer(jar):
    jar = os.path.abspath(jar); env = {**os.environ, "JAR_SERVEUR": jar, "JEU": "--triche 3 --difficulte 1", "USINE": "1"}
    subprocess.run(["portable", f"cat > {B.L}/alsoft.conf"], input="[general]\ndrivers=wave\nfrequency=44100\nchannels=stereo\nsample-type=int16\n[wave]\nfile=/banc/photos/son.wav\n", text=True); subprocess.run(["portable", "envoyer", str(A / "ecran.sh"), f"{B.L}/outils/ecran.sh"], check=True, capture_output=True)
    subprocess.run([sys.executable, A / "banc.py", "servir", "monde"], env=env, check=True); B.rcon("fill 585 149 185 630 149 235 smooth_stone", "fill 585 150 202 630 158 235 air"); K.jeu(jar); ici(); time.sleep(4); G.photo("devant")
def dit(r): print("\n".join("      " + x[14:] for x in r.splitlines() if x[:1].isdigit())); return r
def journal(): return "\n".join("      | " + re.sub(r"^.*?INFO\]: ", "", x)[:230] for x in B.la(f"docker logs --since 80s {B.C} 2>&1 | grep -aE 'Failles|Ailleurs|Retour de|nexus-faille|nexus.*Exception'").splitlines()[-28:] if x.strip())
def mc():
    """Minecraft → Nether, puis retour par la même."""
    ici(); B.rcon(*K.SAC, "gamemode creative Essai"); s0 = sac(); r = dit(jouer(*vers("nether"), "avance 1.1", "attends 1", t=40)); ok("elle s'ouvre", "ouverte en" in r); d, p = place(); ok("dans le Nether", d == "minecraft:the_nether", (d, p)); G.photo("nether")
    r = dit(jouer("demi 1.2", "avance 1.6", "attends 0.6", t=20)); ok("revenu par elle", place()[0] == "minecraft:overworld", place()); ok("sac intact", sac() == s0); time.sleep(31); n = B.rcon("execute if entity @e[type=nexus:porte,x=590,y=140,z=202,dx=30,dy=20,dz=30]")[0]; ok("refermée seule", "failed" in n.lower() or "échou" in n.lower(), n); print(journal())
def regles():
    ici("survival"); B.rcon("clear Essai"); r = dit(jouer(*vers("nether", 3), t=15)); ok("sans tablette : non", "PAS OUVERTE" in r); G.photo("refus"); B.rcon("give Essai nexus:tablette 1"); ici("survival"); r = dit(jouer(*vers("nether"), t=30)); ok("avec : oui", "ouverte en" in r)
    r = dit(jouer("touche p", "attends 1.6", t=8)); n = B.rcon("execute if entity @e[type=nexus:porte,x=590,y=140,z=202,dx=30,dy=20,dz=30]")[0]; ok("P la referme", "failed" in n.lower(), n)
    B.rcon("fill 600 150 205 608 153 205 stone", "fill 600 150 210 608 153 210 stone", "fill 602 150 205 602 153 210 stone", "fill 607 150 205 607 153 210 stone", SOL.replace("206.5", "207.5")); time.sleep(.5); r = dit(jouer("tiens p 0.7", "perce 20", t=30)); ok("P tenu, dans une petite pièce : la dernière, à côté", "ouverte en" in r); G.photo("piece")
    r = dit(jouer("touche p", "attends 1", t=8)); B.rcon("fill 600 150 205 608 153 210 stone", f"fill 604 150 206 604 151 206 air"); time.sleep(.6); r = dit(jouer("tiens p 0.7", "perce 3", t=12)); ok("dans un trou d'un bloc : non", "PAS OUVERTE" in r); G.photo("trou"); B.rcon("fill 600 150 205 608 153 210 air"); print(journal())
def scenes():
    """Minecraft → Freedoom → usine → Nether, sans repasser par Minecraft entre les deux."""
    ici("survival"); B.rcon("clear Essai", *K.SAC); s0 = sac(); a = place(); r = dit(jouer(*vers("freedoom"), "avance 1", "attends 1", t=45)); ok("dans Freedoom", re.search("avance.*Freedoom", r), r[-200:]); G.photo("freedoom")
    r = dit(jouer(*vers("usine"), "vise .6", "avance 1.1", "attends 1", t=45)); ok("dans l'usine", re.search("avance.*usine", r, re.I), r[-200:]); G.photo("usine"); ok("le corps n'a pas bougé", place()[0] == a[0] and abs(place()[1][0] - a[1][0]) < 5, place())
    r = dit(jouer(*vers("nether"), "vise .6", "avance 1.1", "attends 1.5", t=45)); ok("dans le Nether", place()[0] == "minecraft:the_nether" and "dans Minecraft" in r, (place(), r[-200:])); G.photo("sorti"); ok("sac intact", sac() == s0, sac()); ok("on peut le blesser", "damage" in B.rcon("damage Essai 1 minecraft:generic")[0].lower()); print(journal())
def retours():
    """Par la même faille, dans l'autre sens ; refermée sans passer ; Échap."""
    ici(); a = place(); r = dit(jouer(*vers("freedoom"), "avance 1", "attends 0.6", *vers("usine"), "vise .6", "avance 1.1", "attends 0.6", t=70)); ok("dans l'usine", "dans Usine" in r or re.search("avance.*usine", r, re.I)); r = dit(jouer("demi 1.2", "avance 1.7", "attends 0.6", t=15)); ok("revenu dans Freedoom", "Freedoom" in r.splitlines()[-3], r[-160:]); G.photo("revenu")
    r = dit(jouer(*vers("nether"), "attends 0.5", "touche p", "attends 3", t=45)); ok("refermée sans passer : le corps est à A", place()[0] == a[0], place()); G.photo("recousue"); r = dit(jouer("touche Escape", "attends 0.6", "clic 0 16", "attends 0.8", t=10)); d, p = place(); ok("Échap : à A", d == a[0] and abs(p[0] - a[1][0]) < 5 and abs(p[2] - a[1][2]) < 5, (d, p))
    r = dit(jouer(*vers("freedoom"), "avance 1", "attends 0.6", *vers("monde"), "vise .6", "avance .9", "attends 0.8", "demi 1.2", "avance 1.2", "attends 0.6", t=70)); ok("ressorti dans Minecraft, puis revenu dans Freedoom par elle", "dans Minecraft" in r and "Freedoom" in r.splitlines()[-3], r[-160:]); print(journal())
def film(nom):
    ici(); r = "\n".join(["attends 1", "touche p", "attends 0.7", "tape freed", "attends 0.5", "touche Return", "perce 20", "attends 1.3", "avance 1", "attends 0.5", "touche p", "attends 0.7", "tape usine", "attends 0.5", "touche Return", "perce 20", "attends 1.3", "avance 1.1", "attends 1", "demi 1.1", "attends 1.2"]); f = B.T / "route.txt"; f.write_text(r); os.environ["SUITE"] = "1"; G.route(nom, str(f))
if __name__ == "__main__":
    q, a = (sys.argv[1:2] or ["aide"])[0], sys.argv[2:]
    if q in ("lancer", "mc", "regles", "scenes", "retours", "film"): globals()[q](*a)
    elif q == "joue": dit(jouer(*a)); print(journal(), place())
    elif q == "photo": G.photo(*a)
    elif q == "arreter": B.la(f"rm -f {B.L}/alsoft.conf"); subprocess.run([sys.executable, A / "banc.py", "arreter"])
    else: print(__doc__)
    sys.exit(len(K.RATE))
