#!/usr/bin/env python3
"""faux-lien.py : la liaison sans réseau, pour les essais dans une boîte coupée du monde (-Dnexus.lien=, NEXUS_LIEN=). Même langage que nexus-lien, tout reste sur 127.0.0.1 ; rien n'y est secret. Le nid, lui, est le vrai (VRAI_LIEN)."""
import hashlib, os, secrets, sys
from pathlib import Path
if sys.argv[1:2] == ["nid"]: os.execv(os.environ["VRAI_LIEN"], [os.environ["VRAI_LIEN"], *sys.argv[1:]])
D = Path(os.environ.get("FAUX_LIEN", "/tmp/faux-lien")); f = Path(next(a for a in sys.argv[1:] if not a.startswith("--")))
if not f.exists(): f.parent.mkdir(parents=True, exist_ok=True); f.write_text(secrets.token_hex(32))
P = 2**255 - 19; d = -121665 * pow(121666, P - 2, P) % P
def plus(a, b): k = d * a[0] * b[0] * a[1] * b[1] % P; return (a[0] * b[1] + b[0] * a[1]) * pow(1 + k, P - 2, P) % P, (a[1] * b[1] + a[0] * b[0]) * pow(1 - k, P - 2, P) % P
def publique(c):                                         # la même que nexus-lien et le jeu : Ed25519
    h = hashlib.sha512(bytes.fromhex(c)).digest()[:32]; n = int.from_bytes(h, "little") & (1 << 254) - 8 | 1 << 254; r, q = (0, 1), (15112221349535400772501151409588531511454012693041857206046113283949847762202, 4 * pow(5, P - 2, P) % P)
    while n: r = plus(r, q) if n & 1 else r; q = plus(q, q); n >>= 1
    return (r[1] | (r[0] & 1) << 255).to_bytes(32, "little").hex()
moi = publique(f.read_text().strip()); (D / moi).mkdir(parents=True, exist_ok=True); dire = lambda s: print(s, flush=True); dire("moi " + moi); dire("pret 1")
for l in sys.stdin:
    m = l.split()
    try:
        if m[0] == "servir": (D / moi / m[1]).write_text(m[2].rsplit(":", 1)[1]); dire("servi " + m[1])
        elif m[0] == "vers": dire(f"porte {m[1]} {m[2]} {(D / m[1] / m[2]).read_text()}")
        elif m[0] == "cle": dire(f"cle {m[1]} {hashlib.sha256(''.join(sorted((moi, m[1]))).encode()).hexdigest()}")
        elif m[0] == "annoncer": dire("annonce " + m[1])
        elif m[0] == "chemin": dire(f"chemin {m[1]} direct 0")
        else: dire("non " + l.strip())
    except (OSError, IndexError): dire("non " + l.strip())
