"""Les formes du mod, lues dans son jar et dans son univers : une forme = {"mm": [l, h, p], "b": boîtes, "m": mailles}, en mm, milieu de sa case à l'origine.
Boîte : [x0, y0, z0, x1, y1, z1, "#couleur", marque] (1 s'allume, 2 prend la teinte du filament, 3 bouge). Maille : {"t": image ou null, "c": couleur, "p": points, "u": coins d'image}."""
import io, json, math
from PIL import Image
BLOC = 1024
DIRS = ["bas", "haut", "nord", "sud", "ouest", "est"]
def mul(a, b): return [[sum(a[i][k] * b[k][j] for k in range(3)) for j in range(3)] for i in range(3)]
def _rx(d): c, s = round(math.cos(d)), round(math.sin(d)); return [[1, 0, 0], [0, c, -s], [0, s, c]]
def _ry(d): c, s = round(math.cos(d)), round(math.sin(d)); return [[c, 0, s], [0, 1, 0], [-s, 0, c]]
def _rz(d): c, s = round(math.cos(d)), round(math.sin(d)); return [[c, -s, 0], [s, c, 0], [0, 0, 1]]
_D = math.pi / 2
_BASE = [_rx(-_D), _rx(_D), _ry(0), _ry(2 * _D), _ry(_D), _ry(-_D)]
ROT = [mul(_BASE[i // 4], _rz(i % 4 * _D)) for i in range(24)]   # Rot.java, même ordre
def tourner(r, v): return [sum(ROT[r][i][k] * v[k] for k in range(3)) for i in range(3)]
def cases(mm): return [max(1, (v + 15) // 16) for v in mm]

class Jar:
    def __init__(self, z):
        self.z = z; self.noms = set(z.namelist()); self.images = {}
    def json(self, n): return json.loads(self.z.read(n))
    def a(self, ref, genre, ext):
        ns, p = ref.split(":") if ":" in ref else ("minecraft", ref); return f"assets/{ns}/{genre}/{p}{ext}"
    def image(self, ref):
        n = self.a(ref, "textures", ".png")
        if n not in self.noms: return self.pierre(ref) if ref.startswith("minecraft:") or ":" not in ref else None
        if n not in self.images: self.images[n] = Image.open(io.BytesIO(self.z.read(n))).convert("RGBA")
        return n
    def pierre(self, ref):
        """Une image de Minecraft : jamais recopiée. À la place, un grain dessiné ici, à sa couleur."""
        import random
        n = "perso/" + ref.split("/")[-1] + ".png"
        if n not in self.images:
            c = next((v for k, v in {"deepslate": (74, 75, 84), "stone": (126, 128, 132)}.items() if k in ref), (140, 142, 148)); r = random.Random(ref); im = Image.new("RGBA", (16, 16))
            for y in range(16):
                for x in range(16): d = r.choice((-9, -4, 0, 0, 4, 8)); im.putpixel((x, y), tuple(v + d for v in c) + (255,))
            self.images[n] = im
        return n
    def modele(self, ref):
        """Un modèle de Minecraft, parents compris (ceux du mod seulement)."""
        n = self.a(ref, "models", ".json")
        if n not in self.noms: return {}
        m = self.json(n); p = self.modele(m["parent"]) if "parent" in m else {}
        return {**p, **m, "textures": {**p.get("textures", {}), **m.get("textures", {})}}
    def forme_modele(self, ref, on=False):
        m = self.modele(ref)
        if m.get("loader") == "neoforge:obj": return self.obj(m)
        if "elements" in m: return self.elements(m)
        if "layer0" in m.get("textures", {}): return self.pixels(m["textures"]["layer0"])
        t = m.get("textures", {})   # les cubes simples de Minecraft (orientable, cube_all…)
        if any(k in t for k in ("all", "front", "side")):
            f = lambda k: t.get(k) or t.get("side") or t.get("all")
            d = {"north": f("front"), "south": f("side"), "east": f("side"), "west": f("side"), "up": f("top"), "down": f("top")}
            return self.elements({"textures": d, "elements": [{"from": [0, 0, 0], "to": [16, 16, 16], "faces": {k: {"texture": "#" + k} for k in d}}]})
        return None
    def _tex(self, m, r):
        while r.startswith("#"): r = m["textures"][r[1:]]
        return self.image(r)
    def obj(self, m):
        n = m["model"].split(":")[1]; l = self.z.read(f"assets/nexus/{n}").decode().split("\n"); v, vt, g, cur = [], [], {}, None
        for x in l:
            s = x.split()
            if not s: continue
            if s[0] == "v": v.append([float(k) * 128 for k in s[1:4]])
            elif s[0] == "vt": vt.append([float(k) for k in s[1:3]])
            elif s[0] == "usemtl": cur = g.setdefault(s[1], ([], []))
            elif s[0] == "f":
                q = [[int(k) - 1 if k else 0 for k in c.split("/")] for c in s[1:]]
                for i in range(1, len(q) - 1):
                    for c in (q[0], q[i], q[i + 1]): cur[0].extend(v[c[0]]); cur[1].extend(vt[c[1]] if len(c) > 1 and vt else (0, 0))
        out = []
        for k, (p, u) in g.items():
            if len(k) == 7 and k[0] == "c": out.append({"t": None, "c": "#" + k[1:], "p": p})
            else: out.append({"t": self._tex(m, "#" + k), "c": "#ffffff", "p": p, "u": u})   # flip_v du jeu = v vers le haut
        return {"b": [], "m": out}
    def elements(self, m):
        """Un bloc : ses boîtes deviennent des faces avec leur image ; 16 = 1024 mm, milieu à l'origine."""
        g = {}
        N = {"north": ((1, 1, 0), (1, 0, 0), (0, 0, 0), (0, 1, 0)), "south": ((0, 1, 1), (0, 0, 1), (1, 0, 1), (1, 1, 1)), "west": ((0, 1, 0), (0, 0, 0), (0, 0, 1), (0, 1, 1)),
             "east": ((1, 1, 1), (1, 0, 1), (1, 0, 0), (1, 1, 0)), "up": ((0, 1, 0), (0, 1, 1), (1, 1, 1), (1, 1, 0)), "down": ((0, 0, 1), (0, 0, 0), (1, 0, 0), (1, 0, 1))}
        for e in m["elements"]:
            a, b = e["from"], e["to"]; r = e.get("rotation")
            for f, d in e["faces"].items():
                t = self._tex(m, d["texture"]); pts = [[(a, b)[c[i]][i] for i in range(3)] for c in N[f]]
                if "uv" in d: u0, v0, u1, v1 = d["uv"]
                else:
                    ax = {"north": (0, 1), "south": (0, 1), "east": (2, 1), "west": (2, 1), "up": (0, 2), "down": (0, 2)}[f]
                    u0, u1 = a[ax[0]], b[ax[0]]; v0, v1 = (16 - b[1], 16 - a[1]) if ax[1] == 1 else (a[2], b[2])
                if r:
                    i = "xyz".index(r["axis"]); j, k = (i + 1) % 3, (i + 2) % 3; w = math.radians(r["angle"]); o = r["origin"]
                    for p in pts: y, z = p[j] - o[j], p[k] - o[k]; p[j] = o[j] + y * math.cos(w) - z * math.sin(w); p[k] = o[k] + y * math.sin(w) + z * math.cos(w)
                pts = [[(c - 8) * 64 for c in p] for p in pts]; uv = [(u0, v0), (u0, v1), (u1, v1), (u1, v0)]
                q = g.setdefault((t, e.get("neoforge_data", {}).get("block_light", 0) > 0), ([], []))
                for i in (0, 1, 2, 0, 2, 3): q[0].extend(pts[i]); q[1].extend((uv[i][0] / 16, 1 - uv[i][1] / 16))
        return {"b": [], "m": [{"t": t, "c": "#ffffff", "p": p, "u": u, **({"e": 1} if vif else {})} for (t, vif), (p, u) in g.items()]}
    def pixels(self, ref, cote=128):
        """Une image plate devient une petite plaque : une boîte par bande de pixels."""
        n = self.image(ref)
        if not n: return None
        im = self.images[n]; w, h = im.size; k = cote / w; b = []
        for y in range(h):
            x = 0
            while x < w:
                c = im.getpixel((x, y)); d = x
                while x < w and im.getpixel((x, y)) == c: x += 1
                if c[3] > 40: b.append([round(cote / 2 - x * k, 2), round((h / 2 - y - 1) * k, 2), -k / 2, round(cote / 2 - d * k, 2), round((h / 2 - y) * k, 2), k / 2, "#%02x%02x%02x" % c[:3], 0])
        return {"b": b, "m": [], "plat": 1}

def forme_boites(boites, mm, plaque):
    """Boites.java : milieu de la pièce à l'origine ; une plaque se mesure depuis le milieu de sa case de 16 mm."""
    d = [mm[0] / 2, mm[1] / 2, 8 if plaque else mm[2] / 2]
    return {"b": [[round(b[i] - d[i % 3], 2) for i in range(6)] + [b[6], b[7] if len(b) > 7 else 0] for b in boites], "m": []}
def cable(points, c="#171a22", r=9, n=22, sol=-1e9):
    """Un câble qui pend entre deux points (mm) : de petites boîtes."""
    a, b = points; pend = .08 * math.dist(a, b); l = []
    P = [[a[i] + (b[i] - a[i]) * t / n - (pend * 4 * (t / n) * (1 - t / n) if i == 1 else 0) for i in range(3)] for t in range(n + 1)]
    for p in P: p[1] = max(p[1], sol)
    for p, q in zip(P, P[1:]): l.append([round(min(p[i], q[i]) - r, 1) for i in range(3)] + [round(max(p[i], q[i]) + r, 1) for i in range(3)] + [c, 0])
    return {"b": l, "m": []}
def tuyau(cotes):
    """Un tuyau rond de Ø 35, vers les côtés où il se relie (numéros de DIRS)."""
    R, n, p = 17.5, 12, []; droit = len(cotes) == 2 and cotes[0] ^ 1 == cotes[1]
    for k in cotes or [4, 5]:
        ax = {0: 1, 1: 1, 2: 2, 3: 2, 4: 0, 5: 0}[k]; s = -1 if k in (0, 2, 4) else 1; i, j = (ax + 1) % 3, (ax + 2) % 3
        def pt(a, l): v = [0, 0, 0]; v[ax] = l; v[i] = R * math.cos(a); v[j] = R * math.sin(a); return v
        for t in range(n):
            a, b = 2 * math.pi * t / n, 2 * math.pi * (t + 1) / n; q = [pt(a, 0), pt(b, 0), pt(b, 512 * s), pt(a, 512 * s)]
            if s < 0: q.reverse()
            for x in (0, 1, 2, 0, 2, 3): p += [round(c, 1) for c in q[x]]
    return {"b": [] if droit else [[-24, -24, -24, 24, 24, 24, "#8f98b4", 0]], "m": [{"t": None, "c": "#c3cad8", "p": p}]}

def connecteurs(d, mm):
    """Où une pièce a ses connecteurs : [(côté, milieu en mm, taille)] ; un 16 là où la plaque tient devient une plaque (ARCHITECTURE, « Le connecteur »)."""
    l = []
    for c in d.get("connecteurs", []):
        c = {"vers": c} if isinstance(c, str) else c; k = DIRS.index(c["vers"]); ax = (1, 1, 2, 2, 0, 0)[k]; o = c.get("ou") or [mm[i] if i == ax and k % 2 or i == ax and k == 1 else 0 if i == ax else mm[i] / 2 for i in range(3)]
        autres = [i for i in range(3) if i != ax]; place = min(min(o[i], mm[i] - o[i]) for i in autres) * 2; t = c.get("taille") or (64 if place >= 64 else 28 if place >= 28 else 16)
        l.append((k, o, 28 if t == 16 and place >= 28 and not c.get("petit") else t))
    return l
def dessin_connecteurs(l, mm, plaque, image):
    out = []; c0 = [mm[0] / 2, mm[1] / 2, 8 if plaque else mm[2] / 2]
    for k, o, t in l:
        ax = (1, 1, 2, 2, 0, 0)[k]; s = 1 if k in (1, 3, 5) else -1; i, j = (ax + 1) % 3, (ax + 2) % 3; p = []
        for a, b in ((-1, -1), (1, -1), (1, 1), (-1, -1), (1, 1), (-1, 1)):
            v = [0, 0, 0]; v[ax] = o[ax] + .5 * s; v[i] = o[i] + (a if s > 0 else -a) * t / 2; v[j] = o[j] + b * t / 2; p += [round(v[q] - c0[q], 2) for q in range(3)]
        out.append({"t": image(t), "c": "#ffffff", "p": p, "u": [0, 0, 1, 0, 1, 1, 0, 0, 1, 1, 0, 1]})
    return out

def joueur():
    """Un bonhomme à nous, de la taille d'un joueur : 1,8 bloc, les pieds au bas du bloc."""
    B = lambda x, y, z, l, h, p, c: [(x - l / 2) * 64, y * 64 - 512, (z - p / 2) * 64, (x + l / 2) * 64, (y + h) * 64 - 512, (z + p / 2) * 64, c, 0]
    return {"b": [B(-2, 0, 0, 3.8, 11, 3.8, "#2b3350"), B(2, 0, 0, 3.8, 11, 3.8, "#2b3350"), B(0, 11, 0, 8, 11, 4, "#e2763a"), B(-6, 11, 0, 3.6, 11, 3.6, "#c9612b"), B(6, 11, 0, 3.6, 11, 3.6, "#c9612b"), B(0, 22, 0, 7.4, 7.4, 7.4, "#e9c4a0"), B(0, 26.4, .3, 8, 3.4, 8, "#3a2a22"), B(-1.8, 25, -3.8, 1.2, 1.2, .3, "#1b1e2a"), B(1.8, 25, -3.8, 1.2, 1.2, .3, "#1b1e2a"), B(0, 12, 3, 6, 8, 2.4, "#3a3f52"), B(0, 14, 4.3, 3, 3, .4, "#40d0e2")], "m": []}
