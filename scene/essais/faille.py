#!/usr/bin/env python3
"""faille.py USINE [FREEDOOM [LIBREQUAKE]] : le côté univers d'une faille (docs/FAILLES.md), sans Minecraft. Où elle s'ouvre, revenir par elle, ce que voit un ami, et les refus. 20 s."""
import asyncio, importlib.util, json, math, subprocess, sys, tempfile
from pathlib import Path
s = importlib.util.spec_from_file_location("couloir", Path(__file__).with_name("couloir.py")); C = importlib.util.module_from_spec(s); s.loader.exec_module(C); ok = C.ok
class V(C.Voyageur):
    def __init__(s, port, porte, qui="a1"): super().__init__(port); s.porte = porte; s.qui = qui; s.dites = []; s.n = 0
    async def __aenter__(s):
        import websockets
        s.ws = await websockets.connect(f"ws://127.0.0.1:{s.port}/scene", max_size=None); await s.ws.send(json.dumps({"t": "bonjour", "scene": 1, "cap": {}, "visiteur": s.qui * 32, "porte": s.porte})); s.f = asyncio.create_task(s.lire())
        while not s.b: await asyncio.sleep(.02)
        return s
    async def lire(s):
        import struct
        async for m in s.ws:
            if isinstance(m, bytes):
                if m[0] == 1 and m[13] & 1: s.p = list(struct.unpack_from("<3d", m, 14))
            else:
                o = json.loads(m)
                if o["t"] == "bienvenue": s.b = o
                if o["t"] == "faille": s.dites.append(o)
    async def passer(s, porte, p=None): 
        q = p or s.ou(porte)[0]; await s.ws.send(json.dumps({"t": "entre", "porte": porte, "p": q, "v": [0, 0, 0], "lacet": 0})); await asyncio.sleep(.6)
    async def fendre(s, lacet=0., **k):
        s.n += 1; await s.ws.send(json.dumps({"t": "faille", "n": s.n, "lacet": lacet, "forme": "faille:7", **k}))
        for _ in range(100):
            for o in s.dites:
                if o.get("n") == s.n: return o
            await asyncio.sleep(.02)
async def univers(nom, port, porte, interdit=None):
    print(nom)
    async with V(port, porte) as a, V(port, porte, "b2") as b:
        ok("il le dit d'avance", a.b.get("failles") is True); r = await a.fendre(); ok("pas entré : rien", r is None, r); await a.passer(porte); await b.passer(porte); r = await a.fendre(0.); ok("elle s'ouvre", r and "p" in r, r); 
        if not r or "p" not in r: return
        d = math.dist(r["p"], a.p); ok("à deux ou trois mètres", 1.4 < d < 3.2, (d, r)); la = math.atan2(-(r["p"][0] - a.p[0]), r["p"][2] - a.p[2]); ok("tournée vers lui", abs((math.degrees(la) + 180 - r["yaw"] + 180) % 360 - 180) < 12, r)
        ok("on y marche pour de vrai", await a.aller(r["p"][0], r["p"][2], .5, 4), a.p); print("   ", "son ami la voit" if any(o.get("de") for o in b.dites) else "son ami est dans une autre partie")
        await a.sors(); await asyncio.sleep(.4); await a.passer("faille", r["p"]); ok("il revient par elle", math.dist(a.p, r["p"]) < 1.6, (a.p, r["p"]))
        n = len(b.dites); await a.fendre(fin=True); vu = [o for o in b.dites[n:] if o.get("fin")]; ok("refermée pour tous", vu or not n, b.dites)
        trop = [await a.fendre(k) for k in (1., 2., 3.)]; ok("partout autour", all(x and "p" in x for x in trop), trop)
    if interdit:
        async with V(port, interdit, "c3") as c: await c.passer(interdit); r = await c.fendre(); ok("jamais depuis un couloir", r and "non" in r, r)
async def attendre(port):
    for _ in range(300):
        try: (await asyncio.open_connection("127.0.0.1", port))[1].close(); return
        except OSError: await asyncio.sleep(.1)
async def tout():
    t = tempfile.mkdtemp(); P = 28900 + __import__("os").getpid() % 500; n = len(sys.argv) - 1; lance = lambda i, x, *a: subprocess.Popen(x.split() + ["--id", "u", "--ecoute", f"127.0.0.1:{P + i}", "--sans-tic", *a], stdout=subprocess.DEVNULL)
    l = [lance(0, sys.argv[1]), lance(1, sys.argv[1], "--sans-failles")] + [lance(i + 2, x, "--parties", f"{t}/{i}") for i, x in enumerate(sys.argv[2:4])]
    try:
        await asyncio.gather(*(attendre(P + i) for i in range(len(l)))); await univers("usine", P, "minecraft")
        async with V(P + 1, "minecraft") as a: await a.passer("minecraft"); r = await a.fendre(); ok("l'hôte les interdit", r and "non" in r and not a.b["failles"], r)
        if n > 1: await univers("freedoom", P + 2, "seul", "couloir")
        if n > 2: await univers("librequake", P + 3, "seul")
    finally: [p.terminate() for p in l]
if __name__ == "__main__": asyncio.run(asyncio.wait_for(tout(), 55)); print("TOUT BON" if C.bon else "RATÉ"); sys.exit(not C.bon)
