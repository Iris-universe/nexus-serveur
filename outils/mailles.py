#!/usr/bin/env python3
"""Tire des VRAIS plans (STL des projets cubion et bions) les formes du jeu → mailles/ (OBJ en mm, Y en haut, centrés ; textures PNG).
  NOM.obj       : pour le décor, la même silhouette en très peu de triangles, avec la vraie pièce photographiée dessus sur ses 6 côtés
  NOM_main.obj  : pour la main et le gros plan, la vraie pièce allégée
À relancer seulement si un plan change (les résultats sont dans le dépôt) :  mailles.py [NOM…]
Il faut trimesh, manifold3d, fast_simplification, pillow. PLANS = dossier des projets (défaut ~/projets)."""
import os, subprocess, sys, tempfile
from pathlib import Path
import numpy as np, trimesh, fast_simplification
from PIL import Image
P = Path(os.environ.get("PLANS", Path.home() / "projets")); L = Path(os.environ.get("LABO", Path.home() / "idees/labo/tout-en-cubions-et-bions"))
SORTIE = Path(__file__).resolve().parent.parent / "mailles"; SORTIE.mkdir(exist_ok=True)
CORPS, COUVERCLE, ARETE, BLANC, ROUGE, ACIER, NOIR, OR = (74, 80, 100), (112, 120, 146), (92, 99, 124), (236, 238, 244), (226, 92, 62), (176, 182, 196), (40, 42, 52), (228, 184, 84)
ETAT = {"lampe": (255, 240, 205), "marche": (70, 220, 130), "essai": (255, 170, 60), "idee": (164, 148, 255)}
T = trimesh.transformations
ZY = T.rotation_matrix(-np.pi / 2, [1, 0, 0])           # plans : Z en haut → jeu : Y en haut
def tour(axe, deg): return T.rotation_matrix(np.radians(deg), axe)
def lire(f): return trimesh.load(f, force="mesh")
def peint(m, c): m = m.copy(); m.visual = trimesh.visual.ColorVisuals(m, face_colors=np.tile([*c, 255], (len(m.faces), 1))); return m
def boite(a, b): return trimesh.creation.box(bounds=[a, b])
def tube(r, z0, z1, n=16, x=0, y=0): m = trimesh.creation.cylinder(r, z1 - z0, sections=n); m.apply_translation([x, y, (z0 + z1) / 2]); return m
def off(f):
    """OFF avec couleurs par face (OpenSCAD)."""
    l = [x.split() for x in open(f)]; nv, nf = int(l[1][0]), int(l[1][1])
    m = trimesh.Trimesh(np.array(l[2:2 + nv], float), np.array([x[1:4] for x in l[2 + nv:2 + nv + nf]], int), process=False)
    m.visual = trimesh.visual.ColorVisuals(m, face_colors=np.array([[*x[4:7], 255] for x in l[2 + nv:2 + nv + nf]], int)); return m

# --- les pièces, montées depuis leurs plans ---------------------------------------------------------------------
def boitier(corps, couvercle, n):
    a, b = lire(corps), lire(couvercle); b.apply_transform(tour([1, 0, 0], 180)); b.apply_translation([0, n, n])   # le couvercle est imprimé retourné
    m = trimesh.util.concatenate([peint(a, CORPS), peint(b, COUVERCLE)]); m.apply_translation([-n / 2] * 3); m.apply_transform(ZY)
    m.apply_transform(tour([0, 1, 0], -90)); return m      # la prise (−X) regarde devant (−Z)
def en_bion(nom, *cartes):
    d = tempfile.mkdtemp(); subprocess.run([L / "en-bion", "faire", nom, *cartes, "--vers", d + "/x"], check=True, capture_output=True); return d + "/x/corps.stl", d + "/x/couvercle.stl"
def frame():
    a = lire(P / "cubion-pieces/stl/07-frame128-moitie.stl"); a.apply_translation([0, 0, -64]); b = a.copy(); b.apply_transform(tour([1, 0, 0], 180)); m = trimesh.util.concatenate([a, b]); m.apply_transform(ZY); return m
def cage():
    """La frame 128 : profilé en L (59→64 dehors, 56→61 dedans), feuillure de 3 pour les faces, goussets aux coins."""
    m = boite([-64] * 3, [64] * 3); trous = []
    for a in range(3):
        for r, e in ((56, 65), (59, None)):
            for s in ((1,) if e else (-1, 1)):
                lo, hi = [-r] * 3, [r] * 3; lo[a], hi[a] = (-65, 65) if e else ((61, 65) if s > 0 else (-65, -61)); trous.append(boite(lo, hi))
    trous.append(boite([-58] * 3, [58] * 3)); m = trimesh.boolean.difference([m, *trous]); return m
def devant(m):
    """Une face dessinée à plat (dessus = +Z) regarde devant, collée au côté du cubion."""
    m.apply_transform(tour([0, 1, 0], 180)); return m      # +Z → −Z
def face(stl, couleur, retourne=False):
    m = lire(stl); m.apply_translation([0, 0, -m.bounds[1][2]])
    if retourne: m.apply_transform(tour([1, 0, 0], 180)); m.apply_translation([0, 0, -m.bounds[1][2]])
    m = peint(m, couleur); m.apply_translation([0, 0, 64]); return devant(m)
def plaque(e=3): return boite([-58.7, -58.7, -64], [58.7, 58.7, -64 + e])
def bion_ir():
    """Le vrai boîtier : sa fenêtre d'émission regarde devant, l'œil et la prise sont derrière. Un fond sombre derrière les fenêtres."""
    m = boitier(P / "bion-ir/3d/bion-ir_boite.stl", P / "bion-ir/3d/bion-ir_couvercle.stl", 64); m.apply_transform(tour([0, 1, 0], -90)); return trimesh.util.concatenate([m, peint(boite([-28] * 3, [28] * 3), (58, 20, 34))])
def matrice(nom, stl, n, pas):
    """Une face en matrice LED, sa façade dehors. Devant les LED il n'y a que 0,2 mm de plastique : éteintes, on devine des ronds. Leur lumière est ajoutée par le jeu."""
    r = trimesh.util.concatenate([peint(tube(2.6, 63.9, 64.02, 12, x=(i - (n - 1) / 2) * pas, y=(j - (n - 1) / 2) * pas), (206, 210, 222)) for i in range(n) for j in range(n)]); m = lire(P / "face-led" / stl); c = (m.bounds[1][0] - m.bounds[0][0]) / 2
    # décor : 0,4 mm de moins autour, 0,2 mm devant, pour ne pas scintiller avec la frame où elle est clipsée
    v = trimesh.util.concatenate([face(P / "face-led" / stl, BLANC, True), devant(r)]); piece(nom, v, boite([-c + .4, -c + .4, -64.2], [c - .4, c - .4, -53.1]), 128, None, 128, 3200)
def dock():
    """Le vrai dock plat, sur un socle simplifié (l'électronique) : le tout fait 16 mm, et sa couronne est celle du connecteur."""
    m = lire(P / "cubion-pieces/stl/06-dock-plat.stl"); m.apply_translation([0, 0, 54.6]); c = m.triangles_center
    m.update_faces((np.hypot(c[:, 0], c[:, 1]) > 30.6) | (c[:, 2] < 56)); m = trimesh.util.concatenate([m, boite([-31, -31, 55], [31, 31, 63.98])])   # sans sa couronne : le mod la dessine
    return devant(trimesh.util.concatenate([peint(m, COUVERCLE), peint(boite([-64.75, -64.75, 48], [64.75, 64.75, 54.6]), NOIR)]))
def dock_simple(): return boite([-64.75, -64.75, -64], [64.75, 64.75, -48])   # sa couronne est le connecteur, dessiné par le mod
def tuyau_vrai(cadre=True):
    d = tempfile.mkdtemp() + "/m.off"; subprocess.run(["openscad", "-o", d, "-D", "TAILLE=128", "-D", 'MOTEUR="nema"', "-D", 'piece="montage"', P / "cubion-tuyau/vision/face-bague.scad"], check=True, capture_output=True)
    m = off(d); m.apply_translation([0, 0, 61]); return trimesh.util.concatenate([devant(m), *([peint(frame(), ARETE)] if cadre else [])])
def face_tuyau(m, miroir):
    """La face A du vrai plan ; la B est son image dans un miroir (gauche ↔ droite), en bleu."""
    if miroir:
        c = m.visual.face_colors.copy(); r = c[:, 0].astype(int) > c[:, 2].astype(int) + 40; or_ = r & (c[:, 1] > 150) & (c[:, 2] < 100); c[r & ~or_] = c[r & ~or_][:, [2, 1, 0, 3]]
        V = m.vertices * [-1, 1, 1]; m = trimesh.Trimesh(V, m.faces[:, ::-1], process=False); m.visual = trimesh.visual.ColorVisuals(m, face_colors=c)
    return m
def tuyau_simple(cadre=True):
    """Les mêmes volumes que la face NEMA 17 de 128 (vision/face-bague.scad), en primitives."""
    l = []
    def mets(m, c): m.apply_translation([0, 0, 61]); l.append(peint(devant(m), c))
    trou = tube(41, -1, 4, 16); mets(trimesh.boolean.difference([boite([-58.7, -58.7, 0], [58.7, 58.7, 3]), trou]), ROUGE)
    creux = tube(17.6, -1, 60, 12)
    mets(trimesh.boolean.difference([trimesh.util.concatenate([tube(40, 0, 45, 16)]), creux]), (232, 120, 96)); mets(trimesh.boolean.difference([tube(53, 45, 56, 24), creux.copy()]), (240, 138, 112))
    for x, y in ((-55.5, -16.5), (-16.5, -55.5), (-52, -52)): mets(tube(6, 3, 57, 6, x, y), (170, 62, 44))
    mets(boite([-63.5, -63.5, 57], [-18.5, -18.5, 61]), (150, 44, 40)); mets(boite([-63.4, -63.4, 61], [-21.1, -21.1, 109]), NOIR); mets(boite([-63.4, -63.4, 66], [-21.1, -21.1, 104]), (58, 62, 74)); mets(tube(8.4, 43, 57, 8, -42, -42), OR)
    return trimesh.util.concatenate([*([peint(cage(), ARETE)] if cadre else []), *l])

# --- photo d'une pièce sur ses six côtés --------------------------------------------------------------------------
VUES = {"n": ((-1, 0, 0), (0, 1, 0), (0, 0, -1)), "s": ((1, 0, 0), (0, 1, 0), (0, 0, 1)), "e": ((0, 0, -1), (0, 1, 0), (1, 0, 0)), "w": ((0, 0, 1), (0, 1, 0), (-1, 0, 0)), "u": ((1, 0, 0), (0, 0, -1), (0, 1, 0)), "d": ((1, 0, 0), (0, 0, 1), (0, -1, 0))}
def photo(m, v, t, n):
    B = np.array(VUES[v], float); p = m.vertices @ B.T; q = (p[:, :2] / t + .5) * n; q[:, 1] = n - q[:, 1]
    z = np.full((n, n), -1e9); nor = np.zeros((n, n)); col = np.zeros((n, n, 3)); C = m.visual.face_colors[:, :3]; N = m.face_normals @ B[2]
    for i, f in enumerate(m.faces):
        if N[i] < 0.02: continue
        a, b, c = q[f]; x0, y0 = np.maximum(np.floor(np.min([a, b, c], 0) - .5), 0).astype(int); x1, y1 = np.minimum(np.ceil(np.max([a, b, c], 0) + .5), n).astype(int)
        if x1 <= x0 or y1 <= y0: continue
        X, Y = np.meshgrid(np.arange(x0, x1) + .5, np.arange(y0, y1) + .5); d = (b[1] - c[1]) * (a[0] - c[0]) + (c[0] - b[0]) * (a[1] - c[1])
        if abs(d) < 1e-9: continue
        u = ((b[1] - c[1]) * (X - c[0]) + (c[0] - b[0]) * (Y - c[1])) / d; w = ((c[1] - a[1]) * (X - c[0]) + (a[0] - c[0]) * (Y - c[1])) / d; k = 1 - u - w
        Z = u * p[f[0], 2] + w * p[f[1], 2] + k * p[f[2], 2]; s = z[y0:y1, x0:x1]; ok = (u > -1e-6) & (w > -1e-6) & (k > -1e-6) & (Z > s)
        s[ok] = Z[ok]; nor[y0:y1, x0:x1][ok] = N[i]; col[y0:y1, x0:x1][ok] = C[i]
    haut = z.max(); prof = np.clip(haut - z, 0, 40); o = (.62 + .38 * nor) * (1 - .55 * np.minimum(prof / 10, 1)); g = np.zeros_like(z)
    for a, s in ((0, 1), (0, -1), (1, 1), (1, -1)): g = np.maximum(g, np.roll(z, s, a) - z)     # arêtes : l'ombre du bord plus haut
    g[z < -1e8] = 0; o = o * np.where(g > .25, .72, 1); im = np.clip(col * o[..., None], 0, 255); im[z < -1e8] = np.array(CORPS) * .35
    return im
def temoin(im, c, on, t):
    """Le voyant de la pièce, à la couleur de son état dans la vraie vie."""
    n = im.shape[0]; Y, X = np.mgrid[0:n, 0:n] + .5; r = np.hypot(X - n * .9, Y - n * .1) / n * t; im = im.copy(); c = np.array(c, float)
    if on: im = np.clip(im * .9 + c * .22, 0, 255); h = np.clip(1 - r / (t * .22), 0, 1)[..., None]; im = im * (1 - h * .7) + c * h * .7
    im[r < t * .035] = np.minimum(c * 1.1 + 20, 255) if on else c * .75
    return im
def image(a, f): Image.fromarray(np.uint8(np.clip(a, 0, 255))).save(SORTIE / (f + ".png"), optimize=True)

# --- écriture --------------------------------------------------------------------------------------------------------
def quads(V, F):
    """Recolle les triangles deux par deux quand ils sont dans le même plan : deux fois moins à dessiner."""
    from collections import defaultdict
    ar = defaultdict(list); N = [np.cross(V[f[1]] - V[f[0]], V[f[2]] - V[f[0]]) for f in F]; N = [n / (np.linalg.norm(n) or 1) for n in N]
    for i, f in enumerate(F):
        for k in range(3): ar[frozenset((f[k], f[(k + 1) % 3]))].append(i)
    pris, l = set(), []
    def essai(i, e):
        for j in ar[e]:
            if j == i or j in pris or N[i] @ N[j] < .9999: continue
            a, b = tuple(e); o = next(x for x in F[i] if x not in e); p = next(x for x in F[j] if x not in e); k = list(F[i]).index(o); q = [o, F[i][(k + 1) % 3], p, F[i][(k + 2) % 3]]
            if all(np.cross(V[q[(s + 1) % 4]] - V[q[s]], V[q[(s + 2) % 4]] - V[q[(s + 1) % 4]]) @ N[i] > 1e-6 for s in range(4)): return j, q
    ordre = sorted(range(len(F)), key=lambda i: -max(np.linalg.norm(V[F[i][k]] - V[F[i][(k + 1) % 3]]) for k in range(3)))
    for i in ordre:
        if i in pris: continue
        f = F[i]; es = sorted((frozenset((f[k], f[(k + 1) % 3])) for k in range(3)), key=lambda e: -np.linalg.norm(np.subtract(*[V[x] for x in e])))
        r = next((r for e in es if (r := essai(i, e))), None); pris.add(i)
        if r: pris.add(r[0]); l.append(r[1])
        else: l.append(list(f))
    return l
def ecrire(nom, m, t, mat):
    """mat(face) → nom de matière ; UV = projection sur la vue dominante, dans un cube de t mm."""
    m = m.copy(); m.merge_vertices(merge_tex=True, merge_norm=True); V = m.vertices; o = [f"# {nom} : mm, Y en haut, centré", f"mtllib {nom}.mtl"]; vt, groupes = {}, {}
    parc = {}
    for i, f in enumerate(m.faces): (len(set(f)) == 3 and m.area_faces[i] > 1e-5) and parc.setdefault(mat(m, i), []).append(tuple(f))
    for x in V: o.append("v %.3f %.3f %.3f" % tuple(x))
    lignes, nq = [], 0
    for k, F in parc.items():
        lignes.append("usemtl " + k)
        for q in quads(V, F):
            n = np.cross(V[q[1]] - V[q[0]], V[q[2]] - V[q[1]]); v = max(VUES, key=lambda v: n @ np.array(VUES[v][2])); B = np.array(VUES[v], float); s = []
            for x in q:
                p = tuple(np.clip((B[:2] @ V[x]) / t + .5, .002, .998).round(4)); s.append(f"{x + 1}/{vt.setdefault(p, len(vt) + 1)}")
            lignes.append("f " + " ".join(s)); nq += 1
    o += ["vt %.4f %.4f" % p for p in vt]; (SORTIE / (nom + ".obj")).write_text("\n".join(o + lignes) + "\n"); return nq
def vue_de(m, i): n = m.face_normals[i]; return max(VUES, key=lambda v: n @ np.array(VUES[v][2]))
def allege(m, n):
    m = m.copy(); m.merge_vertices()
    if len(m.faces) <= n: return m
    l, C, k = [], m.visual.face_colors, n / len(m.faces)
    for c in np.unique(C, axis=0):       # couleur par couleur : les limites restent nettes
        a = m.submesh([np.where((C == c).all(1))[0]], append=True, repair=False); a.merge_vertices()
        if len(a.faces) > 60: v, f = fast_simplification.simplify(a.vertices.astype("f4"), a.faces.astype("i4"), target_count=max(40, int(len(a.faces) * k))); a = trimesh.Trimesh(v, f, process=False)
        l.append(peint(a, c[:3]))
    return trimesh.util.concatenate(l)
def par_couleur(nom):
    def f(m, i): return "c%02x%02x%02x" % tuple(m.visual.face_colors[i][:3])
    return f
def piece(nom, vrai, simple, t, etat, n=64, detail=1400, projete=True):
    if projete:
        for v in VUES:
            im = photo(vrai, v, t, n)
            if etat is None:   # une plaque blanche : autour de la photo, du blanc aussi, sinon le bord sombre se voit
                im[(im == np.array(CORPS) * .35).all(2)] = np.array(BLANC) * .92; image(im if v in "ns" else np.full_like(im, 1) * np.array(BLANC) * .92, f"{nom}_{v}"); continue
            for s, on in (("", 0), ("_on", 1)): image(temoin(im, ETAT[etat], on, t) if v == "n" else (im * (.92 if etat != "lampe" else .5) + np.array(ETAT[etat]) * (.16 if etat != "lampe" else .5) if on else im), f"{nom}_{v}{s}")
        a = ecrire(nom, simple, t, vue_de); b = ecrire(nom + "_main", allege(vrai, detail), t, vue_de)
    else: a = ecrire(nom, simple, t, par_couleur(nom)); b = ecrire(nom + "_main", allege(vrai, detail), t, par_couleur(nom))
    print(f"{nom:16} vrai {len(vrai.faces):6} triangles → décor {a:4} faces, main {b:5}", flush=True)
def cube(n): return boite([-n / 2] * 3, [n / 2] * 3)
def deux_batteries():
    m = face(P / "cubion-pieces/stl/04-plaque128.stl", CORPS); return trimesh.util.concatenate([m, *[peint(boite([x, -26, -61], [x + 32, 26, -52]), BLANC) for x in (-34, 2)]])
def hologramme():
    """Un écran rond couché dans la face, et une pyramide de plexi renversée devant : on n'en voit que les arêtes. Dessinée ici, pas de vrai plan."""
    P4 = [(1, 1), (1, -1), (-1, -1), (-1, 1)]; barre = lambda a, b, r=.9: trimesh.creation.cylinder(r, segment=[a, b], sections=5)
    l = [peint(boite([-58.7, -58.7, 52.2], [58.7, 58.7, 60]), NOIR), peint(trimesh.boolean.difference([boite([-58.7, -58.7, 60], [58.7, 58.7, 63.8]), tube(47, 59, 65, 32)]), CORPS), peint(tube(46, 60, 61, 32), (16, 44, 60)), peint(tube(12, 61, 61.6, 20), (64, 208, 226))]
    for i, (a, b) in enumerate(P4): c, d = P4[(i + 1) % 4]; l += [peint(barre([10 * a, 10 * b, 62], [52 * a, 52 * b, 122]), (150, 226, 240)), peint(barre([52 * a, 52 * b, 122], [52 * c, 52 * d, 122]), (150, 226, 240))]
    return devant(trimesh.util.concatenate(l))
def nid(vrai):
    """Un cubion fermé : la frame, six plaques, un anneau qui luit devant."""
    p = peint(lire(P / "cubion-pieces/stl/04-plaque128.stl"), (58, 63, 82)); p.apply_translation([0, 0, 61]); l = [peint(frame(), ARETE)] if vrai else []
    for r in (tour([0, 1, 0], a) for a in (0, 90, 180, 270)): q = p.copy(); q.apply_transform(r); l.append(q)
    for a in (90, -90): q = p.copy(); q.apply_transform(tour([1, 0, 0], a)); l.append(q)
    a = trimesh.creation.annulus(30, 40, 1.5, sections=24); a.apply_translation([0, 0, 64 - .7]); l.append(devant(peint(a, (255, 154, 61)))); return trimesh.util.concatenate(l)
def tuyaux():
    """Tuyau Ø35 rond : 1 m droit, coude, T, croix (pour les autres jeux ; Minecraft les calcule lui-même)."""
    def bras(d): a = tube(17.5, 0, 512, 12); a.apply_transform(trimesh.geometry.align_vectors([0, 0, 1], d)); return a
    X, Y, Z = np.eye(3)
    for n, ds in (("tuyau_droit", (Z, -Z)), ("tuyau_te", (Z, -Z, X)), ("tuyau_croix", (Z, -Z, X, -X))):
        m = peint(trimesh.boolean.union([bras(d) for d in ds]), ACIER); ecrire(n, m, 1024, par_couleur(n))
    c = trimesh.creation.revolve([[96 + 17.5 * np.cos(a), 17.5 * np.sin(a)] for a in np.linspace(0, 2 * np.pi, 13)], angle=np.pi / 2, sections=6); c.apply_translation([-96, -96, 0]); a = bras(X); a.apply_translation([0, 0, 0])
    def bout(d): t = tube(17.5, 96, 512, 12); t.apply_transform(trimesh.geometry.align_vectors([0, 0, 1], d)); return t
    ecrire("tuyau_coude", peint(trimesh.util.concatenate([c, bout(-X), bout(-Y)]), ACIER), 1024, par_couleur("")); print("tuyaux")
A = {
 "tuyaux": lambda n: tuyaux(),
 "nid": lambda n: piece(n, nid(True), cube(128), 128, "marche", 128),
 "bion_interface": lambda n: piece(n, boitier(L / "bion32-interface-corps.stl", L / "bion32-interface-couvercle.stl", 32), cube(32), 32, "marche"),
 "bion_gyro": lambda n: piece(n, boitier(*en_bion("gyro", "xiao-s3", "gy521"), 32), cube(32), 32, "idee"),
 "bion_micro": lambda n: piece(n, boitier(*en_bion("micro", "xiao-s3", "micro:36x15x12"), 48), cube(48), 48, "idee"),
 "bion_nfc": lambda n: piece(n, boitier(*en_bion("nfc", "xiao-s3", "pn532"), 64), cube(64), 64, "idee", 128),
 "bion_radio": lambda n: piece(n, boitier(L / "bion-radio-corps.stl", L / "bion-radio-couvercle.stl", 64), cube(64), 64, "essai", 128),
 "bion_ir": lambda n: piece(n, bion_ir(), cube(64), 64, "essai", 128),
 "bion_lumiere": lambda n: piece(n, boitier(L / "bion32-lumiere-corps.stl", L / "bion32-lumiere-couvercle.stl", 32), cube(32), 32, "lampe"),
 "face_rgb": lambda n: piece(n, face(L.parent / "une-face-rgb/face-rgb-cube-face.stl", BLANC), plaque(), 128, "essai", 128),
 "face_matrice": lambda n: matrice(n, "matrice-rgb-5mm-8x8.stl", 8, 7.75),
 "face_matrice_16": lambda n: matrice(n, "matrice-5mm-16x16.stl", 16, 7.5),
 "dock": lambda n: piece(n, dock(), dock_simple(), 128, "essai", 128, 2600),
 "face_hologramme": lambda n: piece(n, hologramme(), hologramme(), 128, "idee", detail=9000, projete=False),
 "face_batterie": lambda n: piece(n, deux_batteries(), trimesh.util.concatenate([plaque(), *[boite([x, -26, -61], [x + 32, 26, -52]) for x in (-34, 2)]]), 128, "idee", 128),
 "cubion": lambda n: piece(n, peint(frame(), ARETE), peint(cage(), ARETE), 128, "marche", detail=2600, projete=False),
 "face_tuyau_a": lambda n: piece(n, face_tuyau(tuyau_vrai(False), False), face_tuyau(tuyau_simple(False), False), 128, "essai", detail=4000, projete=False),
 "face_tuyau_b": lambda n: piece(n, face_tuyau(tuyau_vrai(False), True), face_tuyau(tuyau_simple(False), True), 128, "essai", detail=4000, projete=False),
 "cubion_tuyau": lambda n: piece(n, tuyau_vrai(), tuyau_simple(), 128, "essai", detail=5000, projete=False),
}
if __name__ == "__main__":
    for k in sys.argv[1:] or A: A[k](k)
