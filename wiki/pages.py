"""Les pages du site, en HTML simple : elles se lisent sans JavaScript, le reste (3D, recherche) s'ajoute par-dessus."""
import hashlib, html, json, os, re, shutil, zipfile, io, gzip, base64
from pathlib import Path
from PIL import Image
from fabriquer import Site, T, FAMILLES, ICI, DEPOT, LANGUE, CACHE, F, minecraft
from texte import Texte, ancre
h = html.escape
def nb(v): return f"{v:,.0f}".replace(",", " ") if v >= 100 or v == int(v) else f"{v:g}".replace(".", ",")
def octets(n): return f"{n / 1e6:.0f} Mo" if n >= 10e6 else f"{n / 1e6:.1f} Mo".replace(".", ",") if n >= 1e6 else f"{n / 1e3:.0f} Ko"
LOGO = '<svg viewBox="0 0 32 32" aria-hidden="true"><path d="M16 2 28 9v14L16 30 4 23V9z" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linejoin="round"/><path d="M4 9l12 7 12-7M16 16v14" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linejoin="round"/><circle cx="16" cy="16" r="4.2" fill="#f0803c"/></svg>'
def dit(t):
    """Un texte de scène : {key.nexus.quart|R} se dit avec la touche d'origine."""
    return re.sub(r"\{[^{}|]*\|([^{}]*)\}", r"\1", t[LANGUE])
class Pages(Site):
    prof = 0; absolu = False   # la page 404 s'affiche à n'importe quelle profondeur : elle seule part de la racine
    def url(s, u): return u if s.absolu or not u.startswith("/") else "../" * s.prof + u[1:]   # le site marche à n'importe quelle adresse
    def puce(s, slug, texte=None):
        p = s.par_slug.get(slug)
        if not p: s.alertes.append(f"texte : pièce inconnue {slug}"); return h(texte or slug)
        return f'<a class="puce" href="{s.url("/piece/" + slug + "/")}"><img src="{s.url("/i/" + slug + ".webp")}" alt="" width="22" height="22" loading="lazy">{h(texte or p["nom"])}</a>'
    def insere(s, genre, x, t):
        nom, _, leg = (v.strip() for v in x.partition("|"))
        if genre == "scene": return s.bloc_scene(nom)
        if genre == "machine": return s.bloc_machine(nom)
        if genre in ("note", "attention"): return f'<aside class="{genre}"><p>{t.ligne(x)}</p></aside>'
        if genre == "famille": return s.grille([p for p in s.tri if p["fam"] == nom])
        if genre == "ver": v = T["ver"]; return f'''<figure class="large ver-cadre" data-cote="ici"><canvas class="ver" tabindex="0" role="img" aria-label="{h(v["dit"], True)}"></canvas><p class="ver-non">{h(v["non"])}</p>
<div class="ver-gestes"><label><span>{h(v["place"])}</span><input type="range" name="place" min="-7" max="7" step="any" value="-2.6"></label><button class="bouton petit creux retour" type="button">{h(v["retour"])}</button></div><figcaption>{t.ligne(x)}</figcaption>
<div class="ver-chiffres"><label><span>{h(v["taille"])} <b class="gorge"></b></span><input type="range" name="taille" min="-2" max="4" step="any" value="0.07918"></label><dl><div><dt>{h(v["masse"])}</dt><dd class="masse"></dd></div><div><dt>{h(v["allure"])}</dt><dd class="allure"></dd></div><div><dt>{h(v["souffle"])}</dt><dd class="souffle"></dd></div></dl></div></figure>'''
        if genre == "film": return f'<figure class="large"><video src="{s.url("/v/" + nom + ".mp4")}" poster="{s.url("/v/" + nom + ".webp")}" muted loop playsinline controls preload="none"></video><figcaption>{t.ligne(leg)}</figcaption></figure>'
        w, hh = s.image_note(nom); return f'<figure><a href="{s.url("/n/" + nom + ".webp")}"><img src="{s.url("/n/" + nom + ".webp")}" width="{w}" height="{hh}" alt="{h(leg, True)}" loading="lazy"></a><figcaption>{t.ligne(leg)}</figcaption></figure>'
    def image_note(s, nom):
        f = s.out / "n" / f"{nom}.webp"; src = next((p for p in (ICI / f"images/{nom}.png", ICI / f"images/{nom}.webp", ICI / f"images/{nom}.jpg", DEPOT / f"notes/{nom}.png") if p.exists()), None)
        if not src: raise SystemExit(f"image {nom} introuvable")
        if not f.exists():
            f.parent.mkdir(exist_ok=True); c = CACHE.parent / "images" / (sha(src)[:20] + ".webp"); c.parent.mkdir(parents=True, exist_ok=True)
            if not c.exists(): im = Image.open(src).convert("RGB"); im.thumbnail((1280, 1280)); im.save(c.with_suffix(".tmp"), "WEBP", quality=80, method=4); c.with_suffix(".tmp").replace(c)
            shutil.copy(c, f)
        return Image.open(f).size
    # ---- l'habillage
    def page(s, chemin, titre, corps, resume="", classe="", ici="", scripts=(), image="apercu"):
        n = chemin.strip("/"); s.prof = 0 if not n else n.count("/") + 1; u = s.url; corps = corps() if callable(corps) else corps; N = T["nav"]
        nav = "".join(f'<a href="{u(l)}"{" aria-current=page" if ici == k else ""}>{h(N[k])}</a>' for k, l in (("debuter", "/debuter/"), ("guide", "/guide/"), ("pieces", "/pieces/"), ("machines", "/machines/"), ("scenes", "/scenes/"), ("versions", "/versions/")))
        s.ecrire((n + "/" if n else "") + "index.html", f'''<!doctype html>
<html lang="{LANGUE}"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover">
<title>{h(titre)}{"" if not n else " · Nexus"}</title><meta name="description" content="{h(resume, True)}"><meta name="theme-color" content="#10151c">
<meta property="og:title" content="{h(titre, True)}"><meta property="og:description" content="{h(resume, True)}"><meta property="og:image" content="{T["adresse"]}{"/apercu.jpg" if image == "apercu" else f"/i/{image}.webp"}"><meta property="og:type" content="website">
<link rel="icon" href="{u("/i/cubion.webp")}"><link rel="preload" href="{u("/f/titre.woff2")}" as="font" type="font/woff2" crossorigin><link rel="stylesheet" href="{u("/style.css")}?{s.h_css}">
</head><body class="{classe}" data-base="{u("/")}" data-v="{s.h_js}">
<a class="saut" href="#contenu">{h(N["contenu"])}</a>
<header class="haut"><a class="marque" href="{u("/")}">{LOGO}<span>Nexus</span></a><nav class="nav" aria-label="{h(N["menu"])}">{nav}</nav>
<button class="cherche" type="button" data-cherche><svg viewBox="0 0 20 20" aria-hidden="true"><circle cx="8.5" cy="8.5" r="5.5"/><path d="m13 13 5 5"/></svg><span>{h(N["chercher"])}</span><kbd>/</kbd></button>
<a class="bouton petit" href="{u("/telecharger/")}">{h(N["telecharger"])}</a><button class="plus" type="button" aria-label="{h(N["menu"])}" aria-expanded="false" data-menu><i></i><i></i></button></header>
<main id="contenu">{corps}</main>
<footer class="bas"><p>Nexus {s.v} · Minecraft {s.meta["minecraft"]} · NeoForge</p><p>{h(T["pied"])}</p></footer>
<script src="{u("/site.js")}?{s.h_js}" defer></script>{"".join(f'<script src="{u("/" + x + ".js")}?{s.h_js}" defer></script>' for x in scripts)}<script src="/tic-nid.js" async></script>
</body></html>
''')
    def vignette(s, slug, nom, url, sous="", etat=None): return f'<a class="case" href="{s.url(url)}"{f" data-etat={etat}" if etat else ""}><img src="{s.url("/i/" + slug + ".webp")}" alt="" width="96" height="96" loading="lazy" decoding="async"><b>{h(nom)}</b>{f"<small>{h(sous)}</small>" if sous else ""}</a>'
    def grille(s, l): return '<div class="cases">' + "".join(s.vignette(p["slug"], p["nom"], f"/piece/{p['slug']}/", etat=p["etat"]) for p in l) + "</div>"
    def vue3d(s, genre, slug, nom): return f'<div class="tapis" data-vue="{genre}" data-nom="{slug}"><img class="affiche" src="{s.url("/i/" + ("m-" if genre == "m" else "") + slug + ".webp")}" alt="{h(nom, True)}"><div class="regle" hidden></div></div>'
    def bloc_machine(s, n):
        m = s.machines[f"{s.nid}:{n}"]; return f'<figure class="large"><div class="tapis" data-vue="m" data-nom="{n}"><img class="affiche" src="{s.url("/i/m-" + n + ".webp")}" alt="{h(m["nom"], True)}" loading="lazy"></div><figcaption><a href="{s.url("/machine/" + n + "/")}">{h(m["nom"])}</a>. {h(m["effet"])}</figcaption></figure>'
    def ordre(s): R = list(T["scenes"]["themes"]); return sorted(s.scenes.values(), key=lambda c: (R.index(c["theme"]) if c.get("theme") in R else 99, c["rang"], c["id"]))
    def scenes_de(s, id, fam=None):
        """Comme dans le jeu : d'abord celles qui nomment la pièce, puis celles de son rayon."""
        l = s.ordre(); return [c for c in l if id in c["sujets"]] + [c for c in l if id not in c["sujets"] and f"#{fam}" in c["sujets"]]
    def scenes_ici(s, sc): return s.bloc_scene(sc[0]["id"]) + (f'<p class="aussi">{h(T["scenes"]["aussi"])} ' + ", ".join(f'<a href="{s.url("/scene/" + c["id"] + "/")}">{h(c["titre"][LANGUE])}</a>' for c in sc[1:4]) + "</p>" if len(sc) > 1 else "")
    def cartes_scenes(s, l): return '<ol class="sommaire">' + "".join(f'<li><a href="{s.url("/scene/" + c["id"] + "/")}"><img src="{s.url("/i/" + s.image_scene(c) + ".webp")}" alt="" width="96" height="96" loading="lazy"><b>{h(c["titre"][LANGUE])}</b><span>{h(c["resume"][LANGUE])}</span></a></li>' for c in l) + "</ol>"
    def bloc_scene(s, n):
        c = s.scenes[n]; return f'<div class="scene" data-scene="{n}"><noscript><ol>{"".join("<li>" + h(dit(e["texte"])) + "</li>" for e in c["etapes"])}</ol></noscript><p class="scene-attente"><a href="{s.url("/scene/" + n + "/")}">{h(c["titre"][LANGUE])}</a></p></div>'
    # ---- une pièce
    def bref(s, p):
        """Ce qu'il faut savoir en chiffres, lu dans sa fiche."""
        d = p["brut"]; m = d.get("machine") if isinstance(d.get("machine"), dict) else {}; B = T["bref"]; l = []; a = lambda k, v: l.append((B[k], v))
        if p["mm"]: a("taille", " × ".join(nb(v) for v in p["mm"]) + " mm")
        if p["prix"]: a("prix", f"{nb(p['prix'])} crédits")
        if d.get("g"): a("masse", f"{nb(d['g'])} g")
        if d.get("mA"): a("courant", f"{nb(d['mA'])} mA")
        if m.get("watts"): a("prend", f"{nb(m['watts'])} W")
        if m.get("volts"): a("tension", f"{m['volts']} V")
        if m.get("produit"): a("donne", f"{nb(m['produit'])} W" + (" au soleil" if m.get("soleil") else ""))
        if m.get("douze"): a("donne", f"12 V, {m['douze']} W")
        if r := m.get("reserve"): a("reserve", f"{nb(round(r['joules'] / 3600, 1))} Wh"); a("debit", f"{nb(r['sort'])} W, se remplit à {nb(r['entre'])} W")
        if m.get("combustible"): a("reserve", "64 charbons")
        if m.get("lampe"): a("lumiere", f"{m['lampe']} sur 15")
        elif isinstance(d.get("affiche"), dict) and d["affiche"].get("lumiere"): a("lumiere", f"{d['affiche']['lumiere']} sur 15")
        if pt := (d.get("affiche") or {}).get("points"): a("image", f"{pt[0]} × {pt[1]} points")
        if x := m.get("antenne"): a("portee", f"{x['portee']} blocs, puis {x.get('par-metre', 0)} de plus par mètre de haut")
        if x := m.get("passerelle"): a("hauteur", f"{x['hauteur']} m, à l'air libre")
        for o in (d.get("liaison") or {}).get("ondes", []): a("portee", f"{nb(o['portee'])} m" if o["portee"] >= 1 else f"{nb(o['portee'] * 100)} cm"); a("vitesse", debit(o["bits"]))
        if o := (d.get("liaison") or {}).get("paire"): a("longueur", f"{nb(o['portee'])} m"); a("vitesse", debit(o["bits"])) if "bits" in o else 0
        if x := (d.get("liaison") or {}).get("stock"): a("memoire", f"{x // 10 ** 9} Go")
        if x := (d.get("son") or {}).get("portee") if isinstance(d.get("son"), dict) else None: a("entend", f"à {x} blocs")
        if x := m.get("foreuse"): a("creuse", "comme une pioche en " + ("diamant" if "diamond" in x["outil"] else "fer"))
        if x := m.get("projecteur"): a("portee", f"{x['portee']} blocs, {x['lumens']} lumens")
        if x := m.get("bobine"): a("contient", f"{x} g de filament")
        if x := m.get("etain"): a("contient", f"{nb(x / 10)} g d'étain")
        if x := m.get("portique"): a("imprime", f"{x['largeur']} × {x['profondeur']} × {x['hauteur']} mm au plus")
        if x := (d.get("ordi") or {}).get("mhz"): a("vitesse", f"{x} MHz")
        if x := (d.get("ordi") or {}).get("mo"): a("memoire", f"{x} Mo")
        if x := (d.get("imprime") or {}).get("grammes") if isinstance(d.get("imprime"), dict) else None: a("filament", f"{x} g")
        return l
    def objet(s, i, n=1):
        """Un ingrédient : son image, son nom, son lien."""
        if i == "elec": return f'<a class="ing" href="{s.url("/guide/fabriquer/")}" title="{h(T["elec"], True)}"><img src="{s.url("/i/elec.webp")}" alt="{h(T["elec"], True)}" width="56" height="56" loading="lazy"></a>'
        if i.startswith("minecraft:"):
            k = i[10:]; nom = minecraft.OBJETS[k][0]; return f'<span class="ing" title="{h(nom, True)}"><img src="{s.url("/i/mc-" + k + ".webp")}" alt="{h(nom, True)}" width="56" height="56" loading="lazy">{f"<em>{n}</em>" if n > 1 else ""}</span>'
        p = s.pieces[i]; return f'<a class="ing" href="{s.url("/piece/" + p["slug"] + "/")}" title="{h(p["nom"], True)}"><img src="{s.url("/i/" + p["slug"] + ".webp")}" alt="{h(p["nom"], True)}" width="56" height="56" loading="lazy">{f"<em>{n}</em>" if n > 1 else ""}</a>'
    def nom(s, i): return T["elec"] if i == "elec" else minecraft.OBJETS[i[10:]][0] if i.startswith("minecraft:") else s.pieces[i]["nom"]
    def recette(s, id, r):
        ing = r["ing"]; c = {}; [c.__setitem__(i, c.get(i, 0) + 1) for i in ing]; R = T["recette"]
        lignes = "".join(f"<li>{f'{n} × ' if n > 1 else ''}{h(s.nom(i))}</li>" for i, n in c.items())
        if r["genre"] == "four": g = f'<div class="grille un">{s.objet(ing[0])}</div>'
        else: g = '<div class="grille">' + "".join(s.objet(i) for i in ing) + '<span class="ing"></span>' * (9 - len(ing)) + "</div>"
        return f'<div class="recette"><h3>{h(R[r["genre"]])}</h3><div class="etabli">{g}<svg class="fleche" viewBox="0 0 40 24" aria-hidden="true"><path d="M2 12h32M26 4l9 8-9 8"/></svg>{s.objet(id, r["n"])}</div><ul>{lignes}</ul></div>'
    def une_piece(s, p):
        id = p["id"]; P = T["piece"]; et = p["etat"]; d = p["brut"]; out = []
        out.append(f'<nav class="fil"><a href="{s.url("/pieces/")}">{h(T["nav"]["pieces"])}</a> <a href="{s.url("/pieces/")}#{p["fam"]}">{h(T["familles"][p["fam"]])}</a></nav>')
        out.append(f'<article class="fiche"><div class="fiche-vue">{s.vue3d("p", p["slug"], p["nom"])}</div><div class="fiche-mots"><h1>{h(p["nom"])}</h1>' + (f'<p class="etat {et}"><i></i>{h(T["etats"][et])}</p>' if et else "") + (f'<p class="chapo">{h(p["effet"])}</p>' if p["effet"] else ""))
        if b := s.bref(p): out.append('<dl class="bref">' + "".join(f"<div><dt>{h(k)}</dt><dd>{h(v)}</dd></div>" for k, v in b) + "</dl>")
        if d.get("reel"): out.append(f'<p class="reel"><b>{h(P["reel"])}</b> {h(d["reel"][0].upper() + d["reel"][1:])}.</p>')
        out.append("</div></article>")
        if sc := s.scenes_de(id, p["fam"]): out.append(f'<section><h2>{h(P["scene"])}</h2>{s.scenes_ici(sc)}</section>')
        if r := s.recettes.get(id): out.append(f'<section><h2>{h(P["recette"])}</h2><div class="recettes">{"".join(s.recette(id, x) for x in r)}</div>' + (f'<p class="aide">{h(P["ordre"])}</p>' if any(x["genre"] != "four" for x in r) else "") + "</section>")
        elif p["prix"]: out.append(f'<section><h2>{h(P["recette"])}</h2><p>{h(P["achat"])}</p></section>')
        if l := s.sert.get(id): out.append(f'<section><h2>{h(P["sert"])}</h2>{s.grille([s.pieces[i] for i in l])}</section>')
        if (b := s.branche.get(id)) or d.get("connecteurs"):
            out.append(f'<section><h2>{h(P["branche"])}</h2>')
            cs = F.connecteurs(d, p["mm"]) if d.get("connecteurs") else []
            if cs: g = sorted({t for *_, t in cs}); out.append(f'<p>{h(P["connecteurs"].format(n=len(cs), s="s" if len(cs) > 1 else ""))} {h(P["petit"] if g == [16] else P["plaque"])} <a href="{s.url("/guide/bions/")}#le-connecteur">{h(P["voir"])}</a></p>')
            for t, l in sorted((b or {}).items()): out.append(f'<h3>{h(T["prises"].get(t, t))}</h3>{s.grille(sorted((s.pieces[i] for i in l), key=lambda q: q["nom"]))}')
            out.append("</section>")
        if l := s.dans.get(id): out.append(f'<section><h2>{h(P["dans"])}</h2><div class="cases grandes">' + "".join(s.vignette("m-" + m.split(":")[1], s.machines[m]["nom"], f"/machine/{m.split(':')[1]}/") for m in sorted(l, key=lambda m: s.machines[m]["rang"])[:12]) + "</div></section>")
        if g := T["guide_de"].get(p["fam"]): out.append(f'<p class="suite"><a href="{s.url("/guide/" + g + "/")}">{h(P["guide"])} {h(s.guides[g]["titre"])}</a></p>')
        return "".join(out)
    def une_machine(s, m):
        M = T["machine"]; n = m["id"].split(":")[1]; pr = sum((s.pieces[i]["prix"] or 0) * q for i, q in m["compte"].items()); sc = s.scenes_de(m["id"])
        l = "".join(f'<li>{s.puce(s.pieces[i]["slug"])} <span>× {q}</span></li>' for i, q in m["compte"].items())
        return f'''<nav class="fil"><a href="{s.url("/machines/")}">{h(T["nav"]["machines"])}</a></nav><h1>{h(m["nom"])}</h1><p class="chapo">{h(m["effet"])}</p>
<div class="tapis geant" data-vue="m" data-nom="{n}" data-eclate><img class="affiche" src="{s.url("/i/m-" + n + ".webp")}" alt="{h(m["nom"], True)}"></div>
{f'<section><h2>{h(T["piece"]["scene"])}</h2>{s.scenes_ici(sc)}</section>' if sc else ""}
<section><h2>{h(M["pieces"])}</h2><ul class="liste">{l}</ul><p class="aide">{h(M["monter"])}</p></section>'''
    # ---- tout
    def tout(s):
        s.lire(); [p.setdefault(k, None) for p in s.pieces.values() for k in ("prix", "etat", "mm")]; [p.setdefault("brut", {}) or p.setdefault("effet", "") for p in s.pieces.values()]; s.lire_recettes(); s.lier(); s.par_slug = {p["slug"]: p for p in s.pieces.values()}; s.tri = sorted(s.pieces.values(), key=lambda p: ({"bion": 0, "piece": 0}.get(p["genre"], 1), p["nom"].lower()))
        s.vus_mc = {i[10:] for l in s.recettes.values() for r in l for i in r["ing"] if i.startswith("minecraft:")}
        for k in sorted(s.vus_mc - set(minecraft.OBJETS)): minecraft.OBJETS[k] = (k.replace("_", " ").capitalize(), minecraft.G["lingot"]("#8c8e92", "#b4b6ba")); s.alertes.append(f"minecraft:{k} : ni nom français ni dessin (wiki/minecraft.py)")
        s.guides = {}
        for f in (ICI / f"textes/{LANGUE}/guide").glob("*.md"): e, md = f.read_text().split("\n---\n", 1); s.guides[f.stem] = {**dict(x.split(": ", 1) for x in e.strip().split("\n")), "md": md}
        s.guides = dict(sorted(s.guides.items(), key=lambda x: int(x[1]["rang"]))); s.donnees(); s.dessiner_tout(); s.fichiers()
        t = Texte(s); base = ("moteur",)
        for p in s.pieces.values(): s.page(f"/piece/{p['slug']}/", p["nom"], lambda: s.une_piece(p), p["effet"] or p["nom"], "p-fiche", "pieces", ("three", "moteur", "scene"), p["slug"])
        for m in s.machines.values(): s.page(f"/machine/{m['id'].split(':')[1]}/", m["nom"], lambda: s.une_machine(m), m["effet"], "p-machine", "machines", ("three", "moteur", "scene"), "m-" + m["id"].split(":")[1])
        for c in s.scenes.values(): s.page(f"/scene/{c['id']}/", c["titre"][LANGUE], lambda: s.une_scene(c), c["resume"][LANGUE], "p-scene", "scenes", ("three", "moteur", "scene"))
        for n, g in s.guides.items(): s.page("/debuter/" if n == "debuter" else f"/guide/{n}/", g["titre"], lambda: s.un_guide(n, t), g["resume"], "p-guide", "debuter" if n == "debuter" else "guide", ("three", "moteur", "scene") + (("ver",) if "{{ver " in g["md"] else ()))
        s.page("/debuter/", s.guides["debuter"]["titre"], lambda: s.un_guide("debuter", t), s.guides["debuter"]["resume"], "p-guide", "debuter", ("three", "moteur", "scene"))
        G = T["guide"]; s.page("/guide/", G["titre"], lambda: f'<h1>{h(G["titre"])}</h1><p class="chapo">{h(G["chapo"])}</p><ol class="sommaire">' + "".join(f'<li><a href="{s.url("/debuter/" if n == "debuter" else "/guide/" + n + "/")}"><img src="{s.url("/i/" + g["image"] + ".webp")}" alt="" width="96" height="96" loading="lazy"><b>{h(g["titre"])}</b><span>{h(g["resume"])}</span></a></li>' for n, g in s.guides.items()) + "</ol>", G["chapo"], "p-sommaire", "guide")
        s.page("/pieces/", T["pieces"]["titre"], s.toutes_pieces, T["pieces"]["chapo"], "p-pieces", "pieces")
        M = T["machines"]; s.page("/machines/", M["titre"], lambda: f'<h1>{h(M["titre"])}</h1><p class="chapo">{h(M["chapo"].format(n=len(s.machines)))}</p><div class="cases grandes">' + "".join(s.vignette("m-" + m["id"].split(":")[1], m["nom"], f"/machine/{m['id'].split(':')[1]}/", m["effet"]) for m in sorted(s.machines.values(), key=lambda m: m["rang"])) + "</div>", M["chapo"].format(n=len(s.machines)), "p-machines", "machines")
        S = T["scenes"]; s.page("/scenes/", S["titre"], lambda: f'<h1>{h(S["titre"])}</h1><p class="chapo">{h(S["chapo"])}</p><p class="aide">{h(S["en_jeu"])}</p>' + "".join(f'<h2>{h(n)}</h2>{s.cartes_scenes(l)}' for k, n in {**S["themes"], "": S["autres"]}.items() if (l := [c for c in s.ordre() if (c.get("theme") if c.get("theme") in S["themes"] else "") == k])), S["chapo"], "p-sommaire", "scenes")
        s.versions(t); s.telecharger(t); s.accueil(t); s.chercher(); s.absolu = True; s.page("/404/", "404", f'<h1>{h(T["perdu"][0])}</h1><p class="chapo">{h(T["perdu"][1])}</p>', "", "p-guide"); s.absolu = False
        s.verifier()
        for x in s.alertes: print("⚠", x)
        v = s.fin.with_name(s.fin.name + ".vieux"); shutil.rmtree(v, ignore_errors=True)
        if s.fin.exists(): s.fin.rename(v)
        s.out.rename(s.fin); shutil.rmtree(v, ignore_errors=True)
    def image_scene(s, c): i = c["image"]; return i if (s.out / f"i/{i}.webp").exists() else "cubion"
    def une_scene(s, c):
        l = s.ordre(); suiv = [s.scenes[x] for x in c.get("ensuite", [])] or [l[(l.index(c) + 1) % len(l)]]
        def sujet(x): return s.puce(s.pieces[x]["slug"]) if x in s.pieces else f'<a class="puce" href="{s.url("/machine/" + x.split(":")[1] + "/")}">{h(s.machines[x]["nom"])}</a>' if x in s.machines else f'<a class="puce" href="{s.url("/pieces/")}#{x[1:]}">{h(T["familles"][x[1:]])}</a>' if x[0] == "#" else ""
        return f'<nav class="fil"><a href="{s.url("/scenes/")}">{h(T["nav"]["scenes"])}</a></nav><h1>{h(c["titre"][LANGUE])}</h1><p class="chapo">{h(c["resume"][LANGUE])}</p>{s.bloc_scene(c["id"])}<ol class="etapes">' + "".join(f"<li>{h(dit(e['texte']))}</li>" for e in c["etapes"]) + "</ol>" + '<h2>' + h(T["scenes"]["sujets"]) + '</h2><p class="puces">' + " ".join(filter(None, map(sujet, c["sujets"]))) + f'</p><h2>{h(T["scenes"]["apres"])}</h2>{s.cartes_scenes(suiv)}'
    def un_guide(s, n, t):
        g = s.guides[n]; corps, titres = t.page(g["md"]); l = list(s.guides); i = l.index(n); lien = lambda k: s.url("/debuter/" if k == "debuter" else f"/guide/{k}/")
        cote = "".join(f'<a href="{lien(k)}"{" aria-current=page" if k == n else ""}>{h(x["titre"])}</a>' for k, x in s.guides.items()); som = "".join(f'<li><a href="#{a}">{h(x)}</a></li>' for v, a, x in titres if v == 2)
        return f'<div class="lecture"><nav class="cote" aria-label="{h(T["nav"]["guide"])}">{cote}</nav><article class="texte"><h1>{h(g["titre"])}</h1><p class="chapo">{h(g["resume"])}</p>{f"<ul class=ici>{som}</ul>" if len(titres) > 3 else ""}{corps}' + (f'<p class="suite"><a href="{lien(l[i + 1])}">{h(T["scenes"]["suite"])} {h(s.guides[l[i + 1]]["titre"])}</a></p>' if i + 1 < len(l) else "") + "</article></div>"
    def toutes_pieces(s):
        P = T["pieces"]; fam = [f for f in [*FAMILLES, "blocs", "matieres"]]
        return f'<h1>{h(P["titre"])}</h1><p class="chapo">{h(P["chapo"].format(n=len(s.pieces)))}</p><div class="filtres"><input type="search" data-filtre placeholder="{h(P["filtre"], True)}" aria-label="{h(P["filtre"], True)}"><div class="etats">' + "".join(f'<label class="etat {e}"><input type="checkbox" checked data-etat-filtre="{e}"><i></i>{h(T["etats"][e])}</label>' for e in ("marche", "essai", "idee")) + f'</div></div><nav class="rayons">' + "".join(f'<a href="#{f}">{h(T["familles"][f])}</a>' for f in fam) + "</nav>" + "".join(f'<section id="{f}" data-rayon><h2>{h(T["familles"][f])}</h2>{s.grille([p for p in s.tri if p["fam"] == f])}</section>' for f in fam) + f'<p class="vide" hidden>{h(P["rien"])}</p>'
    def versions(s, t):
        V = T["versions"]; l = sorted((f for f in (DEPOT / "notes").glob("[0-9]*.md")), key=lambda f: [int(x) for x in f.stem.split(".")], reverse=True); l = [f for f in l if [int(x) for x in f.stem.split(".")] <= [int(x) for x in s.v.split(".")]]
        def corps():
            out = [f'<h1>{h(V["titre"])}</h1><p class="chapo">{h(V["chapo"])}</p>']
            for i, f in enumerate(l):
                x = f.read_text(); [x := x.replace(a, b) for a, b in V["remplace"].items()]; x = x.strip().split("\n"); titre = x[0].lstrip("# "); md = "\n".join(re.sub(r"^\s*[•*] ", "- ", y) for y in x[1:]); img = (DEPOT / f"notes/{f.stem}.png").exists() and f.stem not in V["sans_image"]
                fig = f'<img src="{s.url("/n/" + f.stem + ".webp")}" width="{s.image_note(f.stem)[0]}" height="{s.image_note(f.stem)[1]}" alt="" loading="lazy">' if img else ""
                out.append(f'<article class="version" id="v{f.stem}"><header><a href="#v{f.stem}">{f.stem}</a></header><div><h2>{h(titre)}</h2>{t.page(md)[0]}{fig}</div></article>')
            return "".join(out)
        s.page("/versions/", V["titre"], corps, V["chapo"], "p-versions", "versions")
    def fichiers(s):
        """Style, moteur, polices, films, et ce qui se télécharge."""
        for f in (ICI / "page").iterdir():
            if f.is_file(): shutil.copy(f, s.out / f.name)
        for d in ("f", "v"):
            if (ICI / "page" / d).is_dir(): shutil.copytree(ICI / "page" / d, s.out / d)
        s.h_css = hashlib.sha256((s.out / "style.css").read_bytes()).hexdigest()[:8]; s.h_js = hashlib.sha256(b"".join(f.read_bytes() for f in sorted(s.out.glob("*.js"))) + s.v.encode() + b"".join(f.read_bytes() for f in sorted((s.out / "d/s").glob("*.json")))).hexdigest()[:8]
        D = s.out / "fichiers"; D.mkdir(); shutil.copy(s.jarf, D); u = {k: v for k, v in s.u.items()}
        with zipfile.ZipFile(D / f"nexus-univers-{s.v}.zip", "w", zipfile.ZIP_DEFLATED) as z:
            for k, v in sorted(u.items()): z.writestr(zipfile.ZipInfo("univers/" + k, (2026, 1, 1, 0, 0, 0)), v, zipfile.ZIP_DEFLATED)
        # le modpack des joueurs, plus l'univers : seul dans son monde, on a toutes les pièces
        with zipfile.ZipFile(s.packf) as a, zipfile.ZipFile(D / f"nexus-{s.v}.mrpack", "w", zipfile.ZIP_DEFLATED) as z:
            for i in a.infolist():
                if not i.is_dir(): z.writestr(i, a.read(i), zipfile.ZIP_DEFLATED)
            for k, v in sorted(u.items()): z.writestr(zipfile.ZipInfo("overrides/univers/" + k, (2026, 1, 1, 0, 0, 0)), v, zipfile.ZIP_DEFLATED)
        s.index = json.loads(zipfile.ZipFile(s.packf).read("modrinth.index.json"))
        if s.sources: (D / "nexus-linux-sources.tar").hardlink_to(s.sources) if s.sources.stat().st_dev == D.stat().st_dev else shutil.copy(s.sources, D / "nexus-linux-sources.tar")
        (D / "nexus-linux-licences.txt").write_bytes(s.jar.z.read("ordi/LICENCES.txt")); (D / "nexus-lien-licences.txt").write_bytes(s.jar.z.read("LICENCES-nexus-lien.txt")); shutil.copy(DEPOT / "LICENSE", D / "LICENCE.txt")
        s.f = {f.name: (f.stat().st_size, sha(f)) for f in D.iterdir()}
        s.ecrire("fichiers/derniere.json", {"version": s.v, "minecraft": s.meta["minecraft"], "neoforge": s.meta["neoforge"]["version"], "fichiers": {k: {"taille": a, "sha256": b} for k, (a, b) in s.f.items()}})
        s.ecrire("fichiers/SHA256SUMS", "".join(f"{b}  {k}\n" for k, (a, b) in sorted(s.f.items())))
    def telecharger(s, t):
        D = T["telecharger"]; v = s.v; lock = {m["slug"]: m for m in json.loads((DEPOT / "serveur/mods.lock.json").read_text()).values() if m["cote"] != "serveur"}
        def ligne(n, quoi): a, b = s.f[n]; return f'<li><a href="{s.url("/fichiers/" + n)}" download><b>{h(quoi)}</b></a><span>{n} · {octets(a)}</span><code class="somme" title="SHA-256">{b}</code></li>'
        def corps():
            mr = f"nexus-{v}.mrpack"; jar = s.jarf.name; e, md = (ICI / f"textes/{LANGUE}/telecharger.md").read_text().split("\n---\n", 1); md = md.replace("{V}", v).replace("{NEOFORGE}", s.meta["neoforge"]["version"]).replace("{MODPACK}", mr).replace("{JAR}", jar).replace("{UNIVERS}", f"nexus-univers-{v}.zip"); g, titres = t.page(md)
            mods = "".join(f'<tr><td><a href="https://modrinth.com/mod/{k}" rel="noopener">{h(k)}</a></td><td>{h(m["version"])}</td><td>{h(m["licence"].replace("LicenseRef-", "").replace("-", " ") if "LicenseRef" in m["licence"] else m["licence"])}</td></tr>' for k, m in sorted(lock.items()))
            return f'''<h1>{h(D["titre"])}</h1><p class="chapo">{h(D["chapo"])}</p>
<div class="prendre"><a class="bouton gros" href="{s.url("/fichiers/" + mr)}" download>{h(D["bouton"])} <small>{octets(s.f[mr][0])}</small></a>
<dl class="bref"><div><dt>Version</dt><dd>{v}</dd></div><div><dt>Minecraft</dt><dd>Java {s.meta["minecraft"]}</dd></div><div><dt>{h(D["chargeur"])}</dt><dd>NeoForge {s.meta["neoforge"]["version"]}</dd></div><div><dt>{h(D["memoire"])}</dt><dd>3 Go</dd></div></dl></div>
<p class="aide">{h(D["horreur"])}</p><article class="texte">{g}<h2 id="fichiers">{h(D["fichiers"])}</h2><ul class="fichiers">{ligne(mr, D["f_pack"])}{ligne(jar, D["f_jar"])}{ligne(f"nexus-univers-{v}.zip", D["f_univers"])}{ligne("nexus-linux-sources.tar", D["f_sources"]) if s.sources else ""}</ul><p class="aide">{h(D["verifier"])}</p>
<h2 id="licences">{h(D["licences"])}</h2><p>{h(D["licences_texte"])}</p><p>{" · ".join(f'<a href="{s.url("/fichiers/" + n)}">{h(q)}</a>' for n, q in (("LICENCE.txt", D["l_mod"]), ("nexus-linux-licences.txt", D["l_linux"]), ("nexus-lien-licences.txt", D["l_lien"])))}</p>
<div class="defile"><table><thead><tr><th>{h(D["mod"])}</th><th>Version</th><th>{h(D["licence"])}</th></tr></thead><tbody>{mods}</tbody></table></div></article>'''
        s.page("/telecharger/", D["titre"], corps, D["chapo"], "p-telecharger", "telecharger")
    def accueil(s, t):
        A = T["accueil"]
        def corps():
            blocs = "".join(f'<section class="tranche {"inverse" if i % 2 else ""}"><div><h2>{h(b["titre"])}</h2><p>{t.ligne(b["texte"])}</p><a class="fleche-lien" href="{s.url(b["lien"])}">{h(b["suite"])}</a></div>{s.insere(b["genre"], b["quoi"], t)}</section>' for i, b in enumerate(A["blocs"]))
            return f'''<section class="porte" data-porte><canvas aria-hidden="true"></canvas><div class="porte-mots"><h1>{h(A["titre"])}</h1><p>{h(A["chapo"])}</p><div class="actions"><a class="bouton gros" href="{s.url("/telecharger/")}">{h(A["bouton"])} <small>{s.v} · Minecraft {s.meta["minecraft"]}</small></a><button class="bouton creux" type="button" data-passer hidden>{h(A["passer"])}</button></div></div></section>
<div class="corps"><section class="film">{s.insere("film", A["film"], t)}</section>{blocs}
<section><h2>{h(A["tout"].format(p=len(s.pieces), m=len(s.machines)))}</h2><div class="mur">{"".join(f'<a href="{s.url("/piece/" + p["slug"] + "/")}" title="{h(p["nom"], True)}"><img src="{s.url("/i/" + p["slug"] + ".webp")}" alt="{h(p["nom"], True)}" width="64" height="64" loading="lazy"></a>' for p in s.tri if p["genre"] in ("piece", "bion"))}</div><p class="suite"><a href="{s.url("/pieces/")}">{h(A["toutes"])}</a></p></section></div>'''
        s.page("/", A["page"], corps, A["chapo"], "p-accueil", "", ("three", "moteur", "scene", "accueil"))
    def chercher(s):
        l = [{"n": p["nom"], "u": f"piece/{p['slug']}/", "i": p["slug"], "g": T["familles"][p["fam"]], "x": " ".join([p["effet"], p["slug"], *p["brut"].get("etiquettes", [])])} for p in s.tri]
        l += [{"n": m["nom"], "u": f"machine/{m['id'].split(':')[1]}/", "i": "m-" + m["id"].split(":")[1], "g": T["genres"]["machine"], "x": m["effet"] + " " + m["mots"]} for m in s.machines.values()]
        l += [{"n": g["titre"], "u": "debuter/" if n == "debuter" else f"guide/{n}/", "i": g["image"], "g": T["genres"]["guide"], "x": g["resume"] + " " + g.get("mots", "") + " " + " ".join(re.findall(r"^##+ (.+)$", g["md"], re.M))} for n, g in s.guides.items()]
        l += [{"n": c["titre"][LANGUE], "u": f"scene/{c['id']}/", "i": s.image_scene(c), "g": T["genres"]["scene"], "x": c["resume"][LANGUE]} for c in s.scenes.values()]
        l += [{"n": T["telecharger"]["titre"], "u": "telecharger/", "i": "cubion", "g": "", "x": "installer installation modpack prism neoforge jar"}, {"n": T["versions"]["titre"], "u": "versions/", "i": "cubion", "g": "", "x": "nouveautés mise à jour journal"}]
        s.ecrire("d/recherche.json", l)
    def verifier(s):
        """Rien de privé, aucun lien mort, aucune image manquante : sinon le site en ligne reste celui d'avant."""
        mots = Path.home() / ".config/nexus-wiki-prive"  # les noms à ne jamais publier restent hors du dépôt
        if not mots.exists(): print("! pas de ~/.config/nexus-wiki-prive : seuls les motifs généraux sont cherchés")
        prive = re.compile((mots.read_bytes().strip() + b"|" if mots.exists() else b"") + rb"/home/|\b(?:\d{1,3}\.){3}\d{1,3}\b|[\w.]+@(?!3x|2x)[\w-]+\.(?:com|ch|fr|org)|Iris-universe|iris-universe", re.I); ok = {b"127.0.0.1", b"0.0.0.0"}; pb = []; racine = str(s.out); l = list(s.out.rglob("*")); dossiers = {str(f) for f in l if f.is_dir()} | {racine}; tout = {str(f) for f in l} - dossiers
        for f in l:
            if not f.is_file() or f.parent.name == "fichiers" or f.suffix in (".webp", ".png", ".woff2", ".mp4", ".jpg"): continue
            for m in prive.finditer(f.read_bytes()):
                if m[0] not in ok and not (re.fullmatch(rb"[\d.]+", m[0]) and max(map(int, m[0].split(b"."))) > 255): pb.append(f"{f.relative_to(s.out)} : {m[0].decode(errors='replace')}")
            if f.suffix == ".html":
                for u in re.findall(r'(?:href|src|poster)="([^"#?]+)', f.read_text()):
                    if "://" in u or u.startswith(("/tic-nid", "data:")): continue
                    c = os.path.normpath(os.path.join(racine, u[1:]) if u.startswith("/") else os.path.join(f.parent, u))
                    if (c + "/index.html" if u.endswith("/") or c in dossiers else c) not in tout: pb.append(f"{f.relative_to(s.out)} : lien mort {u}")
        for n in s.f:
            if n.endswith((".mrpack", ".zip")):
                with zipfile.ZipFile(s.out / "fichiers" / n) as z:
                    for i in z.namelist():
                        if "univers" in i and i.endswith(".json"):
                            for m in prive.finditer(z.read(i)):
                                if m[0].lower() not in (b"iris-universe",): pb.append(f"{n}/{i} : {m[0].decode()}")
        if pb: raise SystemExit("✗ site pas publié :\n" + "\n".join(sorted(set(pb))[:40]))
def sha(f):
    x = hashlib.sha256()
    with open(f, "rb") as g:
        while b := g.read(1 << 20): x.update(b)
    return x.hexdigest()
def debit(b): return f"{nb(b / 1e9)} Gbit/s" if b >= 1e9 else f"{nb(b / 1e6)} Mbit/s" if b >= 1e6 else f"{nb(b / 1e3)} kbit/s" if b >= 1e3 else f"{nb(b)} bit/s"
