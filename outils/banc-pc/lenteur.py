#!/usr/bin/env python3
"""lenteur.py FICHIER ENTRE:VERS… : des ports qui mènent à d'autres, sur la même machine, comme par un réseau plus ou moins lent.
FICHIER, relu deux fois par seconde : « ms ko/s » (l'aller simple, et le débit de chaque sens, partagé) ; absent ou « 0 0 » : tel quel."""
import asyncio, sys, time
from pathlib import Path
F = Path(sys.argv[1]); R = [0.0, 0.0]; LIBRE = {}   # sens → quand la ligne sera libre
async def relire():
    while True:
        try: R[:] = map(float, F.read_text().split())
        except (OSError, ValueError): R[:] = [0.0, 0.0]
        await asyncio.sleep(.5)
async def sens(lit, ecrit, nom):
    file = asyncio.Queue(256)
    async def sortir():
        while (x := await file.get()) is not None:
            quand, b = x
            if (d := quand - time.monotonic()) > 0: await asyncio.sleep(d)
            ecrit.write(b); await ecrit.drain()
        ecrit.close()
    t = asyncio.create_task(sortir())
    try:
        while b := await lit.read(4096 if R[1] else 65536):
            n = time.monotonic(); f = n
            if R[1]: f = LIBRE[nom] = max(n, LIBRE.get(nom, 0)) + len(b) / (R[1] * 1000)
            await file.put((f + R[0] / 1000, b))
            if f > n: await asyncio.sleep(f - n)
    except OSError: pass
    await file.put(None); await asyncio.gather(t, return_exceptions=True)
async def servir(vers, l, e):
    try: l2, e2 = await asyncio.open_connection("127.0.0.1", vers)
    except OSError: e.close(); return
    await asyncio.gather(sens(l, e2, "monte"), sens(l2, e, "descend"))
async def main():
    for x in sys.argv[2:]: a, b = map(int, x.split(":")); await asyncio.start_server(lambda l, e, b=b: servir(b, l, e), "127.0.0.1", a)
    await relire()
asyncio.run(main())
