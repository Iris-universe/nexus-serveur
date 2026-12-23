#!/usr/bin/env python3
"""L'usine complète sur un vrai terrain, sans personne, le temps accéléré : ce qu'elle produit, ce qui la bloque, ce qui se perd, ce qu'elle coûte.
  essai-usine.py [USINES] [MINUTES DE JEU] [Y,Y…] [--garder] [--cout : seulement le temps par tick, avec et sans elles]    il faut /tmp/nexus-inst/serveur (NeoForge installé) et le mod compilé ; serveur à lui, port 26395, dossier /tmp/nexus-usine"""
import gzip, os, re, shutil, signal, socket, struct, subprocess, sys, time
from pathlib import Path
A = [a for a in sys.argv[1:] if not re.match("-+[a-z]", a)]; A += ["1", "60", "-40"][len(A):]; N, MIN = int(A[0]), int(A[1]); YS = [int(y) for y in A[2].split(",")]
def haut(i): return YS[i % len(YS)]
R = Path(__file__).resolve().parent.parent; NF = Path("/tmp/nexus-inst/serveur"); D = Path("/tmp/nexus-usine"); RC = 26396; MARQUE = "-Dnexus.essai.usine=1"
def rcon(*cmds):
    s = socket.create_connection(("127.0.0.1", RC), 20); s.settimeout(120); f = s.makefile("rb")
    def lire(): t = f.read(struct.unpack("<i", f.read(4))[0])[8:-2].decode(errors="replace"); return t + lire() if len(t) >= 4096 else t
    def env(t, x): b = struct.pack("<ii", 1, t) + x.encode() + b"\0\0"; s.sendall(struct.pack("<i", len(b)) + b); return lire()
    env(3, "essai"); r = [env(2, c) for c in cmds]; s.close(); return r if len(r) > 1 else r[0]
def nbt(p):
    b = gzip.decompress(Path(p).read_bytes()); i = 0
    def n(f):
        nonlocal i; k = struct.calcsize(f); v = struct.unpack_from(">" + f, b, i)[0]; i += k; return v
    def txt():
        nonlocal i; k = n("H"); v = b[i:i + k].decode(errors="replace"); i += k; return v
    def val(t):
        if t in (1, 2, 3, 4, 5, 6): return n("bhiqfd"[t - 1])
        if t == 8: return txt()
        if t in (7, 11, 12): return [n({7: "b", 11: "i", 12: "q"}[t]) for _ in range(n("i"))]
        if t == 9: u = n("b"); return [val(u) for _ in range(n("i"))]
        o = {}
        while (u := n("b")): k = txt(); o[k] = val(u)
        return o
    n("b"); txt(); return val(10)
def client(i): return f"00000000-0000-0000-0000-{i + 1:012d}"
def etat(i):
    """Ce que cette usine a en tout, vu de la sauvegarde et du monde."""
    x, z, Y = 64 * i, 0, haut(i); q = rcon(f"data get block {x} {Y} {z + 1}", f"data get entity @e[type=nexus:cubion_tuyau,x={x},y={Y},z={z + 1},dx=0,dy=0,dz=-820,sort=nearest,limit=1]", f"data get block {x + 1} {Y} {z + 2} Items"); return q
def main():
    subprocess.run(["pkill", "-9", "-f", MARQUE[1:]]); time.sleep(.5); shutil.rmtree(D, ignore_errors=True); (D / "mods").mkdir(parents=True); (D / "libraries").symlink_to(NF / "libraries"); shutil.copy(max((R / "mod/build/libs").glob("nexus-*.jar"), key=os.path.getmtime), D / "mods"); (D / "eula.txt").write_text("eula=true\n"); neuf = not (T := Path(f"/tmp/nexus-usine-terrain-{N}")).exists()
    if not neuf: shutil.copytree(T, D / "world")   # le terrain déjà généré
    (D / "server.properties").write_text(f"online-mode=false\nserver-ip=127.0.0.1\nserver-port=26395\nenable-rcon=true\nrcon.port={RC}\nrcon.password=essai\nlevel-seed=nexus\nview-distance=4\nsimulation-distance=4\nspawn-protection=0\nmax-tick-time=-1\npause-when-empty-seconds=0\n")
    a = next((NF / "libraries/net/neoforged/neoforge").glob("*/unix_args.txt"))
    P = subprocess.Popen(["/usr/lib/jvm/java-21-openjdk-amd64/bin/java", MARQUE, f"-Dnexus.univers={R / 'mod/essais-univers'}", "-Xmx2500M", "-XX:+UseSerialGC", f"@{a}", "nogui"], cwd=D, stdout=open(D / "sortie.log", "w"), stderr=subprocess.STDOUT, preexec_fn=lambda: os.nice(5))
    try:
        for _ in range(180):
            try: rcon("list"); break
            except OSError: time.sleep(1)
            if P.poll() is not None: sys.exit((D / "sortie.log").read_text()[-3000:])
        rcon("gamerule doMobSpawning false", "gamerule doDaylightCycle true", "gamerule randomTickSpeed 0", "tick freeze")
        if neuf:
            for i in range(N): rcon(f"forceload add {64 * i - 16} -800 {64 * i + 16} 16")
            for i in range(N):
                for z in range(-800, 1, 100):
                    while "passed" not in rcon(f"execute if loaded {64 * i} 0 {z}").lower(): time.sleep(.5)
            rcon("save-all flush"); shutil.copytree(D / "world", T, ignore=shutil.ignore_patterns("session.lock"))
        def sprint(t):
            n = (D / "sortie.log").read_text().count("Sprint completed"); rcon("tick unfreeze", f"tick sprint {t}")
            while (D / "sortie.log").read_text().count("Sprint completed") == n: time.sleep(.3)
            return re.findall(r"or ([0-9.]+) ms", (D / "sortie.log").read_text())[-1]
        if "--cout" in sys.argv:
            for i in range(N): rcon(f"forceload add {64 * i - 16} -800 {64 * i + 16} 16")
            sprint(6000); print("sans usine :", [sprint(6000) for _ in range(3)], "ms par tick"); rcon("tick freeze")
        for i in range(N):
            x, Y = 64 * i, haut(i); rcon(f"forceload add {x - 16} -800 {x + 16} 16"); time.sleep(2)
            for _ in range(60):
                if "passed" in rcon(f"execute if loaded {x} {Y} -470").lower(): break
                time.sleep(1)
            r = rcon(f"fill {x - 1} {Y} 0 {x + 3} {Y + 3} 4 air", f"fill {x - 1} {Y - 1} 0 {x + 3} {Y - 1} 4 stone", f"fill {x - 1} {Y + 4} 0 {x + 3} {Y + 4} 4 stone", f"execute positioned {x} {Y} 0 run nexus ensemble essai:usine {client(i)}", f"setblock {x + 1} {Y} 2 chest"); print("posée", i, r[3] or "ok")
        rcon("tick unfreeze"); time.sleep(1); print(rcon("execute as @e[type=nexus:cubion_tuyau] at @s run data merge entity @s {m:1,sens:1}")[:200]); t0 = time.time(); fait = 0
        if "--cout" in sys.argv: sprint(6000); print(N, "usines :", [sprint(6000) for _ in range(3)], "ms par tick"); return
        while fait < MIN:
            k = min(10, MIN - fait); rcon(f"tick sprint {k * 1200}"); d = time.time()
            while True:
                time.sleep(1); 
                if "Sprint completed" in (D / "sortie.log").read_text().split("### ")[-1][-3000:] and len(re.findall("Sprint completed", (D / "sortie.log").read_text())) >= fait // 10 + 1: break
                if time.time() - d > 600: print("sprint trop long"); break
            fait += k; rcon("save-all flush"); time.sleep(1); b = nbt(D / "world/data/nexus_banque.dat")["data"]; ch = nbt(D / "world/data/nexus_chaine.dat")["data"]; v = nbt(D / "world/data/nexus_convoi.dat")["data"]
            m = re.findall(r"Sprint completed.*", (D / "sortie.log").read_text())[-1]; print(f"--- {fait} min de jeu ({time.time() - t0:.0f} s) · {m}")
            for i in range(N):
                q = etat(i); c = [y for y in b["comptes"] if y["u"][-1] == i + 1]; mole = re.search(r"\{[^{}]*fore: ?\d[^{}]*", q[1]); bions = sum(int(n) for n in re.findall(r"count: (\d+)", q[2])); g = re.search(r"nexus_boxion|", q[1]); reg = re.search(r"client.*", q[0]); pos = re.search(r"Pos: \[([^\]]*)", q[1])
                print(f" usine {i} y {haut(i)} : crédits {c[0]['s'] if c else '?'} vendu {c[0]['v'] if c else 0} · coffre {bions} · foreuse {pos and pos.group(1).split(",")[-1][:8]} {re.findall(r'(?:loin|tubes|fini|fore|J): ?[0-9-]+', q[1])}")
                if "-v" in sys.argv: print("   comptoir", {k: re.findall(r"count: (\d+), id: \"[a-z]+:([a-z_-]+)", re.sub(r"components: \{.*?\}, ", "", (re.search(k + r": \[\{.*?\}\]", q[0]) or [""])[0])) for k in ("soute", "stock", "achats")}, re.findall(r'k: "[^"]+", n: \d+|n: \d+, k: "[^"]+"', q[0]))
            print(" lignes :", [(l.get("faits"), l.get("mot")) for l in ch["lignes"]], "· sur les tapis", [[(o["s"]["id"][10:], o["s"]["count"]) for o in w["objets"]] for w in v.get("voies", []) if w["objets"]][:8], "· par terre", rcon("execute as @e[type=item] run data get entity @s Item"), rcon("tick query").replace("\n", " ")[:160])
        if "Exception" in (D / "sortie.log").read_text(): print("!! une exception dans", D / "sortie.log")
    finally:
        if "--garder" not in sys.argv: P.send_signal(signal.SIGKILL); P.wait()
main()
