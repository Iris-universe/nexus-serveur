#!/usr/bin/env python3
"""De Minecraft à un vrai jeu et retour, avec le vrai mod, sur Hibou : images par seconde et film.
  nexus-banc prendre 30 hibou, puis : essai-jeu.py lancer MOD.jar [options du jeu, ex. --triche 2]   serveur, jeu, le joueur devant la porte (2 min)
  essai-jeu.py route NOM [FEUILLE]     suit la feuille de route (Pilote.java) en filmant ; sans feuille : celle de la vidéo
  essai-jeu.py photo NOM ; essai-jeu.py journal ; essai-jeu.py arreter"""
import importlib.util, os, re, subprocess, sys, time
from pathlib import Path
A = Path(__file__).resolve().parent; s = importlib.util.spec_from_file_location("banc", A / "banc.py"); B = importlib.util.module_from_spec(s); s.loader.exec_module(B); J = f"{B.L}/jeu"
ROUTE = """attends 1
mc 180
attends 1
va -10 -8
va -5 -8
va -4 -3
va 10 -3
va 27 -3
va 30 0
va 30 4.4
face 0 0.6
touche e
attends 1.2
tire 2.5
va 30 9
tire 4
va 26 11
tire 4
va 30 9
va 30 5.6
face 180 0.6
touche e
attends 1.2
va 30 1
va 27 -3
va 10 -3
va -4 -3
va -5 -7.5
va -8 -8
va -11 -8
face 90 0.5
va -17 -8
attends 1.5
mc 180
attends 1
va -10 -8
face 270 0.6
attends 1.5
touche Escape
attends 2"""
def x(c): return B.la(f"docker exec {B.C} bash -c 'export DISPLAY=$(cat /tmp/ecran); {c}'")
def fenetre(): return 'xdotool search --name "Minecraft|Freedoom|usine" | tail -1'
def poser(z=209): B.rcon("gamemode creative Essai", "clear Essai", f"execute in minecraft:overworld run tp Essai 610.5 {B.Y} {z} 180 0")
def lancer(jar, *opt):
    # les sons du jeu dans un fichier, pour le film ; ecran.sh le voit et s'en sert
    subprocess.run(["portable", f"cat > {B.L}/alsoft.conf"], input="[general]\ndrivers=wave\nfrequency=44100\nchannels=stereo\nsample-type=int16\n[wave]\nfile=/banc/photos/son.wav\n", text=True); subprocess.run(["portable", "envoyer", str(A / "ecran.sh"), f"{B.L}/outils/ecran.sh"], check=True, capture_output=True)
    jar = os.path.abspath(jar); subprocess.run([sys.executable, A / "banc.py", "servir", "monde"], env={**os.environ, "JAR_SERVEUR": jar, **({"USINE": "1"} if os.environ.get("LEQUEL") == "usine" else {"JEU": " ".join(opt) or "1"})}, check=True)
    r = subprocess.run([sys.executable, A / "banc.py", "jeu", "jeu", "--jar", jar, "--plus", str(B.T / "pilote.jar"), "--garder", "--mem", "3072", "--scenes", "vide", f"--jvm=-Dpilote=/banc/jeu/pilote.txt", "--options", os.environ.get("OPTIONS", "guiScale:3 soundCategory_master:1.0 soundCategory_music:0.0")], capture_output=True, text=True); r.returncode and sys.exit(r.stdout + r.stderr); poser(); time.sleep(6); photo("devant")
def photo(n): x(f"ffmpeg -loglevel error -y -f x11grab -window_id $({fenetre()}) -i $DISPLAY -frames:v 1 /banc/photos/jeu-{n}.png"); subprocess.run(["portable", "recevoir", f"{B.L}/photos/jeu-{n}.png", str(B.T)], capture_output=True); print(B.T / f"jeu-{n}.png")
def route(nom, feuille=None):
    if not os.environ.get("SUITE"): poser(); time.sleep(3)
    t = Path(feuille).read_text() if feuille else ROUTE; film = os.environ.get("SANS_FILM") is None
    if film: B.la(f"docker exec -d {B.C} bash -c 'export DISPLAY=$(cat /tmp/ecran); ffmpeg -loglevel error -y -f x11grab -framerate 30 -window_id $({fenetre()}) -i $DISPLAY -t 100 -c:v libx264 -preset ultrafast -crf 18 -pix_fmt yuv420p /banc/photos/{nom}.mkv'")
    son = int(B.la(f"stat -c %s {B.L}/photos/son.wav") or 0); d = int(B.la(f": > {J}/pilote.txt.journal; date +%s%3N")); subprocess.run(["portable", f"cat > {J}/p.tmp && mv {J}/p.tmp {J}/pilote.txt"], input=t, text=True); fin = time.time() + 95
    while time.time() < fin and "FINI" not in (l := B.la(f"tail -40 {J}/pilote.txt.journal")): time.sleep(1.5)
    B.la(f"cp {J}/pilote.txt.journal {J}/journal-{nom}; : > {J}/pilote.txt.journal"); f = int(B.la("date +%s%3N")); x("pkill -INT ffmpeg"); time.sleep(1.5); print(B.la(f"cat {J}/journal-{nom}; docker logs --tail 4000 {B.C} 2>&1 | grep -aE 'Univers|Retour de|nexus-scene' | tail -5"))
    im = [float(z) for l in B.la(f"grep ^S {J}/mesure.txt").splitlines() if len(q := l.split()) > 8 and d < int(q[1]) < f for z in q[8].split(",")]; st = B.stats(im); print(f"images par seconde {st['ips']}, 1 % le plus lent {1000 / st['p99']:.0f}, la pire {st['pire']:.0f} ms, {len(im)} images")
    if film: subprocess.run(["portable", "recevoir", f"{B.L}/photos/{nom}.mkv", str(B.T)], capture_output=True); B.la(f"cp {B.L}/photos/son.wav {B.L}/photos/{nom}.wav"); subprocess.run(["portable", "recevoir", f"{B.L}/photos/{nom}.wav", str(B.T / f"{nom}.wav")], capture_output=True); subprocess.run(["nice", "ffmpeg", "-loglevel", "error", "-y", "-i", B.T / f"{nom}.mkv", "-ss", f"{max(0, son - 44) / 176400:.2f}", "-i", B.T / f"{nom}.wav", "-map", "0:v", "-map", "1:a", "-c:v", "libx264", "-preset", "veryfast", "-crf", os.environ.get("CRF", "24"), "-vf", "scale=1280:-2", "-pix_fmt", "yuv420p", "-c:a", "aac", "-shortest", "-movflags", "+faststart", B.T / f"{nom}.mp4"]); print(B.T / f"{nom}.mp4")
if __name__ == "__main__":
    q, a = (sys.argv[1:2] or ["aide"])[0], sys.argv[2:]
    if q in ("lancer", "route", "photo"): globals()[q](*a)
    elif q == "journal": print(B.la(f"cat {J}/pilote.txt.journal; docker logs --tail 40 {B.C} 2>&1"))
    elif q == "arreter": B.la(f"rm -f {B.L}/alsoft.conf"); subprocess.run([sys.executable, A / "banc.py", "arreter"])
    else: print(__doc__)
