#!/usr/bin/env python3
"""terrain.py photo MONDE FICHIER : retient l'empreinte des blocs de chaque chunk fini. terrain.py compare MONDE FICHIER : après une mise à jour, dit si un ancien chunk a changé et ce que les neufs ont reçu du nexus (minerais par chunk et leur hauteur, ruines et où). Le monde doit être enregistré (save-all flush)."""
import collections, hashlib, json, struct, sys, zlib
from pathlib import Path
def lire(b):
    p = 0
    def n(f, k): nonlocal p; v = struct.unpack_from(f, b, p)[0]; p += k; return v
    def t(): nonlocal p; k = n(">H", 2); v = b[p:p + k].decode("utf-8", "replace"); p += k; return v
    def v(x):
        nonlocal p
        if x in (1, 2, 3, 4, 5, 6): return n(*((">b", 1), (">h", 2), (">i", 4), (">q", 8), (">f", 4), (">d", 8))[x - 1])
        if x == 8: return t()
        if x in (7, 11, 12): k = n(">i", 4) * {7: 1, 11: 4, 12: 8}[x]; r = b[p:p + k]; p += k; return r
        if x == 9: q = n(">b", 1); return [v(q) for _ in range(n(">i", 4))]
        d = {}
        while (q := n(">b", 1)): k = t(); d[k] = v(q)
        return d
    n(">b", 1); t(); return v(10)
def chunks(m):
    for f in sorted(Path(m, "region").glob("*.mca")):
        b = f.read_bytes()
        for i in range(1024):
            o = int.from_bytes(b[4 * i:4 * i + 3], "big") * 4096
            if o: c = lire(zlib.decompress(b[o + 5:o + 4 + struct.unpack_from(">I", b, o)[0]]))
            if o and c["Status"] == "minecraft:full": yield c
def blocs(s):
    l = s["palette"]; d = s.get("data")
    if d is None: return [0] * 4096
    k = max(4, (len(l) - 1).bit_length()); par = 64 // k; w = struct.unpack(f">{len(d) // 8}Q", d); return [w[i // par] >> i % par * k & (1 << k) - 1 for i in range(4096)]
def empreinte(c): return hashlib.md5(repr([(s["Y"], s["block_states"]) for s in c["sections"] if "block_states" in s]).encode()).hexdigest()
quoi, monde, fic = sys.argv[1:4]
if quoi == "photo": d = {f"{c['xPos']},{c['zPos']}": empreinte(c) for c in chunks(monde)}; Path(fic).write_text(json.dumps(d)); print(len(d), "chunks retenus"); sys.exit()
avant = json.loads(Path(fic).read_text()); change, neufs, n, hauts, ruines = [], 0, collections.Counter(), collections.defaultdict(list), []; suspects = []
for c in chunks(monde):
    k = f"{c['xPos']},{c['zPos']}"; mien = collections.Counter()
    for s in c["sections"]:
        if "block_states" not in s or not any(x["Name"].startswith("nexus:minerai") for x in s["block_states"]["palette"]): continue
        p = [x["Name"][14:].removesuffix("_profond") if x["Name"].startswith("nexus:minerai") else None for x in s["block_states"]["palette"]]
        for i, j in enumerate(blocs(s["block_states"])):
            if p[j]: mien[p[j]] += 1; hauts[p[j]].append(s["Y"] * 16 + (i >> 8))
    if k in avant:
        if avant[k] != empreinte(c): change.append(k)
        if mien: suspects.append(k)
        continue
    neufs += 1; n += mien; ruines += [(x[6:], *struct.unpack(">6i", e["Children"][0]["BB"])) for x, e in c.get("structures", {}).get("starts", {}).items() if x.startswith("nexus:") and e.get("id") != "INVALID"]
print(f"{len(avant)} anciens chunks : {len(change)} ont bougé (eau, plantes, joueur…) {change[:12]}, {len(suspects)} ont reçu un minerai {suspects[:5]}"); print(f"{neufs} neufs")
for k, x in n.most_common(): h = sorted(hauts[k]); print(f"  {k} : {x / max(1, neufs):.1f} par chunk, y {h[0]} à {h[-1]}, milieu {h[len(h) // 2]}")
for r in ruines: print("  ruine", r[0], "au milieu de", (r[1] + r[4]) // 2, (r[2] + r[5]) // 2, (r[3] + r[6]) // 2)
