#!/usr/bin/env python3
"""rcon.py COMMANDE… : parle à la console d'un serveur Rust (RCON web, 127.0.0.1:28016, mot de passe « essai »). Une réponse par commande."""
import base64, json, os, socket, struct, sys
s = socket.create_connection(("127.0.0.1", int(os.environ.get("RCON", 28016))), 20); s.settimeout(60); f = s.makefile("rb")
s.sendall(f"GET /{os.environ.get('MDP', 'essai')} HTTP/1.1\r\nHost: x\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Version: 13\r\nSec-WebSocket-Key: {base64.b64encode(os.urandom(16)).decode()}\r\n\r\n".encode())
while f.readline().strip(): pass
def lire():
    a, b = f.read(2); n = b & 127
    if n == 126: n = struct.unpack(">H", f.read(2))[0]
    elif n == 127: n = struct.unpack(">Q", f.read(8))[0]
    return a & 15, f.read(n)
for i, c in enumerate(sys.argv[1:], 1001):
    d = json.dumps({"Identifier": i, "Message": c, "Name": "essai"}).encode(); m = os.urandom(4); t = bytes([0x81]) + (bytes([0x80 | len(d)]) if len(d) < 126 else bytes([0x80 | 126]) + struct.pack(">H", len(d))) + m
    s.sendall(t + bytes(x ^ m[k % 4] for k, x in enumerate(d)))
    while True:
        o, d = lire()
        if o == 1 and (j := json.loads(d)).get("Identifier") == i: print(j["Message"]); break
