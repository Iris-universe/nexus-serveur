#!/usr/bin/env python3
"""Installer comme un joueur, à partir des SEULS liens du site, dans un dossier vide, puis lancer le vrai jeu.
  client-neuf.py https://nexus.januscraft.com/ DOSSIER [--monde]     lit la page Télécharger, prend le modpack, vérifie sa somme, prend chaque mod chez son auteur (somme vérifiée), pose les réglages
  puis : LANCE=1 pour démarrer le jeu sans écran (portablemc, NeoForge pris chez NeoForge). Le journal est dans DOSSIER/jeu/logs/latest.log"""
import concurrent.futures, hashlib, html, io, json, os, re, subprocess, sys, urllib.parse, urllib.request, zipfile
from pathlib import Path
site, d = sys.argv[1], Path(sys.argv[2]); prendre = lambda u: urllib.request.urlopen(urllib.request.Request(u, headers={"User-Agent": "essai-installation"}), timeout=60).read()
page = prendre(urllib.parse.urljoin(site, "telecharger/")).decode(); l = [(urllib.parse.urljoin(site + "telecharger/", html.unescape(m[1])), m[2]) for m in re.finditer(r'<li><a href="([^"]+)" download>.*?<code class="somme"[^>]*>([0-9a-f]{64})</code>', page)]
sommes = {}
for u, s in l:
    if u.endswith("-sources.tar"): continue
    x = prendre(u); assert hashlib.sha256(x).hexdigest() == s, f"somme fausse : {u}"; sommes[u.rsplit("/", 1)[1]] = x; print("✓", u.rsplit("/", 1)[1], len(x))
gros = urllib.parse.urljoin(site + "telecharger/", re.search(r'class="bouton gros" href="([^"]+)" download', page)[1]).rsplit("/", 1)[1]; z = zipfile.ZipFile(io.BytesIO(sommes[gros])); i = json.loads(z.read("modrinth.index.json")); J = d / "jeu"; J.mkdir(parents=True)
def un(f):
    x = prendre(f["downloads"][0]); assert hashlib.sha512(x).hexdigest() == f["hashes"]["sha512"] and len(x) == f["fileSize"], f["path"]; p = J / f["path"]; p.parent.mkdir(parents=True, exist_ok=True); p.write_bytes(x)
fs = [f for f in i["files"] if f.get("env", {}).get("client") != "unsupported"]
with concurrent.futures.ThreadPoolExecutor(6) as e: list(e.map(un, fs))
for r in ("overrides/", "client-overrides/"):
    for n in z.namelist():
        if n.startswith(r) and not n.endswith("/"): p = J / n[len(r):]; assert J.resolve() in p.resolve().parents; p.parent.mkdir(parents=True, exist_ok=True); p.write_bytes(z.read(n))
print("✓", len(fs), "mods pris chez leurs auteurs ;", i["dependencies"]); (d / "neoforge").write_text(i["dependencies"]["neoforge"])
