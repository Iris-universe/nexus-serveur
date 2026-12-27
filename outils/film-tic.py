#!/usr/bin/env python3
"""Tic D'ESSAI vu dans le vrai jeu, sans réseau : lancé par outils/banc-pc/film-tic.sh, il attend des ordres Python (film/ordre.py) et répond dans film/dit.txt."""
import contextlib, importlib.util, io, os, shutil, subprocess, sys, threading, time, traceback
from pathlib import Path
s = importlib.util.spec_from_file_location("t", Path(__file__).with_name("essai-tic-univers.py")); t = importlib.util.module_from_spec(s); s.loader.exec_module(t); globals().update({k: x for k, x in vars(t).items() if not k.startswith("__")})
F = Path("/b/film"); J = Path("/banc/jeu"); t.QUI = sys.argv[1]; prep = v.preparer
def preparer():                                          # le même serveur que l'essai, avec les mods que le joueur a aussi
    prep(); d = v.D / "a"; (d / "mods").mkdir(exist_ok=True); [shutil.copy(m, d / "mods") for m in Path("/banc/serveur/mods").glob("*.jar") if not m.name.startswith("nexus")]
    f = d / "server.properties"; f.write_text(f.read_text().replace("view-distance=4", "view-distance=8") + "gamemode=creative\nforce-gamemode=true\n")
v.preparer = preparer
def x(c): return subprocess.run(["bash", "-c", c], capture_output=True, text=True).stdout
FEN = '$(xdotool search --name "Minecraft|Freedoom|usine" | tail -1)'
def tp(X, y, z, yaw, tan=0): rcon("a", f"execute in {M} run tp Essai {X} {y} {z} {yaw} {tan}")
def photo(n): x(f"ffmpeg -loglevel error -y -f x11grab -window_id {FEN} -i $DISPLAY -frames:v 1 {F}/{n}.png")
def film(n, s): return subprocess.Popen(["bash", "-c", f"exec ffmpeg -loglevel error -y -f x11grab -framerate 30 -window_id {FEN} -i $DISPLAY -t {s} -vf scale=1280:-2 -c:v libx264 -preset veryfast -crf 22 -pix_fmt yuv420p {F}/{n}.mp4"])
def route(*l): p = J / "pilote.txt"; (J / "p.tmp").write_text("\n".join(l)); (J / "p.tmp").rename(p)
def journal(): return (J / "pilote.txt.journal").read_text() if (J / "pilote.txt.journal").exists() else ""
def jouer():
    shutil.rmtree(J / "mods", ignore_errors=True); shutil.copytree("/banc/mods-actuel", J / "mods"); [m.unlink() for m in (J / "mods").glob("nexus-*.jar")]
    shutil.copy(max((v.R / "mod/build/libs").glob("nexus-*.jar"), key=os.path.getmtime), J / "mods"); shutil.copy("/banc/pilote-tic.jar", J / "mods/pilote.jar"); (J / "pilote.txt.journal").unlink(missing_ok=True); (J / "pilote.txt").unlink(missing_ok=True)
    o = {"tutorialStep": "none", "onboardAccessibility": "false", "skipMultiplayerWarning": "true", "joinedFirstServer": "true", "maxFps": "120", "enableVsync": "false", "lang": "fr_fr", "pauseOnLostFocus": "false", "soundCategory_master": "0.0", "guiScale": "2", "renderDistance": "8"}; (J / "options.txt").write_text("".join(f"{k}:{w}\n" for k, w in o.items()))
    return subprocess.Popen(["/opt/v/bin/portablemc", "--main-dir", "/banc/mc", "start", "neoforge::21.1.268", "--fetch-exclude-all", "--mc-dir", str(J), "--jvm-arg=-Xmx3072M", f"--jvm-arg=-Dpilote={J}/pilote.txt", "--resolution", "1920x1080", "-u", "Essai", "--join-server", "127.0.0.1", "--join-server-port", str(v.S["a"][1])], stdout=open(F / "jeu.log", "w"), stderr=subprocess.STDOUT)
debut(True); n.veut("na"); G = jouer(); print("entré" if attendre(lambda: "Essai" in rcon("a", "list"), 240) else "PAS ENTRÉ")
while True:
    o = F / "ordre.py"
    if not o.exists(): time.sleep(.1); continue
    c = o.read_text(); o.unlink(); b = io.StringIO()
    with contextlib.redirect_stdout(b):
        try: exec(compile(c, "ordre", "exec"), globals())
        except BaseException: print(traceback.format_exc())
    (F / "d.tmp").write_text(b.getvalue()); (F / "d.tmp").rename(F / "dit.txt")
