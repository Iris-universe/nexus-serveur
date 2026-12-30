#!/usr/bin/env python3
"""La première heure de quelqu'un qui découvre : monde normal, survie, modpack complet, vrai jeu sur Hibou (vraie puce graphique, le VPS est trop bridé).
  nexus-banc prendre 60 hibou, puis : essai-heure.py neuf MOD.jar     monde neuf, le joueur entre au départ (2 min) ; reprendre MOD.jar : la même partie
  essai-heure.py cmd "say x" …      ordres au serveur
  essai-heure.py x "xdotool key e"  vrai clavier (jamais la vraie souris : l'écran virtuel plante)
  essai-heure.py ordre "utilise" "attaque 3" "clic 960 540" "appuie 960 540" "lache" "case 2" "molette -1" …   la main (Mesure.java) ; écrans en pixels
  essai-heure.py regard LACET TANGAGE | vers X Y Z    où il regarde
  essai-heure.py photo NOM          → $BANC_T/NOM.png
  essai-heure.py ami                un deuxième vrai joueur dans la même partie ; ensuite QUI=Ami devant une commande : c'est sa main à lui
  essai-heure.py arreter            (le monde reste sur Hibou jusqu'au prochain « neuf »)
Variables : UNIVERS=dossier d'univers, BANC_T=dossier de travail."""
import importlib.util, json, math, os, subprocess, sys, shlex, shutil, time
from pathlib import Path
os.environ.setdefault("BANC_T", "/tmp/nexus-heure"); os.environ.setdefault("MEM_SERVEUR", "1800")
A = Path(__file__).resolve().parent; s = importlib.util.spec_from_file_location("banc", A / "banc.py"); B = importlib.util.module_from_spec(s); s.loader.exec_module(B)
J, CJ = (f"{B.L}/jeu", B.C) if B.QUI == "Essai" else (f"{B.L}/jeu-{B.QUI.lower()}", f"{B.C}-{B.QUI.lower()}"); UNIVERS = os.environ.get("UNIVERS", str(B.R.parent / "univers-atelier"))
def x(c): return B.la(f"docker exec {CJ} bash -c 'export DISPLAY=$(cat /tmp/ecran); {c}'")
def ordre(*l): t = "\n".join(l); B.la(f"printf '%s\\n' '{t}' > {J}/o.tmp; mv {J}/o.tmp {J}/mesure.txt.ordre; for i in $(seq 40); do [ -e {J}/mesure.txt.ordre ] || break; sleep .05; done"); time.sleep(.06 if B.ICI else .15)   # lu, donc le suivant ne l'écrase pas
def ou(): import re; p = B.rcon("data get entity Essai Pos")[0]; return [float(v) for v in re.findall(r"(-?[\d.]+)d", p)]
def vers(a, b, c):
    p = ou(); d = (a - p[0], b - p[1] - 1.62, c - p[2]); ordre(f"regard {math.degrees(math.atan2(-d[0], d[2])):.2f} {-math.degrees(math.atan2(d[1], math.hypot(d[0], d[2]))):.2f}")
def photo(n):
    x(f'ffmpeg -loglevel error -y -f x11grab -window_id $(xdotool search --name Minecraft | tail -1) -i $DISPLAY -frames:v 1 /banc/photos/{n}.png')
    if not B.ICI: subprocess.run(["portable", "recevoir", f"{B.L}/photos/{n}.png", str(B.T)], capture_output=True)
    return B.T / f"{n}.png"
def neuf(jar):
    B.T.mkdir(exist_ok=True); os.environ["JAR_SERVEUR"] = jar; B.preparer([]); d = B.T / "heure"; shutil.rmtree(d, ignore_errors=True); shutil.move(B.S, d)
    subprocess.run([sys.executable, B.R / "outils/univers.py", "poser", UNIVERS, d], check=True, stdout=subprocess.DEVNULL)
    p = d / "server.properties"; t = p.read_text().replace("gamemode=creative", "gamemode=survival").replace("spawn-monsters=false", "spawn-monsters=true").replace("spawn-animals=false", "spawn-animals=true").replace("level-type=minecraft\\:flat", "level-type=minecraft\\:normal"); p.write_text(t)
def lancer(jar):
    os.environ["JAR_SERVEUR"] = jar; e = subprocess.run(["portable", "ssh-cmd"], capture_output=True, text=True).stdout.strip(); h = subprocess.run(["portable", "hote"], capture_output=True, text=True).stdout.strip(); d = B.T / "heure"; B.arreter_serveur()
    if sys.argv[1] == "reprendre": subprocess.run([sys.executable, B.R / "outils/univers.py", "poser", UNIVERS, d], check=True, stdout=subprocess.DEVNULL)   # l'univers à jour, la partie gardée
    [f.unlink() for f in (d / "mods").glob("nexus-*.jar")]; shutil.copy(jar, d / "mods/nexus-neoforge-banc.jar"); plus = os.environ.get("MODS_PLUS", "").split()   # MODS_PLUS : d'autres mods, des deux côtés
    [f.unlink() for f in (d / "mods").glob("plus-*.jar")]; [shutil.copy(x, d / f"mods/plus-{Path(x).name}") for x in plus]
    garde = [] if sys.argv[1] == "neuf" else ["--exclude", "/world", "--exclude", "/nexus"]
    subprocess.run(["rsync", "-a", "--delete", *garde, "--exclude", "/libraries", "-e", e, f"{d}/", f"{h}:{B.L}/serveur/"], check=True)
    B.la(f"docker run -d --name {B.C}s --network host --cpuset-cpus 8-11 -v {B.L}/serveur:/s -w /s nexus-banc bash -c 'exec java {os.environ.get('JVM_SERVEUR', '')} -Xmx{os.environ['MEM_SERVEUR']}M @$(ls libraries/net/neoforged/neoforge/*/unix_args.txt) nogui'")
    (B.T / "tunnel.pid").write_text(str(B.ssh("-L", f"{B.RCL}:127.0.0.1:{B.RC}").pid)); B.attendre()
    subprocess.run([sys.executable, A / "banc.py", "jeu", "heure", "--jar", jar, "--garder", "--mem", os.environ.get("MEM_JEU", "2800"), *(["--mods-moins", os.environ["MODS_MOINS"]] if os.environ.get("MODS_MOINS") else []), *[y for x in plus for y in ("--plus", x)], "--jvm=-Dmesure.mains=true", "--options", f"guiScale:2 renderDistance:{os.environ.get('VUE_JEU', 8)} maxFps:60 {os.environ.get('OPTIONS', '')}"], env={**os.environ, "TEL_QUEL": "1"}, check=True)
def ami(nom="Ami"):
    """Un deuxième vrai joueur, dans la même partie : la même commande que le premier, dans un autre conteneur et avec son dossier de jeu à lui."""
    d, c = f"{B.L}/jeu-{nom.lower()}", f"{B.C}-{nom.lower()}"; cmd = json.loads(B.la(f"docker inspect -f '{{{{json .Config.Cmd}}}}' {B.C}")); cmd[cmd.index("-u") + 1] = nom
    B.la(f"docker rm -f {c}; mkdir -p {d}; rsync -a --delete --exclude /mesure.txt* --exclude /logs --exclude '/*.jfr' --exclude /ecoute.txt --exclude /crash-reports {B.L}/jeu/ {d}/")
    print(B.la(f"docker run -d --name {c} --network host --cpuset-cpus 0-7 --device /dev/dri --group-add 992 --group-add 44 --security-opt seccomp=unconfined --shm-size 512m -e vblank_mode=0 -v {B.L}:/banc -v {d}:/banc/jeu nexus-banc {shlex.join(cmd)}")[:12])
    for _ in range(150):
        time.sleep(1)
        if nom in B.rcon("list")[0]: print(nom, "est entré"); return
    sys.exit(B.la(f"docker logs --tail 30 {c} 2>&1"))
if __name__ == "__main__":
    q, *r = sys.argv[1:] or ["aide"]
    if q in ("neuf", "reprendre"):   # un seul lancement à la fois : deux se mélangent sans rien dire
        import fcntl; B.T.mkdir(exist_ok=True); v = open(B.T / "lance.verrou", "w")
        try: fcntl.flock(v, fcntl.LOCK_EX | fcntl.LOCK_NB)
        except OSError: sys.exit("un lancement est déjà en route")
        q == "neuf" and neuf(r[0]); lancer(r[0])
    elif q == "cmd": print("\n".join(B.rcon(*r)))
    elif q == "x": print(x(r[0]), end="")
    elif q == "regard": ordre("regard " + " ".join(r))
    elif q == "vers": vers(*map(float, r))
    elif q == "ordre": ordre(*r)
    elif q == "ami": ami(*r)
    elif q == "photo": print(photo(r[0]))
    elif q == "arreter": B.rcon("save-all flush"); B.arreter_serveur(); B.la(f"docker rm -f {B.C} $(docker ps -aq --filter name={B.C}-)")
    else: print(__doc__)
