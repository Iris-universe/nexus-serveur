#!/usr/bin/env python3
"""Quelqu'un lance un univers sur sa machine, sans rien déclarer nulle part ; il apparaît dans les portes d'un Minecraft sur une autre machine, on y entre, il ferme, on rentre avec son sac.
  essai-heberger.py [--sans-jeu] [--ici]     la scène tourne sur Hibou (commande portable), ou ici ; le serveur Minecraft et le vrai jeu, ici. 1 min sans le jeu, 3 min avec ; images dans /tmp/nexus-vue
  SCENE= un autre programme que l'usine (seul fichier), ARGS= ses options, PORTE= sa porte ; DOSSIER= un monde fait par `univers` ou l'export Godot"""
import importlib.util, os, re, shutil, subprocess, sys, threading, time
from pathlib import Path
R = Path(__file__).resolve().parent; s = importlib.util.spec_from_file_location("m", R / "essai-multivers.py"); m = importlib.util.module_from_spec(s); s.loader.exec_module(m); v = m.v; rcon, attendre, ok = v.rcon, v.attendre, v.ok
JEU, ICI = "--sans-jeu" not in sys.argv, "--ici" in sys.argv; INV = Path.home() / ".cache/nexus-client/invite"; V = Path("/tmp/nexus-vue"); C = Path.home() / ".cache/cargo-cibles"
MONDE = os.environ.get("DOSSIER"); SCENE = Path(os.environ.get("SCENE") or max((p for q in ("release", "vite") if (p := C / "nexus-scene" / q / ("univers" if MONDE else "usine")).exists()), key=os.path.getmtime)); LIEN = C / "nexus-lien/x86_64-unknown-linux-musl/release/nexus-lien"; LA = "/tmp/nexus-heberger"
liste = lambda: rcon("a", "nexus multivers liste"); lire = lambda p: p.read_text(errors="replace") if p.exists() else ""; T0 = time.time()
def la(c): return subprocess.run(["bash", "-c", c] if ICI else ["portable", c], capture_output=True, text=True).stdout
def poser():
    la(f"pkill -INT -f '^{LA}/scene '; sleep 1; rm -rf {LA}; mkdir -p {LA}")
    for f, n in ((SCENE, "scene"), (LIEN, "nexus-lien")): shutil.copy(f, f"{LA}/{n}") if ICI else subprocess.run(["portable", "envoyer", f, f"{LA}/{n}"], check=True, capture_output=True)
    if MONDE: # un dossier, en un seul fichier
        a = shutil.make_archive("/tmp/nexus-monde", "tar", MONDE); shutil.copy(a, f"{LA}/monde.tar") if ICI else subprocess.run(["portable", "envoyer", a, f"{LA}/monde.tar"], check=True, capture_output=True); la(f"mkdir {LA}/monde; tar xf {LA}/monde.tar -C {LA}/monde")
    la(f"chmod +x {LA}/scene {LA}/nexus-lien")
def lancer(*a): la(f"cd {LA}; NEXUS_UNIVERS={LA}/d SANS_LOCAL=1 setsid {LA}/scene {f'{LA}/monde' if MONDE else ''} {os.environ.get('ARGS', '')} --salon {m.SALON} {' '.join(a)} > {LA}/journal 2>&1 < /dev/null &")
def fermer(): la(f"pkill -INT -f '^{LA}/scene '")
def journal(): return la(f"cat {LA}/journal")
def scene(nom): x = re.search(r"(\w+) · « " + re.escape(nom) + r" » · (\S+)", liste()); return x and x[2].startswith("allumé") and x[1]
if __name__ == "__main__":
    v.preparer(); f = threading.Thread(target=poser); f.start()
    for q in v.S: (v.D / q / "voisins.json").unlink(); shutil.rmtree(v.D / q / "univers")
    if JEU:
        subprocess.run(["pkill", "-KILL", "-f", f"gameDir {INV}"]); shutil.rmtree(INV, ignore_errors=True); (V / "invite.log").unlink(missing_ok=True); p = v.D / "a/server.properties"; p.write_text(p.read_text() + "allow-flight=true\n")
    m.lancer("a"); v.pret("a"); f.join(); rcon("a", "nexus multivers ouvrir Chez Alice", "gamerule doMobSpawning false", "gamerule keepInventory false", "forceload add 0 0 15 15"); ok("le Minecraft est ouvert", attendre(lambda: "Ouvert" in liste(), 30), liste())
    if JEU: subprocess.Popen([R / "vrai-client.sh"], env={**os.environ, "SEUL": "1", "JEU": str(INV), "JOURNAL": "invite", "PORT": str(v.S["a"][1]), "MEMOIRE": "-Xmx2G"}, start_new_session=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    time.sleep(4); t = time.time(); lancer("--nom", "'Chez Hibou'"); i = attendre(lambda: scene("Chez Hibou"), 60); ok("la scène apparaît toute seule dans la liste des portes", i, liste() + journal()); print(f"  {time.time() - t:.1f} s après l'avoir lancée ; {i}")
    porte = lambda: rcon("a", f"execute positioned 8 -60 8 rotated 0 0 run nexus porte simple {i} scene:{os.environ.get('PORTE', 'monde' if MONDE else 'minecraft')} 0 0 0"); ok("la porte s'ouvre", attendre(lambda: "ouverte" in porte(), 20), porte())
    if JEU:
        dedans = lambda: "Essai" in rcon("a", "list"); ok("le joueur arrive dans Minecraft", attendre(dedans, 100), lire(V / "invite.log")[-1500:]); rcon("a", "gamemode survival Essai", "clear Essai", "give Essai diamond 7", "tp Essai 8 -60 5.5 0 8"); time.sleep(1); subprocess.run([R / "vue.sh", "photo", "heberger-devant"])
        J = INV / "logs/latest.log"; entre = lambda: "voyageur" in journal() or "est entré" in journal()
        for _ in range(12): # la vue se charge ; on passe quand elle est prête
            time.sleep(2.5); rcon("a", "tp Essai 8 -60 5.5 0 8"); time.sleep(1.2); rcon("a", "tp Essai 8 -60 8.6 0 8"); time.sleep(1.5)
            if entre(): break
        ok("il passe la porte et y est", entre(), journal() + lire(J)[-1500:]); time.sleep(3); subprocess.run([R / "vue.sh", "photo", "heberger-dedans"])
    t = time.time(); fermer(); ok("fermé, il disparaît de la liste", attendre(lambda: not scene("Chez Hibou"), 40), liste()); print(f"  en {time.time() - t:.1f} s"); ok("la liaison s'arrête avec lui", attendre(lambda: not la(f"pgrep -f '^{LA}/' | xargs").strip(), 8), la(f"ps aux | grep {LA}"))
    if JEU:
        ok("le visiteur est rentré chez lui", attendre(lambda: "Retour de scene:lien:" in lire(J), 15), lire(J)[-800:]); time.sleep(1); x = rcon("a", "data get entity Essai Inventory"); ok("avec son inventaire, une seule fois", x.count("diamond") == 1 and "count: 7" in x, x); subprocess.run([R / "vue.sh", "photo", "heberger-retour"]); subprocess.run(["pkill", "-TERM", "-f", f"gameDir {INV}"])
    # --- sur invitation
    lancer("--nom", "'Chez Hibou'", "--invitation"); c = attendre(lambda: re.search(r"nexus-[0-9a-f]{64}-[0-9a-f]{32}", journal()), 20); ok("sur invitation, un code s'affiche", c, journal()); c = c[0]
    ok("sans le code, personne ne le voit", not attendre(lambda: scene("Chez Hibou"), 12), liste()); faux = c[:-4] + ("0000" if c[-4:] != "0000" else "1111"); rcon("a", f"nexus multivers rejoindre {faux}"); time.sleep(3); ok("un faux code ne marche pas", not scene("Chez Hibou"), liste())
    rcon("a", f"nexus multivers rejoindre {c}"); ok("le vrai, oui", attendre(lambda: scene("Chez Hibou"), 15), liste() + journal()); fermer(); attendre(lambda: not scene("Chez Hibou"), 20); lancer("--nom", "'Chez Hibou'", "--invitation"); ok("invité une fois, il le retrouve seul ensuite", attendre(lambda: scene("Chez Hibou"), 40), liste() + journal()); fermer()
    rcon("a", "stop"); v.P["a"].wait(60); e = [l for l in lire(v.D / "a/sortie.log").splitlines() if ("/ERROR]" in l or "Exception" in l) and "No key layers" not in l and "Exception caught in connection" not in l and "NativeIoException" not in l]; ok("journal du serveur sans erreur", not e, "\n".join(e[:6])); print(f"{len(v.FAUTES)} échec(s), {time.time() - T0:.0f} s"); sys.exit(bool(v.FAUTES))
