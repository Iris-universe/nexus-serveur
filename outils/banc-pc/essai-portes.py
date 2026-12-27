#!/usr/bin/env python3
"""Le son qui sort des portes et les portes vues par une porte, dans un vrai jeu, sur Hibou (docs/PORTES.md).
  nexus-banc prendre 30 hibou, banc.py libre, puis :
  essai-portes.py lancer MOD.jar [PORTESxÉTAGES]   les serveurs, le décor, le jeu (2 min) ; PORTESxÉTAGES : budget imposé, pour mesurer
  essai-portes.py jouer MOD.jar [PORTESxÉTAGES]    le jeu seul, quand les serveurs tournent déjà avec le même mod (40 s)
  essai-portes.py passer dim|serveur|scene [NOM]   s'approche, passe, revient ; vérifie le son image par image ; NOM : le filme, avec le son
  essai-portes.py fermee                           porte fermée : plus aucun son ; rouverte : il revient
  essai-portes.py mesurer NOM                      images par seconde devant 0, 1, 2, 4 portes, puis une porte qui en montre une autre
  essai-portes.py photo NOM X Y Z LACET [MONDE] ; essai-portes.py journal ; essai-portes.py arreter"""
import importlib.util, json, os, re, subprocess, sys, time
from pathlib import Path
A = Path(__file__).resolve().parent; s = importlib.util.spec_from_file_location("banc", A / "banc.py"); B = importlib.util.module_from_spec(s); s.loader.exec_module(B); J, Y, BOB, RATE = f"{B.L}/jeu", B.Y, B.RC + 5, []
def x(c): return B.la(f"docker exec {B.C} bash -c 'export DISPLAY=$(cat /tmp/ecran); {c}'")
FEN = 'xdotool search --name "Minecraft|Freedoom|usine" | tail -1'
def ordre(*l): t = "\n".join(l); B.la(f"printf '%s\\n' '{t}' > {J}/o.tmp; mv {J}/o.tmp {J}/mesure.txt.ordre")
def ok(q, v, d=""): print("✓" if v else "✗", q, d, flush=True); v or RATE.append(q)
def tp(X, y, z, yaw=180, dim="minecraft:overworld"): B.rcon("gamemode creative Essai", f"execute in {dim} run tp Essai {X} {y} {z} {yaw} 0")
NETHER, FIN = "minecraft:the_nether", "minecraft:the_end"
# des portes en rangs : x du milieu → où elles mènent
GROUPES = {"une": (700.5, 1), "deux": (800.5, 2), "quatre": (900.5, 4)}; VERS = [(NETHER, 500.5, 80, 500.5), (FIN, 700.5, 80, 700.5), ("minecraft:overworld", 3000, -9999, 3000), ("minecraft:overworld", 230.5, Y, 165.5)]
def porte(X, z, vers, u="ici", dim="minecraft:overworld", y=Y, port=None): d, a, b, c = vers; r = B.rcon(f"execute in {dim} positioned {X} {y} {z} rotated 0 0 run nexus porte simple {u} {d} {a} {b} {c}", port=port)[0]; "ouverte" in r or print("porte :", r); return r
def sol(X, z, b, dim="minecraft:overworld", y=Y, r=16): return [f"execute in {dim} run fill {X - r} {y} {z - r} {X + r} {y + 12} {z + r} air", f"execute in {dim} run fill {X - r} {y - 1} {z - r} {X + r} {y - 1} {z + r} {b}"]
def decor():
    f = lambda X, z, dim="minecraft:overworld": f"execute in {dim} run forceload add {X - 24} {z - 24} {X + 24} {z + 24}"
    B.rcon("kill @e[type=nexus:porte]", "gamerule doImmediateRespawn true", f(500, 500, NETHER), f(800, 800, NETHER), f(700, 700, FIN), *[f(int(g[0]), 200) for g in GROUPES.values()], f(1000, 200), f(1100, 200), f(1200, 200), f(900, 900, NETHER)); time.sleep(8)
    B.rcon(*[c for g in GROUPES.values() for c in sol(int(g[0]), 200, "smooth_stone")], *sol(1000, 200, "smooth_stone"), *sol(1100, 200, "polished_andesite"), *sol(1200, 200, "smooth_stone"), *sol(900, 900, "gilded_blackstone", NETHER, 80), *sol(500, 500, "crying_obsidian", NETHER, 80), *sol(800, 800, "gilded_blackstone", NETHER, 80), *sol(700, 700, "purpur_block", FIN, 80, 12))
    for X, n in GROUPES.values():
        for i in range(n): porte(X + (i - (n - 1) / 2) * 2.6, 200.5, VERS[i])
    porte(500.5, 500.5, ("minecraft:overworld", 700.5, Y, 200.5), dim=NETHER, y=80)   # la porte du retour
    # une porte qui en montre une autre : Nether, puis l'End juste derrière
    porte(1000.5, 200.5, (NETHER, 800.5, 80, 800.5)); porte(800.5, 794.5, (FIN, 700.5, 80, 700.5), dim=NETHER, y=80)
    # l'usine, tout de suite et derrière le Nether
    porte(610.5, 200.5, ("scene:minecraft", 0, 0, 0), "usine"); porte(1200.5, 200.5, (NETHER, 900.5, 80, 900.5)); porte(900.5, 894.5, ("scene:minecraft", 0, 0, 0), "usine", dim=NETHER, y=80)
    # ce qui sonne dans le Nether : un bloc musical et une vache ; dans l'autre serveur aussi
    for p, X, y, z, d in ((None, 497, 80, 494, NETHER), (BOB, 13, -60, 2, "minecraft:overworld")): B.rcon(f"execute in {d} run setblock {X} {y} {z} jukebox", port=p)
    B.rcon("forceload add -40 -40 40 40", f"execute in {NETHER} run forceload add -48 -48 64 64", "gamerule doMobSpawning false", "gamerule doDaylightCycle false", "time set noon", "gamerule sendCommandFeedback false", *sol(8, 8, "diamond_block", y=-60, r=12), "setblock 13 -60 2 jukebox", *sol(8, 8, "crying_obsidian", NETHER, 70, 12), "forceload add 176 -24 224 24", *sol(200, 0, "emerald_block", y=-60, r=12), port=BOB)
    for _ in range(30):
        if "ouverte" in porte(1100.5, 200.5, ("minecraft:overworld", 8.5, -60, 8.5), "bob"): break
        time.sleep(2)
    ida = json.loads((B.T / "monde/univers/univers.json").read_text())["id"]; porte(8.5, 8.5, ("minecraft:overworld", 1100.5, Y, 200.5), ida, y=-60, port=BOB); porte(8.5, 2.5, (NETHER, 8.5, 70, 8.5), y=-60, port=BOB)
class Notes:
    """Un bloc musical joue toutes les demi-secondes, dans ce monde-là."""
    def __init__(s, c, port=None): s.c, s.p, s.v = c, port, True; s.t = __import__("threading").Thread(target=s.tour, daemon=True); s.t.start()
    def tour(s):
        while s.v: B.rcon(f"{s.c} redstone_block", port=s.p); time.sleep(.25); B.rcon(f"{s.c} air", port=s.p); time.sleep(.25)
def lancer(jar, budget=None):
    jar = os.path.abspath(jar); subprocess.run(["portable", f"cat > {B.L}/alsoft.conf"], input="[general]\ndrivers=wave\nfrequency=44100\nchannels=stereo\nsample-type=int16\n[wave]\nfile=/banc/photos/son.wav\n", text=True); subprocess.run(["portable", "envoyer", str(A / "ecran.sh"), f"{B.L}/outils/ecran.sh"], check=True, capture_output=True)
    subprocess.run([sys.executable, A / "banc.py", "servir", "monde"], env={**os.environ, "JAR_SERVEUR": jar, "USINE": "1", "AUTRE": "1"}, check=True)
    for _ in range(90):
        try: B.rcon("list", port=BOB); break
        except (OSError, Exception): time.sleep(1)
    decor(); jouer(jar, budget)
def jouer(jar, budget=None):
    r = subprocess.run([sys.executable, A / "banc.py", "jeu", "portes", "--jar", jar, "--garder", "--mem", "3072", "--scenes", "vide", f"--jvm=-Dnexus.essai.ecoute=/banc/jeu/ecoute.txt" + (f" -Dnexus.essai.budget={budget}" if budget else ""), "--options", "guiScale:3 soundCategory_master:1.0 soundCategory_music:0.0"], capture_output=True, text=True); r.returncode and sys.exit(r.stdout + r.stderr); print("prêt")
def photo(n, X=None, y=None, z=None, yaw=180, dim="minecraft:overworld"):
    if X: sortir(); tp(X, y, z, yaw, dim); time.sleep(5)
    x(f"ffmpeg -loglevel error -y -f x11grab -window_id $({FEN}) -i $DISPLAY -frames:v 1 /banc/photos/portes-{n}.png"); subprocess.run(["portable", "recevoir", f"{B.L}/photos/portes-{n}.png", str(B.T)], capture_output=True); print(B.T / f"portes-{n}.png")
def ecoute(depuis):
    """[(temps, monde, nb d'ouvertures, {son: (où, force, clair, distance)})]"""
    r = []
    for l in B.la(f"tail -4000 {J}/ecoute.txt").splitlines():
        q = l.split()
        if len(q) > 4 and q[0] == "V" and int(q[1]) > depuis: r.append((int(q[1]), q[2], int(q[3]), {m[1]: (m[2], float(m[3]), float(m[4]), float(m[5])) for m in (re.match(r"(.+):(dehors|ici):([\d.]+):([\d.]+):([\d.]+)$", w) for w in q[4:]) if m}))
    return r
def sauts(e, quoi):
    """Un son qui dure : jamais deux à la fois, jamais coupé, et sa force ne saute pas (par 50 ms)."""
    v = [(t, m, [(k, z) for k, z in d.items() if quoi in k]) for t, m, _, d in e]; deux = max((len(z) for *_, z in v), default=0); la = [(t, m, z[0]) for t, m, z in v if z]; trous, z0 = [], None
    for t, _, z in v:   # une image figée n'est pas une coupure : le son continue sans elle
        if z and z0 and t - z0 > 150: trous.append(t - z0)
        z0 = None if z else z0 or t
    pire = max((abs(b[2][1][1] - a[2][1][1]) / max(1, (b[0] - a[0]) / 50) for a, b in zip(la, la[1:])), default=0)
    return {"vus": len(la), "deux": deux, "trous_ms": trous[1:] if v and not v[0][2] else trous, "fini": bool(v and v[-1][2]), "saut": round(pire, 3), "ou": max(((abs(b[2][1][1] - a[2][1][1]), a[2][1], b[2][1], b[0] - a[0]) for a, b in zip(la, la[1:])), default=0), "instances": len({z[0] for *_, z in la}), "de": la[0][2][1] if la else None, "max": max((z[1][1] for *_, z in la), default=0)}
def film(nom): B.la(f"docker exec -d {B.C} bash -c 'export DISPLAY=$(cat /tmp/ecran); ffmpeg -loglevel error -y -f x11grab -framerate 30 -window_id $({FEN}) -i $DISPLAY -t 90 -c:v libx264 -preset ultrafast -crf 18 -pix_fmt yuv420p /banc/photos/{nom}.mkv'"); return int(B.la(f"stat -c %s {B.L}/photos/son.wav") or 0)
def finir(nom, son):
    x("pkill -INT ffmpeg"); time.sleep(1.5); B.la(f"cp {B.L}/photos/son.wav {B.L}/photos/{nom}.wav"); [subprocess.run(["portable", "recevoir", f"{B.L}/photos/{nom}.{k}", str(B.T / f"{nom}.{k}")], capture_output=True) for k in ("mkv", "wav")]
    subprocess.run(["nice", "ffmpeg", "-loglevel", "error", "-y", "-i", B.T / f"{nom}.mkv", "-ss", f"{max(0, son - 44) / 176400:.2f}", "-i", B.T / f"{nom}.wav", "-map", "0:v", "-map", "1:a", "-c:v", "libx264", "-preset", "veryfast", "-crf", "24", "-vf", "scale=1280:-2", "-pix_fmt", "yuv420p", "-c:a", "aac", "-shortest", "-movflags", "+faststart", B.T / f"{nom}.mp4"]); print(B.T / f"{nom}.mp4")
def visite():
    """Combien d'images là-bas depuis la dernière question."""
    n = 0
    for _ in range(2): ordre("etat"); time.sleep(.7); n = int(re.search(r"visites=(\d+)", B.la(f"grep ^O {J}/mesure.txt | tail -1"))[1])
    return n
def sortir():   # le corps change de monde : la visite finit
    if visite(): B.rcon("execute in minecraft:the_end run tp Essai 500.5 80 500.5 0 0"); time.sleep(2); tp(700.5, Y, 214); time.sleep(2)
def marcher(s, vrai=False):   # dans une scène, seul le vrai clavier compte
    if vrai: x(f"xdotool keydown w; sleep {s}; xdotool keyup w")
    else: ordre("tenir avant"); time.sleep(s); ordre("lacher avant")
def chez_bob(): return "Essai" in B.rcon("list", port=BOB)[0]
def passer(quoi, nom=None):
    X, disque = {"dim": (700.5, "execute in minecraft:the_nether run item replace block 497 80 494 container.0 with "), "serveur": (1100.5, "item replace block 13 -60 2 container.0 with "), "scene": (610.5, None)}[quoi]; port = BOB if quoi == "serveur" else None
    sortir(); tp(X, Y, 214); ordre("regard 180 0"); time.sleep(6 if quoi == "scene" else 9); disque and (B.rcon(disque + "air", port=port), time.sleep(.5), B.rcon(disque + "music_disc_cat", port=port)); time.sleep(3); son = film(nom) if nom else 0; time.sleep(1.5 if nom else 0)
    t0 = int(B.la("date +%s%3N")); marcher(5.2, quoi == "scene"); time.sleep(2.5); t1 = int(B.la("date +%s%3N")); e = ecoute(t0); ordre("etat"); time.sleep(.6); etat = B.la(f"grep ^O {J}/mesure.txt | tail -1")
    ou = chez_bob() if quoi == "serveur" else "nether" in e[-1][1] if quoi == "dim" else visite() > 20; ok(f"{quoi} : il est passé", ou, etat.strip())
    if disque: r = sauts(e, "music_disc"); print("  ", r); ok("on l'entend avant de passer, étouffé", r["de"] and r["de"][0] == "dehors" and r["de"][2] < .5, r["de"]); ok("un seul, sans coupure ni saut", r["deux"] == 1 and not r["trous_ms"] and r["saut"] < .12 * r["max"], r); ok("là-bas : le son normal", (z := [d for *_, d in e if any("music_disc" in k for k in d)]) and next(v for k, v in z[-1].items() if "music_disc" in k)[0] == "ici")
    # dos à la porte, on s'éloigne ; puis demi-tour et retour
    ordre("regard 0 0"); time.sleep(.5); t2 = int(B.la("date +%s%3N")); marcher(5.2, quoi == "scene"); time.sleep(2.5); e = ecoute(t2); ordre("etat"); time.sleep(.6)
    ok(f"{quoi} : il est rentré", (not chez_bob()) if quoi == "serveur" else visite() < 5 if quoi == "scene" else e and "overworld" in e[-1][1])
    if disque: r = sauts(e, "music_disc"); print("  ", r); ok("au retour, il baisse derrière lui sans coupure ni saut", r["deux"] == 1 and not r["trous_ms"] and r["saut"] < .12 * r["max"], r); B.rcon(disque + "air", port=port)
    if nom: finir(nom, son)
    print(f"{len(RATE)} raté(s)")
def fermee():
    d = "execute in minecraft:the_nether run item replace block 497 80 494 container.0 with "; sortir(); tp(700.5, Y, 204.5); ordre("regard 180 0"); time.sleep(4); B.rcon(d + "air", d + "music_disc_cat"); time.sleep(3); la = lambda: any("music_disc" in k and v[1] > .003 for *_, x in ecoute(int(B.la("date +%s%3N")) - 1000) for k, v in x.items())
    ok("ouverte, on entend là-bas", la()); B.rcon(f"kill @e[type=nexus:porte,x=700.5,y={Y},z=200.5,distance=..2]"); time.sleep(3); ok("fermée : silence", not la()); porte(700.5, 200.5, VERS[0]); time.sleep(4); ok("rouverte : on l'entend de nouveau", la()); B.rcon(d + "air")
def ips(d, secondes=6):
    time.sleep(d); a = int(B.la("date +%s%3N")); time.sleep(secondes); b = int(B.la("date +%s%3N")); im = [float(z) for l in B.la(f"grep ^S {J}/mesure.txt | tail -40").splitlines() if len(q := l.split()) > 8 and a + 900 < int(q[1]) <= b for z in q[8].split(",")]; return B.stats(im)
def mesurer(nom):
    sortir()
    r = {}; L = [("aucune", 700.5, 0), ("une", 700.5, 180), ("deux", 800.5, 180), ("quatre", 900.5, 180), ("deux étages", 1000.5, 180)]
    for n, X, w in L: tp(X, Y, 206.5, w); ordre(f"regard {w} 0"); r[n] = ips(11); s = r[n]; print(f"{n:12} {s['ips']:6} i/s, 1 % bas {1000 / s['p99']:.0f}, pire {s['pire']} ms", flush=True); photo(f"{nom}-{n.replace(' ', '-').replace('é', 'e')}")
    (B.T / f"portes-{nom}.json").write_text(json.dumps(r, indent=1))
if __name__ == "__main__":
    q, a = (sys.argv[1:2] or ["aide"])[0], sys.argv[2:]
    if q in ("lancer", "jouer", "fermee", "passer", "mesurer", "photo", "decor"): globals()[q](*a); sys.exit(bool(RATE))
    elif q == "journal": print(B.la(f"docker logs --tail 60 {B.C} 2>&1"))
    elif q == "arreter": B.la(f"rm -f {B.L}/alsoft.conf"); subprocess.run([sys.executable, A / "banc.py", "arreter"])
    else: print(__doc__)
