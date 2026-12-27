#!/usr/bin/env python3
"""tir.py [DOSSIER] : le même combat avec 0, 40, 80, 150 ms d'aller-retour, avec et sans revenir en arrière le temps du tir.
Le joueur vise là où il VOIT le monstre (un passé d'un aller-retour + 100 ms) ; des coups isolés, à dix mètres puis plus près, sur les bêtes qui courent ; on compte le sang."""
import math, os, random, struct, subprocess, sys, tempfile
from concurrent.futures import ProcessPoolExecutor
D = sys.argv[1] if len(sys.argv) > 1 else os.path.expanduser('~/.cache/nexus-jeu/pret')

class Pont:
    def __init__(s, d): s.p = subprocess.Popen([f'{D}/pont', f'{D}/freedoom1.wad', d], stdin=-1, stdout=-1, stderr=subprocess.DEVNULL); b = s.lire(); n = struct.unpack_from('<H', b)[0]; s.sprites = [b[2 + i * 4:6 + i * 4].decode() for i in range(n)]
    def lire(s): return s.p.stdout.read(struct.unpack('<I', s.p.stdout.read(4))[0])
    def dire(s, b): s.p.stdin.write(b); s.p.stdin.flush(); return s.lire()

def choses(r):
    """Le joueur 0 (place), puis tout ce qui se dresse : (id, image, drapeaux, x, y, z)."""
    o = 18; moi = None
    for i in range(4):
        la = r[o]; o += 1
        if not la: continue
        moi = moi or struct.unpack_from('<Hiii', r, o); o += 79
        for _ in range(2): o += 2 if struct.unpack_from('<H', r, o)[0] == 0xFFFF else 12
        o += 1 + r[o]
    n, = struct.unpack_from('<H', r, o); o += 2 + 12 * n; n, = struct.unpack_from('<H', r, o); o += 2 + 11 * n; n, = struct.unpack_from('<H', r, o); o += 2; l = []
    for _ in range(n): i, im, v, d, x, y, z, a, s, ra, h = struct.unpack_from('<HHBBiiiIHHH', r, o); o += 28; l.append((i, im, d, x, y, z))
    return moi, l

def murs(carte):
    """Ce qui arrête une balle : tout trait plein, ou entre deux salles de hauteurs différentes."""
    w = open(f'{D}/freedoom1.wad', 'rb').read(); n, o = struct.unpack_from('<ii', w, 4); L = [struct.unpack_from('<ii8s', w, o + i * 16) for i in range(n)]; i = next(k for k, x in enumerate(L) if x[2].rstrip(b'\0') == carte.encode())
    b = lambda k: w[L[i + k][0]:L[i + k][0] + L[i + k][1]]; V = list(struct.iter_unpack('<hh', b(4))); S = [x[:2] for x in struct.iter_unpack('<hh8s8shhh', b(8))]; C = [x[5] for x in struct.iter_unpack('<hh8s8s8sh', b(3))]
    return [(V[a], V[z]) for a, z, _, _, _, d, g in struct.iter_unpack('<hhhhhhh', b(2)) if g < 0 or S[C[d]] != S[C[g]]]
def degage(m, p, q):
    c = lambda a, b, x: (b[0] - a[0]) * (x[1] - a[1]) - (b[1] - a[1]) * (x[0] - a[0])
    return not any((c(a, b, p) > 0) != (c(a, b, q) > 0) and (c(p, q, a) > 0) != (c(p, q, b) > 0) for a, b in m)

def combat(rtt, compense, tics=2880):
    with tempfile.TemporaryDirectory() as d:
        p = Pont(d); recul = round((rtt / 1000 + .1) * 35); sang = poussiere = tirs = 0; bon = [0, 0]; tous = [0, 0]
        for carte in range(1, 7):
            p.dire(bytes([2, 2, 1, carte, 0])); r = p.dire(bytes([9, 0, 3])); moi, l = choses(r); vus = set(); passe = []; arme = -99
            hasard = random.Random(carte); cible = None; M = murs(f'E1M{carte}')
            for k in range(tics):
                if k % 48 == 0:  # face à un autre, à dix mètres : il s'éveille, approche en zigzag
                    vivants = [c for c in l if c[2] & 16 and p.sprites[c[1]] == 'SARG']; cible = None
                    for _ in range(60):
                        if not vivants: break
                        c = hasard.choice(vivants); a = hasard.random() * math.tau; u = (c[3] / 65536, c[4] / 65536)
                        if not degage(M, u, (u[0] + 320 * math.cos(a), u[1] + 320 * math.sin(a))): continue
                        q = (int(c[3] + 320 * 65536 * math.cos(a)), int(c[4] + 320 * 65536 * math.sin(a))); r = p.dire(bytes([8, 0]) + struct.pack('<iiIii', *q, 0, *q)); moi, l = choses(r)
                        if r[0] and abs(moi[3] - c[5]) < 24 * 65536: cible = c[0]; break
                    passe = []; p.dire(bytes([9, 0, 3]))
                passe.append(l); vieux = passe[max(0, len(passe) - 1 - recul)]; x, y, z = moi[1:]; q = next((c for c in vieux if c[0] == cible and c[2] & 16), None); a = math.atan2(q[4] - y, q[3] - x) if q else 0
                m = struct.pack('<BBBbbBIiii', 1, 1 if q and k % 48 in (18, 38) else 0, 0, 0, 0, recul if compense else 0, int(a / math.tau * 2**32) & 0xFFFFFFFF, x, y, z)
                r = p.dire(bytes([1]) + m + bytes(66)); moi, l = choses(r)
                if q and k % 48 in (18, 38): tirs += 1; arme = k; tous[k % 48 > 30] += 1
                for c in l:
                    n = p.sprites[c[1]]
                    if n == 'BLUD' and c[0] not in vus and k - arme < 8:
                        vus.add(c[0])
                        # le sang de cette bête-là, où qu'elle ait été depuis ce qu'on voit, une fois par coup : le joueur aussi saigne
                        if any(e[0] == cible and math.hypot(c[3] - e[3], c[4] - e[4]) < 48 * 65536 for v in passe[-1 - recul:] + [l] for e in v): sang += 1; bon[arme % 48 > 30] += 1; arme = -99
        p.p.kill(); return sang, tirs, bon, tous

if __name__ == '__main__':
    cas = [(r, c) for r in (0, 40, 80, 150) for c in (True, False)]
    with ProcessPoolExecutor(3) as e: res = list(e.map(combat, *zip(*cas)))
    for (r, c), (s, n, b, t) in zip(cas, res): print(f"aller-retour {r:3} ms · {'avec' if c else 'sans'} retour en arrière : {s:4} coups au but sur {n:4} ({100 * s / max(1, n):.0f} %) · de loin {b[0]}/{t[0]}, de près {b[1]}/{t[1]}")
