#!/usr/bin/env python3
"""Deux vrais jeux : Bob ouvre son monde solo au multivers, un invité y entre depuis chez Alice, les mains vides, Bob ferme, l'invité retrouve chez Alice tout ce qu'il y avait.
  essai-solo.py     environ 3 min (trois démarrages du vrai jeu) ; images dans /tmp/nexus-vue"""
import importlib.util, os, re, shutil, subprocess, sys, time
from pathlib import Path
R = Path(__file__).resolve().parent; s = importlib.util.spec_from_file_location("m", R / "essai-multivers.py"); m = importlib.util.module_from_spec(s); s.loader.exec_module(m); v = m.v; rcon, attendre, ok = v.rcon, v.attendre, v.ok
BOB = Path.home() / ".cache/nexus-client/bob"; INV = Path.home() / ".cache/nexus-client/invite"; V = Path("/tmp/nexus-vue"); la = lambda: "Essai" in rcon("a", "list"); liste = lambda q: rcon(q, "nexus multivers liste")
def jeu(**k): subprocess.Popen([R / "vrai-client.sh"], env={**os.environ, "SEUL": "1", **k}, start_new_session=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
def fin(d, sig="-TERM"): subprocess.run(["pkill", sig, "-f", f"gameDir {d}"])
def lire(p): return p.read_text(errors="replace") if p.exists() else ""
def invite(): jeu(JEU=str(INV), JOURNAL="invite", PORT=str(v.S["a"][1]), MEMOIRE="-Xmx1500M")
def cliquer(): # « réglages expérimentaux », que le jeu demande une fois par monde avec des dimensions en plus : Je sais ce que je fais
    f = subprocess.run("for w in $(xdotool search --name 'Minecraft NeoForge'); do xdotool getwindowname $w | grep -q ' - ' || { xdotool windowraise $w mousemove 800 310 click 1; }; done", shell=True, env={**os.environ, "DISPLAY": ":93"}, capture_output=True); time.sleep(2)
def ouvert(): return "ouvert au multivers" in lire(V / "bob.log") or (re.search(r"Loaded 1\d{3} advancements", lire(V / "bob.log")) and cliquer())
t0 = time.time(); v.preparer(); [fin(d, "-KILL") for d in (BOB, INV)]; [shutil.rmtree(d, ignore_errors=True) for d in (BOB, INV)]; [(V / f"{x}.log").unlink(missing_ok=True) for x in ("bob", "invite")]
for q in v.S:
    (v.D / q / "voisins.json").unlink(); shutil.rmtree(v.D / q / "univers"); f = v.D / q / "server.properties"; f.write_text(f.read_text() + "accepts-transfers=true\nallow-flight=true\n")
m.lancer("a"); m.lancer("b"); v.pret("a"); v.pret("b"); rcon("a", "nexus multivers ouvrir Chez Alice"); rcon("b", "nexus multivers ouvrir Chez Bob"); ok("les deux s'ouvrent", attendre(lambda: "Ouvert" in liste("a") and "Ouvert" in liste("b"), 30))
# le monde de Bob, avec sa clé, passe du serveur à son jeu : il s'ouvrira tout seul, comme après un clic sur le bouton
invite(); ok("ils se trouvent", attendre(lambda: "allumé" in liste("a") and "allumé" in liste("b"), 120)); ib = re.search(r"(\w+) · « Chez Bob", liste("a"))[1]
rcon("b", "stop"); v.P["b"].wait(60); (BOB / "saves").mkdir(parents=True); shutil.copytree(v.D / "b/world", BOB / "saves/bob"); shutil.copytree(v.D / "b/nexus", BOB / "nexus"); jeu(JEU=str(BOB), JOURNAL="bob", NOM="Bob", MONDE="bob", MEMOIRE=f"-Dnexus.essai.voyage=1,-Dnexus.salon={m.SALON},-Dnexus.lien.sanslocal=true,-Xmx2G")
ok("le monde solo de Bob s'ouvre seul au multivers", attendre(ouvert, 120), lire(V / "bob.log")[-1500:]); ok("l'invité est chez Alice", attendre(la, 60)); rcon("a", "gamemode survival Essai", "clear Essai", "give Essai diamond 7")
ok("la porte s'ouvre vers le monde solo", attendre(lambda: "ouverte" in rcon("a", f"execute positioned 8 -60 8 rotated 0 0 run nexus porte simple {ib} minecraft:overworld 8 -60 8"), 60)); rcon("a", "tp Essai 8 -60 5.5 0 8"); time.sleep(2); rcon("a", "tp Essai 8 -60 8")
ok("il entre dans le monde solo", attendre(lambda: "Essai a rejoint la partie" in lire(BOB / "logs/latest.log"), 60), lire(V / "invite.log")[-1500:]); ok("et n'est plus chez Alice", attendre(lambda: not la(), 20)); time.sleep(4); subprocess.run([R / "vue.sh", "photo", "solo"])
fin(BOB); ok("Bob ferme son jeu : son monde s'éteint", attendre(lambda: subprocess.run(["pgrep", "-f", f"gameDir {BOB}"], capture_output=True).returncode, 30), lire(V / "bob.log")[-2500:])
fin(INV); time.sleep(2); invite(); ok("l'invité revient chez Alice", attendre(la, 90)); time.sleep(1); i = rcon("a", "data get entity Essai Inventory"); ok("et y retrouve ses diamants, une seule fois", i.count("diamond") == 1 and "count: 7" in i, i)
x = max((BOB / "saves/bob/playerdata").glob("*.dat"), key=lambda f: b"nexus_de" in __import__("gzip").decompress(f.read_bytes())); ok("dans le monde de Bob, il n'avait rien", b"minecraft:diamond" not in __import__("gzip").decompress(x.read_bytes()) and b"nexus_de" in __import__("gzip").decompress(x.read_bytes())); fin(INV); rcon("a", "stop"); v.P["a"].wait(60); print(f"{len(v.FAUTES)} échec(s), {time.time() - t0:.0f} s"); sys.exit(bool(v.FAUTES))
