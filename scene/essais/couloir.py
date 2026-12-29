#!/usr/bin/env python3
"""couloir.py USINE [FREEDOOM] : la traversée côté univers, sans Minecraft. Entrer, « ouverte », marcher jusqu'à la sortie, « franchie » ; et tout ce qui ne doit pas passer. 20 s."""
import asyncio, hashlib, hmac, json, math, os, struct, subprocess, sys, tempfile, uuid
import websockets
CLE = "c" * 64; bon = True
def ok(n, x, plus=""):
    global bon; bon &= bool(x); print("  ok   " if x else "  RATÉ ", n, "" if x else plus)
def juste(o, numero, nous): return hmac.compare_digest(o["sceau"], hmac.new(CLE.encode(), f"issue\n{o['heure']}\n{numero}\n{nous}\nmc\n{o['quoi']}\n{o['porte']}".encode(), hashlib.sha256).hexdigest())
class Voyageur:
    def __init__(s, port): s.port = port; s.p = [0.0] * 3; s.seq = 0; s.issues = []; s.b = None
    async def __aenter__(s):
        s.ws = await websockets.connect(f"ws://127.0.0.1:{s.port}/scene", max_size=None); await s.ws.send(json.dumps({"t": "bonjour", "scene": 1, "cap": {}, "visiteur": "a1" * 32, "porte": s.porte})); s.f = asyncio.create_task(s.lire())
        while not s.b: await asyncio.sleep(.02)
        return s
    async def __aexit__(s, *a): s.f.cancel(); await s.ws.close()
    async def lire(s):
        async for m in s.ws:
            if isinstance(m, bytes):
                if m[0] == 1 and m[13] & 1: s.p = list(struct.unpack_from("<3d", m, 14))
            else:
                o = json.loads(m)
                if o["t"] == "bienvenue": s.b = o; await s.ws.send(json.dumps({"t": "pret", "seq": s.seq}))
                if o["t"] == "issue": s.issues.append(o)
    def ou(s, porte): q = next(x for x in s.b["portes"] if x["id"] == porte); a = math.radians(q["yaw"]); return q["p"], (-math.sin(a), math.cos(a))
    async def entrer(s, sortie, numero=None, de="mc"):
        q, n = s.ou(s.porte); await s.ws.send(json.dumps({"t": "entre", "porte": s.porte, "p": [q[0] - n[0] * .1, q[1], q[2] - n[1] * .1], "v": [0, 0, 0], "lacet": 0})); s.n = numero or str(uuid.uuid4()); await s.ws.send(json.dumps({"t": "passage", "de": de, "cle": "", "numero": s.n, "porte": sortie}))
    async def aller(s, x, z, pres=.25, t=12):
        for _ in range(int(t * 20)):
            dx, dz = x - s.p[0], z - s.p[2]
            if math.hypot(dx, dz) < pres: return True
            la = math.atan2(-dx, dz); b = bytes([1, 3])
            for _ in range(3): s.seq += 1; b += struct.pack("<IbbBf", s.seq, 127, 0, 0, la)
            await s.ws.send(b); await asyncio.sleep(.05)
        return False
    async def attendre(s, quoi, t=3):
        for _ in range(int(t * 50)):
            for o in s.issues:
                if o["quoi"] == quoi: return o
            await asyncio.sleep(.02)
    async def sors(s, porte=None): await s.ws.send(json.dumps({"t": "sors", **({"porte": porte} if porte else {})}))
def voyageur(port, porte): v = Voyageur(port); v.porte = porte; return v
def port(n): return 28100 + os.getpid() % 800 + n   # loin des vrais services
def lancer(p, n, *a): return subprocess.Popen([p, "--ecoute", f"127.0.0.1:{port(n)}", "--voisin", f"mc={CLE}", *a], stdout=subprocess.DEVNULL)
async def usine():
    async with voyageur(port(0), "minecraft") as v:
        await v.entrer("sortie"); o = await v.attendre("ouverte"); ok("usine : la sortie est ouverte, signée", o and juste(o, v.n, "usine"), v.issues)
        await v.sors("sortie"); ok("partir de loin : refusé", await v.attendre("refusee") and not await v.attendre("franchie", .3), v.issues)
    async with voyageur(port(0), "minecraft") as v:
        await v.entrer("sortie", de="autre"); ok("un Minecraft inconnu n'obtient rien", not await v.attendre("ouverte", .6), v.issues)
    async with voyageur(port(0), "minecraft") as v:
        await v.entrer("sortie"); q, n = v.ou("sortie"); ok("il y va à pied", await v.aller(q[0], q[2], .4), v.p); await v.sors("sortie"); o = await v.attendre("franchie"); ok("franchie, signée", o and juste(o, v.n, "usine"), v.issues)
        await v.sors("sortie"); await asyncio.sleep(.3); ok("une seule fois", sum(x["quoi"] == "franchie" for x in v.issues) == 1, v.issues)
        await v.entrer("sortie"); await v.attendre("ouverte"); await v.sors(); ok("Échap n'est jamais une sortie", not await v.attendre("refusee", .5) and sum(x["quoi"] == "franchie" for x in v.issues) == 1, v.issues)
async def jeu(n, fini):
    async with voyageur(port(n), "couloir") as v:
        await v.entrer("sortie"); o = await v.attendre("ouverte", 3 if fini else 1.5)
        if not fini: ok("jeu : tant que le niveau n'est pas fini, fermé", not o, v.issues); await v.sors("sortie"); return ok("sortir quand même : refusé", await v.attendre("refusee"), v.issues)
        ok("jeu : niveau fini, la sortie s'ouvre", o and juste(o, v.n, "freedoom"), v.issues); await v.sors("sortie"); ok("mais il faut y aller", await v.attendre("refusee"), v.issues)
    async with voyageur(port(n), "sortie") as v:
        await v.entrer("couloir"); ok("dans l'autre sens, rien à finir", await v.attendre("ouverte"), v.issues)
async def tout(u, f):
    P = [lancer(u, 0)]
    if f: D = tempfile.mkdtemp(); P += [lancer(f, 1, "--parties", D + "/a"), lancer(f, 2, "--parties", D + "/b", "--triche", "4")]
    async def pret(n):
        for _ in range(300):
            try: (await asyncio.open_connection("127.0.0.1", port(n)))[1].close(); return
            except OSError: await asyncio.sleep(.1)
    try: await asyncio.gather(*(pret(i) for i in range(len(P)))); await asyncio.gather(usine(), *([jeu(1, False), jeu(2, True)] if f else []))
    finally: [p.kill() for p in P]
if __name__ == "__main__": asyncio.run(asyncio.wait_for(tout(sys.argv[1], (sys.argv + [None])[2]), 55)); sys.exit(not bon)
