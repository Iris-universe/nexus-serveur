#!/usr/bin/env python3
"""Fige et télécharge les mods de serveur/mods.txt (NeoForge 1.21.1), dépendances obligatoires comprises.
  pack.py figer            choisit les dernières versions → serveur/mods.lock.json
  pack.py serveur DOSSIER  télécharge les mods du serveur, sha512 vérifié
  pack.py mrpack FICHIER   fabrique le modpack pour les joueurs (Prism, Modrinth App) : des liens, aucun mod recopié"""
import hashlib, json, sys, urllib.parse, urllib.request, zipfile
from pathlib import Path
ICI = Path(__file__).resolve().parent.parent; LOCK = ICI / "serveur/mods.lock.json"
API = "https://api.modrinth.com/v2/"
def get(u):
    with urllib.request.urlopen(urllib.request.Request(u, headers={"User-Agent": "nexus-pack"}), timeout=60) as r: return r.read()
def versions(p): return json.loads(get(API + f"project/{p}/version?" + urllib.parse.urlencode({"loaders": '["neoforge"]', "game_versions": '["1.21.1"]'})))
def figer():
    lock, noms, file = {}, {}, []
    for l in (ICI / "serveur/mods.txt").read_text().splitlines():
        l = l.split("#")[0].split()
        if l: file.append((l[0], l[1], l[2] if len(l) > 2 else None, None))
    while file:
        slug, cote, vid, par = file.pop(0)
        try: p = json.loads(get(API + "project/" + slug))
        except Exception as e: print("✗", slug, e); continue
        if p["id"] in lock:
            if lock[p["id"]]["cote"] != cote: lock[p["id"]]["cote"] = "deux"
            continue
        vs = versions(p["id"]); v = next((x for x in vs if vid in (x["id"], x["version_number"])), None) or next((x for x in vs if x["version_type"] == "release"), None) or (vs[0] if vs else None)
        if not v: print("✗", p["slug"], "pas de version", "(voulu par " + par + ")" if par else ""); continue
        f = next((x for x in v["files"] if x["primary"]), v["files"][0])
        lock[p["id"]] = {"slug": p["slug"], "cote": cote, "version": v["version_number"], "fichier": f["filename"], "url": f["url"], "sha512": f["hashes"]["sha512"], "sha1": f["hashes"]["sha1"], "taille": f["size"], "licence": p["license"]["id"], "voulu_par": par}
        for d in v["dependencies"]:
            if d["dependency_type"] == "required" and d["project_id"]: file.append((d["project_id"], cote, d["version_id"], p["slug"]))
            if d["dependency_type"] == "incompatible" and d["project_id"]: lock[p["id"]].setdefault("incompatible", []).append(d["project_id"])
    for i, m in lock.items():
        for x in m.get("incompatible", []):
            if x in lock: print("⚠", m["slug"], "incompatible avec", lock[x]["slug"])
    LOCK.write_text(json.dumps(dict(sorted(lock.items(), key=lambda k: k[1]["slug"])), indent=1, ensure_ascii=False) + "\n")
    for m in sorted(lock.values(), key=lambda m: m["slug"]): print(f"{m['slug']:32} {m['cote']:8} {m['version']:28} {m['taille']/1e6:6.1f} Mo  {m['licence']}")
def serveur(d):
    d = Path(d); d.mkdir(parents=True, exist_ok=True); garde = set()
    for m in json.loads(LOCK.read_text()).values():
        if m["cote"] == "client": continue
        f = d / m["fichier"]; garde.add(f.name)
        if not f.exists() or hashlib.sha512(f.read_bytes()).hexdigest() != m["sha512"]:
            b = get(m["url"]); assert hashlib.sha512(b).hexdigest() == m["sha512"], m["slug"]; f.write_bytes(b)
    for f in d.glob("*.jar"):
        if f.name not in garde and not f.name.startswith("nexus-"): f.rename(f.with_suffix(".jar.retire")); print("mis de côté :", f.name)
    print(len(garde), "mods")
def mrpack(out):
    fs = [{"path": "mods/" + m["fichier"], "hashes": {"sha1": m["sha1"], "sha512": m["sha512"]}, "env": {"client": "unsupported" if m["cote"] == "serveur" else "required", "server": "unsupported" if m["cote"] == "client" else "required"}, "downloads": [m["url"]], "fileSize": m["taille"]} for m in json.loads(LOCK.read_text()).values()]
    jar = max((ICI / "mod/build/libs").glob("nexus-*.jar"), key=lambda p: p.stat().st_mtime); ver = jar.stem.rsplit("-", 1)[1]
    with zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED) as z:
        z.writestr("modrinth.index.json", json.dumps({"formatVersion": 1, "game": "minecraft", "versionId": ver, "name": "Nexus", "files": fs, "dependencies": {"minecraft": "1.21.1", "neoforge": "21.1.268"}}))
        z.write(jar, "overrides/mods/" + jar.name)
        for f in (ICI / "serveur/client").rglob("*"):
            if f.is_file(): z.write(f, "overrides/" + str(f.relative_to(ICI / "serveur/client")))
    print(out, len(fs), "mods")
a = sys.argv[1:]
if a[:1] == ["figer"]: figer()
elif len(a) == 2 and a[0] in ("serveur", "mrpack"): globals()[a[0]](a[1])
else: print(__doc__)
