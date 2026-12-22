#!/usr/bin/env python3
"""Fabrique textures, modèles, recettes, langue et butin du mod depuis mod/src/main/resources/catalogue.json.
Relancer après avoir changé le catalogue : python3 outils/ressources.py"""
import json, random, shutil
from pathlib import Path
from PIL import Image, ImageDraw
R = Path(__file__).resolve().parent.parent / "mod/src/main"
C = json.loads((R / "resources/catalogue.json").read_text())
S = R.parent / "generated/resources"
shutil.rmtree(S, ignore_errors=True)
A, D = S / "assets/nexus", S / "data/nexus"
def js(p, d): p.parent.mkdir(parents=True, exist_ok=True); p.write_text(json.dumps(d, ensure_ascii=False, indent=1) + "\n")
NOIR, BORD, GRIS, CUIVRE = (30, 33, 44), (52, 57, 76), (104, 112, 138), (214, 142, 78)
ETAT = {"marche": (70, 190, 120), "essai": (235, 160, 60), "idee": (154, 140, 255)}

def coque(n=16, fond=NOIR):
    """Plastique imprimé : fines couches horizontales, bord plus clair."""
    im = Image.new("RGBA", (n, n), fond + (255,)); d = ImageDraw.Draw(im)
    for y in range(0, n, 2): d.line((0, y, n, y), fill=tuple(c + 5 for c in fond))
    d.rectangle((0, 0, n - 1, n - 1), outline=BORD)
    return im
def sauver(im, nom, genre="block"): p = A / f"textures/{genre}/{nom}.png"; p.parent.mkdir(parents=True, exist_ok=True); im.save(p)
def allume(im, c):
    """Le témoin et le motif passent au vif."""
    o = im.copy(); px = o.load()
    for x in range(o.width):
        for y in range(o.height):
            r, g, b, a = px[x, y]
            if max(r, g, b) > 85: px[x, y] = tuple(min(255, int(v * .45 + k * .75 + 30)) for v, k in zip((r, g, b), c)) + (a,)
    return o

def motif(id):
    im = coque(); d = ImageDraw.Draw(im); v = ETAT[C["bions"][id]["etat"]]
    if id == "bion_interface": d.rectangle((3, 3, 12, 11), fill=(20, 60, 90)); d.rectangle((4, 4, 11, 10), fill=(60, 170, 215)); d.line((5, 6, 9, 6), fill=(210, 245, 255)); d.line((5, 8, 7, 8), fill=(210, 245, 255))
    elif id == "bion_micro":
        d.ellipse((3, 2, 12, 11), fill=GRIS); d.ellipse((4, 3, 11, 10), fill=(60, 64, 80))
        for x, y in ((6, 5), (9, 5), (6, 8), (9, 8), (7, 6), (8, 7)): d.point((x, y), fill=(190, 196, 215))
    elif id == "bion_gyro": d.line((3, 11, 12, 11), fill=(225, 85, 85)); d.line((3, 2, 3, 11), fill=(90, 205, 120)); d.line((3, 11, 9, 5), fill=(95, 150, 250)); d.rectangle((8, 3, 10, 5), fill=(150, 190, 255))
    elif id == "bion_nfc":
        for k in range(3): d.arc((3 + k, 2 + k, 12 - k, 11 - k), 0, 360, fill=CUIVRE if k != 1 else NOIR)
        d.rectangle((7, 6, 8, 7), fill=(240, 220, 180))
    elif id == "bion_radio":
        d.line((8, 4, 8, 12), fill=GRIS); d.point((8, 3), fill=(250, 120, 90))
        for k in (2, 4): d.arc((8 - k - 1, 3 - k + 1, 8 + k, 3 + k + 1), 120, 240, fill=(240, 140, 100)); d.arc((8 - k, 3 - k + 1, 8 + k + 1, 3 + k + 1), -60, 60, fill=(240, 140, 100))
    elif id == "face_rgb":
        im = coque(32, (22, 24, 34)); d = ImageDraw.Draw(im)
        import colorsys
        for x in range(8):
            for y in range(8):
                c = tuple(int(k * 255) for k in colorsys.hsv_to_rgb((x + y) / 15, .55, .62)); d.rectangle((3 + x * 3 + x // 4, 3 + y * 3 + y // 4, 4 + x * 3 + x // 4, 4 + y * 3 + y // 4), fill=c)
        return im
    elif id == "face_batterie":
        im = coque(32); d = ImageDraw.Draw(im); d.rectangle((6, 9, 24, 22), outline=GRIS); d.rectangle((25, 13, 26, 18), fill=GRIS)
        for k in range(4): d.rectangle((8 + k * 4, 11, 10 + k * 4, 20), fill=(80, 190, 120))
        return im
    d.rectangle((12, 13, 13, 13), fill=v)
    return im

def boite(tex, z, avant="#avant", autre="#cote", o=(0, 0, 0), brillant=False):
    F = {f: {"texture": autre, "uv": [0, 0, 16, 16]} for f in ("south", "east", "west", "up", "down")}; F["north"] = {"texture": avant, "uv": [0, 0, 16, 16]}
    e = {"from": list(o), "to": [a + b for a, b in zip(o, z)], "faces": F}
    if brillant: e["shade"] = False; e["neoforge_data"] = {"block_light": 15, "sky_light": 15}
    return e
IT = {"gui": {"rotation": [25, 215, 0], "scale": [.62, .62, .62]}, "ground": {"translation": [0, 3, 0], "scale": [.3, .3, .3]}, "fixed": {"scale": [.6, .6, .6]},
      "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [.375, .375, .375]}, "firstperson_righthand": {"rotation": [0, 225, 0], "scale": [.4, .4, .4]}, "firstperson_lefthand": {"rotation": [0, 225, 0], "scale": [.4, .4, .4]}}
sauver(coque(), "coque"); sauver(coque(16, (40, 44, 58)), "coque_claire")
g = coque(16, (58, 63, 82)); sauver(g, "arete")
fr, en = {}, {}
for id, b in C["bions"].items():
    if not (b.get("face") or b["mm"] < 128): continue
    n = 16 if b.get("face") else -(-b["mm"] // 16) * 2; z = (16, 16, 2) if b.get("face") else (n, n, n)
    im = motif(id); sauver(im, id); sauver(Image.eval(im.convert('RGB'), lambda v: min(255, int(v * 1.75)) if v > 60 else v) if id == 'face_rgb' else allume(im, ETAT[b['etat']]), id + '_on')
    for s in ("", "_on"): js(A / f"models/block/{id}{s}.json", {"render_type": "minecraft:cutout", "textures": {"avant": f"nexus:block/{id}{s}", "cote": "nexus:block/coque", "particle": "nexus:block/coque"}, "elements": [boite(0, z, brillant=bool(s))]})
    # en main : centré
    o = [(16 - k) / 2 for k in z]; k = 16 / max(z) * .62
    aff = json.loads(json.dumps(IT)); aff["gui"]["scale"] = [k * .95] * 3
    js(A / f"models/item/{id}.json", {"gui_light": "side", "textures": {"avant": f"nexus:block/{id}", "cote": "nexus:block/coque", "particle": "nexus:block/coque"}, "elements": [boite(0, z, o=o)], "display": aff})
def barres(a=0, b=16, e=1):
    l = []
    for x in (a, b - e):
        for y in (a, b - e): l += [((a, x, y), (b - a, e, e)), ((x, a, y), (e, b - a, e)), ((x, y, a), (e, e, b - a))]
    return [boite(0, z, "#arete", "#arete", o) for o, z in l]
def uv(l):
    for e in l:
        for f in e["faces"].values(): f.pop("uv", None)
    return l
CAGE = uv(barres())
js(A / "models/block/cubion.json", {"render_type": "minecraft:cutout", "ambientocclusion": False, "textures": {"arete": "nexus:block/arete", "particle": "nexus:block/arete"}, "elements": CAGE})
js(A / "models/item/cubion.json", {"parent": "nexus:block/cubion", "gui_light": "side", "display": IT})
mot = coque(16, (44, 48, 62)); d = ImageDraw.Draw(mot); d.ellipse((3, 3, 12, 12), fill=GRIS); d.ellipse((6, 6, 9, 9), fill=(40, 43, 55)); sauver(mot, "moteur")
gal = Image.new("RGBA", (16, 16), (235, 120, 60, 255)); d = ImageDraw.Draw(gal); [d.line((x, 0, x, 16), fill=(200, 92, 42)) for x in range(0, 16, 4)]; sauver(gal, "galet")
roul = uv(barres()) + [boite(0, (5, 5, 4), "#moteur", "#coque", (1, 11, 6)), boite(0, (5, 5, 4), "#moteur", "#coque", (10, 0, 6))] + uv([boite(0, (6, 2, 2), "#galet", "#galet", (5, 3, 7)), boite(0, (6, 2, 2), "#galet", "#galet", (5, 11, 7)), boite(0, (2, 6, 2), "#galet", "#galet", (3, 5, 11))])
js(A / "models/block/cubion_tuyau.json", {"render_type": "minecraft:cutout", "textures": {"arete": "nexus:block/arete", "moteur": "nexus:block/moteur", "coque": "nexus:block/coque", "galet": "nexus:block/galet", "particle": "nexus:block/arete"}, "elements": roul})
js(A / "models/item/cubion_tuyau.json", {"parent": "nexus:block/cubion_tuyau", "gui_light": "side", "display": IT})
# vaisseau
hub = Image.new("RGBA", (16, 16), (225, 230, 242, 255)); d = ImageDraw.Draw(hub); d.line((0, 8, 16, 8), fill=(190, 197, 215)); d.line((8, 0, 8, 16), fill=(190, 197, 215)); sauver(hub, "blindage")
Image_v = Image.new("RGBA", (16, 16), (40, 120, 170, 255)); d = ImageDraw.Draw(Image_v); d.line((2, 12, 12, 2), fill=(140, 215, 245), width=2); sauver(Image_v, "verriere")
feu = Image.new("RGBA", (16, 16), (255, 170, 70, 255)); d = ImageDraw.Draw(feu); d.rectangle((4, 4, 11, 11), fill=(255, 235, 180)); sauver(feu, "reacteur")
B = lambda z, o, t="#blindage", **k: uv([boite(0, z, t, t, o, **k)])[0]
js(A / "models/block/vaisseau.json", {"render_type": "minecraft:cutout", "textures": {"blindage": "nexus:block/blindage", "verriere": "nexus:block/verriere", "reacteur": "nexus:block/reacteur", "orange": "nexus:block/galet", "sombre": "nexus:block/coque_claire", "particle": "nexus:block/blindage"}, "elements": [
    B((14, 2, 14), (1, 4, 1)), B((10, 1, 10), (3, 6, 3)), B((6, 2, 6), (5, 7, 5), "#verriere"), B((16, 1, 4), (0, 4.5, 6), "#orange"), B((4, 1, 16), (6, 4.5, 0), "#orange"), B((6, 1, 6), (5, 3, 5), "#sombre"),
    *[B((2, 1, 2), (x, 3, y), "#reacteur", brillant=True) for x in (2, 12) for y in (2, 12)]]})
# blocs
js(A / "blockstates/cadre.json", {"variants": {"": {"model": "nexus:block/cadre"}}})
js(A / "models/block/cadre.json", {"render_type": "minecraft:cutout", "textures": {"particle": "nexus:block/arete"}})
hautc = coque(16, (222, 226, 238)); d = ImageDraw.Draw(hautc); d.rectangle((0, 7, 15, 8), fill=(235, 120, 60)); d.rectangle((7, 0, 8, 15), fill=(235, 120, 60)); sauver(hautc, "colis")
js(A / "blockstates/colis.json", {"variants": {"": {"model": "nexus:block/colis"}}})
js(A / "models/block/colis.json", {"textures": {"t": "nexus:block/colis", "particle": "nexus:block/colis"}, "elements": [boite(0, (12, 10, 12), "#t", "#t", (2, 0, 2))]})
bois = coque(16, (62, 52, 48)); sauver(bois, "etal")
js(A / "blockstates/etal.json", {"variants": {"": {"model": "nexus:block/etal"}}})
js(A / "models/block/etal.json", {"parent": "block/block", "textures": {"t": "nexus:block/etal", "h": "nexus:block/coque_claire", "o": "nexus:block/galet", "particle": "nexus:block/etal"}, "elements": uv([boite(0, (16, 8, 16), "#t", "#t"), boite(0, (16, 2, 16), "#o", "#o", (0, 8, 0)), boite(0, (14, 1, 14), "#h", "#h", (1, 10, 1))])})
js(A / "models/item/etal.json", {"parent": "nexus:block/etal"})
ec = coque(16, (24, 28, 44)); d = ImageDraw.Draw(ec); d.rectangle((2, 2, 13, 10), fill=(12, 16, 34), outline=(255, 154, 61)); random.seed(4)
for _ in range(9): d.point((random.randint(3, 12), random.randint(3, 9)), fill=(230, 236, 255))
d.polygon(((8, 4), (10, 8), (6, 8)), fill=(255, 154, 61)); d.rectangle((3, 12, 12, 13), fill=GRIS); sauver(ec, "magasin")
js(A / "blockstates/magasin.json", {"variants": {f"facing={f}": {"model": "nexus:block/magasin", "y": y} for f, y in (("north", 0), ("east", 90), ("south", 180), ("west", 270))}})
js(A / "models/block/magasin.json", {"parent": "minecraft:block/orientable", "textures": {"front": "nexus:block/magasin", "side": "nexus:block/coque_claire", "top": "nexus:block/coque_claire"}})
js(A / "models/item/magasin.json", {"parent": "nexus:block/magasin"})
nid = coque(16, (24, 28, 44)); d = ImageDraw.Draw(nid); d.ellipse((2, 2, 13, 13), outline=(255, 154, 61)); d.ellipse((4, 4, 11, 11), fill=(10, 12, 22)); sauver(nid, "nid")
js(A / "blockstates/nid.json", {"variants": {"": {"model": "nexus:block/nid"}}})
js(A / "models/block/nid.json", {"parent": "minecraft:block/cube_all", "textures": {"all": "nexus:block/nid"}}); js(A / "models/item/nid.json", {"parent": "nexus:block/nid"})
tu = Image.new("RGBA", (16, 16), (150, 158, 178, 255)); d = ImageDraw.Draw(tu); d.line((0, 5, 16, 5), fill=(205, 212, 228)); d.line((0, 11, 16, 11), fill=(112, 119, 140)); sauver(tu, "tuyau")
tm = {"tuyau": "nexus:block/tuyau", "particle": "nexus:block/tuyau"}
js(A / "models/block/tuyau_coeur.json", {"textures": tm, "elements": uv([boite(0, (6, 6, 6), "#tuyau", "#tuyau", (5, 5, 5))])})
js(A / "models/block/tuyau_bras.json", {"textures": tm, "elements": uv([boite(0, (6, 6, 5), "#tuyau", "#tuyau", (5, 5, 0))])})
js(A / "models/item/tuyau.json", {"parent": "block/block", "textures": tm, "elements": uv([boite(0, (6, 6, 16), "#tuyau", "#tuyau", (5, 5, 0))])})
rot = {"north": {}, "east": {"y": 90}, "south": {"y": 180}, "west": {"y": 270}, "up": {"x": 270}, "down": {"x": 90}}
js(A / "blockstates/tuyau.json", {"multipart": [{"apply": {"model": "nexus:block/tuyau_coeur"}}] + [{"when": {f: "true"}, "apply": {"model": "nexus:block/tuyau_bras", **r}} for f, r in rot.items()]})
# pièces : un petit dessin chacune
def piece(id):
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0)); d = ImageDraw.Draw(im); V, O, AR = (28, 92, 70), (226, 180, 80), (190, 196, 210)
    def carte(c, w=9, h=12): x, y = 8 - w // 2, 8 - h // 2; d.rectangle((x, y, x + w - 1, y + h - 1), fill=c); [d.point((q, k), fill=O) for k in range(y, y + h, 2) for q in (x, x + w - 1)]; return x, y
    if id in ("xiao_s3", "xiao_c3"): x, y = carte((26, 28, 38)); d.rectangle((x + 2, y + 4, x + 6, y + 9), fill=AR); d.rectangle((x + 3, y - 1, x + 5, y + 1), fill=(150, 156, 172)); d.point((x + 6, y + 2), fill=(255, 90, 90) if id.endswith("s3") else (90, 170, 255))
    elif id == "micro": carte((40, 60, 150), 7, 13); d.ellipse((5, 1, 10, 6), fill=AR); d.ellipse((6, 2, 9, 5), fill=(50, 52, 62))
    elif id == "gyro": carte((36, 84, 170), 12, 9); d.rectangle((6, 6, 9, 9), fill=(20, 22, 28))
    elif id == "nfc": carte((170, 40, 46), 13, 13); d.rectangle((4, 4, 11, 11), outline=O); d.rectangle((6, 6, 9, 9), outline=O)
    elif id == "radio_rx": carte(V, 14, 6); d.rectangle((9, 6, 11, 8), fill=(20, 22, 28)); d.rectangle((3, 6, 5, 8), fill=CUIVRE)
    elif id == "radio_tx": carte(V, 9, 9); d.ellipse((6, 5, 9, 8), fill=AR); d.line((11, 1, 11, 5), fill=CUIVRE)
    elif id == "coque": d.polygon(((8, 1), (14, 4), (14, 11), (8, 15), (1, 11), (1, 4)), fill=(58, 63, 82)); d.polygon(((8, 1), (14, 4), (8, 8), (1, 4)), fill=(92, 99, 124)); d.line((8, 8, 8, 14), fill=(36, 40, 54))
    elif id == "aimant":
        for x, y in ((2, 8), (8, 3)): d.ellipse((x, y, x + 6, y + 5), fill=(120, 126, 142)); d.ellipse((x, y - 1, x + 6, y + 3), fill=(214, 220, 232))
    elif id == "anneau_led":
        d.ellipse((1, 1, 14, 14), outline=(28, 30, 40), width=4)
        import math
        for k, c in enumerate(((255, 80, 80), (255, 190, 70), (120, 230, 100), (80, 220, 230), (110, 130, 255), (230, 100, 240)) ): a = k * math.pi / 3; d.point((int(7.5 + 5.2 * math.cos(a)), int(7.5 + 5.2 * math.sin(a))), fill=c)
    elif id == "batterie": d.rectangle((2, 4, 13, 12), fill=(205, 210, 222)); d.rectangle((2, 4, 13, 5), fill=(240, 200, 80)); d.line((5, 1, 5, 3), fill=(220, 60, 60)); d.line((8, 1, 8, 3), fill=(30, 30, 36))
    elif id == "nema17": d.rectangle((2, 4, 13, 15), fill=(40, 42, 52)); d.rectangle((2, 4, 13, 6), fill=AR); d.rectangle((2, 13, 13, 15), fill=AR); d.rectangle((7, 0, 8, 3), fill=(225, 230, 240))
    elif id == "galet": d.ellipse((2, 2, 13, 13), fill=(30, 31, 38)); d.ellipse((4, 4, 11, 11), fill=(235, 120, 60)); d.ellipse((7, 7, 8, 8), fill=(40, 40, 50))
    elif id == "pogo": d.rectangle((1, 9, 14, 13), fill=(30, 33, 44)); [d.rectangle((x, 4, x + 1, 9), fill=O) for x in (2, 5, 8, 11)]
    else: d.rectangle((3, 3, 12, 12), fill=AR)
    return im
for id in C["composants"]: sauver(piece(id), id, "item"); js(A / f"models/item/{id}.json", {"parent": "minecraft:item/generated", "textures": {"layer0": f"nexus:item/{id}"}})
def rec(nom, ing, res, n=1): js(D / f"recipe/{nom}.json", {"type": "minecraft:crafting_shapeless", "category": "misc", "ingredients": [{"item": i} for i in ing], "result": {"id": res, "count": n}})
for id, b in C["bions"].items():
    ing = [f"nexus:{c}" for c, n in b["recette"].items() for _ in range(n)]; assert len(ing) <= 9, id; rec(id, ing, f"nexus:{id}")
rec("tuyau", ["minecraft:copper_ingot"] * 3, "nexus:tuyau", 6); rec("etal", ["minecraft:oak_planks", "minecraft:oak_planks", "minecraft:copper_ingot"], "nexus:etal"); rec("magasin", ["minecraft:iron_ingot", "minecraft:iron_ingot", "minecraft:glass_pane", "minecraft:redstone"], "nexus:magasin")
for b in ("tuyau", "magasin", "nid"): js(D / f"loot_table/blocks/{b}.json", {"type": "minecraft:block", "pools": [{"rolls": 1, "entries": [{"type": "minecraft:item", "name": f"nexus:{b}"}], "conditions": [{"condition": "minecraft:survives_explosion"}]}]})
N = {"cadre": ("Cubion", "Cubion"), "colis": ("Colis", "Parcel"), "etal": ("Étal", "Market stall"), "magasin": ("Magasin stellaire", "Stellar store"), "tuyau": ("Tuyau", "Pipe"), "nid": ("Nid de Tic", "Tic's nest")}
for k, (f, e) in N.items(): fr[f"block.nexus.{k}"] = f; en[f"block.nexus.{k}"] = e
for k, f, e in (("vaisseau", "Vaisseau", "Ship"), ("cubion_tuyau", "Cubion sur tuyau", "Pipe cubion")): fr[f"entity.nexus.{k}"] = f; en[f"entity.nexus.{k}"] = e
js(A / "lang/fr_fr.json", fr); js(A / "lang/en_us.json", en)
print(len(list(S.rglob("*.*"))), "fichiers")
