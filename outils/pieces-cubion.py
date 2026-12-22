#!/usr/bin/env python3
"""Les pièces d'un cubion 128 et leurs accroches, depuis les vrais plans (cubion-pieces/stl), écrites dans un univers.
  pieces-cubion.py DOSSIER_STL DOSSIER_UNIVERS
Chaque pièce : une forme légère pour le décor, une fine pour la main, et où elle se monte. Repère : mm depuis le coin, Y en haut, nord = z 0.
À relancer quand un plan change. Même environnement que piece.py."""
import sys
from multiprocessing import Pool
from pathlib import Path
import numpy as np, piece
if len(sys.argv) != 3: raise SystemExit(__doc__)
STL, U = Path(sys.argv[1]), sys.argv[2]
def p(type, x, y, z, vers): return {"type": type, "ou": [x, y, z], "vers": vers}
COTES = {"nord": (0, 0, -1), "sud": (0, 0, 1), "est": (1, 0, 0), "ouest": (-1, 0, 0), "haut": (0, 1, 0), "bas": (0, -1, 0)}
# largeurs paires : le milieu tombe sur un mm entier, donc le bion reste pile au centre
# nom : (plan, tours, couleur, nom affiché, état, effet, montage). Un joint a deux noms, un par sens : on peut commencer par le bion ou par la frame.
PIECES = {
 "demi-frame": ("07-frame128-moitie", [], "#8f98b4", "Demi-frame 128", "essai", "Deux font un cubion : pose l'une, clipse l'autre dessus.",
   {"accroches": [p("feuillure-128", 64, 3, 64, "bas"), p("jonction-128", 64, 64, 64, "haut")], "prises": [p("jonction-128", 64, 64, 64, "haut")], "creux": True, "fait": "cubion"}),
 "plaque-128": ("04-plaque128", ["x90"], "#707896", "Plaque 128", "essai", "La face d'un cubion : elle se clipse dans la frame.",
   {"accroches": [p("vis-128", 59, 59, 3, "sud")], "prises": [p("feuillure-128", 59, 59, 3, "sud"), p("dos-128", 59, 59, 3, "sud")]}),
 "pyramide-128": ("03-corps-pyramide128-vide", [], "#e25c3e", "Pyramide 128", "essai", "Va au dos d'une plaque 128, et porte la plaque 64.",
   {"accroches": [p("vis-64", 56, .6, 56, "bas"), p("dos-128", 56, 23, 56, "haut")], "prises": [p("vis-128", 56, 23, 56, "haut"), p("dos-64", 56, .6, 56, "bas")]}),
 "plaque-64": ("02-plaque64-motif", [], "#e07a2c", "Plaque 64 à motif", "essai", "Au bout d'une pyramide : le bion s'y aimante.",
   {"accroches": [p("motif-64", 39, 6.6, 39, "haut"), p("dos-64", 39, 0, 39, "bas")], "prises": [p("vis-64", 39, 0, 39, "bas"), p("motif-64", 39, 6.6, 39, "haut")]}),
 "dock-plat": ("06-dock-plat", [], "#4a5064", "Dock plat", "essai", "On y aimante un bion ou une face : au mur, au plafond, sur une table.",
   {"accroches": [p("motif-64", 65, 9.4, 65, "haut")], "prises": [p("motif-64", 65, 9.4, 65, "haut")]}),
}
def faire(nom):
    if nom == "bion-64": return bion()
    stl, tours, couleur, titre, etat, effet, montage = PIECES[nom]; m, t = piece.lire(STL / f"{stl}.stl", tours); t[[0, 2] if not tours else [0, 1]] += t[[0, 2] if not tours else [0, 1]] % 2; g = lambda pas: piece.grille(m, pas)
    return finir(nom, g, m.extents, t, couleur, titre, etat, effet, montage)
def bion():
    """Six faces vissées : un cœur sombre, et par-dessus le dessin de la couronne, creux de 2,2 mm. Les dents dépassent en vrai de 2 mm ; ici elles sont au ras, en orange."""
    m, _ = piece.lire(STL / "01-face-bion64.stl"); c = 2.2
    def forme(pas, max):
        n = round(64 / pas); g, k = piece.grille(m, .85); y = lambda h: min(g.shape[1] - 1, int(h / k[1])); ici = (np.arange(n) + .5) * 64 / n
        ech = np.ix_((ici / k[0]).astype(int), (ici / k[2]).astype(int)); plan, dents = g[:, y(9.4), :][ech], g[:, y(11.3), :][ech]; l = []
        for masque, coul in ((plan & ~dents, "#c9d2ea"), (dents, "#e07a2c")):
            for a, _, b, A, _, B in piece.boites(masque[:, None, :], 999): l.append((a * 64 / n, b * 64 / n, A * 64 / n, B * 64 / n, coul))
        if len(l) * 6 + 1 > max: return None
        o = [[c, c, c, 64 - c, 64 - c, 64 - c, "#4a5064"]]
        for axe in range(3):
            u, v = [k for k in range(3) if k != axe]
            for bas in (0, 1):
                for a, b, A, B, coul in l:
                    # chaque arête du cube n'appartient qu'à un côté
                    r = [0.] * 6; r[axe], r[axe + 3] = (0, c) if bas else (64 - c, 64)
                    for k, p, q in ((u, a, A), (v, b, B)): e = c if k < axe else 0; r[k], r[k + 3] = np.clip(p, e, 64 - e), np.clip(q, e, 64 - e)
                    if all(r[k + 3] - r[k] > .05 for k in range(3)): o.append([*(round(float(x), 1) for x in r), coul])
        return o
    def tient(max, pas):
        while True:
            l = forme(pas, max)
            if l: return l, pas
            pas *= 1.08
    a = [p("motif-64", *(32 + 32 * k for k in d), v) for v, d in COTES.items()]
    return finir("bion-64", None, None, np.array([64, 64, 64]), None, "Bion 64", "essai", "Le cœur du cubion : six faces à motif, tout s'y aimante.", {"accroches": a, "prises": a}, ["bion"], *[tient(110, 4.)] * 2)
def epais(g):
    """Pour le décor : une paroi fine reste visible, elle prend toute l'épaisseur d'un petit cube."""
    def f(pas):
        x, c = g(pas / 3); n = -(-np.array(x.shape) // 3); y = np.zeros(n * 3, bool); y[tuple(slice(k) for k in x.shape)] = x
        return y.reshape(n[0], 3, n[1], 3, n[2], 3).mean((1, 3, 5)) >= .3, c * 3
    return f
def finir(nom, g, etendue, t, couleur, titre, etat, effet, montage, etiquettes=(), leger=None, fin=None):
    leger, a = leger or piece.simplifier(epais(g), etendue, t, couleur, 60, 2.); fin, b = fin or piece.simplifier(g, etendue, t, couleur, 230, 1.)
    f = piece.ecrire(U, nom, {"nom": titre, "etat": etat, "mm": t.tolist(), "effet": effet, "etiquettes": list(etiquettes), **montage, "boites": leger, **({} if fin is leger else {"detail": fin})})
    return f"✓ {nom} : {t.tolist()} mm, {len(leger)} boîtes (pas {a:.1f}) + {len(fin)} en main (pas {b:.1f}), {f.stat().st_size} octets"
if __name__ == "__main__":
    with Pool(3) as q: print(*q.imap(faire, [*PIECES, "bion-64"]), sep="\n")
