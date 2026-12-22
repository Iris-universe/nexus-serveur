#!/usr/bin/env python3
"""Après le retrait d'un mod : ses blocs restés dans le monde deviennent des blocs du jeu, au lieu de trous. Serveur ARRÊTÉ.
  remplacer-blocs.py MONDE                 compte les noms qui ne sont ni du jeu ni du nexus (blocs, objets, tout)
  remplacer-blocs.py MONDE mod:a=stone …   remplace (« mod:*=stone » pour tous les autres de ce mod)"""
import collections, gzip, re, struct, sys, zlib
from pathlib import Path
W = Path(sys.argv[1]); R = dict(a.split("=") for a in sys.argv[2:]); NOM = re.compile(rb"\x08\x00\x04Name(..)", re.S); vus = collections.Counter(); faits = collections.Counter()
def noms(b, ou):
    for m in re.finditer(rb"\x08\x00(?:\x04Name|\x02id)\x00(.)([a-z0-9_.-]+:[a-z0-9_./-]+)", b, re.S):
        n = m[2][:m[1][0]].decode()
        if n.split(":")[0] not in ("minecraft", "nexus"): vus[ou, n] += 1
def changer(b):
    o, i = [], 0
    for m in NOM.finditer(b):
        n = struct.unpack(">H", m[1])[0]; x = b[m.end():m.end() + n].decode("utf-8", "replace"); y = R.get(x) or R.get(x.split(":")[0] + ":*")
        if y and ":" in x: y = (y if ":" in y else "minecraft:" + y).encode(); o += [b[i:m.start(1)], struct.pack(">H", len(y)), y]; i = m.end() + n; faits[x] += 1
    return b"".join(o) + b[i:] if o else None
for f in sorted(W.rglob("*.mca")):
    d = f.read_bytes()
    if len(d) < 8192: continue
    ch = {}; touche = False
    for k in range(1024):
        p = struct.unpack(">I", d[k * 4:k * 4 + 4])[0]
        if not p: continue
        a = (p >> 8) * 4096; n = struct.unpack(">I", d[a:a + 4])[0]; t = d[a + 4]; assert t in (1, 2, 3), (f, k, t); c = d[a + 5:a + 4 + n]; b = {1: gzip.decompress, 2: zlib.decompress, 3: bytes}[t](c); x = changer(b) if R and f.parent.name == "region" else None
        if x: touche = True; c = zlib.compress(x); t = 2; b = x
        noms(b, f.parent.name); ch[k] = bytes([t]) + c
    if touche:
        tete = bytearray(4096); corps = []; s = 2
        for k, c in ch.items(): c = struct.pack(">I", len(c)) + c; q = -(-len(c) // 4096); assert q < 256; corps.append(c.ljust(q * 4096, b"\0")); tete[k * 4:k * 4 + 4] = struct.pack(">I", s << 8 | q); s += q
        g = f.with_suffix(".neuf"); g.write_bytes(bytes(tete) + d[4096:8192] + b"".join(corps)); g.replace(f)
for f in [*W.glob("playerdata/*.dat"), W / "level.dat"]:
    if f.exists(): noms(gzip.decompress(f.read_bytes()), "playerdata")
print("remplacés (palettes) :", dict(faits)) if R else None
for (o, n), c in sorted(vus.items()): print(f"{o:12} {n:45} {c}")
print(len(vus), "noms étrangers")
