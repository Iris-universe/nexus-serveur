#!/usr/bin/env python3
"""L'univers en briques (jeux/briques) avec le vrai mod : par sa porte, par P, jusqu'à une arête, en cassant, et retour. Sur Hibou (« nexus-banc prendre »).
  essai-briques.py lancer MOD.jar   serveur, Freedoom, l'univers en briques et le jeu (2 min) ; BRIQUES_BIN, NODE_BIN : les programmes
  essai-briques.py porte | main | doom   une minute chacun ; joue "ligne"… ; photo NOM ; compte ; arreter"""
import importlib.util, os, re, subprocess, sys, time
from pathlib import Path
A = Path(__file__).resolve().parent; s = importlib.util.spec_from_file_location("faille", A / "essai-faille.py"); F = importlib.util.module_from_spec(s); s.loader.exec_module(F); G, B, K, ok, place, sac, jouer, dit, vers = F.G, F.B, F.K, F.ok, F.place, F.sac, F.jouer, F.dit, F.vers
JB = A.parents[1] / "jeux/briques"; O = f"{B.L}/outils"; U = B.C + "v"
def devant(z=205): jouer("libre", "attends 0.7", t=6); B.rcon("gamemode survival Essai", f"execute in minecraft:overworld run tp Essai 616.5 {B.Y} {z} 180 0"); time.sleep(1.2)
def lancer(jar):
    n = os.environ.get("BRIQUES_BIN") or Path.home() / ".cache/cargo-cibles/nexus-briques/vite/nexus-briques"; w = B.T / "briques.sh"; w.write_text("#!/bin/bash\nPATH=/o:$PATH exec /o/nexus-briques --hote /o/hote.js --id usine --garde /o/garde/briques.json \"$@\"\n"); w.chmod(0o755)
    B.la(f"rm -rf {O}/garde; mkdir -p {O}/garde; chmod 777 {O}/garde; test -x {O}/node || curl -sL https://nodejs.org/dist/v22.12.0/node-v22.12.0-linux-x64.tar.xz | tar xJ -C {O} --strip-components=2 node-v22.12.0-linux-x64/bin/node")
    for f in (n, JB / "hote.js", JB / "univers.js"): subprocess.run(["portable", "envoyer", str(f), f"{O}/{Path(f).name}"], check=True, capture_output=True)
    os.environ["USINE_BIN"] = str(w); F.lancer(jar); print(B.rcon(f"execute positioned 616.5 {B.Y} 200.5 rotated 0 0 run nexus porte simple usine scene:briques 0 0 0")[0]); time.sleep(4); compte()
def hote(n=12): return B.la(f"docker logs --tail {n} {U} 2>&1")
def compte():
    """Ce que l'hôte garde : le fichier, relu et recompté par les règles elles-mêmes."""
    B.la(f"docker stop -t 6 {U}"); r = B.la(f"docker run --rm -v {O}:/o nexus-banc /o/node -e 'const {{Univers}}=require(\"/o/univers.js\"),u=Univers.importer(require(\"fs\").readFileSync(\"/o/garde/briques.json\",\"utf8\"));console.log(u.compte()+\" sur \"+u.total+\", \"+u.poche.reduce((a,b)=>a+b)+\" en poche\")'").strip(); B.la(f"docker start {U}"); m = re.match(r"(\d+) sur (\d+)", r); ok("compte des briques : " + r, m and m[1] == m[2]); time.sleep(6)
def porte():
    """Vu au travers, passé, marché jusqu'à basculer, revenu par la faille du retour."""
    B.rcon(*K.SAC); s0 = sac(); devant(); time.sleep(4); G.photo("br-devant"); r = dit(jouer("avance 1.5", "attends 1", t=20)); ok("dans les briques", re.search("avance.*dans (?!Minecraft)", r), r[-200:]); G.photo("br-dedans")
    r = dit(jouer("demi 1.2", "attends 0.5", t=8)); G.photo("br-retour"); r = dit(jouer("avance 2.2", "attends 0.6", t=12)); ok("revenu dans Minecraft", "dans Minecraft" in r, r[-200:]); d, p = place(); ok("devant la porte", d.endswith("overworld") and abs(p[0] - 616.5) < 4 and abs(p[2] - 203) < 6, p); ok("sac intact", sac() == s0)
def loin(r): m = re.findall(r"porte .*?à ([\d.]+) m", r); return float(m[-1]) if m else 0
def main_():
    """Au-delà d'une arête (chaque face est à 512 m de la précédente), casser, s'envoler."""
    devant(); r = dit(jouer("avance 1.5", "attends 0.4", "porte 0.1", "avance 3.5", "attends 0.3", "porte 0.1", t=25)); ok("il a basculé sur une autre face", loin(r) > 400, loin(r)); G.photo("br-arete")
    devant(); dit(jouer("avance 1.2", "attends 0.3", "leve 50 0.4", t=15)); G.x("for i in 1 2 3 4 5 6 7 8; do xdotool click 1; sleep .4; done"); G.photo("br-casse"); G.x("xdotool keydown space; sleep 2.2"); G.photo("br-vol"); G.x("xdotool keyup space"); compte()
def doom():
    """D'un vrai jeu, P : les briques ; de là, l'univers d'après."""
    F.ici("survival"); B.rcon("clear Essai", *K.SAC); s0 = sac(); r = dit(jouer(*vers("freedoom"), "avance 1", "attends 1", t=45)); ok("dans Freedoom", re.search("avance.*Freedoom", r), r[-200:])
    r = dit(jouer(*vers("usine"), "attends 1.2", t=30)); G.photo("br-doom-faille"); r = dit(jouer("avance 1.1", "attends 1", t=20)); ok("dans les briques", re.search("avance.*dans (?!Minecraft|Freedoom)", r), r[-200:]); G.photo("br-depuis-doom")
    r = dit(jouer(*vers("nether"), "attends 1.2", t=30)); G.photo("br-faille-nether"); r = dit(jouer("avance 1.1", "attends 1.5", t=20)); ok("dans le Nether", place()[0] == "minecraft:the_nether", place()); ok("sac intact", sac() == s0); print(F.journal())
if __name__ == "__main__":
    q, a = (sys.argv[1:2] or ["aide"])[0], sys.argv[2:]
    if q in ("lancer", "porte", "doom", "compte"): globals()[q](*a)
    elif q == "main": main_()
    elif q == "joue": dit(jouer(*a)); print(place()); print(hote(6))
    elif q == "photo": G.photo(*a)
    elif q == "arreter": B.la(f"rm -f {B.L}/alsoft.conf {O}/{{node,nexus-briques,hote.js,univers.js,usine}}; docker run --rm -u 0 -v {O}:/o nexus-banc rm -rf /o/garde"); subprocess.run([sys.executable, A / "banc.py", "arreter"])
    else: print(__doc__)
    sys.exit(len(K.RATE))
