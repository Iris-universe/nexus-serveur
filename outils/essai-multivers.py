#!/usr/bin/env python3
"""Deux univers qui ne se connaissent pas, sans voisins.json, sans adresse ni code : ils se trouvent tout seuls et se visitent.
  essai-multivers.py [--garder]     il faut /tmp/nexus-inst/serveur (NeoForge installé) et lien/dist ; environ 90 s"""
import importlib.util, json, os, re, secrets, shutil, subprocess, sys, time
from pathlib import Path
s = importlib.util.spec_from_file_location("v", Path(__file__).with_name("essai-voyage.py")); v = importlib.util.module_from_spec(s); s.loader.exec_module(v); ok, rcon, attendre = v.ok, v.rcon, v.attendre
v.D = Path(f"/tmp/nexus-multivers{v.N or ''}"); SALON = "essai-" + secrets.token_hex(6)
def lancer(q):
    d = v.D / q; a = next((v.NF / "libraries/net/neoforged/neoforge").glob("*/unix_args.txt"))
    v.P[q] = subprocess.Popen([v.JAVA, v.ESSAI, f"-Dnexus.salon={SALON}", "-Dnexus.lien.sanslocal=true", "-Xmx1200M", "-XX:+UseSerialGC", f"@{a}", "nogui"], cwd=d, stdout=open(d / "sortie.log", "a"), stderr=subprocess.STDOUT, preexec_fn=lambda: os.nice(5))
def liste(q): return rcon(q, "nexus multivers liste")
if __name__ == "__main__":
    t0 = time.time(); v.preparer()
    for q in v.S: (v.D / q / "voisins.json").unlink(); shutil.rmtree(v.D / q / "univers")
    lancer("a"); lancer("b"); v.pret("a"); v.pret("b"); print(f"prêts en {time.time() - t0:.0f} s")
    for q in v.S: rcon(q, "forceload add 0 0 15 15", "gamerule doMobSpawning false")
    ok("fermé au départ", "Fermé" in liste("a"), liste("a")); t1 = time.time()
    rcon("a", "nexus multivers ouvrir Chez Alice"); rcon("b", "nexus multivers ouvrir Chez Bob"); ok("les deux s'ouvrent", attendre(lambda: "Ouvert" in liste("a") and "Ouvert" in liste("b"), 30), liste("a"))
    vu = attendre(lambda: "allumé" in liste("a") and "allumé" in liste("b"), 120); ok("ils se trouvent seuls, sans adresse ni code", vu, liste("a") + liste("b")); print(f"  en {time.time() - t1:.0f} s")
    ia = re.search(r"(\w+) · « Chez Alice", liste("b")); ib = re.search(r"(\w+) · « Chez Bob", liste("a")); ok("chacun connaît le nom de l'autre", ia and ib, liste("a") + liste("b")); ia, ib = ia[1], ib[1]; print("  ", ia, ib)
    dossier = str(v.D / "a"); cles = subprocess.run(["find", dossier, "-name", "*.cle"], capture_output=True, text=True).stdout.split(); ok("la clé privée n'est pas dans le monde, et lisible par son propriétaire seul", cles and all("/world/" not in c and os.stat(c).st_mode & 0o77 == 0 for c in cles), cles)
    r = attendre(lambda: "ouverte" in v.porte("a", v.MONDE, "simple", ib, v.MONDE), 25); ok("une porte s'ouvre", r, v.porte("a", v.MONDE, "simple", ib, v.MONDE))
    # --- ouvert, c'est ouvert : les objets et les bêtes passent, une seule fois ; le reste revient
    v.objet("a", v.MONDE, '{id:"minecraft:diamond",count:5}'); d = lambda q: v.combien(q, v.item(q, "minecraft:diamond"))
    ok("un objet passe, et n'est plus que là-bas", attendre(lambda: d("b") == 1 and d("a") == 0, 15), f"{d('a')} {d('b')}")
    rcon("a", f"execute in {v.MONDE} run summon pig 8 80 8 {{NoAI:1b,NoGravity:1b,Tags:[voyageur]}}"); c = lambda q, x: v.combien(q, f"@e[type={x},tag=voyageur]"); ok("un cochon passe", attendre(lambda: c("b", "pig") == 1 and c("a", "pig") == 0, 15))
    rcon("a", f"execute in {v.MONDE} run summon chicken 8 80 8 {{NoAI:1b,NoGravity:1b,Tags:[voyageur],Passengers:[{{id:command_block_minecart,Command:'say non'}}]}}"); ok("un wagon à commandes, même porté par une poule, est refusé et revient", attendre(lambda: "seuls les objets et les mobs" in (v.D / "a/sortie.log").read_text(), 15) and attendre(lambda: c("a", "chicken") == 1, 10) and c("b", "chicken") == 0); v.ferme("a"); rcon("a", "kill @e[tag=voyageur]")
    rcon("b", "nexus multivers accueil personne"); attendre(lambda: "Ouvert" in liste("b") and "allumé" in liste("a"), 60); attendre(lambda: "ouverte" in v.porte("a", v.MONDE, "simple", ib, v.MONDE), 30); v.objet("a", v.MONDE, '{id:"minecraft:emerald"}')
    ok("fermé aux autres : rien n'entre, rien ne se perd", attendre(lambda: "n'accueille personne" in (v.D / "a/sortie.log").read_text(), 20) and attendre(lambda: v.combien("a", v.item("a", "minecraft:emerald")) == 1, 10) and v.combien("b", v.item("b", "minecraft:emerald")) == 0); v.ferme("a")
    rcon("b", "nexus multivers accueil tous"); ok("rouvert", attendre(lambda: "allumé" in liste("a") and "allumé" in liste("b"), 60))
    # --- bloquer
    rcon("b", f"nexus multivers bloquer {ia}"); ok("bloqué : l'autre ne le voit plus", attendre(lambda: "éteint" in liste("a"), 40), liste("a")); ok("et c'est écrit", "bloqué" in liste("b"), liste("b"))
    rcon("b", f"nexus multivers accepter {ia}"); ok("accepté de nouveau : ils se retrouvent", attendre(lambda: "allumé" in liste("b") and "bloqué" not in liste("b"), 60), liste("b"))
    # --- redémarrer : même identité, et on se retrouve par ses souvenirs
    rcon("b", "stop"); v.P["b"].wait(60); lancer("b"); v.pret("b"); ok("après un redémarrage, même nom et retrouvés", attendre(lambda: ib in liste("a") and "allumé" in liste("b"), 60), liste("b"))
    time.sleep(.5); rcon("b", "nexus multivers fermer"); ok("fermé", attendre(lambda: "Fermé" in liste("b"), 10), liste("b"))
    n = lambda: subprocess.run(["pgrep", "-fc", str(v.D)], capture_output=True, text=True).stdout.strip()
    if "--garder" not in sys.argv:
        for q in v.S: rcon(q, "stop")
        for q in v.S: v.P[q].wait(60)
        time.sleep(6); ok("aucune liaison ne reste après l'arrêt", n() == "0", n())
    for q in v.S:
        e = [l for l in (v.D / q / "sortie.log").read_text().splitlines() if ("/ERROR]" in l or "Exception" in l) and "No key layers" not in l and "on redemande" not in l]; ok(f"journal de {q} sans erreur", not e, "\n".join(e[:6]))
    print(f"{len(v.FAUTES)} échec, {time.time() - t0:.0f} s"); sys.exit(bool(v.FAUTES))
