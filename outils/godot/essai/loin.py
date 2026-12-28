"""loin.py ECOUTE VERS MS : une distance entre deux machines, sans droits spéciaux : chaque octet arrive MS millisecondes plus tard, dans les deux sens."""
import asyncio, sys
E, V, D = int(sys.argv[1]), int(sys.argv[2]), float(sys.argv[3]) / 1000
async def tuyau(r, w):
    q = asyncio.Queue(); t = asyncio.get_running_loop().time
    async def ecrire():
        while (x := await q.get())[1]: await asyncio.sleep(max(0, x[0] - t())); w.write(x[1])
        w.close()
    e = asyncio.create_task(ecrire())
    try:
        while b := await r.read(65536): q.put_nowait((t() + D, b))
    except OSError: pass
    q.put_nowait((0, b"")); await e
async def client(r, w): a, b = await asyncio.open_connection("127.0.0.1", V); await asyncio.gather(tuyau(r, b), tuyau(a, w), return_exceptions=True)
async def main(): await (await asyncio.start_server(client, "127.0.0.1", E)).serve_forever()
asyncio.run(main())
