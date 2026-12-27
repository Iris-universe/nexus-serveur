#!/usr/bin/env python3
"""Entendre et voir par les portes, entre trois machines : A regarde B, qui a une porte vers C (docs/PORTES.md). A ne connaît pas C.
  essai-portes.py [--garder]    il faut /tmp/nexus-inst/serveur (NeoForge installé) ; environ 1 min
On parle à B avec la clé de A, comme A le ferait : ce qui est accepté, et surtout ce qui ne l'est pas."""
import base64, gzip, hashlib, hmac, importlib.util, json, os, re, secrets, shutil, struct, sys, time, urllib.error, urllib.request, uuid
from pathlib import Path
s = importlib.util.spec_from_file_location("v", Path(__file__).with_name("essai-voyage.py")); v = importlib.util.module_from_spec(s); s.loader.exec_module(v); ok, rcon, attendre = v.ok, v.rcon, v.attendre
v.D = Path("/tmp/nexus-portes-essai"); v.S.clear(); v.S.update({q: (n, 26461 + i, 26451 + i, 26471 + i) for i, (q, n) in enumerate((("a", "alice"), ("b", "bob"), ("c", "cleo")))}); v.ESSAI = "-Dnexus.essai.voyage=portes"
CLES = {("a", "b"): secrets.token_hex(32), ("b", "c"): secrets.token_hex(32)}
def nbt(d):
    def val(x):
        if isinstance(x, str): b = x.encode(); return 8, struct.pack(">H", len(b)) + b
        if isinstance(x, float): return 6, struct.pack(">d", x)
        if isinstance(x, uuid.UUID): return 11, struct.pack(">i", 4) + x.bytes
        return 4, struct.pack(">q", x)
    o = b"\x0a\0\0"
    for k, x in d.items(): n, b = val(x); o += bytes([n]) + struct.pack(">H", len(k)) + k.encode() + b
    return gzip.compress(o + b"\0")
def lire(b):
    b = gzip.decompress(b); i = [0]
    def p(f): r = struct.unpack_from(">" + f, b, i[0]); i[0] += struct.calcsize(">" + f); return r if len(r) > 1 else r[0]
    def mot(): n = p("H"); r = b[i[0]:i[0] + n]; i[0] += n; return r.decode("utf8", "replace")
    def val(t):
        if t in (1, 2, 3, 4, 5, 6): return p("?bhiqfd"[t])
        if t == 7: n = p("i"); r = b[i[0]:i[0] + n]; i[0] += n; return r
        if t == 8: return mot()
        if t == 9: k = p("b"); return [val(k) for _ in range(p("i"))]
        if t == 10:
            o = {}
            while (k := p("b")): n = mot(); o[n] = val(k)
            return o
        n = p("i"); f = "i" if t == 11 else "q"; r = struct.unpack_from(f">{n}{f}", b, i[0]); i[0] += n * struct.calcsize(f); return r
    i[0] = 3; return val(10)
def demander(de, a, chemin, corps):
    """Comme un voisin : signé avec la clé de la paire. (code, réponse)"""
    k = CLES.get((de, a)) or CLES[(a, de)]; N = lambda q: v.S[q][0]; h, n = str(int(time.time() * 1000)), str(uuid.uuid4()); g = hmac.new(k.encode(), f"{chemin}\n{h}\n{n}\n{N(de)}\n{N(a)}\n".encode() + corps, hashlib.sha256).hexdigest()
    q = urllib.request.Request(f"http://127.0.0.1:{v.S[a][3]}{chemin}", corps, {"X-Nexus-De": N(de), "X-Nexus-Heure": h, "X-Nexus-Numero": n, "X-Nexus-Cle": "", "X-Nexus-Signe": g})
    try:
        with urllib.request.urlopen(q, timeout=15) as r: return r.status, r.read().decode()
    except urllib.error.HTTPError as e: return e.code, e.read().decode()
ICI = {"dimension": v.MONDE, "x": 8.5, "y": -60.0, "z": 8.5}
def adresse(u, **p): return {"univers": u, **ICI, **p}
def nbt_de(r): return lire(base64.b64decode(r[1])) if r[0] == 200 else None
def vue(par=None, x=8.5, **p): return demander("a", "b", "/vue", nbt({**adresse("bob", x=x), **({"par": par} if par else {}), **p}))
def blocs(t): return {p["Name"] for p in t["palette"]} if t and "palette" in t else set()
def sons(n): return nbt_de(demander("a", "b", "/sons", nbt({**adresse("bob"), "depuis": n})))
def preparer():
    import subprocess; subprocess.run(["pkill", "-9", "-f", v.ESSAI[1:]]); time.sleep(.5); shutil.rmtree(v.D, ignore_errors=True); jar = max((v.R / "mod/build/libs").glob("nexus-*.jar"), key=os.path.getmtime)
    for q, (u, port, rc, web) in v.S.items():
        d = v.D / q; (d / "mods").mkdir(parents=True); (d / "libraries").symlink_to(v.NF / "libraries"); shutil.copy(jar, d / "mods"); (d / "eula.txt").write_text("eula=true\n"); (d / "univers").mkdir(); (d / "univers/univers.json").write_text(json.dumps({"id": u, "nom": u.capitalize(), "contrat": 1}))
        (d / "server.properties").write_text(f"online-mode=false\nserver-ip=127.0.0.1\nserver-port={port}\nenable-rcon=true\nrcon.port={rc}\nrcon.password=essai\nlevel-type=minecraft\\:flat\nspawn-protection=0\nview-distance=4\nsimulation-distance=4\nspawn-monsters=false\ngenerate-structures=false\npause-when-empty-seconds=0\n")
        (d / "voisins.json").write_text(json.dumps({"port": web, "voisins": {v.S[y if x == q else x][0]: {"url": f"http://127.0.0.1:{v.S[y if x == q else x][3]}", "cle": k} for (x, y), k in CLES.items() if q in (x, y)}}))
if __name__ == "__main__":
    t0 = time.time(); preparer(); [v.lancer(q) for q in v.S]; [v.pret(q) for q in v.S]; print(f"prêts en {time.time() - t0:.0f} s")
    for q, b in zip("abc", ("gold", "diamond", "emerald")): rcon(q, "gamerule doMobSpawning false", "gamerule doWeatherCycle false", "weather clear", "forceload add -32 -32 47 47", f"fill 4 -61 4 12 -61 12 {b}_block"); rcon(q, "kill @e[type=!player]")
    rcon("b", "execute in minecraft:the_nether run forceload add -32 -32 47 47", "execute in minecraft:the_nether run fill 4 69 4 12 69 12 crying_obsidian", "execute in minecraft:the_nether run fill 4 70 4 12 74 12 air")
    # --- les sons de B, entendus de A
    a = attendre(lambda: sons(-1), 20); ok("B raconte ce qu'on entend près de l'arrivée", a is not None); n = a["n"]; rcon("b", "setblock 10 -60 8 note_block", "setblock 10 -60 9 redstone_block", "setblock 12 -60 12 jukebox", "item replace block 12 -60 12 container.0 with music_disc_cat", "setblock 40 -60 40 note_block", "setblock 40 -60 41 redstone_block"); time.sleep(.5)
    r = sons(n); l = [b for b in r["bruits"] if "note_block" in b["i"]]; ok("un bloc musical, une fois, à sa place", len(l) == 1 and abs(l[0]["x"] - 2) < .1 and abs(l[0]["z"]) < .1 and 0 <= l[0]["a"] < 5000, r["bruits"]); ok("le tourne-disque, avec son avance", len(r["airs"]) == 1 and "cat" in r["airs"][0]["i"] and 0 < r["airs"][0]["d"] < 200, r["airs"]); ok("rien deux fois", not sons(r["n"])["bruits"]); ok("pas de pluie", not r["pluie"]); rcon("b", "weather rain"); ok("puis la pluie", attendre(lambda: sons(-1)["pluie"], 15)); rcon("b", "weather clear")
    # --- les portes de B, vues de A
    P = lambda u, vers, x, y=-60: rcon("b", f"execute positioned {x} -60 14.5 rotated 0 0 run nexus porte simple {u} {vers} 8 {y} 8"); attendre(lambda: "ouverte" in P("cleo", v.MONDE, 8.5), 30); ok("B ouvre vers le Nether et vers A", "ouverte" in P("ici", "minecraft:the_nether", 4.5, 70) and "ouverte" in P("alice", v.MONDE, 12.5)); rcon("b", f"execute positioned 40.5 -60 40.5 rotated 0 0 run nexus porte simple ici minecraft:the_nether 8 70 8")
    d = lambda: {p["nom"]: uuid.UUID(bytes=struct.pack(">4i", *p["id"])) for p in (nbt_de(vue()) or {}).get("portes", [])}; pp = attendre(lambda: (x := d()) and len(x) == 3 and x, 20); ok("A apprend les trois portes proches, pas la lointaine", pp and len(pp) == 3, d()); print("  ", list(pp))
    t = nbt_de(vue()); ok("sans dire où elles mènent", all(set(p) <= {"id", "x", "y", "z", "yaw", "w", "h", "tab", "nom", "scene"} for p in t["portes"]), t["portes"]); ok("et B lui-même", "minecraft:diamond_block" in blocs(t))
    C = next(x for k, x in pp.items() if "leo" in k); A = next(x for k, x in pp.items() if "lice" in k); N = next(x for x in pp.values() if x not in (C, A))
    ok("par B, A voit C", "minecraft:emerald_block" in blocs(attendre(lambda: nbt_de(vue(C)), 20))); ok("et une autre dimension de B", "minecraft:crying_obsidian" in blocs(attendre(lambda: nbt_de(vue(N)), 20))); c = nbt_de(vue(A)); ok("une porte qui ramène chez A : juste l'adresse, pas de copie", c and "chez" in c and "palette" not in c and c["chez"]["univers"] == "", c)
    # --- ce qui est refusé
    ok("une porte inventée : non", vue(uuid.uuid4())[0] == 409); ok("la porte de B vue de trop loin : non", vue(C, x=300.5)[0] == 409)


    CLES[("a", "c")] = secrets.token_hex(32); ok("A ne peut pas demander à C directement", demander("a", "c", "/vue", nbt(adresse("cleo")))[0] == 403)
    ka = json.loads(demander("a", "b", "/etat", b"")[1]); cle = json.loads(demander("b", "a", "/etat", b"")[1]).get("cle", ""); ok("A a une identité", bool(cle), ka)
    la = ((4 & 0x3FFFFFF) << 38 | (4 & 0x3FFFFFF) << 12 | 80 & 0xFFF); rcon("c", f'setblock 4 80 4 nexus:cadre{{poses:[{{id:"nexus:sceau",c:[B;30b,0b,30b,8b],r:{{sceau:{{o:"{cle}",u:"alice",la:{la}L}}}}}}]}}', "setblock 4 80 0 nexus:generateur"); time.sleep(1); rcon("c", "nexus portail 4 80 0 remplir", "nexus essai cable 4 80 0 4 80 4")
    ok("C scelle A : A ne voit plus C, même par B", attendre(lambda: vue(C)[0] == 409, 15), vue(C)[0]); b = demander("b", "c", "/vue", nbt(adresse("cleo"))); ok("B, lui, voit toujours C", b[0] == 200, b); rcon("c", "setblock 4 80 4 air"); ok("sceau cassé : A revoit C", attendre(lambda: vue(C)[0] == 200, 20))
    rcon("b", "kill @e[type=nexus:porte]"); ok("porte fermée : plus rien par là", attendre(lambda: vue(C)[0] == 409, 10))
    ok("personne ne s'est connecté nulle part", all("Essai" not in (v.D / q / "sortie.log").read_text() for q in "abc"))
    if "--garder" not in sys.argv:
        for q in v.S: rcon(q, "stop")
        for q in v.S: v.P[q].wait(60)
    for q in v.S: e = [l for l in (v.D / q / "sortie.log").read_text(errors="replace").splitlines() if ("/ERROR]" in l or "Exception" in l) and "No key layers" not in l]; ok(f"journal de {q} sans erreur", not e, "\n".join(e[:6]))
    print(f"{len(v.FAUTES)} échec, {time.time() - t0:.0f} s"); sys.exit(bool(v.FAUTES))
