#!/usr/bin/env python3
"""jumeau.py NOM JAR MOD BLOC : ce que coûte à l'hôte le jumeau caché (proto/universel), sur le PC d'essai. L'hôte (serveur + jumeau, MOD, sans carte graphique) a les fils 8 à 11, le joueur (sans le mod) les fils 0 à 7.
Quatre moments : personne ; un joueur, rien de moddé autour ; des blocs et créatures du mod devant lui ; un écran du mod ouvert. MEM= et JVM= : ceux de l'hôte. DEUX=1 : la suite avec un second joueur. Résultat : /tmp/banc-pc/jumeau-NOM.json"""
import json, os, re, subprocess, sys, time
from pathlib import Path
sys.path.insert(0, str(Path(__file__).parent)); from banc import la, L, T, R
nom, jar, mod, bloc = sys.argv[1:5]; M = Path.home() / ".cache/universel"; H, J, C = f"{L}/hote", f"{L}/joueur", "nexus-banc-h"; ns = bloc.split(":")[0]
e = subprocess.run(["portable", "ssh-cmd"], capture_output=True, text=True).stdout.strip(); h = subprocess.run(["portable", "hote"], capture_output=True, text=True).stdout.strip()
la(f"docker rm -f {C} nexus-banc-j nexus-banc-j2; mkdir -p {H}/saves {H}/config {J}; rm -rf {H}/mods {J}/mods {H}/saves/plat {H}/ordres.txt {H}/logs; mkdir {H}/mods {J}/mods; cp {L}/outils/mesure.jar {J}/mods/")
subprocess.run(["rsync", "-a", "-e", e, f"{M}/plat/", f"{h}:{H}/saves/plat/"], check=True); subprocess.run(["rsync", "-a", "-e", e, *map(str, (M / "mods" / mod).glob("*.jar")), f"{h}:{H}/mods/"], check=True); subprocess.run(["rsync", "-a", "-e", e, jar, f"{h}:{H}/mods/universel.jar"], check=True); la(f"cp {H}/mods/universel.jar {J}/mods/")
O = "tutorialStep:none\nonboardAccessibility:false\nskipMultiplayerWarning:true\njoinedFirstServer:true\nmaxFps:%d\nrenderDistance:5\nsimulationDistance:5\ngraphicsMode:0\nguiScale:2\nsoundCategory_master:0.0\nlang:fr_fr\npauseOnLostFocus:false\nmipmapLevels:0\n"
la(f"cat > {H}/options.txt <<'F'\n{O % 20}F\ncat > {J}/options.txt <<'F'\n{O % 60}F\nprintf 'backend = \"flywheel:off\"\\n' > {H}/config/flywheel-client.toml")
D = "docker run -d --name {} --network host --cpuset-cpus {} --device /dev/dri --group-add 992 --group-add 44 --security-opt seccomp=unconfined --shm-size 512m -v " + L + ":/banc nexus-banc bash /banc/outils/ecran.sh "; P = "/opt/v/bin/portablemc --main-dir /banc/mc start neoforge::21.1.268 "
jvm = " ".join(f"--jvm-arg={x}" for x in ["-Duni.jumeau=26490", f"-Xmx{os.environ.get('MEM', '1500m')}", *os.environ.get("JVM", "").split()])
la(D.format(C, "8-11") + f"env LIBGL_ALWAYS_SOFTWARE=1 {P} --mc-dir /banc/hote {jvm} --resolution 1280x720 -u Jumeau --join-world plat"); t0 = time.time(); jrn = lambda q, d="C": la(f"docker logs {C if d == 'C' else 'nexus-banc-j'} 2>&1 | grep -aE '{q}' | tail -5")
def attendre(q, s, d="C"):
    while time.time() - t0 < s:
        if jrn(q, d): return round(time.time() - t0)
        time.sleep(1.5)
    print(la(f"docker logs --tail 25 {C if d == 'C' else 'nexus-banc-j'} 2>&1")); sys.exit("rien ne vient : " + q)
def ordre(*l): la(f"cat > {H}/o.tmp <<'F'\n" + "\n".join(l) + f"\nF\nmv {H}/o.tmp {H}/ordres.txt"); time.sleep(.5)
def mesure(s=14):
    f = "P=$(docker exec %s pgrep -x java | head -1); docker exec %s sh -c \"cat /proc/$P/task/*/stat; echo ==; date +%%s%%3N; grep -E '^Pss:' /proc/$P/smaps_rollup\"" % (C, C)
    def lire():
        a, b = la(f).split("==\n"); d, m = b.split("\n")[:2]; return {l.split(" ")[0]: (l[l.index("(") + 1:l.rindex(")")], sum(map(int, l[l.rindex(")") + 2:].split()[11:13]))) for l in a.splitlines()}, int(d), int(re.search(r"\d+", m)[0])
    a, t0, _ = lire(); time.sleep(s); b, t1, m = lire(); k = {}
    for i, (n, v) in b.items(): n = re.sub(r"[-# ]*\d+$", "", n); k[n] = k.get(n, 0) + (v - a.get(i, (n, 0))[1]) * 10 / (t1 - t0)
    return {"coeurs": round(sum(k.values()), 2), "mo": round(m / 1024), "fils": {n: round(v, 2) for n, v in sorted(k.items(), key=lambda x: -x[1])[:6] if v > .01}}
r = {"nom": nom, "pret_s": attendre("jumeau prêt", 150)}; time.sleep(38); r["personne"] = mesure()
la(D.format("nexus-banc-j", "0-7") + f"{P} --mc-dir /banc/joueur --jvm-arg=-Xmx2200m --jvm-arg=-Dmesure=/banc/joueur/mesure.txt --resolution 1280x720 -u Essai --join-server 127.0.0.1 --join-server-port 26490"); attendre("Essai (joined|a rejoint)", 330)
ordre("gamerule doMobSpawning false", "gamerule doDaylightCycle false", "time set noon", "gamemode creative Essai", "tp Essai 200.5 -60 200.5 0 0"); time.sleep(12); r["rien_autour"] = mesure()
ordre("tp Essai 0.5 -60 0.5 0 0"); time.sleep(3); ordre(f"uni blocs {ns}", f"uni creatures {ns}", "tp Essai 0.5 -57 4 0 0"); time.sleep(8); r["creatures"] = mesure()
ph = lambda n, j="nexus-banc-j": la(f"docker exec {j} " + "bash -c 'export DISPLAY=$(cat /tmp/ecran); ffmpeg -loglevel quiet -y -f x11grab -window_id $(xdotool search --name Minecraft | tail -1) -i $DISPLAY -frames:v 1 /banc/photos/jumeau-%s-%s.png'" % (nom, n)); ph("creatures")
ordre("tp Essai 100.5 -60 100.5 0 8", f"setblock 100 -59 103 {bloc}", f"setblock 100 -60 103 {bloc}"); time.sleep(5); ti = time.time(); la(f"touch {J}/mesure.txt.clic"); time.sleep(3); ph("ecran"); r["ecran"] = mesure(); r["ecran_ouvert"] = bool(re.search(r"[1-9]\d* pages", jrn("MESURE 10 s"))); r["journal"] = jrn("MESURE").splitlines()[-4:]; r["erreurs"] = jrn("jumeau, |ERROR.*niversel").splitlines()
if os.environ.get("DEUX"):   # un second joueur à côté du premier, puis son écran à lui après celui du premier
    J2 = f"{L}/joueur2"; la(f"rm -rf {J2}; cp -r {J} {J2}; rm -f {J2}/mesure.txt*"); la(D.format("nexus-banc-j2", "0-7") + f"{P} --mc-dir /banc/joueur2 --jvm-arg=-Xmx1800m --jvm-arg=-Dmesure=/banc/joueur2/mesure.txt --resolution 1280x720 -u Essai2 --join-server 127.0.0.1 --join-server-port 26490"); attendre("Essai2 (joined|a rejoint)", 480)
    ordre("gamemode creative Essai2", "tp Essai 0.5 -57 4 0 0", "tp Essai2 1.5 -57 4 0 0"); time.sleep(12); r["deux_creatures"] = mesure(); ph("deux", "nexus-banc-j2")
    ordre("tp Essai 100.5 -60 100.5 0 8", "tp Essai2 101.5 -60 100.5 20 8"); time.sleep(4); la(f"touch {J}/mesure.txt.clic"); time.sleep(3); la(f"touch {J2}/mesure.txt.clic"); time.sleep(4); r["deux_ecrans"] = mesure(); ph("deux-ecran1"); ph("deux-ecran2", "nexus-banc-j2"); r["joueur2"] = la("docker logs nexus-banc-j2 2>&1 | grep -aE 'MESURE|rror.*niversel|disconnect' | tail -4").splitlines()
r["journal"] = [x.split("]: ")[-1][:300] for x in r["journal"]]; subprocess.run(["portable", "recevoir", f"{L}/photos/jumeau-{nom}-*.png", str(T)], capture_output=True); (T / f"jumeau-{nom}.json").write_text(json.dumps(r, indent=1, ensure_ascii=False)); print(json.dumps(r, indent=1, ensure_ascii=False)); la(f"docker rm -f {C} nexus-banc-j nexus-banc-j2")
