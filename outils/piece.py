#!/usr/bin/env python3
"""Un vrai plan (STL en mm, Z en haut) → une pièce d'univers (JSON de boîtes colorées), sans toucher au mod.
  piece.py FICHIER.stl DOSSIER_UNIVERS nom "Nom affiché" [--couleur "#3a3e4a"] [--tourner x90] [--etat marche|essai|idee] [--effet "texte"] [--leger 40]
La forme est mise en petits cubes puis regroupée en 256 boîtes au plus : le pas grossit jusqu'à ce que ça tienne.
Il faut trimesh et scipy (le même environnement que mailles.py)."""
import argparse, json
from pathlib import Path
import numpy as np, trimesh
T = trimesh.transformations
def lire(stl, tours=()):
    """Le maillage, Y en haut, son coin en 0. Rend aussi sa taille en mm entiers."""
    m = trimesh.load(stl, force="mesh")
    for t in ["x-90", *tours]: m.apply_transform(T.rotation_matrix(np.radians(float(t[1:])), {"x": [1, 0, 0], "y": [0, 1, 0], "z": [0, 0, 1]}[t[0]]))
    m.apply_translation(-m.bounds[0]); return m, np.ceil(m.extents - 1e-3).astype(int)
def grille(m, pas):
    """Plein ou vide au centre de chaque petit cube : on compte les faces traversées par un rayon vertical, avec un léger décalage contre les arêtes."""
    n = np.maximum(1, np.round(m.extents / pas).astype(int)); c = m.extents / n; g = np.zeros(n, bool); t = m.triangles
    X = (np.arange(n[0]) + .5) * c[0] + 1.3e-4; Z = (np.arange(n[2]) + .5) * c[2] + 1.7e-4; Y = (np.arange(n[1]) + .5) * c[1]
    lo, hi = t.min(1), t.max(1); coupe = np.zeros((n[0], n[2], n[1] + 1), int)
    for (p, q, r), l, h in zip(t, lo, hi):
        d = (q[0] - p[0]) * (r[2] - p[2]) - (r[0] - p[0]) * (q[2] - p[2])
        if abs(d) < 1e-9: continue
        i = np.nonzero((X >= l[0]) & (X <= h[0]))[0]; k = np.nonzero((Z >= l[2]) & (Z <= h[2]))[0]
        if not len(i) or not len(k): continue
        x, z = np.meshgrid(X[i], Z[k], indexing="ij"); u = ((x - p[0]) * (r[2] - p[2]) - (r[0] - p[0]) * (z - p[2])) / d; v = ((q[0] - p[0]) * (z - p[2]) - (x - p[0]) * (q[2] - p[2])) / d
        ok = (u >= 0) & (v >= 0) & (u + v <= 1); y = p[1] + u * (q[1] - p[1]) + v * (r[1] - p[1])
        for e, f in zip(*np.nonzero(ok)): coupe[i[e], k[f], np.searchsorted(Y, y[e, f])] += 1
    return (np.cumsum(coupe, 2)[:, :, :-1] % 2 == 1).transpose(0, 2, 1), c
def boites(g, max=256):
    g = g.copy(); l = []
    while g.any():
        x, y, z = np.argwhere(g)[0]; X, Y, Z = x + 1, y + 1, z + 1; bouge = True
        while bouge:
            bouge = False
            if X < g.shape[0] and g[X, y:Y, z:Z].all(): X += 1; bouge = True
            if Z < g.shape[2] and g[x:X, y:Y, Z].all(): Z += 1; bouge = True
            if Y < g.shape[1] and g[x:X, Y, z:Z].all(): Y += 1; bouge = True
        g[x:X, y:Y, z:Z] = False; l.append((x, y, z, X, Y, Z))
        if len(l) > max: return None
    return l
def simplifier(cubes, etendue, taille, couleur, max=256, pas=1.):
    """cubes(pas) → (plein ou vide, côté des petits cubes) ; le pas grossit jusqu'à tenir en `max` boîtes."""
    k = taille / etendue
    while True:
        g, c = cubes(pas); l = boites(g, max) if g.any() else None
        if l: return [[*(round(float(v), 1) for v in np.minimum(np.array(b[:3]) * c * k, taille)), *(round(float(v), 1) for v in np.minimum(np.array(b[3:]) * c * k, taille)), couleur] for b in l], pas
        pas *= 1.15
        if pas > etendue.max(): raise SystemExit("✗ forme illisible (maillage ouvert ?)")
def ecrire(univers, nom, d):
    f = Path(univers) / "pieces" / f"{nom}.json"; f.parent.mkdir(parents=True, exist_ok=True); f.write_text(json.dumps(d, ensure_ascii=False) + "\n"); return f
if __name__ == "__main__":
    a = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    a.add_argument("stl"); a.add_argument("univers"); a.add_argument("id"); a.add_argument("nom")
    a.add_argument("--couleur", default="#3a3e4a"); a.add_argument("--tourner", action="append", default=[]); a.add_argument("--etat", default="idee"); a.add_argument("--effet", default="")
    a.add_argument("--leger", type=int, default=0, metavar="N", help="N boîtes au plus dans le décor, la forme fine reste pour la pièce en main")
    o = a.parse_args(); m, taille = lire(o.stl, o.tourner)
    if taille.max() > 1024: raise SystemExit(f"✗ {taille.max()} mm : 1024 au plus")
    fin, pas = simplifier(lambda p: grille(m, p), m.extents, taille, o.couleur, pas=max(1., m.extents.max() / 96))
    d = {"nom": o.nom, "etat": o.etat, "mm": taille.tolist(), "effet": o.effet, "etiquettes": [], "boites": fin}
    if o.leger and len(fin) > o.leger: d["boites"], _ = simplifier(lambda p: grille(m, p), m.extents, taille, o.couleur, o.leger, pas); d["detail"] = fin
    f = ecrire(o.univers, o.id, d)
    print(f"✓ {f} : {taille.tolist()} mm, {len(d['boites'])} boîtes, pas de {pas:.1f} mm, {f.stat().st_size} octets")
