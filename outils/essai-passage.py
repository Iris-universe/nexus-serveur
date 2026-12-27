#!/usr/bin/env python3
"""Passer une porte de son monde solo vers un serveur, et revenir, sans écran : un vrai jeu, chronométré.
  essai-passage.py preparer      deux serveurs, le monde solo de Bob (1 min) ; ils restent allumés
  essai-passage.py relancer [complet] après une compilation : le serveur redémarre avec le nouveau mod (20 s)
  essai-passage.py jeu [complet] ouvre le monde solo de Bob dans un vrai jeu (complet : tout le modpack)
  essai-passage.py aller | retour | porte_coupee | renvoye | solo_tombe | solo_tombe_pendant | porte_fermee | patienter | gestes | tuer | quitter | mesurer | bilan | arreter      le joueur est « Bob » ; images dans /tmp/nexus-vue"""
import importlib.util, os, re, shutil, subprocess, sys, time
from pathlib import Path
R = Path(__file__).resolve().parent; s = importlib.util.spec_from_file_location("m", R / "essai-multivers.py"); m = importlib.util.module_from_spec(s); s.loader.exec_module(m); v = m.v; rcon, attendre, ok = v.rcon, v.attendre, v.ok
BOB = Path.home() / ".cache/nexus-client/bob"; V = Path("/tmp/nexus-vue"); J = BOB / "logs/latest.log"; SALON = V / "salon"; X = {**os.environ, "DISPLAY": ":93"}
lire = lambda p: p.read_text(errors="replace") if p.exists() else ""; liste = lambda q: rcon(q, "nexus multivers liste"); touche = lambda *a: subprocess.run(["xdotool", *a], env=X)
def solo(*c):
    f = BOB / "commandes.txt"; attendre(lambda: not f.exists(), 5); t = BOB / "c.tmp"; t.write_text("\n".join(c) + "\n"); t.rename(f); attendre(lambda: not f.exists(), 10)
def chez(q): return "Bob" in rcon(q, "list")
def sac(): return "Slot" not in rcon("a", "data get entity Bob Inventory") # son inventaire reste chez lui
def journal(depuis=0): # DETAIL=1 : aussi où chaque image s'est arrêtée
    return "\n".join(l[:2200 if "images du passage" in l else 260] for l in lire(J)[depuis:].splitlines() if "Chunk loading failure" not in l and re.search(r" ms : |Passage chez|Échangé|Prêt à|Départ|raté|keep up|/ERROR|Exception" + ("|Où|fois :" if os.environ.get("DETAIL") else ""), l))
def preparer():
    SALON.parent.mkdir(exist_ok=True); v.preparer(); SALON.write_text(m.SALON); subprocess.run(["pkill", "-KILL", "-f", f"gameDir {BOB}"]); shutil.rmtree(BOB, ignore_errors=True)
    for q in v.S: (v.D / q / "voisins.json").unlink(); shutil.rmtree(v.D / q / "univers"); f = v.D / q / "server.properties"; f.write_text(f.read_text() + "accepts-transfers=true\nallow-flight=true\nforce-gamemode=true\n")
    m.lancer("a"); m.lancer("b"); v.pret("a"); v.pret("b"); rcon("a", "nexus multivers ouvrir Chez Alice", "gamerule doMobSpawning false", "forceload add 0 0 15 15"); rcon("b", "nexus multivers ouvrir Chez Bob", "gamerule doMobSpawning false", "setworldspawn 8 -60 0"); ok("ouverts", attendre(lambda: "Ouvert" in liste("a") and "Ouvert" in liste("b"), 30)); rcon("a", "fill 0 -61 0 15 -61 15 gold_block"); rcon("b", "fill 0 -61 0 15 -61 15 diamond_block")
    ok("ils se trouvent", attendre(lambda: "allumé" in liste("a") and "allumé" in liste("b"), 60)); (V / "ia").write_text(re.search(r"(\w+) · « Chez Alice", liste("b"))[1]); (V / "ib").write_text(re.search(r"(\w+) · « Chez Bob", liste("a"))[1])
    rcon("b", "stop"); v.P["b"].wait(60); (BOB / "saves").mkdir(parents=True); shutil.copytree(v.D / "b/world", BOB / "saves/bob"); shutil.copytree(v.D / "b/nexus", BOB / "nexus")
def mods(complet): # les deux côtés doivent avoir les mêmes mods
    import json, urllib.request; L = [x for x in json.loads((R.parent / "serveur/mods.lock.json").read_text()).values() if x["cote"] == "deux"]
    for x in L:
        f = v.D / "a/mods" / x["fichier"]
        if not complet: f.unlink(missing_ok=True)
        elif not f.exists(): c = Path.home() / ".cache/nexus-client/bob/mods" / x["fichier"]; shutil.copy(c, f) if c.exists() else urllib.request.urlretrieve(x["url"], f)
def relancer(complet=False): # un mod recompilé, les mêmes mondes : bien plus court que preparer
    try: rcon("a", "stop"); attendre(lambda: subprocess.run(["pgrep", "-f", v.ESSAI[1:]], capture_output=True).stdout == b"", 20)
    except OSError: pass
    [f.unlink() for f in (v.D / "a/mods").glob("nexus-*.jar")]; shutil.copy(max((R.parent / "mod/build/libs").glob("nexus-*.jar"), key=os.path.getmtime), v.D / "a/mods"); m.SALON = lire(SALON); mods(complet)
    if os.environ.get("RENDU"): # Alice prend le ciel, le brouillard, la lumière et le shader du Néant
        import json; n = R.parent.parent / "univers-neant"; u = json.loads((n / "univers.json").read_text()); w = v.D / "a/univers"; shutil.rmtree(w, ignore_errors=True); (w / "shaders").mkdir(parents=True); r = u["rendus"]["neant:neant"]; shutil.copy(n / f"shaders/{r['shader']}.glsl", w / "shaders")
        (w / "univers.json").write_text(json.dumps({"id": lire(V / "ia").strip(), "nom": "Chez Alice", "contrat": 1, "rendus": {"minecraft:overworld": r}}))
    m.lancer("a"); v.pret("a")
def jeu(complet=False):
    J.unlink(missing_ok=True); e = {**os.environ, "JEU": str(BOB), "JOURNAL": "bob", "NOM": "Bob", "MONDE": "bob", "FPS": "60", "RES": os.environ.get("RES", "640x360"), "MEMOIRE": f"-Dnexus.essai.voyage=1,-Dnexus.salon={lire(SALON)},-Dnexus.lien.sanslocal=true,-Xlog:gc:file=/tmp/nexus-vue/gc.log,-Xlog:safepoint:file=/tmp/nexus-vue/arrets.log,-XX:+UnlockDiagnosticVMOptions,-XX:+SafepointTimeout,-XX:SafepointTimeoutDelay=100,{os.environ.get("PLUS", "-Dnexus.rien=1")},-Xmx3G"}; e.pop("SEUL", None); complet or e.update(SEUL="1")
    subprocess.Popen([R / "vrai-client.sh"], env=e, start_new_session=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    def la():
        if "ouvert au multivers" in lire(J): return True
        if re.search(r"Loaded \d+ advancements", lire(J)): subprocess.run("for w in $(xdotool search --name 'Minecraft NeoForge'); do xdotool getwindowname $w | grep -q ' - ' || xdotool windowraise $w mousemove 800 310 click 1 sleep .3 mousemove 720 335 click 1; done", shell=True, env=X, capture_output=True); time.sleep(1)
    ok("son monde solo s'ouvre", attendre(la, 170), lire(J)[-1500:]); ok("il y est", attendre(lambda: re.search("Bob (a rejoint|joined)", lire(J)), 60)); ok("Alice le voit", attendre(lambda: "allumé" in liste("a"), 60))
def passer(porte):
    d = len(lire(J)); porte(); time.sleep(6); touche("keydown", "w"); r = attendre(lambda: "Échangé avec" in lire(J)[d:], 40); time.sleep(.4); touche("keyup", "w"); attendre(lambda: "images du passage" in lire(J)[d:], 12); return r, d
def aller():
    rcon("a", "clear Bob"); solo("gamemode survival Bob", "clear Bob", "give Bob diamond 7", "kill @e[type=nexus:porte]", "tp Bob 8 -60 1.5 0 8"); time.sleep(9); d = len(lire(J)); attendre(lambda: (solo(f"execute in minecraft:overworld positioned 8 -60 8 rotated 0 0 run nexus porte paire {lire(V / 'ia')} minecraft:overworld 8 -60 8"), time.sleep(1), "Porte ouverte" in lire(J)[d:])[-1], 40); r, d = passer(lambda: None)
    ok("il est chez Alice", r and chez("a"), journal(d)); ok("les mains vides", sac(), rcon("a", "data get entity Bob Inventory")); print("  place :", rcon("a", "data get entity Bob Pos"), rcon("a", "data get entity Bob Rotation")); ok("son monde tourne toujours", "allumé" in liste("a")); print(journal(d)); subprocess.run([R / "vue.sh", "photo", "aller"])
def retour():
    d = len(lire(J)); rcon("a", "tp Bob 8 -60 13 180 8"); r, d = passer(lambda: None); ok("il est rentré", r and attendre(lambda: not chez("a"), 5), journal(d)); solo("execute if entity @a[name=Bob,nbt={Inventory:[{id:\"minecraft:diamond\",count:7}]}] run say SAC BON", "data get entity Bob Pos"); time.sleep(1); ok("avec son sac", "SAC BON" in lire(J)[d:], lire(J)[d:][-1500:]); print(journal(d)); subprocess.run([R / "vue.sh", "photo", "retour"])
def porte_coupee(): # le serveur s'éteint pendant qu'il y est : il se retrouve chez lui, avec son sac
    aller(); d = len(lire(J)); rcon("a", "stop"); ok("coupé : il est rentré chez lui", attendre(lambda: "retour dans son monde" in lire(J)[d:] and "Échangé avec" in lire(J)[d:], 25), lire(J)[d:][-1500:]); ok("avec son sac, tout de suite", attendre(lambda: (solo("execute if entity @a[name=Bob,nbt={Inventory:[{id:\"minecraft:diamond\",count:7}]}] run say SAC BON"), "SAC BON" in lire(J)[d:])[1], 3), lire(J)[d:][-1500:]); time.sleep(5); d = len(lire(J)); entier(d); print(journal(d)); subprocess.run([R / "vue.sh", "photo", "coupee"])
def renvoye(): # le serveur le renvoie : chez lui, devant sa porte, vivant, avec son sac
    aller(); d = len(lire(J)); rcon("a", "kick Bob"); ok("renvoyé : il est rentré chez lui", attendre(lambda: "Échangé avec" in lire(J)[d:], 25), lire(J)[d:][-1500:]); time.sleep(6); entier(d); print(journal(d)); subprocess.run([R / "vue.sh", "photo", "renvoye"])
def entier(d): solo('execute in minecraft:overworld positioned 8 -60 8 if entity @a[name=Bob,distance=..12] unless entity @a[name=Bob,nbt={Health:0f}] run say EN VIE', "clear Bob minecraft:diamond 0"); time.sleep(1); t = lire(J)[d:]; ok("dans son vrai monde, vivant, avec ses sept diamants", "EN VIE" in t and re.search(r"\b7 (objet|item|matching)", t), "\n".join(t.splitlines()[-4:]))
def solo_tombe(): # son monde solo s'arrête : pendant qu'il en part, puis pendant qu'il est là-bas. Il joue toujours chez Alice
    vivant = lambda d: (time.sleep(6), chez("a") and "Unreported exception" not in lire(J)[d:] and "All dimensions are saved" in lire(J)[d:])[1]; aller(); d = len(lire(J)); ok("tombé derrière lui, il joue toujours chez Alice", (solo_stop(), vivant(d))[1], lire(J)[d:][-1500:]); d = len(lire(J)); rcon("a", "kick Bob"); time.sleep(3); ok("renvoyé sans monde à lui : l'écran du jeu, pas de plantage", not chez("a") and "Unreported exception" not in lire(J)[d:]); subprocess.run([R / "vue.sh", "photo", "tombe"])
def solo_stop(): (BOB / "commandes.txt").write_text("stop\n")
def solo_tombe_pendant(): # le même, pile pendant qu'il en part
    rcon("a", "clear Bob"); solo("gamemode survival Bob", "clear Bob", "give Bob diamond 7", "kill @e[type=nexus:porte]", "tp Bob 8 -60 1.5 0 8"); d = len(lire(J)); attendre(lambda: (solo(f"execute in minecraft:overworld positioned 8 -60 8 rotated 0 0 run nexus porte paire {lire(V / 'ia')} minecraft:overworld 8 -60 8"), time.sleep(1), "Porte ouverte" in lire(J)[d:])[-1], 40)
    time.sleep(5); touche("keydown", "w"); attendre(lambda: "Départ de Bob" in lire(J)[d:], 20); solo_stop(); r = attendre(lambda: "Échangé avec" in lire(J)[d:], 30); touche("keyup", "w"); time.sleep(6)
    ok("son monde tombé pendant le départ, il joue chez Alice", r and chez("a") and "Unreported exception" not in lire(J)[d:] and "on continue" in lire(J)[d:], journal(d)); ok("les mains vides", sac(), rcon("a", "data get entity Bob Inventory")); print(journal(d))
def patienter(): # devant la porte 35 s, demi-tour assez loin pour tout lâcher, puis il revient et passe
    touche("keyup", "w"); solo("tp Bob 8 -60 -60"); time.sleep(9) # ce qui était déjà prêt se lâche
    rcon("a", "clear Bob"); solo("gamemode survival Bob", "clear Bob", "give Bob diamond 7", "kill @e[type=nexus:porte]", "tp Bob 8 -60 1.5 0 8"); d = len(lire(J)); attendre(lambda: (solo(f"execute in minecraft:overworld positioned 8 -60 8 rotated 0 0 run nexus porte paire {lire(V / 'ia')} minecraft:overworld 8 -60 8"), time.sleep(1), "Porte ouverte" in lire(J)[d:])[-1], 40)
    ok("prêt d'avance", attendre(lambda: "Prêt à passer" in lire(J)[d:], 20)); time.sleep(35); ok("toujours prêt après 35 s, une seule préparation", lire(J)[d:].count("Prêt à passer") == 1 and "raté" not in lire(J)[d:], journal(d)); ok("et pas encore là-bas", not chez("a"))
    solo("tp Bob 8 -60 -60"); time.sleep(9); ok("demi-tour : rien ne s'est passé, son sac est sur lui", not chez("a") and (solo("execute if entity @a[name=Bob,nbt={Inventory:[{id:\"minecraft:diamond\",count:7}]}] run say SAC BON"), time.sleep(1), "SAC BON" in lire(J)[d:])[-1])
    solo("tp Bob 8 -60 1.5 0 8"); r, d = passer(lambda: None); ok("revenu, il passe", r and chez("a"), journal(d)); ok("les mains vides", sac()); print(journal(d))
def porte_fermee(): # la porte se ferme pile pendant qu'il la passe
    rcon("a", "clear Bob"); solo("gamemode survival Bob", "clear Bob", "give Bob diamond 7", "kill @e[type=nexus:porte]", "tp Bob 8 -60 1.5 0 8"); d = len(lire(J)); attendre(lambda: (solo(f"execute in minecraft:overworld positioned 8 -60 8 rotated 0 0 run nexus porte paire {lire(V / 'ia')} minecraft:overworld 8 -60 8"), time.sleep(1), "Porte ouverte" in lire(J)[d:])[-1], 40)
    time.sleep(6); touche("keydown", "w"); attendre(lambda: "Départ de Bob" in lire(J)[d:], 20); (BOB / "commandes.txt").write_text("kill @e[type=nexus:porte]\n"); rcon("a", "kill @e[type=nexus:porte]"); r = attendre(lambda: "Échangé avec" in lire(J)[d:], 40); touche("keyup", "w"); attendre(lambda: "images du passage" in lire(J)[d:], 12)
    ok("la porte fermée sur lui, il est passé", r and chez("a"), journal(d)); ok("les mains vides", sac(), rcon("a", "data get entity Bob Inventory")); print(journal(d)); subprocess.run([R / "vue.sh", "photo", "fermee"])
def gestes(): # en plein passage il jette, frappe, pose, ouvre son sac : rien ne tombe, rien ne passe
    rcon("a", "clear Bob"); solo("gamemode survival Bob", "clear Bob", "give Bob diamond 7", "kill @e[type=nexus:porte]", "kill @e[type=item]", "tp Bob 8 -60 1.5 0 8"); d = len(lire(J)); attendre(lambda: (solo(f"execute in minecraft:overworld positioned 8 -60 8 rotated 0 0 run nexus porte paire {lire(V / 'ia')} minecraft:overworld 8 -60 8"), time.sleep(1), "Porte ouverte" in lire(J)[d:])[-1], 40)
    time.sleep(5); touche("keydown", "w"); attendre(lambda: "Départ de Bob" in lire(J)[d:], 20); n = 0
    while "Échangé avec" not in lire(J)[d:] and n < 200: touche("key", "q", "key", "ctrl+q", "key", "f", "key", "e", "click", "1", "click", "3"); n += 1
    touche("keyup", "w"); time.sleep(3); t = lire(J)[d:]; print("  gestes pendant le passage :", n); ok("il est chez Alice", chez("a"), journal(d)); 
    x = len(lire(J)); solo("execute if entity @e[type=item] run say TOMBE", "say FIN"); time.sleep(1); ok("rien par terre dans son monde", "FIN" in lire(J)[x:] and "TOMBE" not in lire(J)[x:]); i = rcon("a", "data get entity Bob Inventory"); q = re.findall(r"count: (\d+), Slot: \S+, id: \"minecraft:diamond\"|id: \"minecraft:diamond\"[^}]*?count: (\d+)", i); sol = rcon("a", "execute as @e[type=item] run data get entity @s Item")
    tot = sum(int(m) for m in re.findall(r"count: (\d+)", i)) + sum(int(m) for m in re.findall(r"count: (\d+)", sol)); ok("rien n'est arrivé là-bas", tot == 0, i + sol); d = len(lire(J)); rcon("a", "kick Bob"); ok("renvoyé chez lui", attendre(lambda: "Échangé avec" in lire(J)[d:], 25)); time.sleep(6); entier(len(lire(J)))
def tuer(complet=False): # le jeu tué net pendant le départ ; relancé, le sac est à un endroit, un seul
    rcon("a", "clear Bob"); solo("gamemode survival Bob", "clear Bob", "give Bob diamond 7", "kill @e[type=nexus:porte]", "tp Bob 8 -60 1.5 0 8"); d = len(lire(J)); attendre(lambda: (solo(f"execute in minecraft:overworld positioned 8 -60 8 rotated 0 0 run nexus porte paire {lire(V / 'ia')} minecraft:overworld 8 -60 8"), time.sleep(1), "Porte ouverte" in lire(J)[d:])[-1], 40)
    time.sleep(5); touche("keydown", "w"); attendre(lambda: "Départ de Bob" in lire(J)[d:], 20); subprocess.run(["pkill", "-KILL", "-f", f"gameDir {BOB}"]); touche("keyup", "w"); print(journal(d)); time.sleep(2); jeu(complet); time.sleep(8); d = len(lire(J)); solo("say debut")
    ok("relancé, il a son sac ici", attendre(lambda: (solo("execute if entity @a[name=Bob,nbt={Inventory:[{id:\"minecraft:diamond\",count:7}]}] run say SAC BON"), time.sleep(1), "SAC BON" in lire(J)[d:])[-1], 40), lire(J)[-1500:])
def quitter(): # depuis l'autre serveur, vers le menu : son monde se sauve et se ferme
    aller(); d = len(lire(J)); touche("key", "Escape"); time.sleep(1.5); subprocess.run([R / "vue.sh", "photo", "pause"]); touche("mousemove", *os.environ.get("QUITTER", "640 401").split(), "click", "1"); ok("son monde se ferme", attendre(lambda: "resté derrière se ferme" in lire(J)[d:] and "All dimensions are saved" in lire(J)[d:], 30), lire(J)[d:][-1500:]); ok("Alice ne l'a plus", attendre(lambda: not chez("a"), 10)); time.sleep(2); subprocess.run([R / "vue.sh", "photo", "quitte"])
def mesurer(n=3): # n allers-retours de suite : où passe le temps des images longues ; FILM=1 garde des images du passage dans /tmp/nexus-vue/film
    solo("time set midnight", "gamerule doDaylightCycle false", "gamerule doWeatherCycle false"); rcon("a", "time set noon", "gamerule doDaylightCycle false", "gamerule doWeatherCycle false"); L = []
    for k in range(int(os.environ.get("TOURS", n))):
        for sens in ("aller", "retour"):
            d = len(lire(J))
            if sens == "aller":
                rcon("a", "clear Bob"); solo("gamemode survival Bob", "clear Bob", "give Bob diamond 7", "kill @e[type=nexus:porte]", "tp Bob 8 -60 1.5 0 8"); time.sleep(2)
                attendre(lambda: (solo(f"execute in minecraft:overworld positioned 8 -60 8 rotated 0 0 run nexus porte paire {lire(V / 'ia')} minecraft:overworld 8 -60 8"), time.sleep(1), "Porte ouverte" in lire(J)[d:])[-1], 40)
            else: rcon("a", "tp Bob 8 -60 13 180 8")
            time.sleep(5); film = None
            if os.environ.get("FILM"): f = V / "film"; f.mkdir(exist_ok=True); film = subprocess.Popen(["ffmpeg", "-loglevel", "error", "-y", "-f", "x11grab", "-framerate", "10", "-video_size", "1280x720", "-i", ":93", "-t", "12", "-vf", "scale=640:-1", str(f / f"{sens}{k}-%03d.jpg")])
            touche("keydown", "w"); r = attendre(lambda: "Échangé avec" in lire(J)[d:], 40); time.sleep(.4); touche("keyup", "w"); attendre(lambda: "images du passage" in lire(J)[d:], 12); film and film.wait(); t = lire(J)[d:]; L.append((k, sens, t))
            ok(f"{sens} {k + 1}", r and (chez("a") and sac() if sens == "aller" else not chez("a")), journal(d))
    for k, sens, t in L:
        g = lambda e: (re.findall(e, t) or ["?"])[-1]; print(f"{sens} {k + 1} : {g(r'images du passage : (.*?) [|]')} | normal {g(r'juste avant : (.*?) [|]')} | {g(r'(construit à côté en [0-9]+ ms)')}, {g(r'plus long morceau .*?[)]')}, {g(r'au plus [0-9]+ ms de travail')} | {g(r'(processeur : pire image.*?) [|]')} | {g(r'(aucun arrêt.*|arrêts : .*)')[:900]}\n    {g(r'(En main : .*)')}")
        for x in re.findall(r"(Image arrêtée [0-9]+ ms\. Où :(?:\n .*)+)", t): print("   ", x[:900])
    b = lire(V / "bob.log"); print("fils que Java attendait :", re.findall(r"SafepointSynchronize.*|Threads which did not reach.*\n.*\n?.*", b)[:8])
def bilan(): print(journal())
def arreter(): subprocess.run(["pkill", "-f", f"gameDir {BOB}"]); subprocess.run(["pkill", "-f", v.ESSAI[1:]])
if __name__ == "__main__":
    if len(sys.argv) < 2 or sys.argv[1] not in ("preparer", "relancer", "jeu", "aller", "retour", "porte_coupee", "renvoye", "solo_tombe", "solo_tombe_pendant", "porte_fermee", "patienter", "tuer", "gestes", "quitter", "mesurer", "bilan", "arreter"): sys.exit(__doc__)
    t = time.time(); globals()[sys.argv[1]](*([True] if "complet" in sys.argv else [])); print(f"{len(v.FAUTES)} échec, {time.time() - t:.0f} s"); sys.exit(bool(v.FAUTES))
