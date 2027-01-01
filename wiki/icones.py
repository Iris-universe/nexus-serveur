"""Un petit moteur de dessin, sans carte graphique : une scène de formes posées → une image (peintre avec tampon de profondeur, numpy)."""
import numpy as np
from PIL import Image
V = np.array([-.62, .52, -.80]); V /= np.linalg.norm(V)            # d'où on regarde : le devant (nord), un côté, le dessus
D = np.cross(V, [0, 1, 0]); D /= -np.linalg.norm(D); H = np.cross(V, D); H = H if H[1] > 0 else -H
FACES = [((0, 1, 2, 3), (0, 0, -1), .86), ((5, 4, 7, 6), (0, 0, 1), .8), ((4, 0, 3, 7), (-1, 0, 0), .64), ((1, 5, 6, 2), (1, 0, 0), .64), ((3, 2, 6, 7), (0, 1, 0), 1.06), ((4, 5, 1, 0), (0, -1, 0), .5)]
def rvb(c): return [int(c[i:i + 2], 16) for i in (1, 3, 5)]
def polygones(posees, images, on=True):
    """posees : [(forme, rotation 3x3, milieu en mm)] → listes de (points, couleur ou image, uv, clarté)"""
    for f, R, o in posees:
        R = np.array(R, float); o = np.array(o, float)
        for b in f["b"]:
            x0, y0, z0, x1, y1, z1 = b[:6]; c = np.array([[x0, y0, z0], [x1, y0, z0], [x1, y1, z0], [x0, y1, z0], [x0, y0, z1], [x1, y0, z1], [x1, y1, z1], [x0, y1, z1]]) @ R.T + o
            for ix, n, l in FACES:
                m = R @ n
                if m @ V <= 1e-6: continue
                yield c[list(ix)], rvb(b[6]), None, 1.15 if b[7] == 1 and on else clarte(m)
        for m in f["m"]:
            p = np.array(m["p"], float).reshape(-1, 3, 3) @ R.T + o; u = np.array(m["u"], float).reshape(-1, 3, 2) if m.get("u") and m["t"] else None
            for i, t in enumerate(p):
                n = np.cross(t[1] - t[0], t[2] - t[0]); l = np.linalg.norm(n)
                if l < 1e-9: continue
                n /= l
                yield t, images[m["t"]] if u is not None else rvb(m["c"]), None if u is None else u[i], 1.1 if m.get("e") else clarte(n if n @ V > 0 else -n)
def clarte(n): return .5 + .56 * max(0, n[1]) + (.36 * abs(n[2]) + .16 * abs(n[0])) * (1 if n[1] >= -.5 else .4)
def dessiner(posees, images, cote=192, marge=.06, ss=2, on=True, cadre=None):
    images = {k: np.asarray(v) for k, v in images.items()}
    P = list(polygones(posees, images, on))
    if not P: return Image.new("RGBA", (cote, cote))
    A = np.vstack([p for p, *_ in P]); X, Y = A @ D, A @ H; S = cote * ss
    L, Ht = (S, S) if not cadre else (cadre[0] * ss, cadre[1] * ss)
    k = min(L * (1 - 2 * marge) / max(np.ptp(X), 1e-6), Ht * (1 - 2 * marge) / max(np.ptp(Y), 1e-6)); cx, cy = (X.min() + X.max()) / 2, (Y.min() + Y.max()) / 2
    im = np.zeros((Ht, L, 4), np.float32); z = np.full((Ht, L), -1e18)
    for p, c, uv, l in P:
        q = np.stack([(p @ D - cx) * k + L / 2, Ht / 2 - (p @ H - cy) * k], 1); d = p @ V
        for tri in ((0, 1, 2), (0, 2, 3)) if len(p) == 4 else ((0, 1, 2),):
            a, b, e = q[list(tri)]; det = (b[0] - a[0]) * (e[1] - a[1]) - (e[0] - a[0]) * (b[1] - a[1])
            if abs(det) < 1e-9: continue
            x0, x1 = max(int(min(a[0], b[0], e[0])), 0), min(int(max(a[0], b[0], e[0])) + 2, L); y0, y1 = max(int(min(a[1], b[1], e[1])), 0), min(int(max(a[1], b[1], e[1])) + 2, Ht)
            if x0 >= x1 or y0 >= y1: continue
            gx, gy = np.arange(x0, x1) + .5, (np.arange(y0, y1) + .5)[:, None]
            w1 = ((gx - a[0]) * (e[1] - a[1]) - (e[0] - a[0]) * (gy - a[1])) / det; w2 = ((b[0] - a[0]) * (gy - a[1]) - (gx - a[0]) * (b[1] - a[1])) / det; w0 = 1 - w1 - w2
            t = [d[i] for i in tri]; zz = w0 * t[0] + w1 * t[1] + w2 * t[2]; ok = (w0 >= -1e-4) & (w1 >= -1e-4) & (w2 >= -1e-4) & (zz > z[y0:y1, x0:x1] + 1e-4)
            if not ok.any(): continue
            if uv is None: v = np.array([*[min(255, x * l) for x in c], 255], np.float32); im[y0:y1, x0:x1][ok] = v
            else:
                T = c; h, w = T.shape[:2]; s = w0[..., None] * uv[tri[0]] + w1[..., None] * uv[tri[1]] + w2[..., None] * uv[tri[2]]
                px = T[np.clip(((1 - s[..., 1]) * h).astype(int), 0, h - 1), np.clip((s[..., 0] * w).astype(int), 0, w - 1)].astype(np.float32); ok &= px[..., 3] > 100
                px = np.concatenate([np.minimum(255, px[..., :3] * l), np.full(px.shape[:2] + (1,), 255, np.float32)], 2); im[y0:y1, x0:x1][ok] = px[ok]
            z[y0:y1, x0:x1][ok] = zz[ok]
    im[..., :3] *= im[..., 3:] / 255; r = im.reshape(Ht // ss, ss, L // ss, ss, 4).mean((1, 3)); a = r[..., 3:]; r[..., :3] = np.divide(r[..., :3] * 255, a, out=np.zeros_like(r[..., :3]), where=a > 0)
    return Image.fromarray(r.clip(0, 255).astype(np.uint8), "RGBA")
