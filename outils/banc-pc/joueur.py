#!/usr/bin/env python3
"""Un joueur de survie pour les essais : il marche, casse, pose, coupe du bois, fabrique et se bat dans le vrai jeu, par la main de Mesure.java. Il voit le monde par les fichiers de la partie, puis par la console du serveur.
Il tourne sur la machine du jeu (ICI=1), à un millième de seconde du serveur : d'ici, chaque question prenait 0,3 s. Tout ce qu'il ne sait pas faire seul est noté dans AIDES."""
import random, heapq, importlib.util, math, re, struct, sys, threading, time, types, uuid, zlib
from pathlib import Path
_s = importlib.util.spec_from_file_location("heure", Path(__file__).with_name("essai-heure.py")); H = importlib.util.module_from_spec(_s); _s.loader.exec_module(H); B, o = H.B, H.ordre
AIDES, FAITS = [], {"marché": 0.0, "cassé": 0, "posé": 0, "frappé": 0, "morts": 0}
def _uuid(n): return uuid.UUID(bytes=__import__("hashlib").md5(b"OfflinePlayer:" + n.encode()).digest(), version=3)
MOI = struct.unpack(">4i", _uuid(B.QUI).bytes)   # comme le serveur l'écrit
def r(*c): return B.rcon(*c)
def r1(c): return r(c)[0]
def oui(*c): return ["passed" in m for m in r(*c)]
def tick(): return int(re.findall(r"\d+", r1("time query gametime"))[-1])
def ou():
    for _ in range(20):   # une réponse vide, de temps en temps : redemander
        p = [float(v) for v in re.findall(r"(-?[\d.]+)d", r1("data get entity Essai Pos"))][:3]
        if len(p) == 3: return p
        time.sleep(.1)
    raise SystemExit("le joueur n'est plus là")

# --- lire la partie : le sol, les arbres, l'eau, la lave ----------------------------------------------------------------------------------------
def nbt(b):
    p = 0
    def u(f): nonlocal p; v = struct.unpack_from(f, b, p)[0]; p += struct.calcsize(f); return v
    def st(): nonlocal p; n = u(">H"); v = b[p:p + n].decode("utf8", "replace"); p += n; return v
    def val(t):
        nonlocal p
        if t in (1, 2, 3, 4, 5, 6): return u(">" + " bhiqfd"[t])
        if t == 7: n = u(">i"); p += n; return b[p - n:p]
        if t == 8: return st()
        if t == 9: k, n = u(">b"), u(">i"); return [val(k) for _ in range(n)]
        if t == 10:
            d = {}
            while k := u(">b"): n = st(); d[n] = val(k)
            return d
        n = u(">i"); f = ">%d%s" % (n, "i" if t == 11 else "q"); v = struct.unpack_from(f, b, p); p += struct.calcsize(f); return v
    u(">b"); st(); return val(10)
_c = sys.modules.setdefault("carte_commune", types.SimpleNamespace(W={}, M={}, verrou=threading.Lock())); W, M = _c.W, _c.M   # la partie telle que gardée ; ce qui a changé depuis. À deux dans un programme : la même carte
def lire(x0, x1, z0, z1):
    r("save-all flush"); d = Path(B.L) / "serveur/world/region"
    for f in d.glob("*.mca"):
        a, c = map(int, f.name.split(".")[1:3]); b = None
        if a * 512 > x1 or a * 512 + 511 < x0 or c * 512 > z1 or c * 512 + 511 < z0: continue
        b = f.read_bytes()
        for i in range(1024):
            X, Z, p = a * 32 + i % 32, c * 32 + i // 32, int.from_bytes(b[i * 4:i * 4 + 3], "big") * 4096
            if not p or X * 16 > x1 or X * 16 + 15 < x0 or Z * 16 > z1 or Z * 16 + 15 < z0: continue
            k = nbt(zlib.decompress(b[p + 5:p + 4 + int.from_bytes(b[p:p + 4], "big")]))
            if not k.get("Status", "").endswith("full"): continue
            for s in k["sections"]:
                q = s.get("block_states")
                if not q or not 3 <= s["Y"] <= 7: continue
                pal = [n["Name"].replace("minecraft:", "") for n in q["palette"]]
                if len(pal) == 1: W[X, s["Y"], Z] = pal * 4096; continue
                n = max(4, (len(pal) - 1).bit_length()); W[X, s["Y"], Z] = [pal[(v >> (j * n)) & ((1 << n) - 1)] for v in q["data"] for j in range(64 // n)]
def nom(x, y, z):
    if (x, y, z) in M: return M[x, y, z]
    s = W.get((x >> 4, y >> 4, z >> 4)); return s[(y & 15) * 256 + (z & 15) * 16 + (x & 15)] if s else "air"
HERBES = {"snow", "short_grass", "tall_grass", "fern", "large_fern", "dead_bush", "dandelion", "poppy", "azure_bluet", "oxeye_daisy", "cornflower", "sweet_berry_bush", "brown_mushroom", "red_mushroom", "fire", "torch", "sugar_cane"}
def vide(c): n = nom(*c); return n in ("air", "cave_air")
def herbe(c): n = nom(*c); return n in HERBES or n.endswith(("_tulip", "_sapling", "_carpet"))
def fluide(c): return nom(*c) in ("water", "lava")
def passe(c): return vide(c) or herbe(c)
def plein(c): return not passe(c) and not fluide(c)
def relire(*cases):
    """Ce qu'il y a vraiment là, maintenant (il neige pendant la partie : la neige se vise au ras du sol, pas comme une herbe)."""
    with _c.verrou:   # à deux sur la même carte : une réponse en retard effacerait ce que l'autre vient de voir
        cases = [tuple(c) for c in cases]; q = r(*[f"execute if block {x} {y} {z} {k}" for x, y, z in cases for k in ("#minecraft:air", "#minecraft:replaceable", "minecraft:water", "minecraft:lava", "minecraft:snow")])
        for i, c in enumerate(cases): a, b, e, l, s = ["passed" in m for m in q[i * 5:i * 5 + 5]]; n = nom(*c); M[c] = "air" if a else "snow" if s else "water" if e else "lava" if l else (n if n in HERBES and n != "snow" else "short_grass") if b else (n if plein(c) else "stone")
def zone(x0, x1, y0, y1, z0, z1): relire(*[(x, y, z) for x in range(x0, x1 + 1) for y in range(y0, y1 + 1) for z in range(z0, z1 + 1)])

# --- marcher ----------------------------------------------------------------------------------------------------------------------------------------
def debout(c): x, y, z = c; return plein((x, y - 1, z)) and passe(c) and passe((x, y + 1, z)) and "fire" not in (nom(*c), nom(x, y + 1, z)) and not any(nom(x + a, y - 1 + k, z + b) == "lava" for a in (-1, 0, 1) for b in (-1, 0, 1) for k in (0, 1))
def pied(): p = ou(); return (math.floor(p[0]), math.floor(p[1] + .3), math.floor(p[2]))
def marches(c):
    """Où l'on peut aller d'un pas, et ce que ça coûte."""
    x, y, z = c
    for a in (-1, 0, 1):
        for b in (-1, 0, 1):
            if not a and not b: continue
            if a and b and not all(passe((x + i, y + k, z + j)) for i, j in ((a, 0), (0, b)) for k in (0, 1)): continue
            for dy in (0, 1, -1, -2, -3):
                n = (x + a, y + dy, z + b)
                if not debout(n): continue
                if dy > 0 and (a and b or not passe((x, y + 2, z))): continue
                if dy < 0 and not all(passe((x + a, y + k, z + b)) for k in range(dy, 2)): continue
                yield n, math.hypot(a, b) + (1 if dy > 0 else .4 * -dy)
def joignables(c, loin=9):
    """Tout ce qu'il peut atteindre à pied, près de cette case."""
    d = pied(); vu = {d}; f = [d]; R = max(loin, math.dist(d, c) + 3)
    while f:
        n = f.pop()
        for m, _ in marches(n):
            if m not in vu and abs(m[0] - c[0]) <= R and abs(m[2] - c[2]) <= R: vu.add(m); f.append(m)
    return vu
def chemin(d, but, pres=0):
    """Pas à pas, en montant d'un bloc et en descendant de trois. pres : s'arrêter à cette distance."""
    f, g, vu = [(0, d)], {d: 0}, {d: None}; h = lambda c: math.hypot(c[0] - but[0], c[2] - but[2]) + abs(c[1] - but[1]) * .3
    while f and len(g) < 60000:
        _, c = heapq.heappop(f)
        if c == but or pres and h(c) <= pres:
            l = [c]
            while vu[l[-1]]: l.append(vu[l[-1]])
            return l[::-1]
        for n, d_ in marches(c):
            k = g[c] + d_
            if k < g.get(n, 1e9): g[n] = k; vu[n] = c; heapq.heappush(f, (k + h(n), n))
    return None
def droit(p, q):
    """Rien entre les deux, au même niveau, pour quelqu'un de 0,6 de large."""
    n = max(1, int(math.hypot(q[0] - p[0], q[2] - p[2]) / .2)); y = math.floor(p[1] + .3)
    if abs(q[1] - p[1]) > .6: return False
    return all(passe((c[0], y, c[1])) and passe((c[0], y + 1, c[1])) and plein((c[0], y - 1, c[1])) for i in range(n + 1) for c in {(math.floor(p[0] + (q[0] - p[0]) * i / n + a), math.floor(p[2] + (q[2] - p[2]) * i / n + b)) for a in (-.31, .31) for b in (-.31, .31)})
def pas(x, z, tol=.12):
    p = ou(); d = math.hypot(x - p[0], z - p[2]); t = time.time()
    if d <= tol: return True
    o(f"va {x:.2f} {z:.2f} {tol}"); mieux = (d, time.time())
    while True:
        time.sleep(.06); p2 = ou(); e = math.hypot(x - p2[0], z - p2[2])
        if e <= tol + .04: break
        if e < mieux[0] - .05: mieux = (e, time.time())
        if time.time() - mieux[1] > 1.6: o("va"); break
    FAITS["marché"] += d; p2 = ou()
    for _ in range(20):   # il glisse encore un peu : viser avant l'arrêt, c'est viser à côté
        time.sleep(.055); p = ou()
        if math.dist(p, p2) < .002: break
        p2 = p
    return math.hypot(x - p[0], z - p[2]) <= tol + .1
def aller(x, y, z, tol=.1, tant_pis=False):
    """Il y va à pied. Vraiment coincé : d'un coup, et c'est noté (tant_pis : il renonce)."""
    but = (math.floor(x), math.floor(y + .01), math.floor(z))
    zone(but[0], but[0], but[1] - 3, but[1] + 3, but[2], but[2]); y0 = next((but[1] + d for d in (0, -1, 1, -2, 2) if debout((but[0], but[1] + d, but[2]))), None)
    if y0 not in (None, but[1]): but = (but[0], y0, but[2]); y = y0   # le sol n'est pas à la hauteur prévue
    for essai in range(3 if tant_pis else 6):
        if essai > 1: # le jeu rame peut-être, ou quelque chose l'arrête : il attend, regarde autour, fait un pas de côté et réessaie
            sortir(); time.sleep(essai); a = pied(); zone(a[0] - 3, a[0] + 3, a[1] - 1, a[1] + 3, a[2] - 3, a[2] + 3); v = [m for m, _ in marches(a)]
            if v: m = random.choice(v); k = pas(m[0] + .5, m[2] + .5, .25); print("   gêné vers", but, "depuis", a, ": un pas vers", m, k, "debout là-bas :", debout(but), "chemin", (chemin(pied(), but) or [])[:4], flush=True)
        p = ou()
        if droit(p, (x, y, z)):
            if pas(x, z, tol): return
        a = pied(); l = chemin(a, but)
        if not l: a and zone(a[0] - 2, a[0] + 2, a[1] - 1, a[1] + 2, a[2] - 2, a[2] + 2); zone(but[0] - 1, but[0] + 1, but[1] - 1, but[1] + 1, but[2] - 1, but[2] + 1); continue
        i = 0; sortir()
        while i < len(l) - 1:   # au plus loin en ligne droite
            j = i + 1
            while j + 1 < len(l) and l[j + 1][1] == l[i][1] and droit((l[i][0] + .5, l[i][1], l[i][2] + .5), (l[j + 1][0] + .5, l[j + 1][1], l[j + 1][2] + .5)): j += 1
            if not pas(l[j][0] + .5, l[j][2] + .5, .25): break
            i = j
        else:
            if pas(x, z, tol): return
        c = pied(); zone(c[0] - 2, c[0] + 2, c[1] - 1, c[1] + 2, c[2] - 2, c[2] + 2)
    if tant_pis: return
    AIDES.append(f"déplacé d'un coup vers {but}"); print("   coincé :", AIDES[-1], "depuis", ou(), flush=True); r(f"tp Essai {x} {y} {z}"); time.sleep(.3)

# --- regarder, casser, poser ----------------------------------------------------------------------------------------------------------------------------
def oeil(p=None): p = p or ou(); return (p[0], p[1] + 1.62, p[2])
def rayon(a, b, loin=4.4):
    """Le premier bloc touché en regardant de a vers b, et le vide juste avant."""
    d = [b[i] - a[i] for i in range(3)]; n = math.dist(a, b); av = None
    for i in range(int(loin / .02)):
        q = [a[k] + d[k] / n * i * .02 for k in range(3)]; c = tuple(math.floor(k) for k in q)
        if c != av or not (vide(c) or fluide(c)):
            if herbe(c): u, v, w = (q[k] - c[k] for k in range(3)); touche = v < .125 if nom(*c) in ("snow", "fire") else v < .85 and .1 < u < .9 and .1 < w < .9
            else: touche = not vide(c) and not fluide(c)
            if touche: return c, av
            av = c
    return None, av
def points(c, f=(0, 0, 0)):
    """Des points de ce bloc à viser ; f : sur cette face seulement."""
    for u in (.5, .3, .7, .15, .85):
        for v in (.5, .3, .7, .15, .85):
            for k in range(3):
                for s in (0, 1):
                    if any(f) and f[k] != s * 2 - 1: continue
                    q = [u, v]; w = [0, 0, 0]
                    for i in range(3): w[i] = (s - .001 if s else .001) if i == k else q.pop()
                    yield tuple(c[i] + w[i] for i in range(3))
DUR = {"dirt": .9, "grass_block": 1.1, "sand": .9, "gravel": 1.1, "snow_block": 1.3, "clay": 1.1}
def temps(n): return .1 if n in HERBES else 3.3 if n.endswith("_log") else .5 if n.endswith("leaves") else DUR.get(n, 1.2)
def casser(c, secondes=None):
    """De là où il est. Ce qui est devant part d'abord."""
    for _ in range(8):
        e = oeil(); v = next((q for q in points(c) if math.dist(e, q) < 4.4 and rayon(e, q)[0] == c), None)
        if not v:
            v = tuple(k + .5 for k in c); d = rayon(e, v)[0]
            if not d or d == c or not (herbe(d) or nom(*d).endswith("leaves")): return False
            casser(d); continue
        s = secondes or temps(nom(*c)); H.vers(*v); o(f"attaque {s}"); fin = time.time() + s + .08
        while time.time() < fin:   # il lâche dès que ça cède : sinon il emporte ce qui est derrière
            time.sleep(.05)
            if "passed" in r1("execute if block %d %d %d #minecraft:replaceable" % c) and not herbe(c): o("attaque 0"); break
        relire(c)
        if passe(c) and not herbe(c): FAITS["cassé"] += 1; return True
        if herbe(c) or fluide(c): return True
    return False
FACES = ((0, -1, 0), (1, 0, 0), (-1, 0, 0), (0, 0, 1), (0, 0, -1), (0, 1, 0))
def places(c, r0=3):
    p = ou(); l = [(x + .5, y, z + .5) for x in range(c[0] - r0, c[0] + r0 + 1) for z in range(c[2] - r0, c[2] + r0 + 1) for y in range(c[1] - 3, c[1] + 3) if debout((x, y, z)) and (x, y, z) != c and (x, y + 1, z) != c]
    return [tuple(p)] + sorted(l, key=lambda q: math.dist(q, p))
CLIQUABLES = ("plateau", "magasin", "crafting_table", "chest", "cubion", "cadre", "_door")
def viser_vide(c, e, faces=None):
    """D'ici, quel point viser pour que ce qu'on pose tombe dans cette case ?"""
    for f in faces or FACES:
        d = tuple(c[i] + f[i] for i in range(3))
        if not plein(d) or any(k in nom(*d) for k in CLIQUABLES): continue   # un clic dessus ferait autre chose que poser
        for q in points(d, tuple(-k for k in f)):
            if math.dist(e, q) < 4.4:
                t, av = rayon(e, q)
                if t == c and herbe(c): return q, None   # de l'herbe, de la neige : ça se remplace
                if t == d and av == c: return q, None
                if t and herbe(t): return None, t
    return None, None
def poser(c, quoi, garder=False, haut=False):
    """Poser ce qu'il a en main dans cette case, en se plaçant où il faut (garder : sans bouger ; haut : d'au-dessus, sur le fond : un seau ne se renverse pas à côté)."""
    c = tuple(c); vus = []; f = FACES[:1] if haut else None
    if not garder: zone(c[0] - 2, c[0] + 2, c[1] - 1, c[1] + 1, c[2] - 2, c[2] + 2); la = joignables(c)
    for _ in range(6):
        for p in [p for p in places(c) if not haut or p[1] > c[1] + .9][:1 if garder else 60]:
            if any(math.dist(p, v) < .25 for v in vus): continue   # d'ici, ça n'a pas marché : ailleurs
            if not garder and p != tuple(ou()) and tuple(math.floor(k + .01) for k in p) not in la: continue
            b = (math.floor(p[0]), math.floor(p[1] + .3), math.floor(p[2]))
            if b[1] - 1 < c[1] < b[1] + 2 and all(c[k] - .32 < p[k] < c[k] + 1.32 for k in (0, 2)): continue   # son corps est dans la place
            q, h = viser_vide(c, oeil(p), f)
            if q or h: break
        else: print("   pas d'où poser", c, quoi); return False
        if p != tuple(ou()): aller(*p, .2)
        if h: casser(h); continue
        q, h = viser_vide(c, oeil(), f)
        vus.append(p); vus.append(tuple(ou()))
        if not q: continue
        case(quoi); H.vers(*q); time.sleep(.12); o("utilise"); time.sleep(.25); relire(c)
        if plein(c) or fluide(c): FAITS["posé"] += 1; return True
        zone(c[0] - 1, c[0] + 1, c[1] - 1, c[1] + 1, c[2] - 1, c[2] + 1)
    return False
def ramasser(rayon_=6):
    """Marcher sur ce qui traîne."""
    for _ in range(8):
        m = r1(f"execute at Essai as @e[type=item,distance=1.2..{rayon_},sort=nearest,limit=1] run data get entity @s Pos"); p = [float(v) for v in re.findall(r"(-?[\d.]+)d", m)]
        if len(p) < 3: return
        c = (math.floor(p[0]), round(p[1]), math.floor(p[2]))
        if not debout(c): return
        aller(*(min(max(p[i], c[i] + .35), c[i] + .65) if i != 1 else c[1] for i in range(3)), .3, True); time.sleep(.25)   # au ras d'un trou, il ne passe pas : au milieu

# --- le sac -------------------------------------------------------------------------------------------------------------------------------------------------
def tout():
    """case → (nom, combien)."""
    t = r1("data get entity Essai Inventory"); t = t[t.index("["):]; l, n, d = {}, 0, 0
    for i, k in enumerate(t):
        if k == "{": n += 1; d = i if n == 1 else d
        elif k == "}":
            n -= 1
            if n == 0:
                e = t[d:i + 1]; k = 0; haut = "".join(x for x in e if (k := k + (x == "{") - (x == "}")) < 2)   # sans ce qui est rangé dedans
                a = re.search(r'"nexus:piece": "([^"]+)"', e); m = re.search(r'\bid: "([^"]+)"', haut)[1]
                l[int(re.search(r"Slot: (-?\d+)b", haut)[1])] = ("plan" if m.endswith("plan_ensemble") else m if m.endswith("ensemble") else a[1] if a else m.replace("minecraft:", ""), int(re.search(r"count: (\d+)", haut)[1]))
    return l
def sac(): return {k: v[0] for k, v in tout().items()}
def combien(quoi): return sum(n for k, n in tout().values() if k.endswith(quoi))
def ecran_case(i): x, y = (8 + 18 * i, 142) if i < 9 else (8 + 18 * ((i - 9) % 9), 84 + 18 * ((i - 9) // 9)); return x, y
def clic(x, y, b=0): o(f"clic {(392 + x + 8) * 2} {(187 + y + 8) * 2} {b}")
def ecran():
    """L'écran ouvert, d'après Mesure : « jeu » s'il n'y en a pas."""
    with open(f"{H.J}/mesure.txt", "rb") as f: f.seek(0, 2); f.seek(max(0, f.tell() - 400000)); l = re.findall(rb"^E \d+ (\w+)", f.read(), re.M)
    return l[-1].decode() if l else "?"
def sortir():
    for _ in range(4):
        if ecran() in ("jeu", "?"): return
        H.x("xdotool key Escape"); time.sleep(.2)
def case(quoi):
    """Le prendre en main ; au fond du sac, il passe d'abord dans la barre."""
    v = sac(); i = next((k for k in sorted(v) if v[k].endswith(quoi)), None); assert i is not None, f"pas de {quoi} : {v}"
    if i > 8:
        j = next((k for k in range(9) if k not in v), None); j = next((k for k in range(9) if v.get(k) == "plan"), 0) if j is None else j
        o("inventaire"); time.sleep(.3); clic(*ecran_case(i)); time.sleep(.1); clic(*ecran_case(j)); time.sleep(.1)
        if j in v: clic(*ecran_case(i)); time.sleep(.1)
        sortir(); i = j
    o(f"case {i}")
def main_vide():
    v = sac(); i = next((k for k in range(8, -1, -1) if k not in v), None)
    if i is None:   # la barre est pleine : une chose descend au fond
        i = next((k for k in range(9) if v[k] == "plan"), 8); j = next(k for k in range(9, 36) if k not in v); o("inventaire"); time.sleep(.3); clic(*ecran_case(i)); time.sleep(.1); clic(*ecran_case(j)); time.sleep(.1); sortir()
    o(f"case {i}")
def fabriquer(etabli, grille, combien_=1):
    """grille : 9 noms ou None. L'établi du jeu est posé là."""
    p = next(p for p in places(etabli, 2) if math.dist(oeil(p), [k + .5 for k in etabli]) < 4 and rayon(oeil(p), [k + .5 for k in etabli])[0] == etabli); aller(*p, .2); main_vide(); H.vers(*[k + .5 for k in etabli]); time.sleep(.15); o("utilise"); time.sleep(.5); v = tout()
    for n in dict.fromkeys(x for x in grille if x):
        i = next(k for k, x in v.items() if x[0].endswith(n) and x[1] >= grille.count(n) * combien_); clic(*ecran_case(i)); time.sleep(.12)
        for k, x in enumerate(grille):
            if x == n:
                for _ in range(combien_): clic(30 + 18 * (k % 3), 17 + 18 * (k // 3), 1); time.sleep(.04)
        clic(*ecran_case(i)); time.sleep(.3)
    j = next(k for k in range(35, 8, -1) if k not in v)
    for _ in range(combien_): clic(124, 35); time.sleep(.32)
    clic(*ecran_case(j)); time.sleep(.2); sortir()
def degager(cases):
    """Enlever ce qui gêne là : du feuillage, une motte de trop."""
    for c in sorted(map(tuple, cases), key=lambda c: c[1]):
        if not plein(c): continue
        la = joignables(c); l = [q for q in places(c, 3) if tuple(math.floor(k + .01) for k in q) in la and any(math.dist(oeil(q), t) < 4.2 and rayon(oeil(q), t)[0] == c for t in points(c))]
        for q in l[:6]:   # d'un autre côté, si d'ici ça ne va pas
            aller(*q, .15); main_vide()
            if casser(c): break
        else: print("   pas dégagé", c, nom(*c))
def terre(n, cases):
    """Creuser la terre du dessus, n mottes."""
    for c in cases:
        if combien("dirt") >= n: break
        if nom(*c) not in ("grass_block", "dirt") or not passe((c[0], c[1] + 1, c[2])): continue
        la = joignables(c); q = next((q for q in places(c, 2) if (tuple(q) == tuple(ou()) or tuple(math.floor(k + .01) for k in q) in la) and (math.floor(q[0]), math.floor(q[2])) != (c[0], c[2]) and any(math.dist(oeil(q), v) < 4 and rayon(oeil(q), v)[0] in (c, (c[0], c[1] + 1, c[2])) for v in points(c))), None)
        if q: aller(*q, .25); main_vide() if combien("dirt") == 0 else None; casser(c)
    time.sleep(.4); ramasser(6)
def puiser(quoi, x0, x1, y0, y1, z0, z1):
    """Un seau d'eau ou de lave, à la source la plus proche ; sous la glace s'il le faut."""
    p = ou(); l = sorted((c for c in ((x, y, z) for x in range(x0, x1) for y in range(y0, y1) for z in range(z0, z1)) if nom(*c) in ((quoi, "ice") if quoi == "water" else (quoi,)) and passe((c[0], c[1] + 1, c[2]))), key=lambda c: math.dist(c, p)); zone_ = {}
    for c in l[:40]:
        v = (c[0] + .5, c[1] + .8, c[2] + .5)
        for q in places(c, 3):
            if math.dist(oeil(q), v) > 4.2 or rayon(oeil(q), v)[0] not in (None, c) or (math.floor(q[0]), math.floor(q[2])) == (c[0], c[2]): continue
            if not chemin(pied(), (math.floor(q[0]), math.floor(q[1] + .01), math.floor(q[2]))): continue
            aller(*q, .2); relire(c)
            if nom(*c) == "ice" or plein(c): main_vide(); casser(c, 1.2)
            if nom(*c) != quoi: break
            case("minecraft:bucket" if 0 else "bucket"); H.vers(*v); time.sleep(.2); o("utilise"); time.sleep(.4); relire(c)
            if combien(quoi + "_bucket"): return True
            break
    return False
def bois(n):
    """Aller couper des troncs, les plus proches d'abord."""
    vu = set()
    while combien("_log") < n:
        p = ou(); t = [(x, y, z) for x in range(int(p[0]) - 28, int(p[0]) + 28) for z in range(int(p[2]) - 28, int(p[2]) + 28) for y in range(int(p[1]) - 3, int(p[1]) + 4) if (x, z) not in vu and nom(x, y, z).endswith("_log") and not nom(x, y - 1, z).endswith("_log")]
        if not t: print("   plus d'arbre"); return
        c = min(t, key=lambda q: math.dist(q, p)); vu.add((c[0], c[2])); l = chemin(pied(), c, 1.5)
        if not l: continue
        aller(l[-1][0] + .5, l[-1][1], l[-1][2] + .5, .3); main_vide()
        for y in range(c[1], c[1] + 9):
            if not nom(c[0], y, c[2]).endswith("_log") or combien("_log") >= n: break
            if y == c[1] + 2: aller(c[0] + .5, c[1], c[2] + .5, .2)   # dans la place du tronc, il lève la tête
            if not casser((c[0], y, c[2])): break
        time.sleep(.5); ramasser(5)

# --- se défendre --------------------------------------------------------------------------------------------------------------------------------------------
MECHANTS = ("#minecraft:undead", "#minecraft:arthropod", "creeper")
def veille(loin=7):
    """Ce qui approche : il se retourne et frappe."""
    if vivant() <= 0: renaitre()
    for _ in range(40):
        m = [re.findall(r"(-?[\d.]+)d", t) for t in r(*[f"execute at Essai as @e[type={k},distance=..{loin},sort=nearest,limit=1] run data get entity @s Pos" for k in MECHANTS])]; l = [tuple(map(float, x)) for x in m if len(x) >= 3]
        if not l: return
        p = ou(); q = min(l, key=lambda q: math.dist(p, q)); d = math.dist(p, q)
        if d > 5 and _ > 12: return
        if _ == 0: v = sac(); i = next((k for k in range(9) if v.get(k, "").endswith("_sword")), None); i is not None and o(f"case {i}")
        H.vers(q[0], q[1] + .9, q[2])
        if d < 3.3: o("frappe"); FAITS["frappé"] += 1; time.sleep(.5)
        else: time.sleep(.25)
def renaitre():
    """Mort : il réapparaît, revient à pied et reprend ses affaires."""
    p = ou(); FAITS["morts"] += 1; print(f"   mort en {[round(v) for v in p]} :", H.B.la(f"grep -a ' {B.QUI} ' {B.L}/serveur/logs/latest.log | grep -av 'RCON\\|issued' | tail -1").strip()[-90:], flush=True); time.sleep(1.5); o("clic 960 434")
    for _ in range(40):
        time.sleep(.25)
        if vivant() > 0: break
    time.sleep(1); q = ou(); lire(int(min(p[0], q[0])) - 30, int(max(p[0], q[0])) + 30, int(min(p[2], q[2])) - 30, int(max(p[2], q[2])) + 30); c = (math.floor(p[0]), math.floor(p[1] + .3), math.floor(p[2])); l = chemin(pied(), c, 3)
    if l: aller(l[-1][0] + .5, l[-1][1], l[-1][2] + .5, .4); ramasser(8)
def vivant():
    v = r1("data get entity Essai Health"); return float(re.findall(r"([\d.]+)f", v)[0]) if "f" in v.split(":")[-1] else 0
