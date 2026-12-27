#!/usr/bin/env python3
"""Un univers qui n'est pas un Minecraft ne touche jamais au sac : un vrai jeu visite l'usine (scene/), puis tout ce qui peut mal finir. BANC=n comme essai-chacun.py ; environ 3 min.
  essai-scene-sac.py             Échap, porte repassée, coups reçus, usine coupée, mort, jeu tué, serveur tué pendant la visite"""
import importlib.util, json, os, re, secrets, subprocess, sys, time
from pathlib import Path
R = Path(__file__).resolve().parent; s = importlib.util.spec_from_file_location("ec", R / "essai-chacun.py"); K = importlib.util.module_from_spec(s); s.loader.exec_module(K); E, rcon, ok, attendre = K.E, K.rcon, K.ok, K.attendre
PORT = 26505 + 100 * E.N; X = {**os.environ, "DISPLAY": ":" + os.environ.get("ECRAN", "93")}; CLE = secrets.token_hex(32); U = None
def usine():
    global U; C = Path(os.environ.get("CARGO_TARGET_DIR", Path.home() / ".cache/cargo-cibles/nexus-scene")); p = max((f for q in ("release", "vite") if (f := C / q / "usine").exists()), key=os.path.getmtime)
    U = subprocess.Popen([p, "--ecoute", f"127.0.0.1:{PORT}", "--voisin", f"{json.loads((R.parent.parent / 'univers-atelier/univers.json').read_text())['id']}={CLE}"], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
def x(*a): return subprocess.run(["xdotool", *map(str, a)], env=X, capture_output=True, text=True).stdout
def dedans(): n = x("search", "--name", ".").split(); return any("usine" in x("getwindowname", i).lower() for i in n)
def entrer():
    rcon("a", "kill @e[type=nexus:porte]", "tp Essai 8.5 -60 5 0 0"); time.sleep(1)
    o = attendre(lambda: "ouverte" in rcon("a", "execute positioned 8.5 -60 8.5 run nexus porte tablette usine scene:minecraft 0 0 0"), 40)
    for _ in range(6):   # l'usine se charge chez lui pendant qu'il est près ; il recommence tant qu'elle n'est pas prête
        time.sleep(3); rcon("a", "tp Essai 8.5 -60 7.5 0 0"); time.sleep(.6); x("keydown", "w"); time.sleep(.6); x("keyup", "w")
        if attendre(dedans, 3): return True
        rcon("a", "tp Essai 8.5 -60 5 0 0")
    print("  porte :", o); return False
def journal(): return (K.V / f"chacun{E.N}A.log").read_text(errors="replace")
def dehors(t=12): return attendre(lambda: not dedans(), t)
def fin(non=None): U and U.kill(); K.fin(non)
def principal():
    E.preparer(); K.shutil.rmtree(K.C, ignore_errors=True); d = E.D / "a"; f = d / "server.properties"; f.write_text(f.read_text() + "allow-flight=true\nmax-tick-time=-1\n"); (d / "voisins.json").write_text(json.dumps({"port": E.S["a"][3], "ecoute": "127.0.0.1", "voisins": {"usine": {"url": f"http://127.0.0.1:{PORT}", "cle": CLE}}}))
    usine(); K.relancer("a"); rcon("a", "gamerule doMobSpawning false", "gamerule fallDamage false", "gamerule naturalRegeneration false", "gamerule doImmediateRespawn true", "defaultgamemode survival", "forceload add 0 0 15 15", "setworldspawn 8 -60 3")
    K.ouvrir("A", "a"); print(f"dans le jeu en {time.time() - T0:.0f} s"); rcon("a", "gamemode survival Essai", "clear Essai", *K.PLEIN); time.sleep(1); s0 = K.sac("a"); sac = lambda: K.sac("a") == s0
    if not entrer(): fin("il n'entre pas dans l'usine")
    ok("dans l'usine : son sac est resté dans Minecraft", sac(), K.sac("a")); vie = rcon("a", "data get entity Essai Health"); rcon("a", "damage Essai 4 minecraft:mob_attack", "execute at Essai run summon item ~ ~ ~ {Tags:[sol],Item:{id:\"minecraft:diamond\",count:3}}"); time.sleep(2)
    ok("rien n'atteint son corps, rien n'entre dans son sac", rcon("a", "data get entity Essai Health") == vie and sac(), K.sac("a")); rcon("a", "kill @e[type=item]")
    x("key", "Escape"); time.sleep(1.2); x("mousemove", 630, 380); time.sleep(.3); x("mousemove", 640, 392); time.sleep(.3); x("mousemove", 641, 393, "click", 1); ok("Échap, « Revenir à la porte »", dehors() and "à sa demande" in journal(), journal()[-300:]); ok("sac intact", sac(), K.sac("a"))
    ok("il y retourne", entrer()); x("keydown", "s"); time.sleep(1.5); x("keyup", "s"); ok("il repasse la porte à reculons", dehors(5) and "porte repassée" in journal()); ok("sac intact", sac(), K.sac("a"))
    ok("il y retourne", entrer()); U.kill(); U.wait(); ok("l'usine coupée le ramène", dehors(40) and "coupé" in journal()); ok("sac intact", sac(), K.sac("a")); usine(); time.sleep(6)
    ok("il y retourne", entrer()); rcon("a", "kill Essai"); ok("mort pendant la visite : ramené", dehors()); time.sleep(1.5); sol = E.combien("a", "@e[type=item]"); n = s0[0].count("Slot"); ok(f"ses {n} piles sont au sol près de la porte, rien de perdu ni en double", sol == n and "Slot" not in K.sac("a")[0] and K.sac("a")[1] == s0[1], (sol, n, K.sac("a")))
    rcon("a", "kill @e[type=item]", "kill @e[type=experience_orb]", "clear Essai", "xp set Essai 0 levels", "xp set Essai 0 points", *K.PLEIN); time.sleep(1); ok("sac remis", sac(), K.sac("a"))
    ok("il y retourne", entrer()); K.fermer("A", True); attendre(lambda: not K.la("a"), 40); K.ouvrir("A", "a"); time.sleep(2); ok("jeu tué pendant la visite : tout est là", sac(), K.sac("a")); ok("il est dans Minecraft, visible et vulnérable", not dedans() and "damage" in rcon("a", "damage Essai 1 minecraft:generic").lower())
    ok("il y retourne", entrer()); rcon("a", "save-all flush"); E.tuer("a"); ok("serveur tué pendant la visite : le jeu en sort", dehors(40)); K.relancer("a"); K.ouvrir("A", "a"); time.sleep(2); ok("tout est là", sac(), K.sac("a")); E.P.setdefault("b", E.P["a"]); (E.D / "b/sortie.log").write_text(""); fin()
T0 = K.t0 = time.time()
if __name__ == "__main__": sys.exit(__doc__) if sys.argv[1:] else principal()
