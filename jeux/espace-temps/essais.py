#!/usr/bin/env python3
"""essais.py PROGRAMME DONNEES : l'espace-temps vu par de vrais visiteurs du protocole, sans Minecraft (40 s). essais.py ami PORT [DATE] : un promeneur qui reste là, pour le banc du vrai jeu."""
import asyncio, importlib.util, json, math, struct, subprocess, sys, time
from pathlib import Path
s = importlib.util.spec_from_file_location("faille", Path(__file__).resolve().parents[2] / "scene/essais/faille.py"); F = importlib.util.module_from_spec(s); s.loader.exec_module(F); ok = F.ok
class V(F.V):
    """Il retient ses horloges et la place des autres."""
    def __init__(s, *a): super().__init__(*a); s.h, s.autres, s.menu, s.o = {}, {}, None, 0
    async def lire(s):
        async for m in s.ws:
            s.o += len(m)
            if isinstance(m, bytes):
                if m[0] != 1: continue
                i = 14
                if m[13] & 1: s.p = list(struct.unpack_from("<3d", m, 14)); i += 72
                for k in range(struct.unpack_from("<H", m, i)[0]): q = struct.unpack_from("<H4fB", m, i + 2 + k * 19); s.autres[q[0]] = q[1:4]
            else:
                o = json.loads(m); t = o["t"]
                if t == "bienvenue": s.b = o
                if t == "part": s.autres.pop(o["id"], None)
                if t == "menu": s.menu = o
                if t == "faille": s.dites.append(o)
                if t == "e": s.h.update({a: (b, c, d) for a, b, c, d in o.get("h", [])})
    def date(s): t = s.b["temps"]; v = s.h.get(t["h"], (0, 0, 0)); return t["noms"][int(v[0])]
    async def dire(s, **k): await s.ws.send(json.dumps(k)); await asyncio.sleep(.35)
async def principal(prog, donnees):
    port = 26651; p = subprocess.Popen([prog, "--donnees", donnees, "--ecoute", f"127.0.0.1:{port}", "--sans-tic"], stdout=subprocess.DEVNULL)
    try:
        await F.attendre(port); print("Paris")
        async with V(port, "2001") as a, V(port, "2001", "b2") as b, V(port, "aujourd-hui", "c3") as c:
            ok("chaque porte a sa date", (a.date(), c.date()) == ("hiver 2000-2001", "été 2026"), (a.date(), c.date())); ok("un seul lieu, une seule scène", a.b["formes"] == c.b["formes"])
            for x, q in ((a, "2001"), (b, "2001"), (c, "aujourd-hui")): await x.passer(q)
            await asyncio.sleep(.3); ok("même date : ils se voient", b.b["moi"] in a.autres and a.b["moi"] in b.autres, a.autres); ok("autre date : non", c.b["moi"] not in a.autres and not c.autres, (a.autres, c.autres))
            n = a.o; await b.dire(t="geste", temps=65); ok("il change de date : on ne le voit plus", b.b["moi"] not in a.autres and a.b["moi"] not in b.autres); ok("et il retrouve celui de là-bas", c.b["moi"] in b.autres and b.b["moi"] in c.autres, (b.autres, c.autres)); ok("sa date change, pas la nôtre", (a.date(), b.date()) == ("hiver 2000-2001", "été 2026"))
            o = b.o; await b.dire(t="geste", temps=0); print(f"    changer de date : {b.o - o} octets"); ok("rien ne se recharge", b.b["formes"] == a.b["formes"])
            await b.dire(t="geste", temps=99); await b.dire(t="geste", temps=-3); await b.dire(t="geste", temps="x"); ok("une date qui n'existe pas : rien", b.date() == "vers 1450", b.date())
            r = await a.fendre(); ok("une faille s'ouvre d'ici", r and "p" in r, r); await a.dire(t="geste", temps=5); await a.aller(a.p[0] + 6, a.p[2] + 6, .8, 6); ici = a.p; await a.sors(); await asyncio.sleep(.3); ok("parti par une faille : sa date l'attend", a.date() == "1850", a.date())
            await a.passer("faille", r["p"]); ok("revenu au même endroit", math.dist(a.p, r["p"]) < 2, (a.p, r["p"]))
            q = a.ou("2001")[0]; ok("il revient à la porte", await a.aller(q[0], q[2], .8, 12), (a.p, q)); await a.fendre(fin=True); await a.sors(); await asyncio.sleep(.3); ok("ressorti par la porte : elle remontre sa date", a.date() == "hiver 2000-2001", a.date())
            await a.passer("2001"); await a.dire(t="geste", temps=5); await a.aller(a.p[0] + 6, a.p[2] + 6, .8, 6); await a.sors(); await asyncio.sleep(.4); ok("parti de loin, sans faille (Échap) : aussi", a.date() == "hiver 2000-2001", a.date())
            await a.passer("2001"); r = await a.fendre(); await a.dire(t="geste", temps=5); await a.sors(); await asyncio.sleep(.3); garde = a.date(); await a.fendre(fin=True); await asyncio.sleep(.3); ok("la faille refermée derrière lui : aussi", (garde, a.date()) == ("1850", "hiver 2000-2001"), (garde, a.date()))
            q = c.b["depart"]; await c.dire(t="geste", cible="temps"); ok("la borne ouvre le choix des dates", c.menu and len(c.menu["lignes"]) == 7, c.menu)
            await c.dire(t="geste", menu="temps", bouton="0"); ok("et il marche", c.date() == "vers 1450", c.date())
        print("Mars")
        async with V(port, "vol-mars") as a, V(port, "vol-mars", "b2") as b:
            await a.passer("vol-mars"); await b.passer("vol-mars"); await asyncio.sleep(.5); await a.dire(t="geste", temps=5); ok("à deux instants du vol : ils ne se voient pas", b.b["moi"] not in a.autres and a.date().endswith("25 s"), (a.autres, a.date())); await b.dire(t="geste", temps=5); await asyncio.sleep(.4); ok("au même : si", b.b["moi"] in a.autres, a.autres); x = a.h[2]; ok("l'hélicoptère avance", x[2] > .5, x); o = a.o; await asyncio.sleep(3); print(f"    regarder voler : {(a.o - o) / 3:.0f} octets/s")
        async with V(port, "lausanne") as a: ok("Lausanne", a.b["nom"].startswith("Lausanne") and a.date() == "janvier 2026", a.date())
    finally: p.kill()
async def ami(port, date=None):
    async with V(int(port), "2001", "b2") as b:
        await b.passer("2001"); date and await b.dire(t="geste", temps=int(date)); q = b.p; print(b.date(), q, flush=True)
        while True:
            for dx, dz in ((3, 5), (-3, 5)): await b.aller(q[0] + dx, q[2] + dz, .5, 6)
if __name__ == "__main__": asyncio.run(ami(*sys.argv[2:]) if sys.argv[1] == "ami" else principal(*sys.argv[1:]))
