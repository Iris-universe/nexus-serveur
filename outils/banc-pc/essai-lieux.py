#!/usr/bin/env python3
"""Les ploxions du xerboxion qui sont un lieu (docs/LIEUX.md), chacun derrière sa porte, dans le vrai Minecraft, sur Hibou.
  essai-lieux.py envoyer PROGRAMME FICHES   le serveur des lieux et les fiches de outils/lieux/relever.cjs, sur Hibou
  essai-lieux.py lancer MOD.jar    serveur, univers, jeu, une porte par lieu (1 min) ; BASE=adresse des pages (défaut : labo.j0bot.ch)
  essai-lieux.py relancer MOD.jar  seulement le jeu ; rallumer : seulement l'univers
  essai-lieux.py jouer "mc 180" "roule -1" …   une feuille de route du pilote (src/pilote/Pilote.java)
  essai-lieux.py photo NOM · ips SECONDES · journal · cmd "…" · film NOM "mc 180" … · ami · arreter
Un serveur à part (nexus-banc/serveur-lieux) : le monde des autres essais n'est pas touché."""
import importlib.util, json, os, secrets, subprocess, sys, time
from pathlib import Path
os.environ.setdefault("BANC_T", "/tmp/banc-lieux"); os.environ["BANC_SERVEUR"] = "serveur-lieux"
A = Path(__file__).resolve().parent; s = importlib.util.spec_from_file_location("banc", A / "banc.py"); B = importlib.util.module_from_spec(s); s.loader.exec_module(B); B.T.mkdir(exist_ok=True)
QUI = B.QUI; J, CJ = (f"{B.L}/jeu", B.C) if QUI == "Essai" else (f"{B.L}/jeu-{QUI.lower()}", f"{B.C}-{QUI.lower()}"); S, WEB, D = B.SV, 26698, f"{B.L}/lieux"
def pose(p, t): subprocess.run(["portable", f"cat > {p}"], input=t, text=True, check=True)
def x(c): return B.la(f"docker exec {CJ} bash -c 'export DISPLAY=$(cat /tmp/ecran); {c}'")
def photo(n): x(f"ffmpeg -loglevel error -y -f x11grab -window_id $(xdotool search --name . | tail -1) -i $DISPLAY -frames:v 1 /banc/photos/{n}.png"); subprocess.run(["portable", "recevoir", f"{B.L}/photos/{n}.png", str(B.T)], capture_output=True); print(B.T / f"{n}.png")
def envoyer(prog, fiches):
    e, h = (subprocess.check_output(["portable", q], text=True).strip() for q in ("ssh-cmd", "hote")); B.la(f"mkdir -p {D}/fiches {D}/pages/lieux"); subprocess.run(["rsync", "-a", "-e", e, prog, f"{h}:{D}/lieux"], check=True); subprocess.run(["rsync", "-a", "--delete", "-e", e, fiches.rstrip("/") + "/", f"{h}:{D}/fiches/"], check=True)
def fiches(): return sorted(B.la(f"cd {D}/fiches && ls *.json | sed 's/.json$//'").split())
def univers(cle=None):
    """--prepares : même ceux que leur auteur n'a pas ouverts ; rien ne sort de cette machine."""
    cle = cle or json.loads(B.la(f"cat {S}/voisins.json"))["voisins"]["ploxions"]["cle"]
    B.la(f"docker rm -f {B.C}u; docker run -d --name {B.C}u --network host --cpuset-cpus 8-11 -v {D}:/u:ro nexus-banc /u/lieux --fiches /u/fiches --prepares --ecoute 127.0.0.1:{WEB} --voisin atelier={cle}")
def serveur(jar):
    B.arreter_serveur(); cle = secrets.token_hex(32)
    B.la(f"mkdir -p {S}/mods && cd {S} && [ -e libraries ] || cp -al ../serveur/libraries . ; cp -r ../serveur/univers ../serveur/config . ; rm -rf world mods/*; cp ../serveur/mods/*.jar mods/; rm -f mods/nexus-*.jar mods/plus-*; echo eula=true > eula.txt")
    subprocess.run(["portable", "envoyer", jar, f"{S}/mods/nexus-neoforge-banc.jar"], check=True, capture_output=True)
    pose(f"{S}/voisins.json", json.dumps({"port": 26692, "ecoute": "127.0.0.1", "voisins": {"ploxions": {"url": f"http://127.0.0.1:{WEB}", "cle": cle}}}))
    pose(f"{S}/server.properties", f"online-mode=false\nserver-ip=127.0.0.1\nserver-port={B.PORT}\nenable-rcon=true\nrcon.port={B.RC}\nrcon.password=essai\nlevel-type=minecraft\\:flat\ngenerate-structures=false\nspawn-protection=0\ngamemode=creative\nview-distance=8\nsimulation-distance=5\nspawn-monsters=false\nspawn-animals=false\nenforce-secure-profile=false\nallow-flight=true\nmax-tick-time=-1\n")
    univers(cle); B.la(f"docker run -d --name {B.C}s --network host --cpuset-cpus 8-11 -v {S}:/s -w /s nexus-banc bash -c 'exec java -Dnexus.essai.voyage=banc-pc -Xmx1300M @$(ls libraries/net/neoforged/neoforge/*/unix_args.txt) nogui'")
    (B.T / "tunnel.pid").write_text(str(B.ssh("-L", f"{B.RCL}:127.0.0.1:{B.RC}").pid)); B.attendre()
    B.rcon("gamerule doDaylightCycle false", "gamerule doWeatherCycle false", "gamerule sendCommandFeedback false", "gamerule doMobSpawning false", "gamerule announceAdvancements false", "time set 1000", "forceload add -48 -48 48 48"); time.sleep(3)
    B.rcon("fill -12 -61 -5 12 -61 12 polished_andesite", *[f"place feature minecraft:{f} {a} -60 {b}" for f, a, b in (("cherry", -16, -7), ("fancy_oak", -11, -15), ("cherry", 17, 0), ("birch", -17, 4), ("fancy_oak", 4, -19), ("birch", 13, -11))]); portes()
def portes():
    B.rcon("kill @e[type=nexus:porte]"); time.sleep(.5); f = fiches()
    for i, n in enumerate(f): print(n, B.rcon(f"execute positioned {(i - (len(f) - 1) / 2) * 5 + .5} -60 -3.5 rotated 0 0 run nexus porte simple ploxions scene:{n} 0 0 0")[0])
def jeu(jar):
    base = os.environ.get("BASE", "https://labo.j0bot.ch"); pose(f"{D}/pages/liste.json", json.dumps({"px/": {"nom": "Un ploxion du xerboxion", "adresse": f"{base}/px/", "js": "ploxion.js"}})); B.la(f"rm -f {D}/pages/lieux/*")
    for n in fiches():   # ceux qui ne se déclarent pas encore : chez nous seulement
        f = json.loads(B.la(f"cat {D}/fiches/{n}.json"))
        if not f.get("declare"): pose(f"{D}/pages/lieux/{n}.json", json.dumps(f["declaration"]))
    jvm = "-Dpilote=/banc/jeu/pilote.txt -Dmesure.mains=true -Dnexus.pages=/banc/lieux/pages " + os.environ.get("JVM_JEU", ""); pil = B.T / "pilote.jar"; subprocess.run(["portable", "recevoir", f"{B.L}/outils/pilote-{B.R.name}.jar", str(pil)], check=True, capture_output=True)
    r = subprocess.run([sys.executable, A / "banc.py", "jeu", "lieux", "--jar", jar, "--plus", str(pil), "--garder", "--mem", os.environ.get("MEM_JEU", "2800"), "--jvm=" + jvm, "--options", "guiScale:3 renderDistance:8 maxFps:260 enableVsync:false " + os.environ.get("OPTIONS", "")], env={**os.environ, "TEL_QUEL": "1"}, capture_output=True, text=True); print(r.stdout[-600:], r.stderr[-600:]); r.returncode and sys.exit(1); ici()
def ici(x=0.5, z=6.5): B.rcon(f"gamemode creative {QUI}", f"clear {QUI}", f"tp {QUI} {x} -60 {z} 180 0")
def jouer(*l, t=70):
    B.la(f": > {J}/pilote.txt.journal"); subprocess.run(["portable", f"cat > {J}/p.tmp && mv {J}/p.tmp {J}/pilote.txt"], input="\n".join(l), text=True); fin = time.time() + t; r = ""
    while time.time() < fin and "FINI" not in r: time.sleep(.6); r = B.la(f"cat {J}/pilote.txt.journal")
    return r
def film(nom, *l):
    """Tout le trajet, filmé puis recomprimé sur Hibou."""
    f = f"{B.L}/photos/{nom}"; B.la(f"docker exec -d {CJ} bash -c 'export DISPLAY=$(cat /tmp/ecran); ffmpeg -loglevel error -y -f x11grab -framerate 60 -window_id $(xdotool search --name . | tail -1) -i $DISPLAY -t 115 -c:v libx264 -preset ultrafast -crf 16 -pix_fmt yuv420p /banc/photos/{nom}.mkv'"); time.sleep(1)
    print(jouer(*l, t=105)); x("pkill -INT ffmpeg"); time.sleep(2)
    B.la(f"docker run --rm -v {B.L}/photos:/p nexus-banc bash -c 'ffmpeg -loglevel error -y -i /p/{nom}.mkv -c:v libx264 -preset veryfast -crf 24 -pix_fmt yuv420p -movflags +faststart /p/{nom}.mp4; ffmpeg -loglevel error -y -i /p/{nom}.mkv -vf fps=1/2,scale=480:-1,tile=6x8 -frames:v 1 -q:v 4 /p/{nom}.jpg; rm /p/{nom}.mkv'")
    [subprocess.run(["portable", "recevoir", f"{f}.{k}", str(B.T)], capture_output=True) for k in ("mp4", "jpg")]; print(B.T / f"{nom}.mp4")
def ips(t=6.):
    """Les images par seconde des T dernières secondes, là où il est."""
    d = int(B.la("date +%s%3N")); time.sleep(float(t)); im = [float(z) for l in B.la(f"grep ^S {J}/mesure.txt | tail -400").splitlines() if len(q := l.split()) > 8 and int(q[1]) > d for z in q[8].split(",")]; print(B.stats(im))
def ami():
    """Un deuxième vrai joueur (essai-heure.py), avec sa propre page ; QUI=Ami devant une commande : le sien."""
    s = importlib.util.spec_from_file_location("heure", A / "essai-heure.py"); H = importlib.util.module_from_spec(s); s.loader.exec_module(H); H.ami(); B.rcon("gamemode creative Ami", "tp Ami 2.5 -60 6.5 180 0")
def journal(n=400): return B.la(f"docker logs --tail {n} {CJ} 2>&1 | grep -aE 'Pages.]|Page |Univers |Retour de|nexus-scene|Exception|OpenGL' | cut -c1-260 | tail -25; docker logs --tail 12 {B.C}u 2>&1")
if __name__ == "__main__":
    q, *r = sys.argv[1:] or ["aide"]
    if q == "envoyer": envoyer(*r)
    elif q == "lancer": serveur(os.path.abspath(r[0])); jeu(os.path.abspath(r[0]))
    elif q == "relancer": jeu(os.path.abspath(r[0]))
    elif q == "rallumer": univers()
    elif q == "ici": ici(*map(float, r))
    elif q == "jouer": print(jouer(*r))
    elif q == "film": film(*r)
    elif q == "ips": ips(*r)
    elif q == "portes": portes()
    elif q == "ami": ami()
    elif q == "photo": photo(r[0])
    elif q == "journal": print(journal())
    elif q == "cmd": print("\n".join(B.rcon(*r)))
    elif q == "x": print(x(r[0]))
    elif q == "arreter": B.arreter_serveur(); B.la(f"docker rm -f $(docker ps -aq --filter name={B.C})")
    else: print(__doc__)
