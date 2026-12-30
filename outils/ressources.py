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
M = R.parents[2] / "mailles"
def maille(nom, src, k, dec, on=False, modele=None, display=None):
    """mailles/SRC.obj (mm) → modèle du jeu : x k + dec, une image par matière."""
    l = (M / f"{src}.obj").read_text().split("\n"); mats = sorted({x[7:] for x in l if x.startswith("usemtl ")}); base = src.removesuffix("_main")
    o = [("v %.5f %.5f %.5f" % tuple(float(v) * k + d for v, d in zip(x.split()[1:], dec))) if x.startswith("v ") else x for x in l if not x.startswith("#")]
    d = A / "models/obj"; d.mkdir(parents=True, exist_ok=True); (d / f"{nom}.obj").write_text("\n".join(o).replace(f"mtllib {src}.mtl", f"mtllib {nom}.mtl"))
    (d / f"{nom}.mtl").write_text("".join(f"newmtl {m}\nKd 1 1 1\nKa {'1 1 1' if on else '0 0 0'}\nmap_Kd #{m}\n" for m in mats))
    tex = {}
    for m in mats:
        if len(m) == 1: f = f"{base}_{m}{'_on' if on else ''}"; sauver(Image.open(M / f"{f}.png"), f)
        else: f = "uni_" + m[1:]; c = tuple(int(m[i:i + 2], 16) for i in (1, 3, 5)); im = Image.new("RGB", (32, 32), c); q = ImageDraw.Draw(im); [q.line((0, y, 32, y), fill=tuple(min(255, v + 7) for v in c)) for y in range(0, 32, 2)]; sauver(im, f)
        tex[m] = "nexus:block/" + f
    j = {"loader": "neoforge:obj", "model": f"nexus:models/obj/{nom}.obj", "flip_v": True, "automatic_culling": False, "shade_quads": True, "emissive_ambient": True, "render_type": "minecraft:cutout_mipped", "textures": {**tex, "particle": next(iter(tex.values()))}}
    if display: j["gui_light"] = "side"; j["display"] = display
    js(A / f"models/{modele or 'block/' + nom}.json", j)
def en_main(face): 
    a = json.loads(json.dumps(IT)); a["gui"] = {"rotation": [20, 205 if face else 215, 0], "scale": [1.05] * 3}; a["ground"]["scale"] = a["thirdperson_righthand"]["scale"] = [.5] * 3
    for k in ("firstperson_righthand", "firstperson_lefthand"): a[k] = {"rotation": [0, 200 if k[12] == "r" else 160, 0], "translation": [0, 2, 0], "scale": [.6] * 3}
    return a
for id, b in C["bions"].items():
    f = bool(b.get("face")); proj = (M / f"{id}_n.png").exists()
    # origine = milieu de la pièce ; une face est mesurée depuis le milieu de sa case de 16 mm
    maille(id, id, 1 / 128, (0, 0, 56 / 128 if f else 0))
    if id.startswith("face_tuyau") or id == "face_hologramme": maille(id + "_on", id, 1 / 128, (0, 0, 56 / 128))
    if proj and not b.get("leds"): maille(id + "_on", id, 1 / 128, (0, 0, 56 / 128 if f else 0), on=True)
    k = .62 / b["mm"] * (.72 if "tuyau" in id else 1); maille(id + "_main", id + "_main", k, (.5, .5, .5 + (60 * k if f else 25 * k if id == "cubion_tuyau" else 0)), modele=f"item/{id}", display=en_main(f))
def uv(l):
    for e in l:
        for f in e["faces"].values(): f.pop("uv", None)
    return l
gal = Image.new("RGBA", (16, 16), (235, 120, 60, 255)); d = ImageDraw.Draw(gal); [d.line((x, 0, x, 16), fill=(200, 92, 42)) for x in range(0, 16, 4)]; sauver(gal, "galet")
sauver(Image.new("RGB", (16, 16), (255, 255, 255)), "blanc"); q = Image.new("RGBA", (16, 16), (255, 255, 255, 0)); ImageDraw.Draw(q).ellipse((0, 0, 15, 15), fill=(225, 225, 225, 255)); ImageDraw.Draw(q).ellipse((3, 3, 12, 12), fill=(255, 255, 255, 255)); sauver(q, "led"); a = en_main(False); js(A / "models/item/piece.json", {"render_type": "minecraft:cutout", "gui_light": "side", "display": a, "textures": {"particle": "nexus:block/blanc", "t": "nexus:block/arete"}, "elements": uv([boite(0, (10, 10, 10), "#t", "#t", (3, 3, 3))])})
for n in ('connecteur_64', 'connecteur_28', 'connecteur_16', 'connecteur_on'): sauver(Image.open(M / f'{n}.png'), n)   # outils/connecteur.py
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
# plateau d'essai : une cible, et la flèche du côté d'où vient le visiteur
pl = coque(16, (34, 40, 58)); d = ImageDraw.Draw(pl); d.rectangle((1, 1, 14, 14), outline=(255, 154, 61)); d.rectangle((4, 4, 11, 11), outline=GRIS); d.polygon(((7, 2), (8, 2), (10, 4), (5, 4)), fill=(88, 232, 140)); d.rectangle((7, 7, 8, 8), fill=(255, 154, 61)); sauver(pl, "plateau"); pc = coque(16, (34, 40, 58)); d = ImageDraw.Draw(pc); d.rectangle((0, 2, 15, 3), fill=(255, 154, 61)); sauver(pc, "plateau_cote")
js(A / "blockstates/plateau.json", {"variants": {f"facing={f}": {"model": "nexus:block/plateau", "y": y} for f, y in (("north", 0), ("east", 90), ("south", 180), ("west", 270))}})
js(A / "models/block/plateau.json", {"parent": "minecraft:block/cube_bottom_top", "textures": {"top": "nexus:block/plateau", "bottom": "nexus:block/coque_claire", "side": "nexus:block/plateau_cote"}})
js(A / "models/item/plateau.json", {"parent": "nexus:block/plateau"})
# tuyau : la forme ronde est calculée par le mod (TuyauModele) ; ici une palette, du sombre au clair, une bande par matière
tu = Image.new("RGB", (32, 32)); d = ImageDraw.Draw(tu)
for i, c in enumerate(((190, 198, 214), (236, 160, 92), (120, 128, 148), (255, 255, 255))):
    for x in range(32): k = .34 + .66 * x / 31; d.rectangle((x, i * 8, x, i * 8 + 7), fill=tuple(min(255, int(v * k)) for v in c))
sauver(tu, "tuyau")
js(A / "blockstates/tuyau.json", {"variants": {"": {"model": "nexus:block/tuyau"}}}); js(A / "models/block/tuyau.json", {"render_type": "minecraft:solid", "textures": {"particle": "nexus:block/uni_b0b6c4"}})
maille("tuyau_main", "tuyau_droit", 1 / 160, (.5, .5, .5), modele="item/tuyau", display=en_main(False))
t = (A / "models/obj/tuyau_main.obj"); t.write_text("\n".join(("v %s %s %.5f" % (*x.split()[1:3], (float(x.split()[3]) - .5) * .12 + .5)) if x.startswith("v ") else x for x in t.read_text().split("\n")))
def rec(nom, ing, res, n=1, si=None): js(D / f"recipe/{nom}.json", {**({"neoforge:conditions": [{"type": si}]} if si else {}), "type": "minecraft:crafting_shapeless", "category": "misc", "ingredients": [{"item": i} for i in ing], "result": {"id": res, "count": n}})
js(D / "recipe/ensemble.json", {"type": "nexus:ensemble", "category": "misc"}); js(D / "recipe/circuit.json", {"type": "nexus:circuit", "category": "misc"})
js(D / "recipe/sceau_vierge.json", {"type": "minecraft:crafting_shapeless", "category": "misc", "ingredients": [{"item": i} for i in ("nexus:pico", "nexus:coque", "nexus:pogo", "minecraft:amethyst_shard", "minecraft:crying_obsidian", "minecraft:gold_ingot")], "result": {"id": "nexus:piece", "count": 1, "components": {"nexus:piece": "nexus:sceau"}}})
# circuit : un circuit dessiné et brasé vaut l’électronique du catalogue (CarteRecette)
# électricité : une forme simple par machine, l'avant au nord, et sa version allumée
vit = Image.new("RGBA", (16, 16), (22, 38, 84, 255)); d = ImageDraw.Draw(vit); [d.line((x, 0, x, 16), fill=(150, 172, 214)) for x in (0, 5, 10, 15)]; [d.line((0, x, 16, x), fill=(74, 98, 156)) for x in (0, 5, 10, 15)]; sauver(vit, "solaire")
pil = coque(16, (46, 50, 66)); d = ImageDraw.Draw(pil); d.rectangle((0, 2, 15, 3), fill=(240, 200, 80)); d.rectangle((0, 13, 15, 13), fill=(90, 96, 120)); sauver(pil, "pile")
gri = Image.new("RGBA", (16, 16), (34, 37, 48, 255)); d = ImageDraw.Draw(gri); [d.line((2, y, 13, y), fill=(12, 13, 18)) for y in range(3, 14, 2)]; sauver(gri, "grille")
gro = gri.copy(); d = ImageDraw.Draw(gro); [d.line((2, y, 13, y), fill=c) for y, c in zip(range(3, 14, 2), ((150, 60, 24), (200, 84, 28), (240, 120, 40), (255, 160, 60), (255, 190, 90), (255, 214, 130)))]; sauver(gro, "grille_on")
for k, c in (("temoin", (62, 30, 32)), ("temoin_on", (88, 232, 140)), ("ecran", (14, 40, 52)), ("ecran_on", (64, 208, 226)), ("lueur", (26, 58, 70)), ("lueur_on", (150, 244, 255)), ("ampoule", (150, 156, 172)), ("ampoule_on", (255, 240, 200))): sauver(Image.new("RGB", (16, 16), c), k)
TX = {k: "nexus:block/" + v for k, v in dict(coque="coque_claire", noir="coque", arete="arete", orange="galet", clair="blindage", solaire="solaire", pile="pile", grille="grille", temoin="temoin", ampoule="ampoule", ecran="ecran", lueur="lueur", particle="coque_claire").items()}
def E(z, o, t, vif=False):
    e = uv([boite(0, z, "#" + t, "#" + t, o, brillant=vif)])[0]
    # au-dessus de 16, le jeu irait lire la texture d'à côté
    if o[1] >= 16:
        for f, k in (("north", 0), ("south", 0), ("east", 2), ("west", 2)): e["faces"][f]["uv"] = [o[k], round(32 - o[1] - z[1], 3), o[k] + z[k], 32 - o[1]]
    return e
def isolateur(h, x=8, y=8): return [E((2, 1, 2), (x - 1, h, y - 1), "clair"), E((1, .6, 1), (x - .5, h + 1, y - .5), "orange")]
def machines(on):
    r45 = lambda e, a: {**e, "rotation": {"origin": [8, 5, 8], "axis": "x", "angle": a}}
    return {
     "poteau": [E((6, 1, 6), (5, 0, 5), "coque"), E((4, 1, 4), (6, 1, 6), "arete"), E((2, 14, 2), (7, 2, 7), "arete"), E((2, 11, 2), (7, 16, 7), "arete"), E((10, 1, 1.4), (3, 25, 7.3), "coque"), *isolateur(26, 4), *isolateur(26, 12), E((2, 1.6, 2), (7, 27, 7), "clair"), E((1, .8, 1), (7.5, 28.6, 7.5), "orange")],
     "generateur": [E((16, 2, 16), (0, 0, 0), "noir"), E((14, 9, 13), (1, 2, 2), "coque"), E((10, 7, .6), (2, 3, 1.4), "grille", on), E((2, 2, .6), (13, 8, 1.4), "temoin", on), E((14.4, 1, 13.4), (.8, 11, 1.8), "orange"), E((3, 4, 3), (2, 12, 10), "arete"), E((2, .3, 2), (2.5, 15.8, 10.5), "noir"), E((4, 2, 4), (6, 12, 6), "noir"), *isolateur(14)],
     "panneau": [E((6, 1, 6), (5, 0, 5), "noir"), E((2, 4, 2), (7, 1, 7), "arete"), r45(E((16, .8, 14), (0, 4.6, 1), "coque"), -22.5), r45(E((15, .2, 13), (.5, 5.4, 1.5), "solaire"), -22.5), E((2, 1.2, 2), (7, 6, 7), "clair")],
     "bloc_batterie": [E((12, 1, 12), (2, 0, 2), "noir"), E((11, 12, 11), (2.5, 1, 2.5), "pile"), E((12, 1, 12), (2, 13, 2), "coque"), *[E((1.4, 7, .3), (4 + 2.2 * i, 4, 2.3), "temoin", on) for i in range(4)], *isolateur(14)],
     "interrupteur": [E((8, 1, 8), (4, 0, 4), "noir"), E((7, 12, 6), (4.5, 1, 5), "coque"), E((3, 6, .4), (6.5, 4, 4.7), "noir"), E((2, 2.4, 1.4), (7, 7.2 if on else 4.4, 3.6), "orange"), E((1, 1, .3), (7.5, 11, 4.8), "temoin", on), *isolateur(13)],
     "lampe": [E((8, 1, 8), (4, 0, 4), "noir"), E((6, 7, 6), (5, 1, 5), "ampoule", on), *[E((.6, 7, .6), (x, 1, y), "arete") for x in (4.6, 10.8) for y in (4.6, 10.8)], E((8, 1, 8), (4, 8, 4), "coque"), *isolateur(9.6)],
     "prise": [E((10, 1, 10), (3, 0, 3), "noir"), E((9, 9, 9), (3.5, 1, 3.5), "coque"), E((5, 5, .4), (5.5, 3, 3.2), "clair"), *[E((.9, .9, .2), (x, 5.2, 3.1), "noir") for x in (6.6, 8.5)], E((1.2, 1.2, .4), (10.6, 8.4, 3.2), "temoin", on), E((10, 1, 10), (3, 10, 3), "orange"), *isolateur(11)],
     "pupitre": [E((12, 1, 11), (2, 0, 3), "noir"), E((8, 9, 6), (4, 1, 6), "coque"), E((9, 1, 7), (3.5, 9.4, 5.5), "arete"), {**E((12, 1.2, 8), (2, 11, 4), "coque"), "rotation": {"origin": [8, 11.5, 8], "axis": "x", "angle": -22.5}}, {**E((10, .3, 6), (3, 12.2, 5), "ecran", on), "rotation": {"origin": [8, 11.5, 8], "axis": "x", "angle": -22.5}}, E((1.2, 1.2, .3), (7.4, 6, 5.8), "temoin", on), E((8.4, .8, .3), (3.8, 3, 5.8), "orange"), E((4, 3, 2), (6, 11, 11.5), "arete"), *isolateur(14, 8, 12.5)]}
for on in (False, True):
    for id, l in machines(on).items():
        tx = {**TX, **({"grille": "nexus:block/grille_on", "temoin": "nexus:block/temoin_on", "ampoule": "nexus:block/ampoule_on", "ecran": "nexus:block/ecran_on"} if on else {})}
        js(A / f"models/block/{id}{'_on' if on else ''}.json", {"parent": "block/block", "render_type": "minecraft:cutout", "textures": tx, "elements": l})
        g = {"rotation": [25, 215, 0], "scale": [.5] * 3 if id == "poteau" else [.68] * 3, "translation": [0, -3.4 if id == "poteau" else 0, 0]}
        if on: js(A / f"models/item/{id}.json", {"parent": f"nexus:block/{id}", "display": {**IT, "gui": g}})
        js(A / f"blockstates/{id}.json", {"variants": {f"facing={f},lit={str(o).lower()}": {"model": f"nexus:block/{id}{'_on' if o else ''}", "y": y} for f, y in (("north", 0), ("east", 90), ("south", 180), ("west", 270)) for o in (False, True)}})
# cadre de portail : un cube plein et sobre ; une rainure de lumière sur chaque face, dont la clarté suit LUMIERE. Ses connecteurs sont dessinés par le jeu (Passages.CadreVu)
def rainure(d, c): d.rectangle((6, 6, 25, 25), outline=c); [d.line(p, fill=c) for p in ((0, 15, 5, 15), (0, 16, 5, 16), (26, 15, 31, 15), (26, 16, 31, 16), (15, 0, 15, 5), (16, 0, 16, 5), (15, 26, 15, 31), (16, 26, 16, 31))]
cp = coque(32, (36, 40, 54)); d = ImageDraw.Draw(cp); d.rectangle((0, 0, 31, 31), outline=(66, 72, 94)); d.rectangle((1, 1, 30, 30), outline=(24, 27, 37)); d.rectangle((7, 7, 24, 24), fill=(29, 32, 44)); [d.line((8, y, 23, y), fill=(33, 37, 50)) for y in range(8, 24, 2)]; rainure(d, (17, 20, 28)); [d.point(p, fill=(104, 112, 138)) for p in ((3, 3), (28, 3), (3, 28), (28, 28))]; sauver(cp, "cadre_portail")
for i, c in enumerate(((22, 74, 86), (34, 140, 158), (120, 236, 248)), 1): im = Image.new("RGBA", (32, 32), (0, 0, 0, 0)); rainure(ImageDraw.Draw(im), c + (255,)); sauver(im, f"cadre_portail_{i}")
FACES = {"north": (0, 0, -1), "south": (0, 0, 1), "west": (-1, 0, 0), "east": (1, 0, 0), "down": (0, -1, 0), "up": (0, 1, 0)}
for i in range(4):
    e = [{"from": [0, 0, 0], "to": [16, 16, 16], "faces": {f: {"texture": "#c", "uv": [0, 0, 16, 16], "cullface": f} for f in FACES}}]
    if i: e.append({"from": [-.01] * 3, "to": [16.01] * 3, "shade": False, "neoforge_data": {"block_light": 15, "sky_light": 15}, "faces": {f: {"texture": "#l", "uv": [0, 0, 16, 16], "cullface": f} for f in FACES}})
    js(A / f"models/block/anneau_{i}.json", {"parent": "block/block", "render_type": "minecraft:cutout", "textures": {"c": "nexus:block/cadre_portail", "l": f"nexus:block/cadre_portail_{max(i, 1)}", "particle": "nexus:block/cadre_portail"}, "elements": e})
js(A / "blockstates/anneau.json", {"variants": {f"lumiere={n}": {"model": f"nexus:block/anneau_{0 if n == 0 else 1 if n < 6 else 2 if n < 11 else 3}"} for n in range(16)}})
js(A / "models/item/anneau.json", {"parent": "nexus:block/anneau_3"})
js(A / "blockstates/poteau_haut.json", {"variants": {"": {"model": "nexus:block/poteau_haut"}}}); js(A / "models/block/poteau_haut.json", {"textures": {"particle": "nexus:block/coque_claire"}}); fr["block.nexus.poteau_haut"] = "Poteau électrique"; en["block.nexus.poteau_haut"] = "Power pole"
ca = Image.new("RGBA", (16, 16), (0, 0, 0, 0)); d = ImageDraw.Draw(ca); [d.ellipse((2 + k, 3 + k, 13 - k, 12 - k), outline=c) for k, c in enumerate(((20, 22, 28), (58, 63, 82), (34, 37, 48)))]; d.line((11, 11, 14, 14), fill=(20, 22, 28), width=2); d.point((14, 14), fill=(236, 160, 92)); d.rectangle((6, 2, 8, 6), fill=(235, 120, 60)); sauver(ca, "cable", "item")
js(A / "models/item/cable.json", {"parent": "minecraft:item/generated", "textures": {"layer0": "nexus:item/cable"}}); fr["item.nexus.cable"] = "Câble électrique"; en["item.nexus.cable"] = "Power cable"
MC = lambda s: ["minecraft:" + x for x in s.split()]
for nom, ing, n in (("cable", MC("copper_ingot copper_ingot string"), 8), ("poteau", MC("iron_ingot iron_ingot copper_ingot"), 2), ("generateur", MC("furnace copper_ingot copper_ingot copper_ingot redstone redstone iron_ingot"), 1), ("panneau", MC("glass glass glass lapis_lazuli lapis_lazuli quartz quartz copper_ingot iron_ingot"), 1),
    ("bloc_batterie", ["nexus:batterie"] * 2 + MC("copper_ingot iron_ingot"), 1), ("interrupteur", MC("lever copper_ingot redstone"), 1), ("lampe", MC("glass glowstone_dust copper_ingot"), 2), ("prise", MC("redstone copper_ingot copper_ingot iron_ingot"), 1), ("anneau", MC("iron_ingot iron_ingot copper_ingot copper_ingot quartz redstone"), 2), ("pupitre", MC("ender_pearl ender_pearl glass_pane copper_ingot copper_ingot redstone iron_ingot"), 1)): rec(nom, ing, "nexus:" + nom, n, None if nom in ("cable", "poteau", "anneau") else "nexus:sans_bions")  # ces machines sont des bions quand l’univers en a (outils/pieces-courant.py)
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
    elif id == "connecteur":
        d.rounded_rectangle((0, 0, 15, 15), 2, fill=(92, 100, 126), outline=(58, 63, 82)); d.ellipse((4, 4, 11, 11), fill=(58, 42, 28), outline=O); d.rectangle((6, 6, 9, 9), outline=O); d.rectangle((7, 7, 8, 8), fill=(255, 220, 130))
        for x, y in ((12, 5), (5, 12), (2, 9), (9, 2)): d.rectangle((x, y, x + 1, y + 1), fill=(222, 228, 240)); d.rectangle((14 - x, y, 15 - x, y + 1), fill=(40, 44, 58))
    elif id == "aimant_5": d.ellipse((3, 6, 12, 13), fill=(120, 126, 142)); d.ellipse((3, 4, 12, 11), fill=(214, 220, 232)); d.arc((4, 5, 11, 10), 190, 280, fill=(255, 255, 255))
    elif id == "vis_m2": d.rectangle((4, 2, 11, 3), fill=(190, 196, 210)); d.rectangle((5, 4, 10, 4), fill=(150, 156, 172)); d.rectangle((6, 5, 9, 13), fill=(120, 126, 142)); [d.line((6, y, 9, y - 1), fill=(196, 202, 216)) for y in (6, 8, 10, 12)]; d.point(((7, 2), (8, 2)), fill=(40, 44, 58))
    elif id == "anneau_led":
        d.ellipse((1, 1, 14, 14), outline=(28, 30, 40), width=4)
        import math
        for k, c in enumerate(((255, 80, 80), (255, 190, 70), (120, 230, 100), (80, 220, 230), (110, 130, 255), (230, 100, 240)) ): a = k * math.pi / 3; d.point((int(7.5 + 5.2 * math.cos(a)), int(7.5 + 5.2 * math.sin(a))), fill=c)
    elif id == "batterie": d.rectangle((2, 4, 13, 12), fill=(205, 210, 222)); d.rectangle((2, 4, 13, 5), fill=(240, 200, 80)); d.line((5, 1, 5, 3), fill=(220, 60, 60)); d.line((8, 1, 8, 3), fill=(30, 30, 36))
    elif id == "nema17": d.rectangle((2, 4, 13, 15), fill=(40, 42, 52)); d.rectangle((2, 4, 13, 6), fill=AR); d.rectangle((2, 13, 13, 15), fill=AR); d.rectangle((7, 0, 8, 3), fill=(225, 230, 240))
    elif id == "galet": d.ellipse((2, 2, 13, 13), fill=(30, 31, 38)); d.ellipse((4, 4, 11, 11), fill=(235, 120, 60)); d.ellipse((7, 7, 8, 8), fill=(40, 40, 50))
    elif id == "pico": carte(V, 7, 16); d.rectangle((7, 6, 8, 8), fill=(20, 22, 28)); d.rectangle((7, 0, 8, 1), fill=AR)
    elif id == "esp32": carte((28, 30, 40), 9, 16); d.rectangle((5, 1, 10, 7), fill=AR); d.rectangle((7, 14, 8, 15), fill=(150, 156, 172))
    elif id == "ir": d.line((4, 9, 4, 14), fill=AR); d.line((6, 9, 6, 13), fill=AR); d.ellipse((2, 2, 7, 10), fill=(90, 40, 110)); d.rectangle((9, 5, 14, 11), fill=(24, 24, 30)); d.ellipse((10, 5, 13, 9), fill=(56, 50, 66)); [d.line((x, 11, x, 14), fill=AR) for x in (10, 12, 14)]
    elif id == "led":
        for x, y, c in ((1, 2, (255, 80, 80)), (6, 5, (110, 230, 110)), (11, 2, (100, 130, 255))): d.line((x + 1, y + 6, x + 1, y + 10), fill=AR); d.line((x + 3, y + 6, x + 3, y + 9), fill=AR); d.ellipse((x, y, x + 4, y + 6), fill=c); d.point((x + 1, y + 2), fill=(255, 255, 255))
    elif id == "ecran": d.ellipse((1, 1, 14, 14), fill=(28, 30, 40)); d.ellipse((3, 3, 12, 12), fill=(20, 60, 84)); d.arc((4, 4, 11, 11), 200, 290, fill=(120, 230, 245)); d.rectangle((6, 14, 9, 15), fill=O)
    elif id == "plexi": d.polygon(((2, 3), (13, 3), (9, 13), (6, 13)), fill=(120, 200, 220, 150), outline=(200, 244, 255)); d.line((5, 5, 7, 10), fill=(240, 254, 255))
    elif id == "pogo": d.rectangle((1, 9, 14, 13), fill=(30, 33, 44)); [d.rectangle((x, 4, x + 1, 9), fill=O) for x in (2, 5, 8, 11)]
    elif id == "led_rgb": d.line((6, 11, 6, 15), fill=AR); d.line((9, 11, 9, 14), fill=AR); d.ellipse((4, 1, 11, 9), fill=(110, 226, 240)); d.rectangle((4, 6, 11, 11), fill=(110, 226, 240)); d.point((6, 3), fill=(255, 255, 255)); d.point(((7, 7), (8, 8)), fill=(255, 120, 200))
    elif id == "bouton": d.rectangle((2, 5, 13, 13), fill=AR); d.rectangle((2, 12, 13, 13), fill=(120, 126, 142)); d.ellipse((4, 2, 11, 9), fill=(226, 92, 62)); d.arc((4, 2, 11, 9), 180, 300, fill=(255, 170, 140))
    elif id == "buzzer": d.ellipse((1, 3, 14, 14), fill=(16, 17, 22)); d.ellipse((1, 1, 14, 12), fill=(38, 41, 54)); d.ellipse((6, 5, 9, 8), fill=(106, 112, 136)); d.point((3, 4), fill=(226, 180, 80))
    elif id == "ws2812": d.rectangle((2, 3, 13, 14), fill=(242, 244, 248)); [d.rectangle((x, y, x + 1, y + 1), fill=AR) for x in (1, 13) for y in (4, 11)]; d.ellipse((4, 5, 11, 12), fill=(239, 214, 130)); d.rectangle((7, 8, 8, 9), fill=(58, 63, 82)); d.point((5, 7), fill=(255, 250, 225))
    elif id == "condo": d.rectangle((2, 5, 13, 10), fill=(176, 138, 90)); d.rectangle((2, 5, 4, 10), fill=(223, 230, 242)); d.rectangle((11, 5, 13, 10), fill=(223, 230, 242)); d.line((5, 5, 10, 5), fill=(204, 168, 118))
    elif id in ("barrette_f", "barrette_m"): d.rectangle((0, 7, 15, 12), fill=(30, 33, 44)); [d.rectangle((x, 6, x + 2, 8), fill=(214, 220, 232)) for x in (0, 13)]; [d.rectangle((x, 7 if id.endswith("f") else 2, x + 1, 9 if id.endswith("f") else 7), fill=O) for x in (4, 7, 10)]; [d.line((x, 13, x, 14), fill=AR) for x in (4, 7, 10)]
    elif id in ("resistance", "diode"): d.line((0, 8, 15, 8), fill=AR); d.rectangle((3, 5, 12, 10), fill=(217, 185, 138) if id == "resistance" else (30, 33, 44)); [d.line((x, 5, x, 10), fill=c) for x, c in (((5, (160, 58, 42)), (7, (160, 58, 42)), (9, (107, 67, 38)), (11, (216, 176, 64))) if id == "resistance" else ((10, (223, 228, 240)), (11, (223, 228, 240))))]
    elif id == "led_5": d.line((6, 11, 6, 15), fill=AR); d.line((9, 11, 9, 14), fill=AR); d.ellipse((4, 1, 11, 9), fill=(255, 90, 78)); d.rectangle((4, 6, 11, 11), fill=(214, 58, 48)); d.point((6, 3), fill=(255, 255, 255))
    elif id == "transistor": [d.line((x, 9, x, 15), fill=AR) for x in (5, 8, 11)]; d.pieslice((3, 0, 13, 14), 180, 360, fill=(38, 41, 54)); d.rectangle((3, 6, 13, 9), fill=(38, 41, 54)); d.line((5, 7, 10, 7), fill=(143, 152, 180))
    elif id == "potentiometre": [d.line((x, 11, x, 15), fill=O) for x in (4, 8, 12)]; d.ellipse((1, 2, 14, 13), fill=(47, 95, 176)); d.ellipse((4, 4, 11, 11), fill=AR); d.line((8, 5, 8, 8), fill=(40, 44, 58))
    elif id == "barrette": d.rectangle((0, 7, 15, 11), fill=(30, 33, 44)); [d.line((x, 1, x, 14), fill=O) for x in (2, 5, 8, 11, 14)]
    elif id == "fil": d.arc((1, 2, 14, 13), 20, 330, fill=(226, 92, 62), width=2); d.arc((4, 5, 11, 10), 200, 90, fill=(180, 60, 40), width=2); d.line((13, 9, 15, 12), fill=CUIVRE)
    elif id.startswith("plaque_"):
        a, b = {"plaque_30x70": (5, 1), "plaque_50x70": (3, 1), "plaque_70x90": (1, 0)}[id]; d.rectangle((a, b, 15 - a, 15 - b), fill=V); [d.point((x, y), fill=O) for x in range(a + 1, 15 - a, 2) for y in range(b + 1, 15 - b, 2)]
    else: d.rectangle((3, 3, 12, 12), fill=AR)
    return im
cle = Image.new("RGBA", (16, 16), (0, 0, 0, 0)); d = ImageDraw.Draw(cle); d.line((3, 13, 10, 6), fill=(226, 92, 62), width=3); d.line((3, 14, 9, 8), fill=(150, 52, 36)); d.arc((8, 1, 15, 8), 20, 290, fill=(190, 198, 214), width=2)
sauver(cle, "cle_tuyau", "item"); js(A / "models/item/cle_tuyau.json", {"parent": "minecraft:item/handheld", "textures": {"layer0": "nexus:item/cle_tuyau"}}); fr["item.nexus.cle_tuyau"] = "Clé à tuyau"; en["item.nexus.cle_tuyau"] = "Pipe wrench"
po = Image.new("RGBA", (16, 16), (0, 0, 0, 0)); d = ImageDraw.Draw(po); d.ellipse((3, 0, 12, 15), fill=(6, 43, 58), outline=(40, 181, 200)); d.arc((5, 3, 10, 12), 20, 250, fill=(216, 251, 255)); sauver(po, "porte", "item")
ta = Image.new("RGBA", (16, 16), (0, 0, 0, 0)); d = ImageDraw.Draw(ta); d.rounded_rectangle((2, 1, 13, 14), 2, fill=(40, 42, 58), outline=(92, 99, 124)); d.rectangle((4, 3, 11, 10), fill=(43, 26, 94)); d.ellipse((5, 4, 10, 9), outline=(143, 107, 255)); d.point(((7, 6), (8, 7)), fill=(233, 223, 255)); d.line((5, 12, 7, 12), fill=(226, 92, 62)); d.point((10, 12), fill=(143, 107, 255)); sauver(ta, "tablette", "item")
te = Image.new("RGBA", (16, 16), (0, 0, 0, 0)); d = ImageDraw.Draw(te); d.rounded_rectangle((4, 0, 11, 15), 1, fill=(21, 23, 31), outline=(92, 99, 124)); d.rectangle((5, 2, 10, 12), fill=(8, 24, 38)); d.ellipse((6, 4, 9, 7), outline=(40, 220, 230)); d.line((6, 10, 9, 10), fill=(226, 92, 62)); d.point((7, 14), fill=(143, 107, 255)); sauver(te, "telephone", "item")
pl = Image.new("RGBA", (16, 16), (0, 0, 0, 0)); d = ImageDraw.Draw(pl); d.rectangle((1, 2, 14, 13), fill=(30, 58, 120), outline=(140, 170, 240)); [d.line((x, 3, x, 12), fill=(42, 76, 148)) for x in (5, 9, 13)]; d.rectangle((4, 5, 9, 10), outline=(226, 236, 255)); d.line((4, 5, 7, 3), fill=(170, 196, 255)); d.line((9, 5, 12, 3), fill=(170, 196, 255)); d.line((7, 3, 12, 3), fill=(170, 196, 255)); d.line((12, 3, 12, 8), fill=(170, 196, 255)); d.line((9, 10, 12, 8), fill=(170, 196, 255)); d.point((11, 11), fill=(154, 140, 255)); sauver(pl, "plan", "item")
pe = pl.copy(); d = ImageDraw.Draw(pe); d.rectangle((2, 3, 13, 12), fill=(30, 58, 120)); [d.rectangle(b, outline=(226, 236, 255)) for b in ((3, 7, 7, 11), (8, 8, 12, 11), (5, 4, 9, 7))]; d.point((11, 5), fill=(255, 154, 61)); sauver(pe, "plan_ensemble", "item"); js(A / "models/item/ensemble.json", en_main(False))
fr["item.nexus.ensemble"] = "Ensemble"; en["item.nexus.ensemble"] = "Kit"
for k, f, e in (("plan", "Plan de bion", "Bion blueprint"), ("plan_ensemble", "Plan d'ensemble", "Kit blueprint"), ("telephone", "Téléphone", "Phone"), ("porte", "Portail à déballer", "Packed portal"), ("tablette", "Tablette des ailleurs", "Elsewhere tablet")): js(A / f"models/item/{k}.json", {"parent": "minecraft:item/generated", "textures": {"layer0": f"nexus:item/{k}"}}); fr[f"item.nexus.{k}"] = f; en[f"item.nexus.{k}"] = e
for k, f, e in (("porte", "Portail", "Portal"), ("corps", "Voyageur", "Traveller")): fr[f"entity.nexus.{k}"] = f; en[f"entity.nexus.{k}"] = e
for id in C["composants"]: sauver(piece(id), id, "item"); js(A / f"models/item/{id}.json", {"parent": "minecraft:item/generated", "textures": {"layer0": f"nexus:item/{id}"}})
for id, b in C["bions"].items():
    if b.get("ancien"): continue
    ing = [f"nexus:{c}" for c, n in b["recette"].items() for _ in range(n)]; assert len(ing) <= 9, id; rec(id, ing, f"nexus:{id}")
rec("plateau", ["minecraft:iron_ingot"] * 2 + ["minecraft:copper_ingot", "minecraft:redstone"], "nexus:plateau"); rec("connecteur", ["nexus:coque", "nexus:pogo"], "nexus:connecteur", 2); rec("aimant_5", ["nexus:aimant"], "nexus:aimant_5", 4); rec("fil", ["minecraft:copper_ingot", "minecraft:redstone"], "nexus:fil", 8); rec("vis_m2", ["minecraft:iron_nugget"], "nexus:vis_m2", 4); rec("tuyau", ["minecraft:copper_ingot"] * 3, "nexus:tuyau", 6); rec("cle_tuyau", ["minecraft:iron_ingot", "minecraft:iron_ingot", "minecraft:copper_ingot"], "nexus:cle_tuyau"); rec("tablette", ["nexus:xiao_s3", "nexus:batterie", "nexus:coque", "minecraft:ender_eye", "minecraft:echo_shard", "minecraft:glass_pane"], "nexus:tablette"); rec("telephone", ["nexus:xiao_s3", "nexus:batterie", "nexus:coque", "minecraft:glass_pane", "minecraft:redstone"], "nexus:telephone"); rec("etal", ["minecraft:oak_planks", "minecraft:oak_planks", "minecraft:copper_ingot"], "nexus:etal"); rec("magasin", ["minecraft:iron_ingot", "minecraft:iron_ingot", "minecraft:glass_pane", "minecraft:redstone"], "nexus:magasin")
for b in ("tuyau", "magasin", "plateau", "anneau", *machines(False)): js(D / f"loot_table/blocks/{b}.json", {"type": "minecraft:block", "pools": [{"rolls": 1, "entries": [{"type": "minecraft:item", "name": f"nexus:{b}"}], "conditions": [{"condition": "minecraft:survives_explosion"}]}]})
N = {"cadre": ("Cubion", "Cubion"), "colis": ("Colis", "Parcel"), "etal": ("Étal", "Market stall"), "magasin": ("Magasin stellaire", "Stellar store"), "plateau": ("Plateau d'essai", "Test pad"), "tuyau": ("Tuyau", "Pipe"), "poteau": ("Poteau électrique", "Power pole"), "generateur": ("Générateur", "Generator"), "panneau": ("Panneau solaire", "Solar panel"), "bloc_batterie": ("Bloc batterie", "Battery bank"), "interrupteur": ("Interrupteur", "Power switch"), "lampe": ("Lampe", "Lamp"), "prise": ("Prise", "Outlet"), "anneau": ("Cadre de portail", "Portal frame"), "pupitre": ("Pupitre de portail", "Portal console")}
for k, (f, e) in N.items(): fr[f"block.nexus.{k}"] = f; en[f"block.nexus.{k}"] = e
for k, f, e in (("promeneur", "Tic", "Tic"), ("vaisseau", "Vaisseau", "Ship"), ("cubion_tuyau", "Cubion sur tuyau", "Pipe cubion")): fr[f"entity.nexus.{k}"] = f; en[f"entity.nexus.{k}"] = e
for k, f, e in (("key.categories.nexus", "Nexus", "Nexus"), ("key.nexus.zoom", "Voir de près", "Zoom"), ("key.nexus.quart", "Quart de tour (en main ou posé)", "Quarter turn (held or placed)"), ("key.nexus.regarder", "Regarder ce que j'ai en main", "Inspect held bion"), ("key.nexus.tenue", "Ma tenue : ses bions", "My suit: its bions"), ("key.nexus.faille", "Déchirer la réalité (tenue : la dernière destination)", "Tear reality open (held: last destination)"), ("key.nexus.rendus", "Rendus des univers : tout, sans shaders, aucun", "Universe visuals: all, no shaders, none"), ("itemGroup.nexus.univers", "Univers", "Universe"), ("key.nexus.univers1", "Univers : touche 1", "Universe: key 1"), ("key.nexus.univers2", "Univers : touche 2", "Universe: key 2"), ("key.nexus.univers3", "Univers : touche 3", "Universe: key 3"), ("nexus.configuration.ressentis", "Ressentis", "Feelings"), ("nexus.configuration.ressentis.tooltip", "Quand un univers change ce que tu vois et entends. TOUT. REDUITS : rien ne bouge, couleurs douces. SON_SEUL : le son seulement. AUCUN : jamais. Aussi : /ressentis", "When a universe alters what you see and hear. TOUT: all. REDUITS: nothing moves, soft colours. SON_SEUL: sound only. AUCUN: never. Also: /ressentis"), ("nexus.configuration.rendus", "Rendus des univers", "Universe visuals"), ("nexus.configuration.rendus.tooltip", "TOUT : ciel, brouillard, lumière et shaders. SANS_SHADERS : le rendu simple. AUCUN : comme le jeu de base.", "TOUT: sky, fog, light and shaders. SANS_SHADERS: simple visuals. AUCUN: like the base game.")): fr[k] = f; en[k] = e
import ruines; ruines.faire(js, D)
from minerais import faire; faire(js, sauver, A, D, fr, en, S)
js(A / "lang/fr_fr.json", fr); js(A / "lang/en_us.json", en)
print(len(list(S.rglob("*.*"))), "fichiers")
