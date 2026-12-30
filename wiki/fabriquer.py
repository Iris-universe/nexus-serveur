#!/usr/bin/env python3
"""fabriquer.py SORTIE   refait tout le site du mod depuis ce que les joueurs reçoivent vraiment : dist/serveur (jar, modpack, univers).
  --serveur DOSSIER   autre dossier que dist/serveur        --sources FICHIER   les sources du Linux des ordinateurs (GPL), liées à la page Télécharger
Pièces, recettes, machines, liens entre elles, scènes, versions, recherche, icônes : rien n'est tenu à la main. Écrits à la main : textes/fr (guides, phrases du site), page/ (style, moteur 3D), et les scènes du mod.
SORTIE est échangée d'un coup à la fin ; si quelque chose manque ou fuit, rien ne change. Icônes gardées dans ~/.cache/nexus-wiki/icones."""
import base64, gzip, hashlib, html, io, json, os, re, shutil, sys, time, zipfile
from concurrent.futures import ProcessPoolExecutor
from pathlib import Path
from PIL import Image
sys.path.insert(0, str(Path(__file__).resolve().parent))
import formes as F, icones, minecraft
from texte import Texte
ICI = Path(__file__).resolve().parent; DEPOT = ICI.parent; CACHE = Path.home() / ".cache/nexus-wiki/icones"; h = html.escape
LANGUE = "fr"; T = json.loads((ICI / f"textes/{LANGUE}/site.json").read_text())
FAMILLES = ["capteurs", "controles", "lumiere", "son", "energie", "donnees", "ordis", "bouge", "atelier", "porter", "structure", "composants"]   # Famille.java, même ordre
DU_MOD = {"bion_micro": "capteurs", "bion_gyro": "capteurs", "bion_interface": "controles", "bion_nfc": "controles", "bion_radio": "donnees", "bion_ir": "donnees", "bion_lumiere": "lumiere", "face_rgb": "lumiere", "face_matrice": "lumiere", "face_matrice_16": "lumiere", "face_hologramme": "lumiere", "nid": "lumiere",
          "face_batterie": "energie", "dock": "energie", "face_tuyau_a": "bouge", "face_tuyau_b": "bouge", "cubion_tuyau": "bouge", "cubion": "structure"}
AUTRES = {"tuyau": "bouge", "cle_tuyau": "bouge", "magasin": "blocs", "etal": "blocs", "anneau": "blocs", "poteau": "energie", "cable": "energie", "tablette": "blocs", "telephone": "blocs", "silicium": "matieres"}
ANCIENS = {"generateur", "panneau", "bloc_batterie", "interrupteur", "lampe", "prise", "pupitre"}
def famille(id, o):
    """Famille.lire, le même calcul que le magasin du jeu."""
    if o.get("famille"): return o["famille"]
    m = o.get("machine") if isinstance(o.get("machine"), dict) else {}; g = m.get("geste", ""); un = lambda d, *l: any(k in d for k in l)
    if un(o, "ordi", "cerveau"): return "ordis"
    if un(o, "tenue"): return "porter"
    if un(o, "mesure"): return "capteurs"
    if un(o, "commande", "serrure", "carte", "manette", "telecommande") or un(m, "interrupteur", "redstone", "portail"): return "controles"
    if un(o, "son"): return "son"
    if un(o, "affiche", "rayon", "lumiere", "socle") or un(m, "lampe", "projecteur"): return "lumiere"
    if un(o, "liaison") or un(m, "antenne", "passerelle", "donnee", "deplie") and "produit" not in m or ":prise-" in id and not m or "dock-" in id and not m: return "donnees"
    if un(m, "appui", "amarrage", "jeu") or g in ("roue", "moteur", "servo", "bras", "vibreur", "air", "aimant"): return "bouge"
    if un(m, "reserve", "produit", "secteur", "chaud", "combustible", "douze", "abri") or g in ("froid", "chaud", "souffle"): return "energie"
    if un(m, "chaine", "tapis", "foreuse", "fer", "etain", "etabli", "comptoir", "pince", "poseuse", "plateau", "portique", "tete", "bobine", "cuivre", "coques") or un(o, "donne", "broche") or g: return "atelier"
    return "structure"

class Site:
    def __init__(s, serveur, sortie, sources):
        s.src = serveur; s.fin = sortie; s.out = sortie.with_name(sortie.name + ".neuf"); s.sources = sources; shutil.rmtree(s.out, ignore_errors=True); s.out.mkdir(parents=True)
        s.meta = json.loads((serveur / "serveur.json").read_text()); s.v = s.meta["version"]; s.jarf = serveur / s.meta["nexus"]["fichier"]; s.packf = serveur / f"nexus-{s.v}.mrpack"
        b = s.jarf.read_bytes(); assert hashlib.sha512(b).hexdigest() == s.meta["nexus"]["sha512"], "le jar n'est pas celui de serveur.json"
        s.jar = F.Jar(zipfile.ZipFile(io.BytesIO(b))); s.u = {k: base64.b64decode(x) for k, x in json.loads(gzip.open(serveur / "univers.json.gz").read()).items()}
        s.cat = s.jar.json("catalogue.json"); s.lang = s.jar.json("assets/nexus/lang/fr_fr.json"); s.nid = json.loads(s.u["univers.json"])["id"]
        s.pieces = {}; s.formes = {}; s.machines = {}; s.recettes = {}; s.alertes = []; s.icones = {}; s.recherche = []
    # ---- lire
    def uj(s, k): return json.loads(s.u[k])
    def lire(s):
        J = s.jar; C = s.cat
        for k in (16, 28, 64): J.image(f"nexus:block/connecteur_{k}")
        def ajoute(id, **o): s.pieces[id] = {"id": id, "effet": "", "etat": None, "mm": None, "brut": {}, **o}
        for id, b in C["bions"].items():
            ep = 16 if b.get("ep") is None and b.get("face") else b.get("ep"); n = b["mm"]; mm = [n, n, ep] if b.get("face") else [n, n, n]
            ajoute("nexus:" + id, nom=b["nom"], effet=b["effet"], etat=b["etat"], mm=mm, plaque=bool(b.get("face")), brut=b, fam=DU_MOD.get(id, "structure"), prix=sum(C["composants"][k]["prix"] * q for k, q in b.get("recette", {}).items()) or None, genre="bion")
            if id == "cubion_tuyau": continue
            fin, leger = J.forme_modele(f"nexus:item/{id}"), J.forme_modele(f"nexus:block/{id}")
            f = leger or fin; cs = F.dessin_connecteurs(F.connecteurs(b, mm), mm, bool(b.get("face")), lambda t: J.image(f"nexus:block/connecteur_{t}"))
            s.formes["nexus:" + id] = {"b": f["b"], "m": f["m"] + cs}; vif = J.forme_modele(f"nexus:block/{id}_on")
            if vif: s.formes["nexus:" + id]["on"] = vif["m"] + cs
            if fin and leger: s.formes["fin:nexus:" + id] = {"b": fin["b"], "m": s.recaler(fin["m"], leger["m"]) + cs}
        for id, c in C["composants"].items():
            ajoute("nexus:" + id, nom=c["nom"], mm=c.get("mm"), brut=c, fam="composants", prix=c["prix"], genre="composant")
            s.formes["nexus:" + id] = F.forme_boites([[*b[:7], 0] for b in c["vue"]], c["mm"], False) if c.get("vue") else J.forme_modele(f"nexus:item/{id}")
        for k, n in s.lang.items():
            if not k.startswith(("block.nexus.", "item.nexus.")): continue
            id = k.split(".")[2]
            if "nexus:" + id in s.pieces or id in ("cadre", "colis", "poteau_haut", "ensemble", "plan", "plan_ensemble", "porte") or id in ANCIENS: continue
            f = J.forme_modele(f"nexus:block/{'anneau_3' if id == 'anneau' else id}" if k.startswith("block") and id != "tuyau" else f"nexus:item/{id}")
            ajoute("nexus:" + id, nom=n, effet=T["effets"].get(id, ""), fam=AUTRES.get(id, "matieres"), genre="bloc" if k.startswith("block") else "objet"); s.formes["nexus:" + id] = f or {"b": minecraft.G["lingot"]("#8f98b4", "#c3cad8"), "m": []}
        s.formes["nexus:anneau"] = {**J.forme_modele("nexus:block/anneau_0"), "on": J.forme_modele("nexus:block/anneau_3")["m"]}
        s.formes["fin:nexus:anneau"] = J.forme_modele("nexus:block/anneau_3"); s.formes["nexus:tuyau"] = F.tuyau([4, 5]); s.formes["nexus:tuyau"]["m"][0]["p"] = [round(v * .5, 1) if i % 3 == 0 else v for i, v in enumerate(s.formes["nexus:tuyau"]["m"][0]["p"])]
        l = [(f"{m[1] or s.nid}:{m[2]}", s.uj(k)) for k in s.u if (m := re.fullmatch(r"(?:inclus/([\w-]+)/)?pieces/([\w-]+)\.json", k))]
        for id, d in [(f"nexus:{m[1]}", s.jar.json(k)) for k in s.jar.z.namelist() if (m := re.fullmatch(r"pieces/([\w-]+)\.json", k))] + l:
            if isinstance(d.get("mm"), int): d["mm"] = [d["mm"]] * 3
            ajoute(id, nom=d["nom"], effet=d["effet"], etat=d["etat"], mm=d.get("mm"), plaque=bool(d.get("face")), brut=d, fam=famille(id, d), prix=d.get("prix"), genre="piece")
            if d.get("boites"):
                cs = F.dessin_connecteurs(F.connecteurs(d, d["mm"]), d["mm"], bool(d.get("face")), lambda t: J.image(f"nexus:block/connecteur_{t}"))
                f = F.forme_boites(d["boites"], d["mm"], bool(d.get("face"))); f["m"] = cs; s.formes[id] = f
                if d.get("detail"): g = F.forme_boites(d["detail"], d["mm"], bool(d.get("face"))); g["m"] = cs; s.formes["fin:" + id] = g
            elif d.get("pcb"): s.formes[id] = {"b": [[-d["pcb"]["mm"][0] / 2, -2, -d["pcb"]["mm"][1] / 2, d["pcb"]["mm"][0] / 2, 2, d["pcb"]["mm"][1] / 2, d["pcb"]["vernis"], 0]], "m": []}
            else: s.formes[id] = s.formes["nexus:coque"]
        s.formes["nexus:cubion_tuyau"] = s.assemble([("nexus:cubion", F.ROT[8], [0, 0, 0]), ("nexus:face_tuyau_a", F.ROT[8], [0, 0, -56]), ("nexus:face_tuyau_b", F.ROT[12], [0, 0, 56])])
        for k in s.u:
            m = re.fullmatch(r"(?:inclus/([\w-]+)/)?ensembles/([\w-]+)\.json", k)
            if m: s.machines[f"{m[1] or s.nid}:{m[2]}"] = {"id": f"{m[1] or s.nid}:{m[2]}", **s.uj(k)}
        # adresses courtes : le nom sans l'univers ; en cas de doublon la pièce la garde, l'autre dit ce qu'elle est
        pris = {}
        for g in ("piece", "bion", "bloc", "objet", "composant"):
            for p in s.pieces.values():
                if p["genre"] != g: continue
                a = p["id"].split(":")[1].replace("_", "-"); a = a if a not in pris else f"{a}-{g}"; assert a not in pris, a; pris[a] = p["id"]; p["slug"] = a
    def recaler(s, fin, leger):
        """La forme en main se recentre sur celle du décor : même milieu, même taille."""
        def b(l): p = [v for m in l for v in m["p"]]; return [(min(p[i::3]), max(p[i::3])) for i in range(3)]
        a, c = b(fin), b(leger); k = max(c[0][1] - c[0][0], 1e-6) / max(a[0][1] - a[0][0], 1e-6); o = [(c[i][0] + c[i][1]) / 2 - k * (a[i][0] + a[i][1]) / 2 for i in range(3)]
        return [{**m, "p": [round(v * k + o[i % 3], 2) for i, v in enumerate(m["p"])]} for m in fin]
    def assemble(s, l):
        out = {"b": [], "m": []}
        for id, R, o in l:
            f = s.formes[id]
            def t(v): return [round(sum(R[i][k] * v[k] for k in range(3)) + o[i], 2) for i in range(3)]
            for b in f["b"]: p, q = t(b[:3]), t(b[3:6]); out["b"].append([min(x, y) for x, y in zip(p, q)] + [max(x, y) for x, y in zip(p, q)] + b[6:])
            for m in f["m"]: out["m"].append({**m, "p": [c for i in range(0, len(m["p"]), 3) for c in t(m["p"][i:i + 3])]})
        return out
    # ---- recettes et liens
    def ingredient(s, i):
        if isinstance(i, list): return s.ingredient(i[0])
        if "children" in i: return s.ingredient(i["children"][0])
        if "tag" in i:
            k = i["tag"].removeprefix("c:"); v = minecraft.ETIQUETTES.get(k)
            if not v: s.alertes.append(f"étiquette inconnue {k}"); return "minecraft:stone"
            return v if ":" in v else "minecraft:" + v
        if "components" in i:
            p = i["components"]["nexus:piece"]
            return p if p in s.pieces else "elec" if "elec-" in p or p.endswith("-brasee") else s.alertes.append(f"pièce inconnue {p}") or "elec"
        return i["item"]
    def lire_recettes(s):
        l = [(n.split("/")[-1][:-5], s.jar.json(n)) for n in sorted(s.jar.noms) if re.fullmatch(r"data/nexus/recipe/.*\.json", n)] + [(k.split("/")[-1][:-5], s.uj(k)) for k in sorted(s.u) if "/recipe/" in k]
        for nom, r in l:
            if r.get("neoforge:conditions") and any(c["type"] == "nexus:sans_bions" for c in r["neoforge:conditions"]): continue
            if "result" not in r or nom.startswith("ancien-"): continue
            res = r["result"]; id = res.get("components", {}).get("nexus:piece") or res["id"]
            if id not in s.pieces: s.alertes.append(f"recette {nom} : résultat inconnu {id}") if not id.startswith("minecraft:") else None; continue
            four = r["type"].split(":")[1] in ("smelting", "blasting"); ing = [s.ingredient(i) for i in (r.get("ingredients") or [r["ingredient"]])]
            genre = "four" if four else "monter" if nom.startswith("monter") else "recup" if nom.startswith("recup") else "table"; x = {"n": res.get("count", 1), "ing": ing, "genre": genre}
            q = s.recettes.setdefault(id, [])
            if x not in q: q.append(x)
        o = {"table": 0, "four": 1, "monter": 2, "recup": 3}; [q.sort(key=lambda x: o[x["genre"]]) for q in s.recettes.values()]
    def lier(s):
        s.sert = {}; s.dans = {}; s.branche = {}
        for id, l in s.recettes.items():
            for r in l:
                if r["genre"] in ("table", "monter", "four"):
                    for i in r["ing"]: s.sert.setdefault(i, []).append(id) if id not in s.sert.get(i, []) else None
        for m in s.machines.values():
            m["poses"], m["compte"] = s.poses(m)
            for id in m["compte"]: s.dans.setdefault(id, []).append(m["id"])
        prises, acc = {}, {}
        for p in s.pieces.values():
            for k, d in (("prises", prises), ("accroches", acc)):
                for x in p["brut"].get(k, []): d.setdefault(x["type"], set()).add(p["id"])
        for t in prises:
            for a in prises[t]:
                for b in acc.get(t, ()):
                    if a != b: s.branche.setdefault(a, {}).setdefault(t, set()).add(b); s.branche.setdefault(b, {}).setdefault(t, set()).add(a)
    # ---- machines
    def ident(s, i): return i if ":" in i else "nexus:" + i
    def pose(s, p, bloc, dans=None):
        """Où est le milieu d'une pièce posée, en mm, et son sens (Pose.java)."""
        id = s.ident(p["id"]); q = s.pieces[id]; mm = q["mm"] or [128, 128, 128]; r = p.get("rot", 8); montee = "mm" in p
        t = [mm[0], mm[1], mm[2]] if montee else [c * 16 for c in F.cases(mm)]
        d = [abs(v) for v in F.tourner(r, t)]; c = p["mm"] if montee else [v * 16 for v in p["c"]]; o = [bloc[i] * 1024 + c[i] + d[i] / 2 for i in range(3)]
        if montee and q["plaque"]: k = F.tourner(r, [0, 0, 8 - mm[2] / 2]); o = [o[i] + k[i] for i in range(3)]
        return {"id": id, "o": [round(v, 1) for v in o], "r": r, **({"t": "#%06x" % int(x[1])} if (x := re.search(r"\bcl:(\d+)", p.get("r", ""))) else {})}
    def poses(s, m):
        l, n = [], {}; tuyaux = {tuple(b["o"]) for b in m["blocs"] if b.get("genre") == "tuyau"}
        def met(x): l.append(x); n[x["id"]] = n.get(x["id"], 0) + 1
        for b in m["blocs"]:
            c = [b["o"][i] * 1024 + 512 for i in range(3)]
            if b.get("genre") == "tuyau":
                V = [k for k, d in enumerate(((0, -1, 0), (0, 1, 0), (0, 0, -1), (0, 0, 1), (-1, 0, 0), (1, 0, 0))) if tuple(b["o"][i] + d[i] for i in range(3)) in tuyaux]
                if len(V) == 1: V = [V[0], V[0] ^ 1]
                f = "tuyau/" + "".join(map(str, V)); s.formes[f] = F.tuyau(V); met({"id": "nexus:tuyau", "f": f, "o": c, "r": 8})
            elif b.get("genre"): met({"id": "nexus:" + b["genre"], "o": c, "r": 8})
            for p in b.get("pieces", []): met(s.pose(p, b["o"]))
        for r in m.get("roulants", []):   # un cubion autour du tuyau, au milieu du bloc
            R = {"nord": 8, "sud": 12, "ouest": 16, "est": 20}[r["vers"]]; c = [r["o"][i] * 1024 + 512 for i in range(3)]
            for p in [{"id": "cubion", "c": [0, 0, 0], "rot": 8}] + r["pieces"]:
                x = s.pose(p, [0, 0, 0]); v = F.tourner(R, [a - 64 for a in x["o"]]); M = F.mul(F.ROT[R], F.ROT[x["r"]]); met({**x, "o": [c[i] + v[i] for i in range(3)], "r": F.ROT.index(M)})
        for i, c in enumerate(m.get("cables", [])):
            B = m["blocs"]; f = f"cable/{m['id']}/{i}"; s.formes[f] = F.cable([s.pose(B[b]["pieces"][p], B[b]["o"])["o"] for b, p in ((c[0], c[1]), (c[2], c[3]))], sol=9); met({"id": "nexus:cable", "f": f, "o": [0, 0, 0], "r": 8})
        return l, n
    # ---- images
    def dessiner_tout(s):
        CACHE.mkdir(parents=True, exist_ok=True); (s.out / "i").mkdir(); trav = []
        def demande(cle, posees, cote): trav.append((cle, posees, cote))
        for p in s.pieces.values(): demande(p["slug"], [(s.formes.get("fin:" + p["id"]) or s.formes[p["id"]], F.ROT[8], (0, 0, 0))], 192)
        for m in s.machines.values(): demande("m-" + m["id"].split(":")[1], [(s.formes[x.get("f", x["id"])] if "t" not in x else s.teinter(s.formes[x["id"]], x["t"]), F.ROT[x["r"]], x["o"]) for x in m["poses"]], 360)
        s.vus_mc |= {g["avec"][10:] for f in (DEPOT / "mod/src/main/resources/assets/nexus/lecons").glob("*.json") for e in json.loads(f.read_text())["etapes"] for g in e["gestes"] if g.get("avec", "").startswith("minecraft:")}   # ce qu'un clic de scène tient en main
        for k, (n, b) in minecraft.OBJETS.items():
            if k in s.vus_mc: demande("mc-" + k, [({"b": b, "m": []}, F.ROT[8], (0, 0, 0))], 128)
        demande("elec", [({"b": [[-40, -4, -30, 40, 0, 30, "#1c6b4a", 0], [-22, 0, -14, 8, 10, 12, "#bec4d2", 0], [16, 0, -20, 32, 8, -4, "#1a1c26", 0], [16, 0, 6, 32, 6, 20, "#d68e4e", 0]], "m": []}, F.ROT[8], (0, 0, 0))], 128)
        code = (ICI / "icones.py").read_bytes(); faire = []
        for cle, posees, cote in trav:
            imgs = {m["t"]: s.jar.images[m["t"]] for f, *_ in posees for m in f["m"] if m["t"]}
            e = hashlib.sha256(code + json.dumps([posees, cote], sort_keys=True).encode() + b"".join(i.tobytes() for i in imgs.values())).hexdigest()[:20]; c = CACHE / f"{e}.webp"
            s.icones[cle] = c
            if not c.exists(): faire.append((posees, imgs, cote, str(c)))
        if faire: print(len(faire), "images à dessiner", flush=True)
        with ProcessPoolExecutor(int(os.environ.get("COEURS", 2))) as x:
            for i, _ in enumerate(x.map(un_dessin, faire, chunksize=2)):
                if i % 40 == 39: print("  ", i + 1, flush=True)
        for cle, c in s.icones.items(): os.utime(c); shutil.copy(c, s.out / "i" / f"{cle}.webp")
    def teinter(s, f, c): return {"b": [[*b[:6], c, 1] if b[7] == 1 or b[6].lower() == "#a05cff" else b for b in f["b"]], "m": f["m"]}
    # ---- pour le moteur 3D
    def tassee(s, f):
        """Une forme pour le navigateur : dixièmes de mm en entiers, images par leur nom."""
        o = {"b": f["b"]}
        for q in ("m", "on"):
            if f.get(q): o[q] = [{k: ([round(v * 10) for v in x] if k == "p" else [round(v, 3) for v in x] if k == "u" else s.texture(x) if k == "t" else x) for k, x in m.items() if x is not None} for m in f[q]]
        return o
    def texture(s, n):
        im = s.jar.images[n]; e = hashlib.sha256(im.tobytes()).hexdigest()[:12]; f = s.out / "t" / f"{e}.png"; f.parent.mkdir(exist_ok=True)
        if not f.exists(): im.save(f, optimize=True)
        return e
    def ecrire(s, n, x):
        f = s.out / n; f.parent.mkdir(parents=True, exist_ok=True); f.write_text(x if isinstance(x, str) else json.dumps(x, ensure_ascii=False, separators=(",", ":")))
    def donnees(s):
        for p in s.pieces.values(): s.ecrire(f"d/p/{p['slug']}.json", {"mm": p["mm"], "f": s.tassee(s.formes.get("fin:" + p["id"]) or s.formes[p["id"]])})
        for m in s.machines.values(): s.ecrire(f"d/m/{m['id'].split(':')[1]}.json", s.paquet(m["poses"]))
        s.scenes = {}; D = DEPOT / "mod/src/main/resources/assets/nexus/lecons"
        for f in sorted(D.glob("*.json")):
            c = json.loads(f.read_text()); assert c["format"] == 1 and c["id"] == f.stem, f; s.scenes[c["id"]] = c; besoin = {}
            for e in c["etapes"]:
                for g in e["gestes"]:
                    if g["fait"] == "pose":
                        if "machine" in g:
                            l = s.poses_scene(g); l = [l[i] for i in g["seulement"]] if "seulement" in g else l; g["poses"] = [{**x, "f": x.get("f", x["id"])} for x in l]
                        elif "cable" in g: f = f"cable/{c['id']}/{g['nom']}"; s.formes[f] = F.cable([[v * 1024 for v in x] for x in g["cable"]], sol=9); g["poses"] = [{"f": f, "o": [v * 1024 for v in g["bloc"]], "r": 8}]
                        elif "forme" in g or "jeu" in g:
                            f = "jeu:" + g["jeu"] if "jeu" in g else g["forme"]
                            if f not in s.formes: s.formes[f] = s.bloc_du_jeu(g["jeu"]) if "jeu" in g else F.joueur() if f == "joueur" else s.jar.forme_modele(f)
                            g["poses"] = [{"f": f, "o": [v * 1024 + 512 for v in g["bloc"]], "r": g.get("rot", 8)}]
                        elif "c" in g or "mm" in g: x = s.pose(g, g["bloc"]); g["poses"] = [{**x, "f": x["id"]}]
                        else: g["poses"] = [{"f": s.ident(g["id"]), "o": [v * 1024 + 512 for v in g["bloc"]], "r": g.get("rot", 8)}]
                        besoin.update({x["f"]: 1 for x in g["poses"]})
                    elif g["fait"] == "jette" or g.get("avec"):
                        i = g.get("id") or g["avec"]; f = "objet:" + i if i.startswith("minecraft:") else i; g["f"] = f; besoin[f] = 1
                        if f not in s.formes: s.formes[f] = {"b": minecraft.OBJETS[i[10:]][1], "m": []}
            # ce qui affiche une image : où est son écran sur la pièce (Affiche.zone), pour « montre »
            G = [g for e in c["etapes"] for g in e["gestes"]]; montre = {n for g in G if g.get("montre") for n in g.get("noms") or [g["nom"]]}
            for g in G:
                if g["fait"] == "pose" and g["nom"] in montre:
                    for x in g["poses"]:
                        if (a := s.pieces.get(x["f"], {}).get("brut", {}).get("affiche")) and "zone" in a: z = a["zone"]; mm = s.pieces[x["f"]]["mm"]; x["ecran"] = [z[0] - mm[0] / 2, z[1] - mm[1] / 2, z[2] - mm[0] / 2, z[3] - mm[1] / 2]
            for x in c["sujets"]: assert x in s.pieces or x in s.machines or x == "faille" or x[0] == "#" and x[1:] in FAMILLES or x.startswith("minecraft:"), f"{f.name} : sujet {x}"
            for x in c.get("ensuite", []): assert (D / f"{x}.json").exists(), f"{f.name} : ensuite {x}"
            s.ecrire(f"d/s/{c['id']}.json", {"scene": c, "formes": {k: s.tassee(s.formes[k]) for k in besoin}})
    def poses_scene(s, g): o = g.get("bloc", [0, 0, 0]); return [{**x, "o": [round(x["o"][i] + o[i] * 1024, 1) for i in range(3)]} for x in s.machines[g["machine"]]["poses"]]
    def bloc_du_jeu(s, i): return {"b": minecraft.BLOCS[i[10:]], "m": []} if i[10:] in minecraft.BLOCS else {"b": [[round(v * 512 / 46, 1) for v in b[:6]] + b[6:] for b in minecraft.OBJETS[i[10:].split("[")[0]][1]], "m": []}
    def paquet(s, poses): return {"poses": [{**x, "f": x.get("f", x["id"]), "n": s.pieces[x["id"]]["nom"], "s": s.pieces[x["id"]]["slug"]} for x in poses], "formes": {k: s.tassee(s.formes[k]) for k in {x.get("f", x["id"]) for x in poses}}}

def un_dessin(a):
    posees, imgs, cote, c = a; os.nice(5) if os.nice(0) < 5 else None
    im = icones.dessiner(posees, imgs, cote, ss=2 if cote > 200 else 3); tmp = f"{c}.{os.getpid()}.tmp"; im.save(tmp, "WEBP", quality=88, method=6); os.replace(tmp, c)

if __name__ == "__main__":
    a = sys.argv[1:]
    def opt(n, d): return Path(a.pop(a.index(n) + 1)) if n in a else d
    serveur = opt("--serveur", DEPOT / "dist/serveur"); sources = opt("--sources", None); a = [x for x in a if not x.startswith("--")]
    if len(a) != 1: print(__doc__); sys.exit(2)
    from pages import Pages
    t = time.time(); s = Pages(serveur, Path(a[0]).resolve(), sources); s.tout(); print(f"✓ site {s.v} : {len(s.pieces)} pièces, {len(s.machines)} machines, {len(s.scenes)} scènes, {time.time() - t:.0f} s")
