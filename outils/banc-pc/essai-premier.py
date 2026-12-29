#!/usr/bin/env python3
"""Ce que son premier vrai essai a montré le 27/12/2026 (0.74.0, RTX 3070), rejoué sur Hibou avec un vrai jeu : gels à chaque écran, monde qui se retourne sans fin au plan de rencontre, image à l'envers pendant une visite.
  nexus-banc prendre 30 hibou, puis : essai-premier.py MOD.jar [NOM]     (2 min ; code 1 si un point rate)
  -- d'autres options de banc.py jeu à la suite de NOM ; ex. --jvm=-Dnexus.essai.sans-navigateur=true
Le monde d'essai : l'overworld et l'End se rencontrent à y = 152, juste au-dessus des têtes, et l'usine (scene/) derrière une porte."""
import importlib.util, json, os, re, shutil, subprocess, sys, time
from pathlib import Path
A = Path(__file__).resolve().parent; s = importlib.util.spec_from_file_location("banc", A / "banc.py"); B = importlib.util.module_from_spec(s); s.loader.exec_module(B)
J, PLAN, RATE = f"{B.L}/jeu", 152, []
def ordre(*l): t = "\n".join(l); B.la(f"printf '%s\\n' '{t}' > {J}/o.tmp; mv {J}/o.tmp {J}/mesure.txt.ordre")
def lignes(k): return [l.split() for l in B.la(f"cat {J}/mesure.txt").splitlines() if l.startswith(k + " ")]
def etat():
    n = len(lignes("O")); ordre("etat")
    for _ in range(30):
        time.sleep(.4); l = lignes("O")
        if len(l) > n: return dict(x.split("=", 1) for x in l[-1][2:])
    sys.exit("le jeu ne répond plus : " + B.la(f"docker logs --tail 15 {B.C} 2>&1"))
def pire(depuis): return max((float(z) for l in lignes("S") if int(l[1]) > depuis and len(l) > 8 for z in l[8].split(",")), default=0)
def heure(): return int(B.la("date +%s%3N"))
def x(c): return B.la(f"docker exec {B.C} bash -c 'export DISPLAY=$(cat /tmp/ecran); {c}'")
def photo(n): x(f'ffmpeg -loglevel error -y -f x11grab -window_id $(xdotool search --name "Minecraft|usine" | tail -1) -i $DISPLAY -frames:v 1 /banc/photos/{NOM}-{n}.png')
def ok(q, v, d=""): print("✓" if v else "✗", q, d, flush=True); v or RATE.append(q)
def poser(y, z, yaw=180): B.rcon("gamemode creative Essai", f"execute in minecraft:overworld run tp Essai 610.5 {y} {z} {yaw} 0")
def entrer(y):
    """Voler par la porte de l'usine à cette hauteur ; elle se charge tant qu'on est devant."""
    for _ in range(8):
        poser(y, 204); ordre("vole"); time.sleep(2.5); etat(); x("xdotool keydown w; sleep 1.2; xdotool keyup w"); time.sleep(.5)
        if int(etat()["visites"]) > 3: etat(); return True
    return False
def sortir(): B.rcon("damage Essai 0.1"); poser(B.Y, 206); B.rcon("execute in minecraft:the_end run tp Essai 500.5 80 500.5 0 0"); time.sleep(2); poser(B.Y, 206); time.sleep(2)
def main(jar, *plus):
    d = B.T / "monde-plan"; shutil.rmtree(d, ignore_errors=True); subprocess.run(["cp", "-a", B.T / "monde", d], check=True)
    (d / "univers/regles.json").write_text(json.dumps({"rencontres": [{"a": "minecraft:overworld", "b": "minecraft:the_end", "plan": PLAN, "bas": -64}], "pesanteurs": [{"dimension": f"minecraft:{m}", "plan": PLAN, "epaisseur": 40, "au_plan": .06} for m in ("overworld", "the_end")]}))
    subprocess.run([sys.executable, A / "banc.py", "servir", "monde-plan"], env={**os.environ, "JAR_SERVEUR": jar, "USINE": "1"}, check=True)
    r = subprocess.run([sys.executable, A / "banc.py", "jeu", NOM, "--jar", jar, "--garder", "--mem", "3072", "--scenes", "terrain", *plus], capture_output=True, text=True); r.returncode and sys.exit(r.stdout + r.stderr)
    print(f"dans le jeu à {time.time() - T0:.0f} s"); poser(B.Y, 206); time.sleep(2)
    t = heure()
    for _ in range(3): ordre("inventaire"); time.sleep(1.5); ordre("fermer"); time.sleep(1.5)
    time.sleep(1.2); p = pire(t); ok("ouvrir et fermer l'inventaire trois fois ne gèle pas", p < 400, f"(pire image {p:.0f} ms)")
    poser(150.2, 212); ordre("vole"); time.sleep(1); etat(); ordre("tenir saut"); time.sleep(4); e = etat(); ok("tenir « saut » jusqu'au plan : une seule bascule", e["passages"] == "1", str(e)); time.sleep(3); e = etat(); ok("la touche toujours tenue : plus aucune", e["passages"] == "0", str(e))
    ordre("lacher saut"); time.sleep(.5); ordre("tenir saut"); time.sleep(2); ordre("lacher saut"); e = etat(); ok("relâchée puis reprise : elle ramène, une fois", e["passages"] == "1", str(e))
    for h, q in ((B.Y, "porte au sol"), (PLAN - 1.62, "œil pile au plan")):
        poser(h, 212); ordre("vole"); time.sleep(1)
        if not entrer(h): ok(f"{q} : entrer dans l'usine", False); continue
        nom = "sol" if h == B.Y else "plan"; ordre("regard 180 0"); time.sleep(1.5); a = etat(); photo(nom + "-devant"); ordre("regard 0 0"); time.sleep(1.5); b = etat(); photo(nom + "-porte"); ordre("regard 0 -30", "tenir accroupi"); time.sleep(1.5); ordre("lacher accroupi", "regard 180 0"); time.sleep(3); c = etat()
        n = [int(v["visites"]) for v in (a, b, c)]; m = [int(v["penchees"]) for v in (a, b, c)]; ok(f"{q} : on reste dans l'usine", min(n) > 20, f"images là-bas {n}"); ok(f"{q} : jamais à l'envers", not any(m), f"images penchées : dos à la porte {m[0]}, face à la porte {m[1]}, en tournant {m[2]}")
        ok(f"{q} : le corps n'a pas bougé de monde", not any(int(v["passages"]) for v in (a, b, c))); sortir()
    t = heure(); B.rcon("clear Essai", "item replace entity Essai weapon.mainhand with nexus:telephone"); time.sleep(1); B.la(f"touch {J}/mesure.txt.clic"); time.sleep(9); photo("telephone"); w = B.la(f"docker logs {B.C} 2>&1 | grep -a 'navigateur' | tail -3").strip(); print("téléphone : pire image", round(pire(t)), "ms ;", w or "aucune ligne du navigateur"); ordre("fermer"); time.sleep(1); t = heure()
    ordre("inventaire"); time.sleep(1.5); ordre("fermer"); time.sleep(2.2); p = pire(t); ok("après le téléphone, les écrans ne gèlent pas", p < 400, f"(pire image {p:.0f} ms)")
    subprocess.run(["portable", "recevoir", f"{B.L}/photos/{NOM}-*.png", str(B.T)], capture_output=True); (B.T / f"{NOM}.log").write_text(B.la(f"docker logs {B.C} 2>&1")); print(f"{len(RATE)} raté(s), {time.time() - T0:.0f} s ; photos {B.T}/{NOM}-*.png"); sys.exit(bool(RATE))
T0 = time.time(); NOM = sys.argv[2] if len(sys.argv) > 2 else "premier"
if __name__ == "__main__":
    if len(sys.argv) < 2: sys.exit(__doc__)
    main(os.path.abspath(sys.argv[1]), *sys.argv[3:])
