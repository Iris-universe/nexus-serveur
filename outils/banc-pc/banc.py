#!/usr/bin/env python3
"""banc.py : les images par seconde sur un VRAI PC modeste. Le serveur d'essai et le jeu tournent là-bas (Hibou : Ryzen 5 5500U, puce graphique intégrée, 8 Go), dans un conteneur, en 1080p, sans toucher à son écran.
  banc.py fabriquer [MOD…]        le monde et ses scènes, une fois ; MOD : dossiers de ~/.cache/universel/mods, que le joueur n'aura pas
  banc.py servir monde|monde-mods le serveur d'essai, avec le monde déjà fait (JAR_SERVEUR= un autre mod ; USINE=1 ou JEU=1 : avec une porte vers l'usine, ou vers le jeu, LEQUEL=freedoom|librequake|plat ; avec LOGICIEL="mtpaint" : un logiciel en plus ; AUTRE=1 : un deuxième serveur Minecraft, « bob », plat ; SOL_BOB=normal : avec du relief ; WEB_BOB, PUBLIC_BOB, et JOINDRE pour le jeu : d'autres ports, pour passer par lenteur.py)
  banc.py libre | rendre          arrêter les modèles de langue de Hibou (ils prennent sa mémoire graphique) | les remettre (de toute façon remis au bout de 90 min)
  banc.py jeu NOM [--options "a:1 b:2"] [--scenes vide,terrain,…] [--mem 5120] [--jar X.jar] [--jvm "-D…"] [--mods-moins a,b] [--plus UN.jar] [--config DOSSIER] [--garder] [--lieux "nom=monde,x,y,z,lacet,tangage;…" : des scènes de plus] [--accent : un dossier de jeu accentué]
                                  lance le jeu, passe les scènes, écrit /tmp/banc-pc/NOM.json, NOM.txt et une photo par scène
  banc.py tableau NOM…            les résultats côte à côte
  banc.py arreter                 serveur, tunnel et jeu
Scènes : vide (l'End, rien autour), terrain, marche (terrain qui arrive), base (186 machines du nexus), betes (300 créatures), porte (Immersive Portals, à 5 m), porte-pres (elle remplit presque l.écran), telephone (MCEF), tablette (la liste des univers et leur poids), usine (une scène vue par la porte, à 5 m) puis usine-dedans (USINE=1 au moment de servir), pions (blocs et bêtes de mods absents chez le joueur).
Chaque scène : 6 s pour se poser, 8 s immobile, 8 s à tourner sur soi."""
import argparse, json, math, os, re, shutil, socket, struct, subprocess, sys, time
from pathlib import Path
R = Path(__file__).resolve().parents[2]; T = Path(os.environ.get("BANC_T", "/tmp/banc-pc")); S = T / "serveur"; NF = Path("/tmp/nexus-inst/serveur"); PORT, RC = 26690, 26691; RCL = int(os.environ.get("BANC_RC", RC)); LOCAL = {0: RCL, 5: RCL + 55}; L = "/home/xb/nexus-banc"; Y = 150
JAVA = "/usr/lib/jvm/java-21-openjdk-amd64/bin/java"; C = "nexus-banc-x"
# port : comme vu de la machine d'essai ; par le tunnel, il est décalé d'autant que RCL ; RCL + 5 est un vrai service du VPS, d’où LOCAL
def rcon(*cmds, port=None):
    s = socket.create_connection(("127.0.0.1", LOCAL[(port or RC) - RC]), 20); s.settimeout(90); f = s.makefile("rb"); r = []
    def env(t, x): b = struct.pack("<ii", 1, t) + x.encode() + b"\0\0"; s.sendall(struct.pack("<i", len(b)) + b); return f.read(struct.unpack("<i", f.read(4))[0])[8:-2].decode("utf8", "replace")
    env(3, "essai"); r = [env(2, c) for c in cmds]; s.close(); return r
def la(cmd, **k): return subprocess.run(["portable", cmd], capture_output=True, text=True, **k).stdout
SCENES = {"vide": ("minecraft:the_end", 500.5, 80, 500.5, 0, 0), "terrain": ("minecraft:overworld", 0.5, 130, 0.5, 180, 18), "marche": ("minecraft:overworld", 0.5, 130, 0.5, 180, 18), "base": ("minecraft:overworld", 230.5, Y, 165.5, 0, 12), "betes": ("minecraft:overworld", 400.5, Y + 3, 183.5, 0, 15), "porte": ("minecraft:overworld", 600.5, Y, 205.5, 180, 0), "porte-pres": ("minecraft:overworld", 590.5, Y, 202.3, 180, 0), "telephone": ("minecraft:overworld", 0.5, 130, 0.5, 180, 18), "usine": ("minecraft:overworld", 610.5, Y, 205.5, 180, 0), "usine-dedans": ("minecraft:overworld", 610.5, Y, 201.4, 180, 0), "tablette": ("minecraft:overworld", 0.5, 130, 0.5, 180, 18), "pions": ("minecraft:overworld", 800.5, Y + 2, 180.5, 0, 10)}
def aller(n, yaw=None): d, x, y, z, w, p = SCENES[n]; return f"execute in {d} run tp Essai {x} {y} {z} {w if yaw is None else yaw} {p}"
def preparer(mods):
    arreter_serveur(); shutil.rmtree(S, ignore_errors=True); (S / "mods").mkdir(parents=True); (S / "libraries").symlink_to(NF / "libraries"); jar = Path(os.environ.get("JAR_SERVEUR") or max((R / "mod/build/libs").glob("nexus-*.jar"), key=os.path.getmtime)); shutil.copy(jar, S / "mods/nexus-neoforge-banc.jar")
    cache = Path.home() / ".cache/nexus-client/jeu/mods"
    for m in json.loads((R / "serveur/mods.lock.json").read_text()).values():
        if m["cote"] == "deux": shutil.copy(cache / m["fichier"], S / "mods")
    for m in mods:
        for j in (Path.home() / ".cache/universel/mods" / m).glob("*.jar"): shutil.copy(j, S / "mods")
    subprocess.run([sys.executable, R / "outils/univers.py", "poser", R.parent / "univers-atelier", S], check=True, stdout=subprocess.DEVNULL)
    for u in S.rglob("univers.json"):
        d = json.loads(u.read_text()); d.setdefault("internet", {})["telephone"] = "partout"; u.write_text(json.dumps(d, ensure_ascii=False))
    if mods: (S / "config").mkdir(exist_ok=True); (S / "config/nexus-partage.txt").write_text("\n".join(json.loads(os.environ.get("PARTAGE", "[]")) or ["create", "mekanism", "naturalist", "occultism", "ae2", "farmersdelight", "another_furniture", "powah", "ironfurnaces", "silentgear", "ars_nouveau", "aether", "ironchest", "mutantmonsters"]))
    (S / "eula.txt").write_text("eula=true\n"); (S / "server.properties").write_text(f"online-mode=false\nserver-ip=127.0.0.1\nserver-port={PORT}\nenable-rcon=true\nrcon.port={RC}\nrcon.password=essai\nlevel-seed=nexus\nspawn-protection=0\ngamemode=creative\nview-distance={os.environ.get('VUE', '8')}\nsimulation-distance=6\nspawn-monsters=false\nspawn-animals={'true' if mods else 'false'}\nenforce-secure-profile=false\nallow-flight=true\nmax-tick-time=-1\nentity-broadcast-range-percentage=100\n")
def fabriquer(mods):
    """Le monde se fabrique sur le PC d'essai (12 fils libres), puis revient ici : pendant les mesures il n'y a plus rien à créer."""
    preparer(mods); (S / "libraries").unlink(); e = subprocess.run(["portable", "ssh-cmd"], capture_output=True, text=True).stdout.strip(); h = subprocess.run(["portable", "hote"], capture_output=True, text=True).stdout.strip()
    la(f"docker rm -f {C}s; mkdir -p {L}/serveur"); subprocess.run(["rsync", "-a", "--delete", "--exclude", "libraries", "-e", e, f"{S}/", f"{h}:{L}/serveur/"], check=True); subprocess.run(["rsync", "-a", "-e", e, f"{NF}/libraries", f"{h}:{L}/serveur/"], check=True)
    print(la(f"docker run -d --name {C}s --network host -v {L}/serveur:/s -w /s nexus-banc bash -c 'exec java -Dnexus.essai.voyage=banc-pc -Xmx2500M @$(ls libraries/net/neoforged/neoforge/*/unix_args.txt) nogui'")[:12])
    v = subprocess.Popen(["bash", "-c", f'exec $(portable ssh-cmd | sed "s/^ssh/ssh -o ControlMaster=no -o ControlPath=none/") -N -L {RCL}:127.0.0.1:{RC} "$(portable hote)"'], start_new_session=True)
    try: attendre(); decor(mods); rcon("save-all flush"); rcon("stop"); la(f"docker wait {C}s")
    except BaseException: print(la(f"docker logs --tail 15 {C}s 2>&1")); raise
    finally: os.killpg(v.pid, 15); la(f"docker rm -f {C}s")
    d = T / ("monde-mods" if mods else "monde"); shutil.rmtree(d, ignore_errors=True); subprocess.run(["rsync", "-a", "--exclude", "libraries", "-e", e, f"{h}:{L}/serveur/", f"{d}/"], check=True); (d / "libraries").symlink_to(NF / "libraries"); print("monde gardé :", d)
def ssh(*o): return subprocess.Popen(["bash", "-c", f'exec $(portable ssh-cmd | sed "s/^ssh/ssh -o ControlMaster=no -o ControlPath=none/") -N -o ExitOnForwardFailure=yes {" ".join(o)} "$(portable hote)"'], start_new_session=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
def servir(quoi):
    """Le serveur tourne à côté du jeu, sur les fils 8 à 11 que le jeu n'a pas : le VPS est trop bridé pour tenir 20 tours par seconde. Il prend un peu de la mémoire et de la chaleur du PC : les chiffres sont donc plutôt pessimistes."""
    arreter_serveur(); d = T / quoi; jar = os.environ.get("JAR_SERVEUR"); e = subprocess.run(["portable", "ssh-cmd"], capture_output=True, text=True).stdout.strip(); h = subprocess.run(["portable", "hote"], capture_output=True, text=True).stdout.strip()
    if jar: [x.unlink() for x in (d / "mods").glob("nexus-*.jar")]; shutil.copy(jar, d / "mods/nexus-neoforge-banc.jar")   # toujours le même nom : deux versions du mod côte à côte, et c'est l'une au hasard
    subprocess.run(["rsync", "-a", "--delete", "--exclude", "libraries", "-e", e, f"{d}/", f"{h}:{L}/serveur/"], check=True)
    if os.environ.get("JEU"):   # un vrai jeu derrière la porte (jeux/freedoom) ; JEU="--triche 2 …" : ses options
        import secrets; cle = secrets.token_hex(32); nj = os.environ.get("LEQUEL", "freedoom"); prets, prog, avec = {"freedoom": (".cache/nexus-jeu/pret", "nexus-jeu", ["pont", "freedoom1.wad"]), "librequake": (".cache/nexus-librequake/pret", "nexus-quake", ["pont", "id1"]), "plat": (".cache", "nexus-plat", [])}[nj]; prets = Path.home() / prets; prog = os.environ.get("JEU_BIN") or max((Path.home() / ".cache/cargo-cibles" / prog).glob(f"*/nexus-{nj}"), key=os.path.getmtime); la(f"mkdir -p {L}/{nj}")
        subprocess.run(["rsync", "-a", "-e", e, str(prog), *[str(prets / x) for x in avec], f"{h}:{L}/{nj}/"], check=True); subprocess.run(["portable", f"cat > {L}/serveur/voisins.json"], input=json.dumps({"port": 26692, "ecoute": "127.0.0.1", "voisins": {nj: {"url": "http://127.0.0.1:26693", "cle": cle}}}), text=True, check=True)
        la(f"docker rm -f {C}u; docker run --rm -v {L}/{nj}:/f nexus-banc rm -rf /f/parties; docker run -d --name {C}u --network host --cpuset-cpus 8-11 -v {L}/{nj}:/f nexus-banc /f/nexus-{nj} --prets /f --parties /f/parties --ecoute 127.0.0.1:26693 --voisin atelier={cle} {os.environ['JEU'] if os.environ['JEU'] != '1' else ''}")
    if os.environ.get("LOGICIEL"):   # un vrai logiciel derrière une porte : LOGICIEL="mtpaint /depart/tableau.png" (docs/PLAT.md ; l'image Docker nexus-logiciel sur le PC d'essai)
        import secrets; cle = secrets.token_hex(32); la(f"mkdir -p {L}/plat"); [subprocess.run(["portable", "envoyer", str(x), f"{L}/plat/"], check=True, capture_output=True) for x in (R / "jeux/plat/logiciel.sh", max((Path.home() / ".cache/cargo-cibles/nexus-plat").glob("*/nexus-logiciel"), key=os.path.getmtime))]
        f = f"{L}/serveur/voisins.json"; d0 = json.loads(la(f"cat {f}")); d0["voisins"]["logiciel"] = {"url": "http://127.0.0.1:26694", "cle": cle}; subprocess.run(["portable", f"cat > {f}"], input=json.dumps(d0), text=True, check=True)
        print(la(f"cd {L}/plat; rm -f bureau-proprietaire; bash logiciel.sh ouvrir banc {L}/plat/bureau {os.environ['LOGICIEL']}; docker rm -f {C}v; docker run -d --name {C}v --network host --user $(id -u):$(id -g) --cpuset-cpus 8-11 -v {L}/plat:/p nexus-banc /p/nexus-logiciel --bureau /p/bureau --titre 'Un logiciel de dessin' --ecoute 127.0.0.1:26694 --voisin atelier={cle}"))
    if os.environ.get("USINE"):   # un univers qui n'est pas un Minecraft (scene/), sur la même machine
        import secrets; cle = secrets.token_hex(32); subprocess.run(["portable", "envoyer", os.environ.get("USINE_BIN") or str(max((Path.home() / ".cache/cargo-cibles/nexus-scene").glob("*/usine"), key=os.path.getmtime)), f"{L}/outils/usine"], check=True, capture_output=True)
        f, deux = f"{L}/serveur/voisins.json", bool(os.environ.get("JEU")); p, nom = (26694, "v") if deux else (26693, "u"); d0 = json.loads(la(f"cat {f}")) if deux else {"port": 26692, "ecoute": "127.0.0.1", "voisins": {}}; d0["voisins"]["usine"] = {"url": f"http://127.0.0.1:{p}", "cle": cle}
        subprocess.run(["portable", f"cat > {f}"], input=json.dumps(d0), text=True, check=True); la(f"docker rm -f {C}{nom}; docker run -d --name {C}{nom} --network host --cpuset-cpus 8-11 -v {L}/outils:/o nexus-banc /o/usine --ecoute 127.0.0.1:{p} --voisin atelier={cle}")
    if os.environ.get("GODOT"):   # un jeu Godot en marche, lancé à côté (essai-godot.py) ; GODOT = la clé partagée
        subprocess.run(["portable", f"cat > {L}/serveur/voisins.json"], input=json.dumps({"port": 26692, "ecoute": "127.0.0.1", "voisins": {"godot": {"url": "http://127.0.0.1:26693", "cle": os.environ["GODOT"]}}}), text=True, check=True)
    if os.environ.get("AUTRE"):   # un deuxième serveur Minecraft, à côté : l'autre machine (essai-portes.py)
        import secrets; cle = secrets.token_hex(32); f = f"{L}/serveur/voisins.json"; d0 = json.loads(la(f"cat {f}") or "null") or {"port": 26692, "ecoute": "127.0.0.1", "voisins": {}}; d0["public"] = f"127.0.0.1:{PORT}"; d0["voisins"]["bob"] = {"url": f"http://127.0.0.1:{os.environ.get('WEB_BOB', 26697)}", "cle": cle}
        pose = lambda p, t: subprocess.run(["portable", f"cat > {p}"], input=t, text=True, check=True); pose(f, json.dumps(d0)); B2 = f"{L}/autre"; la(f"docker rm -f {C}b; rm -rf {B2}; mkdir -p {B2}/univers; cp -r {L}/serveur/mods {B2}/; ln -s /l/libraries {B2}/libraries; echo eula=true > {B2}/eula.txt; echo accepts-transfers=true >> {L}/serveur/server.properties")
        pose(f"{B2}/voisins.json", json.dumps({"port": 26697, "ecoute": "127.0.0.1", "public": f"127.0.0.1:{os.environ.get('PUBLIC_BOB', RC + 4)}", "voisins": {json.loads((d / "univers/univers.json").read_text())["id"]: {"url": "http://127.0.0.1:26692", "cle": cle}}})); pose(f"{B2}/univers/univers.json", json.dumps({"id": "bob", "nom": "Chez Bob", "contrat": 1}))
        pose(f"{B2}/server.properties", f"online-mode=false\nserver-ip=127.0.0.1\nserver-port={RC + 4}\naccepts-transfers=true\nenable-rcon=true\nrcon.port={RC + 5}\nrcon.password=essai\nlevel-type=minecraft\\:{os.environ.get('SOL_BOB', 'flat')}\ngamemode=creative\nforce-gamemode=true\nspawn-protection=0\nview-distance=5\nsimulation-distance=5\nspawn-monsters=false\ngenerate-structures=false\nenforce-secure-profile=false\nallow-flight=true\nmax-tick-time=-1\n")
        la(f"docker run -d --name {C}b --network host --cpuset-cpus 8-11 -v {B2}:/s -v {L}/serveur:/l:ro -w /s nexus-banc bash -c 'exec java -Dnexus.essai.voyage=banc-pc -Xmx1000M -XX:+UseSerialGC @$(ls libraries/net/neoforged/neoforge/*/unix_args.txt) nogui'")
    la(f"docker run -d --name {C}s --network host --cpuset-cpus 8-11 -v {L}/serveur:/s -w /s nexus-banc bash -c 'exec java {os.environ.get('JVM_SERVEUR', '')} -Dnexus.essai.voyage=banc-pc -Xmx{os.environ.get('MEM_SERVEUR', '1500')}M @$(ls libraries/net/neoforged/neoforge/*/unix_args.txt) nogui'")
    (T / "tunnel.pid").write_text(str(ssh("-L", f"{RCL}:127.0.0.1:{RC}", *(["-L", f"{LOCAL[5]}:127.0.0.1:{RC + 5}"] if os.environ.get("AUTRE") else [])).pid)); attendre()
    # une porte de plus, qui donne sur le sol d'un vrai paysage
    print("serveur prêt ;", rcon(f"execute positioned 590.5 {Y} 200.5 rotated 0 0 run nexus porte simple ici minecraft:overworld 3000 -9999 3000")[0])
    if os.environ.get("LEQUEL") == "plat":   # un monde à plat, une porte par façon de passer (docs/PLAT.md)
        time.sleep(15); u = os.environ["LEQUEL"]; rcon(f"fill 604 {Y - 1} 190 640 {Y - 1} 214 minecraft:smooth_stone")
        for i, p in enumerate(["cote", "face", "cadre"]): print(rcon(f"execute positioned {610.5 + i * 8} {Y} 200.5 rotated 0 0 run nexus porte simple {u} scene:{p} 0 0 0")[0])
        if os.environ.get("LOGICIEL"): print(rcon(f"execute positioned 634.5 {Y} 200.5 rotated 0 0 run nexus porte simple logiciel scene:ecran 0 0 0")[0])
    elif os.environ.get("JEU"): time.sleep(15); print(rcon(f"execute positioned 610.5 {Y} 200.5 rotated 0 0 run nexus porte simple {os.environ.get('LEQUEL', 'freedoom')} scene:seul 0 0 0")[0])
    if os.environ.get("GODOT"): time.sleep(15); print(rcon(f"execute positioned 610.5 {Y} 200.5 rotated 0 0 run nexus porte simple godot scene:jeu 0 0 0")[0])
    if os.environ.get("USINE") and not os.environ.get("JEU"): time.sleep(15); print(rcon(f"execute positioned 610.5 {Y} 200.5 rotated 0 0 run nexus porte simple usine scene:minecraft 0 0 0")[0])
def attendre(p=None):
    for i in range(420):
        if not p and i % 10 == 9 and (T / "tunnel.pid").exists() and la(f"docker inspect -f '{{{{.State.Running}}}}' {C}s").strip() == "false": sys.exit("serveur mort : " + la(f"docker logs {C}s 2>&1 | grep -aE 'BIND|FATAL|Exception' | head -4"))
        try: return rcon("list")
        except (OSError, struct.error): time.sleep(1)
        if p and p.poll() is not None: sys.exit((T / "serveur.log").read_text()[-2500:])
    sys.exit("le serveur ne répond pas")
def decor(mods):
    f = lambda x0, z0, x1, z1: f"fill {x0} {Y - 1} {z0} {x1} {Y - 1} {z1} smooth_stone"
    ens = sorted(p.stem for p in (R.parent / "univers-atelier/ensembles").glob("*.json"))
    rcon("gamerule doDaylightCycle false", "gamerule doWeatherCycle false", "gamerule doMobSpawning false", "gamerule sendCommandFeedback false", "gamerule mobGriefing false", "time set noon", "weather clear", "execute in minecraft:the_end run forceload add 500 500", "forceload add 176 144 287 255", "forceload add 368 176 431 239", "forceload add 576 176 639 239", "forceload add 768 160 831 239", "forceload add 0 0", "forceload add 2976 2976 3023 3023"); time.sleep(25)
    rcon("execute in minecraft:the_end run setblock 500 79 500 barrier", "setblock 0 129 0 barrier", f(190, 160, 270, 215), f(380, 180, 420, 220), f(585, 185, 615, 215), f(770, 175, 831, 239), "fill 380 150 180 420 151 220 glass outline", "fill 381 150 181 419 151 219 air")
    pose = 0
    for i in range(186):
        x, z = 196 + (i % 14) * 5, 172 + (i // 14) * 3; r = rcon(f"execute positioned {x} {Y} {z} run nexus ensemble atelier:{ens[i % len(ens)]}")[0]; pose += "place" not in r and "Pas" not in r
    b = ["cow", "sheep", "villager", "zombie", "skeleton", "pig", "chicken", "wolf", "iron_golem", "horse"]
    rcon(*[f"summon {b[i % 10]} {384 + (i * 7) % 33} {Y} {186 + (i * 13) % 31} {{PersistenceRequired:1b,Silent:1b,Invulnerable:1b}}" for i in range(300)])
    p = rcon("execute positioned 3000 0 3000 run forceload query 3000 3000", f"execute positioned 600.5 {Y + 1.5} 200.5 rotated 0 0 run nexus porte simple ici minecraft:overworld 3000 120 3000"); print("machines posées :", pose, "sur 186 ; porte :", p[1])
    if mods:
        ns = ["create", "mekanism", "occultism", "another_furniture", "farmersdelight", "ae2"]; import itertools
        out = rcon(*[f"nexus banc {n}" for n in ()]); blocs = json.loads((T / "blocs.json").read_text()) if (T / "blocs.json").exists() else []
        rcon(*[f"setblock {775 + (i % 50)} {Y + (i // 2000)} {186 + (i // 50) % 40} {blocs[i % len(blocs)]}" for i in range(min(1600, 1600 if blocs else 0))])
        q = [e for e in os.environ.get("BETES", "naturalist:lion naturalist:bear naturalist:elephant naturalist:giraffe occultism:fae_foliot").split()]; rcon(*[f"summon {q[i % len(q)]} {778 + (i * 7) % 45} {Y + 1} {186 + (i * 13) % 38} {{PersistenceRequired:1b,Silent:1b}}" for i in range(80)])
def arreter_serveur():
    la(f"docker rm -f {C}s {C}u {C}v {C}b")
    for n in ("tunnel", "serveur"):
        f = T / f"{n}.pid"
        if f.exists():
            try: os.killpg(int(f.read_text()), 15)
            except OSError: pass
            f.unlink()
    time.sleep(1)
def libre(): print(la("sudo systemctl stop colibri-retour.timer 2>/dev/null; sudo systemd-run -q --unit colibri-retour --on-active=90m systemctl start colibri; sudo systemctl stop colibri; sleep 2; free -m | sed -n 2p; cat /sys/class/drm/card0/device/mem_info_gtt_used"))
def rendre(): print(la("sudo systemctl start colibri; sudo systemctl stop colibri-retour.timer; sleep 2; systemctl is-active colibri"))
def stats(l):
    if not l: return None
    s = sorted(l); n = len(s); return {"ips": round(1000 * n / sum(s), 1), "p99": s[min(n - 1, int(n * .99))], "pire": s[-1], "median": s[n // 2]}
def jeu(a):
    la(f"docker rm -f {C}; rm -rf {L}/m {L}/photos/*; mkdir -p {L}/m {L}/photos; cp {L}/mods-actuel/*.jar {L}/m/; cp {L}/outils/mesure.jar {L}/m/; cp -r {L}/mods-actuel/mcef-libraries {L}/m/")
    for x in filter(None, (a.mods_moins or "").split(",")): la(f"rm -f {L}/m/{x}*.jar")
    if a.jar: la(f"rm -f {L}/m/nexus-*.jar"); subprocess.run(["portable", "envoyer", a.jar, f"{L}/m/nexus-neoforge-banc.jar"], check=True, capture_output=True)
    for x in a.plus or []: subprocess.run(["portable", "envoyer", x, f"{L}/m/{Path(x).name}"], check=True, capture_output=True)
    m = {l.split()[0] for l in la(f"md5sum {L}/m/nexus-*.jar {L}/serveur/mods/nexus-*.jar").splitlines()}
    if len(m) != 1: sys.exit("le jeu et le serveur n'ont pas le même mod : servir avec JAR_SERVEUR=, ou jeu --jar")
    opt = {"tutorialStep": "none", "onboardAccessibility": "false", "skipMultiplayerWarning": "true", "joinedFirstServer": "true", "maxFps": "260", "enableVsync": "false", "lang": "fr_fr", "pauseOnLostFocus": "false", "soundCategory_master": "0.0", "guiScale": "2"}
    for x in (a.options or "").split(): k, v = x.split(":", 1); opt[k] = v
    J = f"{L}/jeu"; la(f"rm -rf {J}/config {J}/nexus/profil* {J}/mods {J}/options.txt {J}/mesure.txt*; mkdir -p {J}/config; [ -z '{'1' if a.froid else ''}' ] || rm -rf {J}/nexus; mv {L}/m {J}/mods; cat > {J}/options.txt <<'F'\n" + "\n".join(f"{k}:{v}" for k, v in opt.items()) + "\nF")
    cfg = Path(a.config or R / "serveur/client"); subprocess.run(["bash", "-c", f'cd "{cfg}" && tar c . | portable "tar x -C {J}"'], check=True)
    t0 = time.time(); arg = " ".join(f"--jvm-arg={x}" for x in [f"-Xms1024M", f"-Xmx{a.mem}M", "-Dmesure=/banc/jeu/mesure.txt", *(a.jvm or "").split()])
    la(f"docker run -d --name {C} --network host --cpuset-cpus {a.coeurs} --device /dev/dri --group-add 992 --group-add 44 --security-opt seccomp=unconfined --shm-size 512m -e vblank_mode=0 -e JAVA_TOOL_OPTIONS='{a.outils or str()}' -v {L}:/banc {f"-v {J}:/banc-Rémy -e LC_ALL=C.UTF-8" if a.accent else ""} nexus-banc bash /banc/outils/ecran.sh /opt/v/bin/portablemc --main-dir /banc/mc start neoforge::21.1.268 --mc-dir {"/banc-Rémy" if a.accent else "/banc/jeu"} {arg} --resolution 1920x1080 -u Essai --join-server 127.0.0.1 --join-server-port {os.environ.get('JOINDRE', PORT)}")
    for _ in range(100):
        time.sleep(1)
        if "Essai" in rcon("list")[0]: break
    else: print(la(f"docker logs --tail 30 {C} 2>&1")); sys.exit("le jeu n'est pas entré")
    if os.environ.get("TEL_QUEL"): print("jeu : entré, le joueur est tel que le serveur l'a rendu"); return   # ni sac vidé, ni déplacé
    entre = time.time() - t0; res = {"nom": a.nom, "scenes": {}, "entre_s": round(entre, 1)}; rcon("gamemode creative Essai", "clear Essai"); x = lambda c: la(f"docker exec {C} bash -c 'export DISPLAY=$(cat /tmp/ecran); {c}'")
    for _ in range(40):
        if re.search(r"^E \d+ jeu$", la(f"cat {J}/mesure.txt"), re.M): break
        time.sleep(1)
    fen = {}; subprocess.run(["pkill", "-f", "gpu_busy_percent"]); suivi = subprocess.Popen(["portable", f"while sleep .5; do echo $(date +%s%3N) $(cat /sys/class/drm/card0/device/gpu_busy_percent /sys/class/drm/card0/device/mem_info_vram_used /sys/class/drm/card0/device/mem_info_gtt_used) $(ps -C java -o rss=,cputimes= --sort=-rss | head -1) $(ps -C jcef_helper -o rss= | paste -sd+ | bc) ; done"], stdout=open(T / "suivi.txt", "w")); dec = la("date +%s%3N"); dec = int(dec) - time.time() * 1000
    for l in filter(None, (a.lieux or "").split(";")): n, v = l.split("="); d, *v = v.split(","); SCENES[n] = (d, *map(float, v)); a.scenes += "," + n
    for n in a.scenes.split(","):
        rcon("gamemode creative Essai", "clear Essai", aller(n)); time.sleep(1); rcon("fly" if 0 else "list")
        if n in (a.lieux or ""): time.sleep(20); la(f"echo vole > {J}/mesure.txt.ordre"); time.sleep(1); rcon(aller(n))   # le temps de fabriquer le terrain ; on flotte sur place
        if n in ("telephone", "tablette"): rcon(f"item replace entity Essai weapon.mainhand with nexus:{n}"); time.sleep(1); la(f"touch {J}/mesure.txt.clic"); time.sleep(6)
        if n == "usine-dedans": time.sleep(2); x("xdotool keydown w; sleep 1.5; xdotool keyup w"); f = x("for i in $(xdotool search --name .); do xdotool getwindowname $i; done"); "usine" in f or sys.exit("il n'est pas entré dans l'usine : " + f)
        time.sleep(6); a0 = time.time() * 1000 + dec; time.sleep(8); a1 = time.time() * 1000 + dec; d, X, YY, Z, w, p = SCENES[n]
        if n not in ("telephone", "tablette"):
            while time.time() * 1000 + dec < a1 + 8000: t1 = time.time(); k = (time.time() * 1000 + dec - a1) / 100; rcon(aller(n, w + k * 4.5) if n != "marche" else f"tp Essai {X} {YY} {Z - k * 0.8} {w} {p}"); time.sleep(max(0, .1 - time.time() + t1))
        a2 = time.time() * 1000 + dec
        if n == "marche": rcon(aller(n))
        else: rcon(aller(n)); time.sleep(.6)
        x(f"ffmpeg -loglevel error -y -f x11grab -window_id $(xdotool search --name \"Minecraft|usine\" | tail -1) -i $DISPLAY -frames:v 1 /banc/photos/{a.nom}-{n}.png")
        fen[n] = (a0, a1, a2)
        if "Essai" not in rcon("list")[0]: print(la(f"docker logs {C} 2>&1 | grep -aE 'disconnected|IllegalState' | tail -3")); sys.exit(f"le jeu est sorti pendant « {n} »")
    suivi.kill(); m = la(f"cat {J}/mesure.txt"); subprocess.run(["portable", "recevoir", f"{L}/photos/{a.nom}-*.png", str(T)], capture_output=True); (T / f"{a.nom}.mesure").write_text(m); (T / f"{a.nom}.log").write_text(la(f"docker logs {C} 2>&1 | tail -3000"))
    li = [l.split() for l in m.splitlines()]; sec = [(int(l[1]), l) for l in li if l[0] == "S" and len(l) > 8]; su = [list(map(float, l.split())) for l in (T / "suivi.txt").read_text().replace("\0", "").splitlines() if len(l.split()) >= 6]
    nais = int(li[0][2]); res["jeu_visible_s"] = next((round((int(l[1]) - nais) / 1000, 1) for l in li if l[0] == "E" and l[2] == "jeu"), None)
    for n, (a0, a1, a2) in fen.items():
        im = lambda u, v: [float(z) for t, l in sec if u + 1000 <= t <= v for z in l[8].split(",")]; g = [l for l in su if a0 <= l[0] <= a2]; k = [l for t, l in sec if a0 <= t <= a2]
        res["scenes"][n] = {"fixe": stats(im(a0, a1)), "bouge": stats(im(a1, a2)), "puce_%": round(sum(l[1] for l in g) / max(1, len(g))), "graph_mo": round(max((l[2] + l[3] for l in g), default=0) / 1e6), "rss_mo": round(max((l[4] for l in g), default=0) / 1024), "coeurs": round((g[-1][5] - g[0][5]) / max(1, (g[-1][0] - g[0][0]) / 1000), 1) if len(g) > 1 else 0, "web_mo": round(max((l[6] for l in g if len(l) > 6), default=0) / 1024), "tas_min_mo": min((int(l[2]) for l in k), default=0), "tas_max_mo": max((int(l[2]) for l in k), default=0), "entites": int(k[-1][6]) if k else 0, "vue": int(k[-1][7]) if k else 0}
    (T / f"{a.nom}.json").write_text(json.dumps(res, indent=1)); a.outils and la(f"docker exec {C} bash -c 'pkill -TERM java; for i in 1 2 3 4 5 6 7 8 9; do sleep 1; pgrep java >/dev/null || break; done'"); a.garder or la(f"docker rm -f {C}"); tableau([a.nom])
def tableau(noms):
    for n in noms:
        r = json.loads((T / f"{n}.json").read_text()); print(f"\n{n} : entré en {r['entre_s']} s, image du monde à {r['jeu_visible_s']} s"); print(f"{'scène':10} {'fixe i/s':>8} {'1% bas':>7} {'bouge':>7} {'1% bas':>7} {'pire ms':>8} {'puce%':>6} {'cœurs':>6} {'jeu Mo':>7} {'graph':>6} {'web':>5} {'tas':>10} vue ent")
        for s, v in r["scenes"].items(): f, b = v["fixe"] or {"ips": 0, "p99": 1e9}, v["bouge"] or {"ips": 0, "p99": 1e9, "pire": 0}; print(f"{s:10} {f['ips']:8} {1000 / f['p99']:7.0f} {b['ips']:7} {1000 / b['p99']:7.0f} {b['pire']:8} {v['puce_%']:6} {v['coeurs']:6} {v['rss_mo']:7} {v['graph_mo']:6} {v['web_mo']:5} {v['tas_min_mo']:4}-{v['tas_max_mo']:<5} {v['vue']} {v['entites']}")
if __name__ == "__main__":
    T.mkdir(exist_ok=True); q = sys.argv[1:2]
    if q == ["fabriquer"]: fabriquer(sys.argv[2:])
    elif q == ["servir"]: servir(sys.argv[2])
    elif q == ["libre"]: libre()
    elif q == ["rendre"]: rendre()
    elif q == ["arreter"]: arreter_serveur(); la(f"docker rm -f {C}")
    elif q == ["tableau"]: tableau(sys.argv[2:])
    elif q == ["jeu"]:
        p = argparse.ArgumentParser(); p.add_argument("nom"); p.add_argument("--options"); p.add_argument("--outils"); p.add_argument("--scenes", default="vide,terrain,marche,base,betes,porte,telephone"); p.add_argument("--mem", type=int, default=5120); p.add_argument("--jar"); p.add_argument("--jvm"); p.add_argument("--mods-moins", dest="mods_moins"); p.add_argument("--config"); p.add_argument("--plus", action="append"); p.add_argument("--coeurs", default="0-7"); p.add_argument("--froid", action="store_true"); p.add_argument("--garder", action="store_true"); p.add_argument("--lieux"); p.add_argument("--accent", action="store_true"); jeu(p.parse_args(sys.argv[2:]))
    else: print(__doc__)
