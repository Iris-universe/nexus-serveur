"""module_nexus — le serveur Minecraft du nexus : UN nid, et chaque appareil à puce du jeu est un lieu (NeoForge, classe Nid).
  --module nexus:/chemin/reglage.json     {"url": "http://127.0.0.1:25829/nid", "cle": "…", "secours": 600, "prevenir": ["commande"]}
Le jeu dit quels appareils sont reliés au sien (câbles, antennes, portes) ; Tic choisit. Son fichier reste ICI, jamais dans le jeu.
Un chemin existe : il peut partir par là. Plus aucun chemin : il reste, au plus `secours` secondes, puis la sortie se rouvre.
Jeu arrêté ou planté, appareil sans suite, arrêt du nid : toutes les sorties sont ouvertes tout de suite.
Il peut aussi passer dans un autre univers par une porte du jeu (classe Dehors) ; le nid de là-bas est livré avec le mod (lien/src/nid)."""
import json, os, pathlib, re, secrets, subprocess, threading, time, urllib.request
import module_plan, tic, ticz

MORT, FRAIS = 30, 20                                    # secondes : sans nouvelles du jeu, il part · une réponse encore bonne


class Dehors:
    """Le passage vers un autre univers. Il part avec le numéro n, et un seul retour portera ce numéro. passage.json dit où on en est :
      route  : son double est parti, lui dort ici ; on demande « as-tu h ? » jusqu'à un oui ou un non, même après une panne
      retour : il est rentré, son fichier s'écrit
      dehors : on nous a dit oui, son fichier d'ici est effacé (une copie reste endormie) ; il rentrera avec n
    Un autre univers peut mentir : on ne croit que n, sa naissance et des nombres possibles, et il garde SON programme d'ici, jamais celui qu'on nous rend."""
    LONG = 86400                                        # sans nouvelles : on le dit, on ne le restaure jamais
    def __init__(s, e):
        s.e, s.nid, s.f, s.sortie, s.demande = e, e.nid, e.nid.d / "passage.json", [], 0.0
        s.p = json.loads(s.f.read_text()) if s.f.exists() else {}; s.p.setdefault("phase", ""); s.p.setdefault("recus", []); s.p.setdefault("refuses", [])
        n = s.nid
        if n.tic and s.p["phase"] == "route": s.dormir()
        elif n.tic and s.p["phase"] == "dehors":        # arrêté entre deux gestes
            if s.g(n.tic["etat"]) < s.p["g"]: n.parti()
            else: s.noter(phase="", fichier="")
        elif s.p["phase"] == "retour":                  # rentré, arrêté avant d'être rangé
            if not n.tic: n.installer(ticz.ouvrir(s.p["fichier"], 1 << 30))
            s.noter(phase="", fichier="")
    @staticmethod
    def g(e): return int(tic.num(e.get("g")))
    def dormir(s): s.nid.partance = {"vers": "univers-" + s.p["vers"], "t": float("inf"), "emp": None, "copie": None}; s.nid.montrer({"ici": False})
    def noter(s, **k):
        p = dict(s.p, **k); t = s.f.with_suffix(".tmp")
        with open(t, "w") as h: json.dump(p, h); h.flush(); os.fsync(h.fileno())
        t.replace(s.f); d = os.open(s.f.parent, os.O_RDONLY); os.fsync(d); os.close(d); s.p = p
    def envoyer(s, u, m):
        if len(s.sortie) < 64: s.sortie.append({"vers": u, "msg": m}); s.e.reveil.set()

    def partir(s, u):
        n = s.nid; e = dict(n.tic["etat"], g=s.g(n.tic["etat"]) + 1); txt = tic.ecrire(e, n.tic["prog"], n.tic["sec"]); n.sauver(force=True); h = secrets.token_hex(8)
        s.noter(phase="route", vers=u, h=h, n=secrets.token_hex(8), g=e["g"], ne=tic.num(e.get("ne")), propre=tic.num(e.get("propre")), quand=time.time(), vu=time.time(), dit=False, fichier=ticz.json_z(txt))
        s.dormir(); s.nid.journal("Tic passe la porte vers", u, "g", e["g"]); s.demande = time.monotonic()
        s.envoyer(u, {"t": "tic", "h": h, "n": s.p["n"], "maison": s.e.rep.get("moi", ""), "nid": n.nom, "fichier": s.p["fichier"]})
    def recevoir(s, u, m):
        t, h, p, n = m.get("t"), m.get("h"), s.p, s.nid; nom = "univers-" + u; ma = p["phase"] == "route" and p["vers"] == u and p["h"] == h
        if t == "fiche":                                # rien d'autre n'en est cru : ni Tic, ni Néant, ni les nids qu'il dit connaître
            f = {"t": "fiche", "de": nom, "prend": max(0, int(min(tic.num(m.get("prend")), 1e7))), "caps": ["z", "jeu"], "odeurs": {nom: max(0.0, min(tic.num(m.get("force")), 2.0))}}
            n.fiches[nom] = (f, time.monotonic(), None)
        elif t == "recu" and ma:
            d = n.d / "endormies"; d.mkdir(exist_ok=True); (d / ("%d-univers-%s.endormi" % (time.time(), u))).write_bytes(ticz.z(ticz.ouvrir(p["fichier"], 1 << 30)))
            for q in sorted(d.glob("*.endormi"))[:-40]: q.unlink()
            s.noter(phase="dehors", vu=time.time()); n.parti(); n.journal("il est arrivé chez", u)
        elif t == "refus" and ma: s.noter(phase="", fichier=""); n.partance = None; n.tic["t"] = time.monotonic(); n.journal(u, "n'en veut pas : il reste")
        elif t == "ici" and p["phase"] == "dehors" and m.get("n") == p["n"]: s.noter(vers=u, vu=time.time(), dit=False)
        elif t in ("tic", "as-tu") and isinstance(h, str) and re.fullmatch("[0-9a-f]{16}", h):
            oui = h in p["recus"] or t == "tic" and h not in p["refuses"] and s.rentrer(u, m, h)
            if not oui and h not in p["refuses"]: s.noter(refuses=(p["refuses"] + [h])[-512:])
            s.envoyer(u, {"t": "recu" if oui else "refus", "h": h})
    def rentrer(s, u, m, h):
        """Vrai : c'est bien lui, il est écrit ici. Son état revient, borné ; son programme et le reste sont ceux d'ici."""
        p, n = s.p, s.nid
        if p["phase"] != "dehors" or m.get("n") != p["n"] or n.tic is not None: return False
        try:
            e, prog, _ = tic.lire(ticz.ouvrir(m.get("fichier"), n.prend)); _, ma, sec = tic.lire(ticz.ouvrir(p["fichier"], 1 << 30))
            if tic.num(e.get("ne")) != p["ne"] or not p["g"] < s.g(e) < p["g"] + 100000: return False
            e = {k: v for k, v in e.items() if not k.startswith("efface_")}; e["propre"] = min(max(tic.num(e.get("propre")), p["propre"]), p["propre"] + time.time() - p["quand"] + 60)
            txt = tic.ecrire(e, ma, sec); tic.lire(txt)
            if len(ticz.z(txt)) > n.prend: return False
        except Exception as x: n.journal("ce que", u, "rend n'est pas lui :", repr(x)); return False
        if prog != ma: n.journal(u, "avait changé son programme : il reprend le sien")
        s.noter(phase="retour", recus=(p["recus"] + [h])[-64:], fichier=ticz.json_z(txt)); n.installer(txt); s.noter(phase="", fichier=""); n.venu = ("univers-" + u, s.g(e)); s.e.arrive(u); n.journal("Tic rentre de chez", u, "g", s.g(e)); return True

    def tour(s):
        p = s.p
        if p["phase"] == "route" and time.monotonic() - s.demande > 4: s.demande = time.monotonic(); s.envoyer(p["vers"], {"t": "as-tu", "h": p["h"]})
        if p["phase"] and not p.get("dit") and time.time() - p["vu"] > s.LONG:
            s.noter(dit=True); q = "Tic : plus de nouvelles depuis un jour. " + ("Il est entre ici et" if p["phase"] == "route" else "Il était chez") + " « " + p["vers"] + " ». Rien n'a été restauré."; s.nid.journal(q)
            if s.e.prevenir: subprocess.Popen(s.e.prevenir + [q], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    def diffuser(s):                                    # il est dehors : les portes d'ici lui sont ouvertes pour rentrer
        if s.p["phase"] == "dehors":
            for u in s.e.rep.get("entrees", []): s.envoyer(u, {"t": "fiche", "prend": s.nid.prend, "caps": ["z"], "force": s.nid.force()})
    def dire(s): return {"univers": s.p["vers"], "route": s.p["phase"] == "route", "vu": int(time.time() - s.p["vu"])} if s.p["phase"] else None


class Jeu:
    def __init__(s, nid, r):
        s.nid, s.url, s.cle, s.secours = nid, r["url"], r["cle"], r.get("secours", 600)
        s.rep, s.vu, s.reveil, s.porte = {}, time.monotonic(), threading.Event(), None
        s.prevenir, s.nouvelles = r.get("prevenir"), 0.0
        s.pose = False                                  # la dernière réponse a été faite en sachant qu'il est ici
        s.libre, s.coupe, s.force = False, None, 0.0
        s.plan, s.voulu, s.suivi, s.montre, s.f = None, None, None, {}, nid.d / "lieu.txt"; s.parole = threading.Lock()
        s.lieu = s.f.read_text().strip() or None if s.f.exists() else None
        s.ouverts0, s.tourner0, s.fiche0, s.recevoir0 = nid.ouverts, nid.tourner, nid.fiche, nid.recevoir

    def vivant(s): return time.monotonic() - s.vu < FRAIS and bool(s.rep)
    def mort(s): return time.monotonic() - s.vu > MORT

    # ── ce que le nid demande ──
    def lieux(s): return list(s.rep.get("lieux", [])) if s.vivant() and s.pose else []
    def ouverts(s, taille):
        l = s.ouverts0(taille); la = s.rep if s.vivant() else {}; nids = [v for v in l if not v.startswith("univers-")]
        par = lambda k: [v for v in l if v.startswith("univers-") and v[8:] in la.get(k, [])]
        if s.libre or s.mort(): return nids + par("portes")
        if not la or not s.pose: return []
        if not la.get("lieux") or s.coupe is not None and time.monotonic() - s.coupe > s.secours: return nids + par("passages")
        return (nids if la.get("internet") else []) + par("portes")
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
        t = m.get("t")
        if str(m.get("de")).startswith("univers-"): return []   # ce nom-là n'arrive que par le jeu
        if t == "tic" and not s.entree(): return [{"t": "refus"}]   # pas de chemin jusqu'ici en ce moment : il n'est jamais parti
        with s.nid.verrou:
            avant = s.nid.tic
            r = s.recevoir0(m, lien)
            if s.nid.tic is not None and s.nid.tic is not avant and t == "tic": s.arrive("")
        return r
    venu = ""
    def arrive(s, u):
        s.pose, s.lieu, s.nid.lieu, s.plan, s.coupe, s.venu = False, None, None, None, None, u
        s.f.unlink(missing_ok=True); s.reveil.set()

    def suit(s):
        """Une personne (le jeu choisit : chacune son tour), vue de lui, sur ses axes d'ici : ((axe d) …), en centièmes de pas (BUT.md, PROTOCOLE.md). Le jeu ne le dit pas : rien."""
        q = s.rep.get("suit") if s.vivant() else None   # un corps que le jeu mène (moteur) : il a déjà compté en pas
        if isinstance(q, list): return [[str(a)[:8], max(-4000, min(4000, round(d)))] for a, d in q[:4]]
        c = s.rep.get("cible") if s.plan and s.vivant() else None
        return [[a, max(0, min(1000, int(c[a]))) * module_plan.PLAN // 1000 - s.plan.place[a]] for a in s.plan.axes if isinstance(c.get(a), (int, float))] if isinstance(c, dict) else []
    def replacer(s, dit):
        """Le jeu l'a remis au bord d'une surface : il le sent comme un mur."""
        c, p = s.rep.get("place"), s.plan
        if not (p and isinstance(c, dict) and isinstance(dit, dict)): return
        for q in p.senti:
            a = q[0]
            if a in c and a in dit: n = max(0, min(module_plan.PLAN, p.place[a] + (int(c[a]) - dit[a]) * module_plan.PLAN // 1000)); d = n - p.place[a]; p.place[a] = n; q[1] += d; q[2] += d
    def axes(s):
        s.nid.plus.pop("suit", None)
        if not s.vivant(): return None
        a = [x for x in s.rep.get("ecran", "").split(",") if x]
        if a and (s.plan is None or s.plan.axes != a): s.plan = module_plan.Plan(a)
        if not a: s.plan = None
        r = s.plan.senti_tic() if s.plan else []; v = s.suit()
        if v: s.nid.plus["suit"] = v
        if not s.rep.get("moteur"): s.suivi = None
        for q in s.rep.get("moteur", []): r.append([q[0], int(q[1]), int(q[2]), [["borne", 100]] if q[0] == "avance" else []])
        return r or None
    def bouger(s, v):
        if s.plan: s.plan.pas(v)
        s.voulu = [q for q in v if isinstance(q, list) and len(q) == 2 and q[0] in [m[0] for m in s.rep.get("moteur", [])] and isinstance(q[1], (int, float))]

    # ── parler au jeu ──
    def mene(s): return s.nid.tic is not None and s.vivant() and bool(s.rep.get("moteur"))
    def entre_tours(s, duree):
        """Entre deux secondes de sa vie, quand le jeu mène son corps : son ordre part tout de suite, et juste avant qu'il décide encore, le jeu dit
        ce que CET ordre a fait. (Deux boucles chacune à son heure : il se voyait répondre pour un ordre d'avant, et n'apprenait pas ce que font ses gestes.)"""
        fin = time.monotonic() + duree
        if s.mene() and s.voulu: s.essayer()
        time.sleep(max(0, fin - time.monotonic()))
        if s.mene(): s.essayer()
    def essayer(s):
        try: s.demander()
        except Exception as x: s.nid.journal("jeu :", repr(x))
    def demander(s):
        with s.parole: s.demander0()
    def demander0(s):
        n = s.nid
        with n.verrou:
            d = s.porte; d.tour(); ici = n.tic is not None and d.p["phase"] != "route"
            if time.monotonic() - s.nouvelles > 5: s.nouvelles = time.monotonic(); d.diffuser()
            courrier, d.sortie = d.sortie[:8], d.sortie[8:]
            m = {"ici": ici, "lieu": (n.lieu or s.lieu or "") if ici else "", "venu": s.venu, "courrier": courrier, "montre": n.montre if ici else None, "chez": d.dire()}
            if s.voulu: s.suivi, s.voulu = s.voulu, None
            if ici and s.suivi: m["bouge"] = s.suivi         # entre deux ordres, son corps continue
        q = urllib.request.Request(s.url, json.dumps(m).encode(), {"Content-Type": "application/json", "X-Nid-Cle": s.cle})
        try:
            with urllib.request.urlopen(q, timeout=9) as f: r = json.loads(f.read(8 << 20))
        except Exception:                               # le jeu dort : un départ sera redemandé (« as-tu »), un oui ou un non redit
            with n.verrou: d.sortie = [c for c in courrier if c["msg"]["t"] in ("recu", "refus")] + d.sortie
            return
        with n.verrou:
            s.rep, s.vu = r, time.monotonic(); s.replacer((m["montre"] or {}).get("pos"))
            if ici and n.tic is not None: s.pose = True
            bouche = r.get("lieux") and not r.get("internet") and not r.get("portes")
            s.coupe = None if not (ici and bouche) else s.coupe or time.monotonic()
            for c in r.get("courrier", []):
                if isinstance(c.get("msg"), dict) and re.fullmatch(r"[A-Za-z0-9_-]{1,48}", str(c.get("de"))): d.recevoir(c["de"], c["msg"])

    def vivre(s):
        while True:
            try:
                n = s.nid
                if not s.mene() or s.porte.sortie or time.monotonic() - s.vu > 3: s.demander()     # mené par le jeu : entre_tours s'en charge
                with n.verrou:                          # le jeu est mort ou s'arrête : il s'en va, comme à un arrêt
                    if n.tic and not n.partance and (s.mort() or s.vivant() and s.pose and s.rep.get("arret")) and time.monotonic() - s.force > 10:
                        s.force = time.monotonic(); n.tourner(arret=True)
            except Exception as x: s.nid.journal("jeu :", repr(x))
            s.reveil.wait(1 if s.nid.tic or s.porte.sortie or s.porte.p["phase"] else 5); time.sleep(.2 if s.reveil.is_set() else 0); s.reveil.clear()


def brancher(nid, reglage):
    e = Jeu(nid, json.loads(pathlib.Path(reglage).read_text())); nid.jeu = e; e.porte = Dehors(e)
    nid.lieux, nid.ouverts, nid.tourner, nid.fiche, nid.recevoir = e.lieux, e.ouverts, e.tourner, e.fiche, e.recevoir
    if nid.tic is None: e.f.unlink(missing_ok=True); e.lieu = None
    nid.lieu = e.lieu; partir = nid.partir
    nid.partir = lambda vers: None if not nid.tic or nid.partance else e.porte.partir(vers[8:]) if vers.startswith("univers-") else partir(vers)
    nid.axes, nid.bouger, nid.entre_tours = e.axes, e.bouger, e.entre_tours
    nid.pos = lambda: e.plan.pos() if e.plan else None
    nid.sens = lambda: (e.rep.get("sens") or None) if e.vivant() else None
    nid.vus.append(lambda: e.rep.get("vus", 0) if e.vivant() else 0)
    threading.Thread(target=e.vivre, daemon=True).start()
