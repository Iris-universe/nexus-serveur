#!/usr/bin/env python3
"""rcon.py PORT MOTDEPASSE (ou variable NEXUS_RCON) [commande …] — sans commande : une par ligne sur l'entrée standard."""
import socket, struct, sys
s = socket.create_connection(("127.0.0.1", int(sys.argv[1])), 20)
def lire(n):
    b = b""
    while len(b) < n:
        c = s.recv(n - len(b))
        if not c: raise SystemExit("coupé")
        b += c
    return b
def dire(t, m):
    d = struct.pack("<ii", 7, t) + m.encode() + b"\0\0"; s.sendall(struct.pack("<i", len(d)) + d)
    n, = struct.unpack("<i", lire(4)); r = lire(n)
    if struct.unpack("<i", r[:4])[0] == -1: raise SystemExit("mot de passe refusé")
    return r[8:-2].decode("utf-8", "replace")
import os
if "NEXUS_RCON" in os.environ: sys.argv.insert(2, os.environ["NEXUS_RCON"])
dire(3, sys.argv[2])
for c in sys.argv[3:] or (l.strip() for l in sys.stdin):
    if c:
        r = dire(2, c)
        if r: print(r)
