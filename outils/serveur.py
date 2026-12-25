#!/usr/bin/env python3
"""serveur.py [VERSION]   fabrique dist/serveur/ : ce que serveur/serveur-mc.mjs (xb serveur-mc) télécharge pour installer un serveur chez n'importe qui.
  serveur.json   version, NeoForge, mods : adresses officielles et empreintes · le mod, tel qu'il est dans le modpack des joueurs · l'univers · le modpack · serveur-mc.mjs
À joindre à la version GitHub (publier.sh le fait). UNIVERS=dossier : un autre univers que ce qui est poussé pour ../univers-atelier."""
import base64, gzip, hashlib, io, json, os, re, shutil, subprocess, sys, tarfile, tempfile, urllib.request, zipfile
from pathlib import Path
ICI = Path(__file__).resolve().parent.parent; NF = "21.1.268"; MAVEN = f"https://maven.neoforged.net/releases/net/neoforged/neoforge/{NF}/neoforge-{NF}-installer.jar"
DEPOT = "https://github.com/Iris-universe/nexus-serveur/releases/download/"   # seulement pour le lien du modpack
def h(b, a="sha512"): return hashlib.new(a, b).hexdigest()
def neutre(p, b):
    """Rien de personnel dans l'univers livré : pas d'admins, pas sa ville, des dépôts lisibles sans clé SSH."""
    if p == "univers.json":
        u = json.loads(b); u.pop("admins", None)
        for x in u.get("inclus", []): x["depot"] = re.sub(r"^git@github\.com:", "https://github.com/", x["depot"])
        n = u.get("internet", {})
        if n: n["fuseau"] = "Europe/Paris"
        for s in n.get("sources", {}).values():
            s["url"] = re.sub(r"latitude=[\d.-]+&longitude=[\d.-]+", "latitude=48.85&longitude=2.35", s["url"])
            for d in s.get("donnees", {}).values(): d["nom"] = re.sub(r" à [A-ZÉ][\w-]+$", " à Paris", d["nom"])
        return (json.dumps(u, ensure_ascii=False, indent=1) + "\n").encode()
    return b.replace(b"git@github.com:", b"https://github.com/") if p == "inclus/verrou.json" else b
def main(v):
    d = ICI / "dist/serveur"; shutil.rmtree(d, ignore_errors=True); d.mkdir(parents=True); pack = ICI / f"dist/nexus-{v}.mrpack"
    with zipfile.ZipFile(pack) as z:
        assert json.loads(z.read("modrinth.index.json"))["versionId"] == v; jar = [n for n in z.namelist() if re.fullmatch(r"overrides/mods/nexus-[^/]*\.jar", n)]; assert len(jar) == 1; nom = jar[0].split("/")[-1]; mod = z.read(jar[0])
    (d / nom).write_bytes(mod); shutil.copy(pack, d)
    with tempfile.TemporaryDirectory() as t:
        U = os.environ.get("UNIVERS")
        if not U:
            U = Path(t) / "u"; U.mkdir(); src = ICI.parent / "univers-atelier"; subprocess.run(["git", "-C", src, "fetch", "-q", "origin"], check=True)
            with tarfile.open(fileobj=io.BytesIO(subprocess.run(["git", "-C", src, "archive", "origin/main"], check=True, capture_output=True).stdout)) as a: a.extractall(U, filter="data")
        s = Path(t) / "s"; s.mkdir(); subprocess.run([sys.executable, ICI / "outils/univers.py", "poser", U, s], check=True)
        u = {str(f.relative_to(s / "univers")): neutre(str(f.relative_to(s / "univers")), f.read_bytes()) for f in sorted((s / "univers").rglob("*")) if f.is_file()}
    b = gzip.compress(json.dumps({k: base64.b64encode(x).decode() for k, x in u.items()}).encode(), 9, mtime=0); (d / "univers.json.gz").write_bytes(b)
    with urllib.request.urlopen(MAVEN, timeout=120) as r: nf = r.read()
    with urllib.request.urlopen(MAVEN + ".sha256", timeout=60) as r: assert r.read().decode().strip() == h(nf, "sha256")
    lock = json.loads((ICI / "serveur/mods.lock.json").read_text())
    m = {"format": 1, "version": v, "minecraft": "1.21.1", "neoforge": {"version": NF, "url": MAVEN, "sha256": h(nf, "sha256")}, "nexus": {"fichier": nom, "sha512": h(mod)}, "univers": {"fichier": "univers.json.gz", "sha512": h(b)},
         "modpack": f"{DEPOT}v{v}/{pack.name}", "mods": [{k: x[k] for k in ("slug", "fichier", "url", "sha512", "licence")} for x in sorted(lock.values(), key=lambda x: x["slug"]) if x["cote"] != "client"]}
    (d / "serveur.json").write_text(json.dumps(m, indent=1, ensure_ascii=False) + "\n"); shutil.copy(ICI / "serveur/serveur-mc.mjs", d); print(d, v, len(m["mods"]), "mods,", len(u), "fichiers d'univers")
if __name__ == "__main__":
    if sys.argv[1:2] in (["-h"], ["--help"]): print(__doc__)
    else: main(sys.argv[1] if len(sys.argv) > 1 else re.search(r"^version = '(.*)'", (ICI / "mod/build.gradle").read_text(), re.M)[1])
