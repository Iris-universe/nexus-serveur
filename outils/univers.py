#!/usr/bin/env python3
"""Un univers = un dossier git (voir docs/ARCHITECTURE.md).
  univers.py nouveau DOSSIER ID "Nom"     un univers vide, prêt à lancer
  univers.py verifier DOSSIER             tout est lisible, rien ne manque, les pièces incluses n'ont pas été retouchées
  univers.py verrouiller DOSSIER          va chercher ce que « inclus » demande, au commit exact, et le copie dans inclus/
  univers.py copier DOSSIER DEPOT ID NOM  copie une pièce d'un autre univers (branche principale) sous NOTRE nom, avec son origine et sa licence
  univers.py poser DOSSIER SERVEUR        met l'univers dans un serveur (puis en jeu : /nexus recharger)

univers.json : "inclus": [{"univers": "atelier", "depot": "https://… ou un dossier", "commit": "40 caractères", "pieces": ["balise"], "mobs": [], "ensembles": [], "lecons": [], "data": false}]
"data": true prend aussi ses dimensions, structures et recettes, avec ses règles d'accès et d'arrivée (elles ne valent que chez lui)."""
import hashlib, json, re, shutil, subprocess, sys, tempfile
from pathlib import Path
NOM = re.compile(r"[a-z0-9][a-z0-9_-]{0,31}"); LIBRES = ("pieces", "mobs", "ensembles", "lecons")
def shaders(o): return sorted({x["shader"] for x in o if isinstance(x, dict) and "shader" in x})   # noms de shaders/NOM.glsl que ces descriptions demandent
def stop(m): sys.exit("✗ " + m)
def lire(p):
    try: return json.loads(Path(p).read_text())
    except (OSError, ValueError) as e: stop(f"{p} : {e}")
def ecrire(p, d): p = Path(p); p.parent.mkdir(parents=True, exist_ok=True); p.write_text(json.dumps(d, ensure_ascii=False, indent=1) + "\n")
def sha(b): return hashlib.sha256(b).hexdigest()
def git(*a, d=None): return subprocess.run(["git", "-c", "core.hooksPath=/dev/null", "-c", "protocol.ext.allow=never", *(["-C", str(d)] if d else []), *a], check=True, capture_output=True, text=True).stdout.strip()
def univers(d):
    u = lire(Path(d) / "univers.json")
    if not NOM.fullmatch(u.get("id", "")) or u["id"] in ("nexus", "minecraft"): stop("id refusé")
    if u.get("contrat") != 1: stop("contrat : 1")
    return u
def prendre(depot, commit, t):
    """Le dépôt à ce commit, sans rien exécuter de lui. Pas de sous-modules, pas de liens."""
    if depot.startswith("-"): stop("dépôt refusé")
    git("clone", "--quiet", "--no-checkout", "--", depot, str(t)); git("checkout", "--quiet", "--detach", commit or "HEAD", d=t); return git("rev-parse", "HEAD", d=t)
def nouveau(d, i, nom):
    d = Path(d)
    if (d / "univers.json").exists(): stop("il y a déjà un univers ici")
    ecrire(d / "univers.json", {"id": i, "nom": nom, "contrat": 1, "licence": "MIT", "requis": ["piece@1", "effets@1"], "inclus": [], "arrivees": {}}); univers(d)
    ecrire(d / "pieces/exemple.json", {"nom": "Exemple", "etat": "idee", "mm": 64, "effet": "Change-moi.", "etiquettes": [], "boites": [[0, 0, 0, 64, 48, 64, "#3a3e4a"], [16, 48, 16, 48, 64, 48, "#ff9a3d", 1]],
        "lumiere": True, "effets": [{"quand": "utiliser", "fait": [{"action": "signal", "secondes": 2}, {"action": "son", "id": "minecraft:block.note_block.bell"}]}]})
    print("✓", d)
def verrouiller(d):
    d = Path(d); u = univers(d); verrou = {}; neuf = Path(tempfile.mkdtemp(prefix="inclus-", dir=d))
    try:
        for x in u.get("inclus", []):
            i = x["univers"]
            if not NOM.fullmatch(i) or i in (u["id"], "nexus", "minecraft"): stop(f"univers inclus refusé : {i}")
            if not re.fullmatch(r"[0-9a-f]{40}", x.get("commit", "")): stop(f"{i} : il faut le commit entier (40 caractères), pas une branche")
            with tempfile.TemporaryDirectory() as t:
                c = prendre(x["depot"], x["commit"], Path(t) / "d"); s = Path(t) / "d"; v = univers(s)
                if v["id"] != i: stop(f"ce dépôt est « {v['id']} », pas « {i} »")
                e = {}
                for g in LIBRES:
                    for n in x.get(g, []):
                        if not NOM.fullmatch(n): stop(f"nom refusé : {n}")
                        f = s / g / f"{n}.json"
                        if f.is_symlink() or not f.is_file(): stop(f"{i} n'a pas {g}/{n} à ce commit")
                        b = f.read_bytes(); lire(f); z = neuf / i / g / f.name; z.parent.mkdir(parents=True, exist_ok=True); z.write_bytes(b); e[f"{g}/{n}.json"] = sha(b)
                veut = shaders([lire(f) for g in ("pieces", "mobs") for f in (neuf / i / g).glob("*.json")] + (list(v.get("rendus", {}).values()) if x.get("data") else []))
                for n in veut:
                    f = s / "shaders" / f"{n}.glsl"
                    if not NOM.fullmatch(n) or f.is_symlink() or not f.is_file(): stop(f"{i} n'a pas shaders/{n}.glsl à ce commit")
                    z = neuf / i / "shaders" / f.name; z.parent.mkdir(parents=True, exist_ok=True); z.write_bytes(f.read_bytes()); e[f"shaders/{n}.glsl"] = sha(f.read_bytes())
                if x.get("data"):
                    for f in sorted(s.glob("data/**/*")):
                        if f.is_symlink(): stop(f"{i} : lien refusé dans data/")
                        if f.is_file(): r = f.relative_to(s); z = neuf / i / r; z.parent.mkdir(parents=True, exist_ok=True); z.write_bytes(f.read_bytes()); e[str(r)] = sha(f.read_bytes())
                    ecrire(neuf / i / "univers.json", {k: v[k] for k in ("id", "nom", "licence", "acces", "dimensions", "arrivees", "creuser", "requis", "rendus") if k in v}); e["univers.json"] = sha((neuf / i / "univers.json").read_bytes())
                verrou[i] = {"depot": x["depot"], "commit": c, "licence": v.get("licence", "?"), "fichiers": e}
        ecrire(neuf / "verrou.json", verrou); shutil.rmtree(d / "inclus", ignore_errors=True); neuf.rename(d / "inclus")
    finally: shutil.rmtree(neuf, ignore_errors=True)
    print("✓", sum(len(v["fichiers"]) for v in verrou.values()), "fichiers inclus")
def verifier(d):
    d = Path(d); u = univers(d); n = 0
    for g in LIBRES:
        for f in sorted((d / g).glob("*.json")): lire(f); n += 1; NOM.fullmatch(f.stem) or stop(f"nom refusé : {f.name}")
    for x in shaders([lire(f) for g in ("pieces", "mobs") for f in (d / g).glob("*.json")] + list(u.get("rendus", {}).values())): (d / "shaders" / f"{x}.glsl").is_file() or stop(f"il manque shaders/{x}.glsl")
    verrou = lire(d / "inclus/verrou.json") if (d / "inclus/verrou.json").exists() else {}
    for x in u.get("inclus", []):
        v = verrou.get(x["univers"])
        if not v or v["commit"] != x["commit"]: stop(f"{x['univers']} : lance « univers.py verrouiller »")
    la = {str(f.relative_to(d / "inclus")): sha(f.read_bytes()) for f in (d / "inclus").glob("*/**/*") if f.is_file()}; voulu = {f"{i}/{k}": h for i, v in verrou.items() for k, h in v["fichiers"].items()}
    if la != voulu: stop("inclus/ ne correspond pas au verrou : " + ", ".join(sorted(k for k in la.keys() | voulu.keys() if la.get(k) != voulu.get(k))))
    print(f"✓ {u['nom']} : {n} fichiers à lui, {len(la)} inclus")
def copier(d, depot, i, nom):
    d = Path(d); univers(d)
    if not NOM.fullmatch(nom) or not NOM.fullmatch(i): stop("nom refusé")
    with tempfile.TemporaryDirectory() as t:
        c = prendre(depot, None, Path(t) / "d"); s = Path(t) / "d"; v = univers(s); f = s / "pieces" / f"{i}.json"
        if f.is_symlink() or not f.is_file(): stop(f"pas de pièce {i}")
        if (d / "pieces" / f"{nom}.json").exists(): stop(f"{nom} existe déjà ici")
        ecrire(d / "pieces" / f"{nom}.json", {**lire(f), "origine": {"univers": v["id"], "piece": i, "commit": c, "licence": v.get("licence", "?")}})
    print("✓", nom)
def poser(d, serveur):
    verifier(d); d = Path(d); s = Path(serveur) / "univers"; t = s.with_name("univers.neuf"); shutil.rmtree(t, ignore_errors=True); t.mkdir()
    shutil.copy(d / "univers.json", t)
    for g in (*LIBRES, "shaders", "inclus", "data"):
        if (d / g).is_dir(): shutil.copytree(d / g, t / g)
    a = s.with_name("univers.avant"); shutil.rmtree(a, ignore_errors=True)
    if s.exists(): s.rename(a)
    t.rename(s); print("✓ posé dans", s)
F = {"nouveau": (nouveau, 3), "verifier": (verifier, 1), "verrouiller": (verrouiller, 1), "copier": (copier, 4), "poser": (poser, 2)}
a = sys.argv[1:]
if a and a[0] in F and len(a) == F[a[0]][1] + 1: F[a[0]][0](*a[1:])
else: sys.exit(__doc__)
