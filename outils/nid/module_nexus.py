"""module_nexus — le serveur Minecraft du nexus : UN nid, et chaque appareil à puce du jeu est un lieu (NeoForge, classe Nid).
  --module nexus:/chemin/reglage.json     {"url": "http://127.0.0.1:25829/nid", "cle": "…", "secours": 600}
Le jeu dit quels appareils sont reliés au sien (câbles, antennes, portes) ; Tic choisit. Son fichier reste ICI, jamais dans le jeu.
Un chemin existe : il peut partir par là. Plus aucun chemin : il reste, au plus `secours` secondes, puis la sortie se rouvre.
Jeu arrêté ou planté, appareil sans suite, nids fermés, arrêt du nid : toutes les sorties sont ouvertes tout de suite."""
import json, pathlib, threading, time, urllib.request
import module_plan

MORT, FRAIS = 30, 20                                    # secondes : sans nouvelles du jeu, il part · une réponse encore bonne


class Porte:
    """Le lien vers les nids d'autres univers : le jeu porte le courrier, signé, d'un serveur à l'autre."""
    def __init__(s, e): s.e, s.univers, s.sortie = e, {}, []
    def envoyer(s, vers, msg):
        u = s.univers.get(vers)
        if u is None or len(s.sortie) >= 32: return False
        if msg.get("t") in ("tic", "variante") and u not in s.e.rep.get("portes" if msg["t"] == "tic" else "entrees", []): return False
        s.sortie.append({"vers": u, "msg": msg}); s.e.reveil.set(); return True
    def diffuser(s, fiche):                             # les nouvelles passent même porte fermée : jamais deux Tic ; prend 0 = pas de chemin
        for u in s.e.rep.get("confiance", []) if s.e.vivant() else []:
            if len(s.sortie) < 32: s.sortie.append({"vers": u, "msg": dict(fiche, prend=s.e.nid.prend if u in s.e.rep.get("entrees", []) else 0)})


class Jeu:
    def __init__(s, nid, r):
        s.nid, s.url, s.cle, s.secours = nid, r["url"], r["cle"], r.get("secours", 600)
        s.rep, s.vu, s.reveil, s.porte = {}, time.monotonic(), threading.Event(), Porte(s)
        s.pose = False                                  # la dernière réponse a été faite en sachant qu'il est ici
        s.libre, s.coupe, s.force = False, None, 0.0
        s.plan, s.voulu, s.montre, s.f = None, None, {}, nid.d / "lieu.txt"
        s.lieu = s.f.read_text().strip() or None if s.f.exists() else None
        s.ouverts0, s.tourner0, s.fiche0, s.recevoir0 = nid.ouverts, nid.tourner, nid.fiche, nid.recevoir

    def vivant(s): return time.monotonic() - s.vu < FRAIS and bool(s.rep)
    def mort(s): return time.monotonic() - s.vu > MORT

    # ── ce que le nid demande ──
    def lieux(s): return list(s.rep.get("lieux", [])) if s.vivant() and s.pose else []
    def ouverts(s, taille):
        l = s.ouverts0(taille)
        if s.libre or s.mort(): return l
        if not s.vivant() or not s.pose: return []
        if not s.rep.get("ouvert") or not s.rep.get("lieux"): return l
        if s.coupe is not None and time.monotonic() - s.coupe > s.secours: return l
        return [v for v in l if (s.porte.univers[v] in s.rep.get("portes", []) if v in s.porte.univers else s.rep.get("internet"))]
    def tourner(s, arret=False, sauf=()):
        s.libre = arret
        try: s.tourner0(arret, sauf)
        finally: s.libre = False
        if s.nid.lieu and s.nid.lieu != s.lieu:
            s.lieu = s.nid.lieu; s.plan = None
            try: s.f.write_text(s.lieu)
            except OSError: pass
    def entree(s): return s.vivant() and bool(s.rep.get("entree"))
    def fiche(s): f = s.fiche0(); return f if s.entree() else dict(f, prend=0)
    def recevoir(s, m, lien=None):
        t, de = m.get("t"), m.get("de")
        if t == "tic":                                  # pas de chemin jusqu'ici en ce moment : il n'est jamais parti
            if not (s.vivant() and s.porte.univers.get(de) in s.rep.get("entrees", []) if lien is s.porte else s.entree()): return [{"t": "refus"}]
        with s.nid.verrou:
            avant = s.nid.tic
            r = s.recevoir0(m, lien)
            if s.nid.tic is not None and s.nid.tic is not avant and t == "tic":
                s.pose, s.lieu, s.nid.lieu, s.plan, s.coupe = False, None, None, None, None
                s.venu = s.porte.univers.get(de, "") if lien is s.porte else ""
                s.f.unlink(missing_ok=True); s.reveil.set()
        return r
    venu = ""

    def axes(s):
        if not s.vivant(): return None
        a = [x for x in s.rep.get("ecran", "").split(",") if x]
        if a and (s.plan is None or s.plan.axes != a): s.plan = module_plan.Plan(a)
        if not a: s.plan = None
        r = s.plan.senti_tic() if s.plan else []
        for q in s.rep.get("moteur", []): r.append([q[0], int(q[1]), int(q[2]), [["borne", 100]] if q[0] == "avance" else []])
        return r or None
    def bouger(s, v):
        if s.plan: s.plan.pas(v)
        s.voulu = [q for q in v if isinstance(q, list) and len(q) == 2 and q[0] in ("avance", "tourne") and isinstance(q[1], (int, float))]

    # ── parler au jeu ──
    def demander(s):
        n = s.nid
        with n.verrou:
            ici = n.tic is not None; courrier, s.porte.sortie = s.porte.sortie[:8], s.porte.sortie[8:]
            m = {"ici": ici, "lieu": (n.lieu or s.lieu or "") if ici else "", "venu": s.venu, "courrier": courrier, "montre": n.montre if ici else None}
            if s.voulu: m["bouge"], s.voulu = s.voulu, None
        q = urllib.request.Request(s.url, json.dumps(m).encode(), {"Content-Type": "application/json", "X-Nid-Cle": s.cle})
        try:
            with urllib.request.urlopen(q, timeout=9) as f: r = json.loads(f.read(8 << 20))
        except Exception:                               # le jeu dort : ce qui n'est pas un départ de Tic repartira ; lui, son accusé manquera
            with n.verrou: s.porte.sortie = [c for c in courrier if c["msg"].get("t") == "recu"] + s.porte.sortie
            return
        with n.verrou:
            s.rep, s.vu = r, time.monotonic()
            if ici and n.tic is not None: s.pose = True
            bouche = r.get("lieux") and not r.get("internet") and not r.get("portes")
            s.coupe = None if not (ici and bouche) else s.coupe or time.monotonic()
        for c in r.get("courrier", []):
            x = c.get("msg")
            if not isinstance(x, dict) or not isinstance(x.get("de"), str): continue
            s.porte.univers[x["de"]] = c["de"]
            for rep in n.recevoir(x, s.porte): s.porte.envoyer(x["de"], dict(rep, de=n.nom))

    def vivre(s):
        while True:
            try:
                s.demander(); n = s.nid
                with n.verrou:                          # le jeu est mort, ou les nids fermés : il s'en va, comme à un arrêt
                    if n.tic and not n.partance and (s.mort() or s.vivant() and s.pose and not s.rep.get("ouvert")) and time.monotonic() - s.force > 10:
                        s.force = time.monotonic(); n.tourner(arret=True)
            except Exception as x: s.nid.journal("jeu :", repr(x))
            s.reveil.wait(1 if s.nid.tic or s.porte.sortie else 5); time.sleep(.2 if s.reveil.is_set() else 0); s.reveil.clear()


def brancher(nid, reglage):
    e = Jeu(nid, json.loads(pathlib.Path(reglage).read_text())); nid.jeu = e
    nid.lieux, nid.ouverts, nid.tourner, nid.fiche, nid.recevoir = e.lieux, e.ouverts, e.tourner, e.fiche, e.recevoir
    if nid.tic is None: e.f.unlink(missing_ok=True); e.lieu = None
    nid.lieu = e.lieu
    partir = nid.partir                                 # une porte répond plus tard : un seul départ à la fois, sinon il y en aurait deux en route
    nid.partir = lambda vers: partir(vers) if nid.tic and not nid.partance else None
    nid.axes, nid.bouger = e.axes, e.bouger
    nid.pos = lambda: e.plan.pos() if e.plan else None
    nid.sens = lambda: (e.rep.get("sens") or None) if e.vivant() else None
    nid.vus.append(lambda: e.rep.get("vus", 0) if e.vivant() else 0)
    nid.liens.append(e.porte)
    threading.Thread(target=e.vivre, daemon=True).start()
