#!/usr/bin/env python3
"""essai-jardin.py [mot…] : un jeu au modpack ordinaire, chez un univers dont il n'a aucun bloc (exemples/jardin). Casser, poser, semer, cueillir, manger, flotter, monter, passer d'un monde à l'autre, à la souris et au clavier.
Le serveur (rcon 26402) et le vrai jeu (écran :93) tournent déjà : outils/essai-etranger.py --garder. Environ 1 min. Un mot : seulement les essais dont le nom le contient."""
import math, os, re, socket, struct, subprocess, sys, time
RC = int(os.environ.get("RCON", "26402")); FAUTES = []
class Rcon:
    def __init__(s): s.s = socket.create_connection(("127.0.0.1", RC), 30); s.dire("essai", 3)
    def lire(s, n):
        b = b""
        while len(b) < n: b += s.s.recv(n - len(b)) or sys.exit("coupé")
        return b
    def dire(s, m, t=2): d = struct.pack("<ii", 7, t) + m.encode() + b"\0\0"; s.s.sendall(struct.pack("<i", len(d)) + d); return s.lire(struct.unpack("<i", s.lire(4))[0])[8:-2].decode("utf8", "replace").strip()
r = Rcon(); c = r.dire; J = "jardin:jour"; E = {**os.environ, "DISPLAY": os.environ.get("ECRAN", ":93")}
def x(*a): subprocess.run(["xdotool", *map(str, a)], env=E, check=False)
def ok(n, v, d=""): print(("✓ " if v else "✗ ") + n + ("" if v else f"   → {str(d)[:300]}"), flush=True); v or FAUTES.append(n)
def attendre(f, s=5):
    t = time.time()
    while time.time() - t < s:
        if f(): return True
        time.sleep(.1)
    return False
def d(m): return c(f"execute in {J} run {m}")
def bloc(p, b, m=J): return "passed" in c(f"execute in {m} if block {p} {b}")
def sac(i): a = c(f"clear Essai {i} 0"); return int(re.search(r"(\d+)", a)[1]) if re.search(r"\d", a) and "No items" not in a else 0
def lieu(): v = re.findall(r"(-?[\d.]+)d", c("data get entity Essai Pos")); return [float(n) for n in v]
def ou(): return re.search(r'"(.+)"', c("data get entity Essai Dimension"))[1]
def viser(px, py, pz, tx, ty, tz, t=.6): dx, dy, dz = tx - px, ty - py - 1.62, tz - pz; d(f"tp Essai {px} {py} {pz} {math.degrees(math.atan2(-dx, dz)):.2f} {-math.degrees(math.atan2(dy, math.hypot(dx, dz))):.2f}"); time.sleep(t)
def main(i, n=1): c("clear Essai"); c(f"item replace entity Essai weapon.mainhand with {i} {n}"); time.sleep(.3)
def clic(b=3): x("click", b); time.sleep(.4)
def saut(): x("keydown", "space"); time.sleep(.2); x("keyup", "space")
def photo(n): subprocess.run(["ffmpeg", "-loglevel", "error", "-y", "-f", "x11grab", "-video_size", "1280x720", "-i", E["DISPLAY"], "-frames:v", "1", f"/tmp/nexus-vue/jardin-{n}.png"])
def essai_casser():
    d("setblock 3 64 2 jardin:marbre"); c("gamemode survival Essai"); main("minecraft:iron_pickaxe"); viser(3.5, 64, 4.4, 3.5, 64.5, 2.5); t = time.time(); x("mousedown", 1); v = attendre(lambda: bloc("3 64 2", "air"), 4); t = time.time() - t; x("mouseup", 1); ok(f"une pioche casse le marbre, en {t:.1f} s (0,4 attendu)", v and t < 1.2); viser(3.5, 64, 2.5, 3.5, 64, 0); ok("il tombe et se ramasse", attendre(lambda: sac("jardin:marbre") == 1), c("data get entity Essai Inventory"))
    d("setblock 3 64 2 jardin:marbre"); c("clear Essai"); viser(3.5, 64, 4.4, 3.5, 64.5, 2.5); x("mousedown", 1); time.sleep(1.5); a = bloc("3 64 2", "jardin:marbre"); x("mouseup", 1); ok("à la main il résiste", a); d("setblock 3 64 2 air")
def essai_poser():
    c("gamemode survival Essai"); d("setblock 3 64 2 air"); main("jardin:banc", 2); viser(3.5, 64, 4.4, 3.5, 63.95, 2.5); clic(); ok("un banc se pose, tourné vers soi", attendre(lambda: bloc("3 64 2", "jardin:banc[facing=south]")), c("data get entity Essai Inventory")); ok("un seul est parti", sac("jardin:banc") == 1); d("setblock 3 64 2 air")
    main("jardin:colonne", 1); d("setblock 3 65 1 stone"); viser(3.5, 64, 4.4, 3.5, 65.5, 1.99); clic(); ok("une colonne contre un mur se couche", attendre(lambda: bloc("3 65 2", "jardin:colonne[axis=z]"))); d("setblock 3 65 2 air"); d("setblock 3 65 1 air")
def essai_plante():
    c("gamemode survival Essai"); d("setblock 11 64 -1 air"); main("jardin:graine", 3); viser(11.5, 64, 1.2, 11.5, 63.95, -.5); clic(); ok("une graine se sème dans la pelouse", attendre(lambda: bloc("11 64 -1", "jardin:trefle[age=0]"))); main("minecraft:bone_meal", 8); [bloc("11 64 -1", "jardin:trefle[age=3]") or clic() for _ in range(5)]; ok("la poudre d'os la fait mûrir", bloc("11 64 -1", "jardin:trefle[age=3]"), sac("minecraft:bone_meal")); photo("trefle")
    c("clear Essai"); c("kill @e[type=item]"); clic(); ok("un clic cueille, le pied reste", attendre(lambda: bloc("11 64 -1", "jardin:trefle[age=1]"))); viser(11.5, 64, -.5, 11.5, 64, 2); ok("deux feuilles", attendre(lambda: sac("jardin:trefle_feuille") == 2), sac("jardin:trefle_feuille"))
    d("setblock 5 64 2 air"); main("jardin:graine", 1); viser(5.5, 64, 4.4, 5.5, 63.95, 2.5); clic(); ok("pas dans le marbre", bloc("5 64 2", "air") and sac("jardin:graine") == 1)
def essai_manger():
    c("gamemode survival Essai"); c("effect clear Essai"); main("jardin:trefle_feuille", 2); viser(7.5, 64, 4.5, 7.5, 70, -8); x("mousedown", 3); v = attendre(lambda: "jump_boost" in c("data get entity Essai active_effects"), 4); x("mouseup", 3); ok("une feuille se mange et fait sauter plus haut", v); time.sleep(.3); c("effect clear Essai")
def haut(s):
    m, t = lieu()[1], time.time()
    while time.time() - t < s: m = max(m, lieu()[1])
    return m
def essai_ressort():
    c("gamemode survival Essai"); d("fill 7 64 -3 9 80 -1 air"); d("setblock 8 63 -2 jardin:ressort"); viser(5.5, 64, 3.5, 5.5, 64, -3); time.sleep(1); saut(); a = haut(1.2) - 64; viser(8.5, 64, -1.5, 8.5, 64, -5); saut(); b = haut(3.5) - 64; ok(f"on saute {a:.1f} blocs, et {b:.1f} au-dessus du ressort", 1 <= a < 1.6 and b > 4); d("setblock 8 63 -2 jardin:marbre")
def essai_planeur():
    c("gamemode survival Essai"); c("clear Essai"); c("kill @e[type=jardin:planeur]"); d("fill 0 64 -10 15 80 8 air replace #minecraft:air"); viser(7.5, 64, 3.5, 7.5, 64.6, 1.5); d("summon jardin:planeur 7.5 64 1.5 {NoAI:1b,Rotation:[180f,0f]}"); time.sleep(.8); clic(); m = lambda: "planeur" in c("data get entity Essai RootVehicle.Entity.id"); ok("un clic, et on est dessus", attendre(m), c("data get entity Essai RootVehicle"))
    y = lieu()[1]; x("keydown", "space"); time.sleep(1.5); photo("vol"); x("keyup", "space"); h = lieu()[1]; ok(f"sauter le fait monter ({h - y:.1f} blocs)", h - y > 3); z = lieu(); x("keydown", "w"); time.sleep(1.5); x("keyup", "w"); w = lieu(); ok(f"avancer va où l'on regarde ({math.dist(z, w):.1f} blocs)", math.dist(z, w) > 5 and w[2] < z[2], (z, w))
    x("keydown", "Shift_L"); time.sleep(.6); a = m(); b = lieu()[1]; ok("s'accroupir en l'air fait descendre, sans tomber", a and b < w[1], (w, b)); attendre(lambda: not m(), 5); x("keyup", "Shift_L"); time.sleep(.3); ok("au sol on descend", not m()); c("kill @e[type=jardin:planeur]")
def essai_rencontre():
    c("gamemode survival Essai"); d("fill 5 107 3 9 107 7 jardin:marbre"); d("tp Essai 7.5 108 5.5 0 -40"); time.sleep(1.5); photo("plan"); saut(); v = attendre(lambda: ou() == "jardin:nuit", 8); ok("d'un saut, on passe dans l'autre monde", v, (ou(), lieu())); time.sleep(1.2); p = lieu(); time.sleep(.6); q = lieu(); ok("et on y retombe la tête en haut", v and q[1] < 112 and (q[1] < p[1] or q[1] <= 64.1), (p, q)); photo("autre"); time.sleep(2); ok("sans se faire mal", "20.0f" in c("data get entity Essai Health"), c("data get entity Essai Health"))
    d("fill 5 107 3 9 107 7 air"); viser(7.5, 64, 5.5, 7.5, 64, -5, 1.5)
if __name__ == "__main__":
    c("gamerule doMobSpawning false"); c("gamerule sendCommandFeedback false"); t0 = time.time(); viser(7.5, 64, 5.5, 7.5, 64, -5, 1); d("fill 2 63 -8 12 63 6 jardin:marbre replace air")
    for n, f in list(globals().items()):
        if n.startswith("essai_") and (not sys.argv[1:] or any(m in n for m in sys.argv[1:])): f()
    print(f"{len(FAUTES)} échec(s), {time.time() - t0:.0f} s"); sys.exit(bool(FAUTES))
