#!/usr/bin/env python3
"""Les scènes animées (docs/LECONS.md) dans le vrai jeu, sur Hibou. Le banc réservé (nexus-banc prendre 60 hibou) et essai-heure.py lancé avec
  OPTIONS='resourcePacks:["file/essai-lecons"]' essai-heure.py neuf MOD.jar     les scènes d'ici passent devant celles du jar : on les retouche sans relancer le jeu
  essai-lecons.py poser               envoie les scènes d'ici et les fait relire
  essai-lecons.py planche [CLÉ…]      une photo à la fin de chaque étape → $BANC_T/lecon-CLÉ.png (toutes sans CLÉ)
  essai-lecons.py photo CLÉ T NOM     une seule, à T secondes
  essai-lecons.py vitesse [CLÉ…]      images/s pendant que chaque scène joue"""
import importlib.util, json, subprocess, sys, time, re
from pathlib import Path
s = importlib.util.spec_from_file_location("heure", Path(__file__).with_name("essai-heure.py")); H = importlib.util.module_from_spec(s); s.loader.exec_module(H); B, o = H.B, H.ordre
D = B.R / "mod/src/main/resources/assets/nexus/lecons"; P = f"{H.J}/resourcepacks/essai-lecons"
def poser(relire=True):
    B.la(f"rm -rf {P}; mkdir -p {P}/assets/nexus/lecons; echo '{{\"pack\":{{\"pack_format\":34,\"description\":\"essai\"}}}}' > {P}/pack.mcmeta"); subprocess.run(["bash", "-c", f'tar -C "{D}" -c . | portable "tar x -C {P}/assets/nexus/lecons"'], check=True)
    if relire: n = lignes(); o("scenes"); time.sleep(.5); print("\n".join(l for l in nouvelles(n) if l[0] == "X"), B.la(f"docker logs --tail 400 {H.CJ} 2>&1 | grep -a 'Scène' | tail -12"))
def lignes(): return int(B.la(f"wc -l < {H.J}/mesure.txt") or 0)
def nouvelles(n): return B.la(f"tail -n +{n + 1} {H.J}/mesure.txt").splitlines()
def scene(c): return json.loads((D / f"{c}.json").read_text())
def bouts(c): t = 0; r = []; [r.append(t := round(t + e["dure"], 3)) for e in scene(c)["etapes"]]; return r
def planches(l):
    """Tout se joue là-bas d'un trait : un aller-retour par photo coûterait dix fois plus."""
    f = "nom=$(xdotool search --name Minecraft | tail -1)\n"; B.la(f"rm -rf {B.L}/photos/l; mkdir -p {B.L}/photos/l")
    o("souris 4 1000")   # la souris hors de la scène : pas de nom affiché
    for c in l:
        for i, t in enumerate(bouts(c)): f += f"echo 'scene nexus:{c} {t - .12:.2f}' > /banc/jeu/o.tmp; mv /banc/jeu/o.tmp /banc/jeu/mesure.txt.ordre; while [ -e /banc/jeu/mesure.txt.ordre ]; do sleep .03; done; sleep {.7 if i == 0 else .25}; ffmpeg -loglevel error -y -f x11grab -window_id $nom -i $DISPLAY -frames:v 1 -vf scale=960:-1 /banc/photos/l/{c}-{i:02}.jpg\n"
        n = len(bouts(c)); f += f"ffmpeg -loglevel error -y -framerate 1 -i /banc/photos/l/{c}-%02d.jpg -vf tile=2x{(n + 1) // 2}:padding=4 -frames:v 1 -q:v 4 /banc/photos/l/{c}.jpg\n"
    subprocess.run(["portable", f"cat > {B.L}/photos/l/faire.sh"], input=f, text=True, check=True); n = lignes(); print(H.x("bash /banc/photos/l/faire.sh")); print("\n".join(x for x in nouvelles(n) if x[0] == "X"))
    for c in l: subprocess.run(["portable", "recevoir", f"{B.L}/photos/l/{c}.jpg", str(B.T / f"lecon-{c}.jpg")], capture_output=True)
q, *r = sys.argv[1:] or ["aide"]; TOUT = sorted(p.stem for p in D.glob("*.json"))
if q == "poser": poser()
elif q == "dossier": poser(False)
elif q == "planche": planches(r or TOUT)
elif q == "photo": o(f"scene nexus:{r[0]} {r[1]}"); time.sleep(.6); print(H.photo(r[2]))
elif q == "vitesse":
    for c in r or TOUT:
        o(f"scene nexus:{c} 0"); time.sleep(.5); n = lignes(); o("joue"); time.sleep(min(12, bouts(c)[-1])); m = [float(v) for l in nouvelles(n)[1:] if l[0] == "S" for v in l.split()[8].split(",")]; m.sort(); print(f"{c:22} {1000 * len(m) / sum(m):6.0f} i/s   1 % le plus lent : {1000 / m[int(len(m) * .99)]:5.0f}") if m else print(c, "rien")
else: print(__doc__)
