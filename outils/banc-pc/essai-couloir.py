#!/usr/bin/env python3
"""Un niveau de Freedoom traversé comme un couloir (docs/COULOIR.md), avec le vrai mod : A, le niveau, B. Sur Hibou, ou DYSNO par « nexus-banc sur dysno ».
  essai-couloir.py lancer MOD.jar     serveur, jeu, le couloir posé (2 min) ; AUTRE=1 : B sur un deuxième serveur Minecraft
  essai-couloir.py traverser [NOM]    A → niveau fini pour de vrai → B, sac intact ; NOM : filmé avec le son (1 min)
  essai-couloir.py refus              Échap, porte repassée, sortie fermée, autre porte vers B, univers éteint, mort, retour interdit (1 min)
  essai-couloir.py libre ; retour ; autre   non obligé ; de B à A ; B sur un autre serveur (1 min chacun)
  essai-couloir.py deconnexion [serveur] ; essai-couloir.py revenu MOD.jar   le jeu, ou le serveur, tué pendant que le corps est à B : il se retrouve à A (1 min chacun)
  essai-couloir.py photo NOM ; essai-couloir.py arreter"""
import importlib.util, os, re, subprocess, sys, time
from pathlib import Path
A = Path(__file__).resolve().parent; s = importlib.util.spec_from_file_location("jeu", A / "essai-jeu.py"); G = importlib.util.module_from_spec(s); s.loader.exec_module(G); B = G.B; RATE = []
SAC = ["clear Essai", "gamemode survival Essai", 'give Essai diamond_sword[custom_name=\'"Durandal"\'] 1', "give Essai bread 17", "give Essai nexus:tablette 1", "xp set Essai 7 levels"]
# d'un bout à l'autre du premier niveau ; « touche e » ouvre une porte
NIVEAU = """va -11 -8
va 18.5 -8
va 25.5 -15.2
face 180 1.3
touche e
attends 1.2
va 25.5 -24
va 18.2 -32
face 90 1.2
touche e
attends 1.2
va 14.5 -32
va 13 -36
va 10 -39
va 10 -43.5
va 6 -47.3
va -3.5 -47.3
va -6 -47.6
va -6.8 -44
face 0 1.3
touche e
attends 1.2
va -7 -42
va -9.3 -41"""
# l'interrupteur ne fait qu'un mètre de large : trois angles
FIN = """va -9 -40.5
attends 0.5
va -12 -40.5
face 90 1
touche e
face 76 0.3
touche e
face 64 0.3
touche e
attends 2.5"""
SORTIE = """face 90 0.5
va -14 -40.5
attends 3"""
RETOUR = """mc 0
va -9 -40.5
va -7 -42.6
face 180 1.3
touche e
attends 1.2
va -6.8 -45.5
va -3.5 -47.3
va 6 -47.3
va 10 -43.5
va 10 -39
va 13 -36
va 14.8 -32.3
face 270 1.3
touche e
attends 1.2
va 19 -32
va 25.5 -24
va 25.5 -17.3
face 0 1.3
touche e
attends 1.2
va 25.5 -13
va 18.5 -8
va 7 -8
face 90 1
touche e
attends 1.3
va 4.5 -8
attends 4.5
va -10 -8
va -17 -8
attends 3"""
BOB = B.RC + 5
def ok(q, v, d=""): print("  ok   " if v else "  RATÉ ", q, "" if v else d, flush=True); v or RATE.append(q)
def place(): r = B.rcon("data get entity Essai Dimension", "data get entity Essai Pos"); d = re.search(r'"(.+)"', r[0]); return (d[1] if d else "?"), [float(x) for x in re.findall(r"(-?[\d.]+)d", r[1])]
def sac(): return [re.sub(r"^.*?data: ", "", x) for x in B.rcon("data get entity Essai Inventory", "data get entity Essai XpLevel")]
def pres(c, r=6): d, p = place(); return len(p) == 3 and d == c[0] and max(abs(p[0] - c[1]), abs(p[2] - c[3])) < r
PA = ("minecraft:overworld", 610.5, B.Y, 200.5); PB = ("minecraft:the_nether", 500.5, 80, 500.5)
def poser():
    B.rcon("gamerule doImmediateRespawn true")
    X, Y, Z = PB[1:]; f = "execute in minecraft:the_nether run "; B.rcon("kill @e[type=nexus:porte]", f + "forceload add 468 468 532 532"); time.sleep(4)
    B.rcon(f + "fill 484 80 484 516 92 516 air", f + "fill 484 79 484 516 79 516 crimson_nylium", *[f + f"setblock {x} 80 {z} {b}" for x, z, b in ((492, 494, "shroomlight"), (508, 495, "shroomlight"), (496, 490, "crimson_fungus"), (504, 489, "warped_fungus"), (500, 486, "gilded_blackstone"), (493, 503, "warped_roots"))], f + "place feature minecraft:crimson_fungus 495 80 488")
    r = B.rcon(f"execute positioned {PA[1]} {PA[2]} {PA[3]} rotated 180 0 run nexus couloir essai entree freedoom couloir", f"execute in {PB[0]} positioned {X} {Y} {Z} rotated 180 0 run nexus couloir essai sortie sortie", "nexus couloir liste"); print(*r)
    if os.environ.get("AUTRE"):
        jusqua(lambda: B.rcon("list", port=BOB)[0], 60); B.rcon("fill -12 -60 -14 12 -52 6 air", "fill -12 -61 -14 12 -61 6 cherry_planks", "place feature minecraft:cherry -4 -60 -8", "setblock 4 -60 -7 sea_lantern", port=BOB)
        print(*B.rcon("fill 616 149 190 634 149 212 smooth_stone", "fill 616 150 190 634 156 212 air", f"execute positioned {PA[1] + 14} {PA[2]} {PA[3]} rotated 180 0 run nexus couloir loin entree freedoom couloir", f"execute positioned {PA[1] + 14} {PA[2]} {PA[3]} rotated 180 0 run nexus couloir loin ailleurs bob minecraft:overworld 0.5 -60 0.5 0 sortie"))
def ici(z=205): B.rcon("gamemode survival Essai", f"execute in minecraft:overworld run tp Essai {PA[1]} {PA[2]} {z} 180 0")
def jeu(jar):
    r = subprocess.run([sys.executable, A / "banc.py", "jeu", "jeu", "--jar", jar, "--plus", str(B.T / "pilote.jar"), "--garder", *(["--mods-moins", os.environ["MODS_MOINS"]] if os.environ.get("MODS_MOINS") else []), "--mem", "3072", "--scenes", "vide", "--jvm=-Dpilote=/banc/jeu/pilote.txt", "--options", "guiScale:3 soundCategory_master:1.0 soundCategory_music:0.0"], capture_output=True, text=True); print(r.stdout[-600:]); r.returncode and sys.exit(r.stderr[-1500:])
def lancer(jar):
    jar = os.path.abspath(jar); env = {**os.environ, "JAR_SERVEUR": jar, "JEU": "--triche 3 --difficulte 1"}
    subprocess.run(["portable", f"cat > {B.L}/alsoft.conf"], input="[general]\ndrivers=wave\nfrequency=44100\nchannels=stereo\nsample-type=int16\n[wave]\nfile=/banc/photos/son.wav\n", text=True); subprocess.run(["portable", "envoyer", str(A / "ecran.sh"), f"{B.L}/outils/ecran.sh"], check=True, capture_output=True)
    subprocess.run([sys.executable, A / "banc.py", "servir", "monde"], env=env, check=True); poser()
    jeu(jar); B.rcon(*SAC); ici(); time.sleep(6); G.photo("devant")
def jouer(*l, t=75):
    """La feuille de route, sans film ; rend le journal du pilote."""
    B.la(f": > {G.J}/pilote.txt.journal"); subprocess.run(["portable", f"cat > {G.J}/p.tmp && mv {G.J}/p.tmp {G.J}/pilote.txt"], input="\n".join(l), text=True); fin = time.time() + t
    while time.time() < fin and "FINI" not in (r := B.la(f"cat {G.J}/pilote.txt.journal")) and "BLOQU" not in r and "PAS OUV" not in r: time.sleep(.7)
    if "BLOQU" in r: G.photo("bloque"); jouer("touche Escape", "attends 0.6", "clic 0 16", t=6)
    return r
ENTRER = "attends 0.5\nmc 180"
def neuf(): B.la(f"docker stop -t 1 {B.C}u; rm -rf {B.L}/freedoom/parties; docker start {B.C}u"); time.sleep(12)   # jamais sous un moteur qui tourne : sa sauvegarde échouerait
def rendu(): return "Retour de" in B.la(f"docker logs --since 60s {B.C} 2>&1 | grep -a 'Retour de' | tail -1")
def traverser(nom=None):
    neuf(); B.rcon(*SAC); ici(); time.sleep(3); s0 = sac(); r = "\n".join((ENTRER, NIVEAU, FIN, SORTIE))
    if nom: f = B.T / "route.txt"; f.write_text(r); os.environ["SUITE"] = "1"; G.route(nom, str(f))
    else: print(jouer(r))
    print("place :", place()); ok("ressorti à B", pres(PB)); ok("sac intact", sac() == s0, (s0, sac())); ok("plus en traversée : on peut le blesser", "damage" in B.rcon("damage Essai 1 minecraft:generic")[0].lower())
def refus():
    B.rcon(*SAC); ici(); time.sleep(2); s0 = sac(); entrer = lambda: "PAS" not in jouer(ENTRER, t=20)
    ok("la tablette n'ouvre pas à côté de B", "couloir" in B.rcon(f"nexus porte tablette ici {PB[0]} {PB[1] + 5} 80 {PB[3]}")[0]); ok("ni une porte simple", "couloir" in B.rcon(f"nexus porte simple ici {PB[0]} {PB[1] - 9} 80 {PB[3]}")[0])
    ok("il entre", entrer()); jouer("touche Escape", "attends 0.8", "clic 0 16", "attends 0.8", t=10); ok("Échap : à A", pres(PA), place()); ok("sac intact", sac() == s0)
    ici(); time.sleep(1); ok("il entre", entrer()); B.rcon("kill Essai"); time.sleep(3); n = B.rcon("execute as @e[type=item] at @s if entity @s[x=600,y=140,z=190,dx=20,dy=20,dz=20] run data get entity @s Item.id"); ok("mort : son sac est tombé à A", "diamond_sword" in n[0], n); B.rcon("kill @e[type=item]", "kill @e[type=experience_orb]", *SAC); ici(); time.sleep(1.5)
    ok("il entre", entrer()); B.la(f"docker stop -t 1 {B.C}u"); time.sleep(4); ok("univers éteint : à A", pres(PA), place()); ok("sac intact", sac() == s0, sac()); B.la(f"docker start {B.C}u")
def jusqua(q, t=60):
    fin = time.time() + t
    while time.time() < fin:
        try:
            if q(): return True
        except Exception: pass
        time.sleep(1)
    return False
def attente():
    """Niveau fini, corps à B, pas encore sorti."""
    neuf(); B.rcon(*SAC); ici(); time.sleep(2); s0 = sac(); r = jouer("\n".join((ENTRER, NIVEAU, FIN))); print("\n".join(x[8:] for x in r.splitlines()[-9:])); pres(PB, 3) or G.photo("attente"); ok("le corps attend à B", pres(PB, 3), place()); B.rcon("damage Essai 5 minecraft:generic"); ok("intouchable", "20.0f" in B.rcon("data get entity Essai Health")[0]); return s0
def autre():
    """B sur un deuxième serveur Minecraft (lancer avec AUTRE=1)."""
    neuf(); B.rcon(*SAC, f"execute in minecraft:overworld run tp Essai {PA[1] + 14} {PA[2]} 205 180 0"); time.sleep(3); r = jouer("\n".join((ENTRER, NIVEAU, FIN, SORTIE)) + "\nattends 3"); print("\n".join(x[8:] for x in r.splitlines()[-4:]))
    ok("parti de ce serveur", "Essai" not in B.rcon("list")[0].split(":")[-1]); p = [float(x) for x in re.findall(r"(-?[\d.]+)d", B.rcon("data get entity Essai Pos", port=BOB)[0])]; ok("arrivé à B, chez bob", len(p) == 3 and abs(p[0] - .5) < 4 and abs(p[2] - .5) < 5, p); G.photo("autre")
def libre():
    """Non obligé : « Aller de l'autre côté » au menu."""
    B.rcon(*SAC, "nexus couloir essai oblige false"); time.sleep(1); ici(); time.sleep(2); s0 = sac(); print(jouer(ENTRER, "touche Escape", "attends 0.8", "clic 0 42", "attends 4", t=25)[-120:]); ok("passé à B sans finir", pres(PB), place()); ok("sac intact", sac() == s0); B.rcon("nexus couloir essai oblige true")
def retour():
    """De B à A : interdit, puis permis."""
    X, Y, Z = PB[1:]; la = lambda: B.rcon("gamemode survival Essai", f"execute in {PB[0]} run tp Essai {X} {Y} {Z - 5} 0 0")
    neuf(); B.rcon(*SAC); la(); time.sleep(3); r = jouer("attends 0.5", "mc 0", t=12); ok("interdit : la porte ne prend pas", "passé" not in r and place()[0] == PB[0], r[-90:])
    B.rcon("nexus couloir essai retour true"); time.sleep(1); la(); time.sleep(4); s0 = sac(); r = jouer(RETOUR); print("\n".join(x[8:] for x in r.splitlines()[-5:])); ok("ressorti à A", pres(PA), place()); ok("sac intact", sac() == s0); B.rcon("nexus couloir essai retour false")
def deconnexion(quoi="jeu"):
    """Le corps est à B, le niveau fini, et le jeu meurt (ou le serveur, juste après une sauvegarde) : au retour, il est à A."""
    couper(attente(), quoi)
def couper(s0, quoi):
    if quoi == "jeu": B.la(f"docker kill {B.C}"); ok("le serveur le voit partir", jusqua(lambda: "Essai" not in B.rcon("list")[0], 40))
    else: B.rcon("save-all flush"); B.la(f"docker kill {B.C}s {B.C}; docker start {B.C}s"); jusqua(lambda: B.rcon("list")[0], 60)
    (A / "../../mod/build/sac.txt").resolve().write_text(repr(s0)); print("puis : essai-couloir.py revenu MOD.jar")
def revenu(jar):
    os.environ["TEL_QUEL"] = "1"; jeu(os.path.abspath(jar)); time.sleep(3); s0 = eval((A / "../../mod/build/sac.txt").resolve().read_text())
    ok("à A", pres(PA), place()); ok("sac intact", sac() == s0, sac()); ok("on peut le blesser", "damage" in B.rcon("gamemode survival Essai", "damage Essai 1 minecraft:generic")[1].lower())
if __name__ == "__main__":
    q, a = (sys.argv[1:2] or ["aide"])[0], sys.argv[2:]
    if q in ("lancer", "traverser", "refus", "poser", "autre", "libre", "retour", "deconnexion", "revenu"): globals()[q](*a)
    elif q == "photo": G.photo(*a)
    elif q == "arreter": B.la(f"rm -f {B.L}/alsoft.conf"); subprocess.run([sys.executable, A / "banc.py", "arreter"])
    else: print(__doc__)
    sys.exit(len(RATE))
