#!/usr/bin/env python3
"""La preuve d'un univers qui n'est pas un Minecraft : l'usine (scene/), le serveur d'essai et le vrai client avec tout le modpack.
  essai-scene.py preparer          l'usine à côté du serveur d'essai (voisins.json) ; puis outils/essai-pack.sh
  essai-scene.py portail [tablette]  un vrai portail 3 × 3 vers elle, le joueur devant
  essai-scene.py touche "w" 1.2    tenir une touche ; tourner DX DY ; photo NOM ; film SECONDES NOM ; cmd "…" ; rejoindre
  essai-scene.py ranger            tout arrêter et retirer le voisin
Le banc se réserve d'abord : nexus-banc prendre."""
import json, os, re, secrets, subprocess, sys, time
from pathlib import Path
R = Path(__file__).resolve().parent.parent; S = Path("/tmp/nexus-inst/serveur"); V = Path("/tmp/nexus-vue"); CIBLES = Path(os.environ.get("CARGO_TARGET_DIR", Path.home() / ".cache/cargo-cibles/nexus-scene"))
X, Z = 2008, 2008; PORT = 26505; ENV = dict(os.environ, DISPLAY=":93")
def rcon(*c): return subprocess.run([sys.executable, R / "outils/rcon.py", "26391", "essai", *c], capture_output=True, text=True).stdout.strip()
def usine(): return max((p for q in ("release", "vite") if (p := CIBLES / q / "usine").exists()), key=os.path.getmtime)
def x(*a): subprocess.run(["xdotool", *map(str, a)], env=ENV)
def arreter():
    if (f := Path("/tmp/scene-usine.pid")).exists(): subprocess.run(["kill", f.read_text()], stderr=subprocess.DEVNULL); f.unlink()
def main(q, *a):
    if q == "preparer":
        arreter(); cle = secrets.token_hex(32); u = json.loads((Path(os.environ.get("UNIVERS", R.parent / "univers-atelier")) / "univers.json").read_text())["id"]
        (S / "voisins.json").write_text(json.dumps({"port": 26506, "ecoute": "127.0.0.1", "voisins": {"usine": {"url": f"http://127.0.0.1:{PORT}", "cle": cle}}}))
        p = subprocess.Popen([usine(), "--ecoute", f"127.0.0.1:{PORT}", "--voisin", f"{u}={cle}"], stdin=subprocess.DEVNULL, stdout=open("/tmp/scene-usine.log", "w"), stderr=subprocess.STDOUT, start_new_session=True); Path("/tmp/scene-usine.pid").write_text(str(p.pid)); time.sleep(1); print("usine", p.poll() or "en marche")
    elif q == "portail":
        rcon("gamerule doDaylightCycle false", "gamerule doMobSpawning false", "gamerule doWeatherCycle false", "time set 6000", "weather clear", f"forceload add {X - 18} {Z - 18} {X + 18} {Z + 18}", "kill @e[type=nexus:porte]"); time.sleep(3)
        F = Path("/tmp/scene-sol")
        if not F.exists():
            rcon(f"execute positioned {X} 0 {Z} positioned over motion_blocking_no_leaves run summon marker ~ ~ ~ {{Tags:[\"sol\"]}}"); h = int(float(re.search(r"(-?[\d.]+)d", rcon("data get entity @e[tag=sol,limit=1] Pos[1]")).group(1))); rcon("kill @e[tag=sol]", *[f"fill {X - 10} {y} {Z - 12} {X + 10} {y} {Z + 12} air" for y in range(h, h + 16)], f"fill {X - 10} {h - 1} {Z - 12} {X + 10} {h - 1} {Z + 12} grass_block"); F.write_text(str(h))
        h = int(F.read_text()); rcon(f"execute in minecraft:overworld run tp Essai {X}.5 {h} {Z - 5} 0 0")
        if a: print(rcon(f"execute positioned {X}.5 {h} {Z}.5 run nexus porte tablette usine scene:minecraft 0 0 0")); return
        T = [(0, -2), (1, -2), (2, -1), (2, 0), (2, 1), (1, 2), (0, 2), (-1, 2), (-2, 1), (-2, 0), (-2, -1), (-1, -2)]; g, p = f"{X + 5} {h} {Z + 3}", f"{X + 5} {h} {Z + 1}"
        rcon(*[f"setblock {X + u} {h + 1 + v} {Z} nexus:anneau" for u, v in T], f"setblock {p} nexus:pupitre", f"setblock {g} nexus:generateur"); time.sleep(1)
        print(rcon(f"nexus portail {g} remplir", f"nexus essai cable {g} {p}")); time.sleep(1); print(rcon(f"nexus portail {p} remplir", f"nexus portail {p} ouvrir usine scene:minecraft 0 0 0"))
    elif q == "touche": x("keydown", a[0]); time.sleep(float(a[1])); x("keyup", a[0])
    elif q == "tourner": x("mousemove_relative", "--", a[0], a[1])
    elif q == "photo": subprocess.run(["ffmpeg", "-loglevel", "error", "-y", "-f", "x11grab", "-video_size", "1280x720", "-i", ":93", "-frames:v", "1", V / f"{a[0]}.png"])
    elif q == "film": subprocess.Popen(["nice", "ffmpeg", "-loglevel", "error", "-y", "-f", "x11grab", "-framerate", "15", "-video_size", "1280x720", "-i", ":93", "-t", a[0], "-c:v", "libx264", "-preset", "ultrafast", "-crf", "20", V / f"{a[1]}.mp4"], stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, start_new_session=True)
    elif q == "rejoindre": x("mousemove", 640, 632, "click", 1); time.sleep(2); x("key", "ctrl+a"); x("type", "--delay", 60, "127.0.0.1:26390"); time.sleep(.5); x("key", "Return")   # depuis la liste des serveurs
    elif q == "cmd": print(rcon(*a))
    elif q == "ranger": subprocess.run(["pkill", "-f", "nexus-client/mc"]); rcon("stop"); arreter(); (S / "voisins.json").unlink(missing_ok=True)
    else: print(__doc__)
main(*(sys.argv[1:] or ["aide"]))
