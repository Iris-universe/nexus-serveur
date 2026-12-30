#!/usr/bin/env python3
"""Les scènes animées (docs/LECONS.md) dans le vrai jeu, sur Hibou. Le banc réservé (nexus-banc prendre 60 hibou) et essai-heure.py lancé avec
  OPTIONS='resourcePacks:["file/essai-lecons"]' essai-heure.py neuf MOD.jar     les scènes d'ici passent devant celles du jar : on les retouche sans relancer le jeu
  essai-lecons.py poser               envoie les scènes d'ici et les fait relire
  essai-lecons.py planche [CLÉ…]      une photo à la fin de chaque étape → $BANC_T/lecon-CLÉ.png (toutes sans CLÉ)
  essai-lecons.py photo CLÉ T NOM     une seule, à T secondes
  essai-lecons.py vitesse [CLÉ…]      images/s pendant que chaque scène joue
  essai-lecons.py touche              la vraie touche G, au clavier : tenue sur une pièce de l'inventaire, relâchée trop tôt, sur rien, en jeu, la suite, le sommaire
  essai-lecons.py film NOM SECONDES   filme l'écran (en arrière-plan) → $BANC_T/NOM.mp4"""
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
def etat(): n = lignes(); o("ou"); time.sleep(.15); l = [x[2:] for x in nouvelles(n) if x[0] == "L"]; return l[-1] if l else "?"
def tape(*c): H.x("; ".join(c))
def touche():
    E = 2; oui = lambda b, m, v="": print("ok  " if b else "NON ", m, v)   # l'échelle des écrans du banc
    slot = lambda x, y: f"souris {960 + (x + 8 - 88) * E} {540 + (y + 8 - 83) * E}"
    B.rcon("gamemode survival Essai", "clear Essai", "item replace entity Essai hotbar.0 with nexus:tablette", "item replace entity Essai hotbar.1 with minecraft:dirt", "item replace entity Essai hotbar.2 with nexus:cable 4")
    o("fermer"); time.sleep(.3); o("inventaire"); time.sleep(.4); o(slot(80, 100)); time.sleep(.3); o(slot(8, 142)); time.sleep(.5); H.photo("touche-1-infobulle")
    tape("xdotool keydown g", "sleep .3", "xdotool keyup g", "sleep .3"); e = etat(); oui(e == "InventoryScreen", "relâchée trop tôt : rien", e)
    o(slot(9, 143)); tape("xdotool keydown g", "sleep .32"); H.photo("touche-2-jauge"); time.sleep(.5); e = etat(); tape("xdotool keyup g"); oui("tablette" in e, "tenue sur la tablette : sa scène", e); time.sleep(.8); H.photo("touche-3-ouverte")
    tape("xdotool key space"); time.sleep(.2); a = etat(); time.sleep(.5); b = etat(); oui(a == b, "espace : pause", b); tape("xdotool key Right"); time.sleep(.2); c = etat(); oui(c != b, "flèche : étape suivante", c); tape("xdotool key Escape"); time.sleep(.5); e = etat(); oui(e == "InventoryScreen", "Échap : retour à l'inventaire", e)
    o(slot(27, 143)); time.sleep(.3); tape("xdotool keydown g", "sleep .9", "xdotool keyup g"); e = etat(); oui(e == "InventoryScreen", "sur de la terre : rien", e)
    o("fermer"); time.sleep(.4); tape("xdotool keydown g", "sleep .1", "xdotool keyup g"); time.sleep(.6); e = etat(); oui(e == "LeconsSommaire", "bref, en jeu : le sommaire", e); H.photo("touche-4-sommaire"); o("molette -4"); time.sleep(.5); H.photo("touche-5-sommaire-bas"); tape("xdotool key Escape"); time.sleep(.4); e = etat(); oui(e == "jeu", "Échap : retour au jeu", e)
def ailleurs():
    """La touche sur un bloc visé dans le monde, puis sur la liste des objets de JEI, la recherche encore ouverte (le g ne doit pas s'y écrire). Jamais « xdotool mousemove » ici : il fait tomber l'écran virtuel."""
    oui = lambda b, m, v="": print("ok  " if b else "NON ", m, v); o("fermer"); time.sleep(.3)
    B.rcon("gamemode creative Essai", "clear Essai", "execute as Essai at @s run tp @s ~ ~ ~ 0 0", "execute as Essai at @s run fill ~-1 ~ ~1 ~1 ~2 ~3 air", "execute as Essai at @s run setblock ~ ~1 ~2 nexus:magasin"); time.sleep(1.2)
    tape("xdotool keydown g", "sleep .45"); H.photo("touche-6-bloc"); time.sleep(.6); e = etat(); tape("xdotool keyup g"); oui("magasin" in e, "tenue en visant un bloc : sa scène", e); o("fermer"); time.sleep(.4)
    tape("xdotool keydown g", "sleep 1"); e = etat(); tape("xdotool keyup g"); oui("magasin" in e, "et une deuxième fois", e); o("fermer"); time.sleep(.4)
    B.rcon("gamemode survival Essai"); time.sleep(.4); o("inventaire"); time.sleep(.5); o("souris 300 900"); tape("xdotool key ctrl+f", "sleep .2", "xdotool key ctrl+a", "xdotool key BackSpace", "xdotool type --delay 60 cubion"); time.sleep(.8); o("souris 1604 74"); time.sleep(.5); H.photo("touche-7-liste"); tape("xdotool keydown g", "sleep .9"); e = etat(); tape("xdotool keyup g"); oui("nexus:" in e, "tenue dans la liste des objets", e); tape("xdotool key Escape"); time.sleep(.5); H.photo("touche-8-retour"); o("fermer")
    B.rcon("execute as Essai at @s run setblock ~ ~1 ~2 air")
def univers():
    """Le serveur donne une scène (univers/lecons/feu-de-camp.json) : elle s'ouvre comme les autres."""
    o("fermer"); time.sleep(.3); o("scene essai 0") if 0 else None; B.rcon("gamemode creative Essai", "clear Essai", "item replace entity Essai hotbar.0 with minecraft:campfire"); time.sleep(.3)
    n = lignes(); o("case 0"); time.sleep(.3); tape("xdotool keydown g", "sleep .1", "xdotool keyup g"); time.sleep(.8); o("molette -40"); time.sleep(.5); H.photo("univers-sommaire"); tape("xdotool key Escape")
q, *r = sys.argv[1:] or ["aide"]; TOUT = sorted(p.stem for p in D.glob("*.json"))
if q == "poser": poser()
elif q == "dossier": poser(False)
elif q == "planche": planches(r or TOUT)
elif q == "photo": o(f"scene nexus:{r[0]} {r[1]}"); time.sleep(.6); print(H.photo(r[2]))
elif q == "vitesse":
    for c in r or TOUT:
        o(f"scene nexus:{c} 0"); time.sleep(.5); n = lignes(); o("joue"); time.sleep(min(12, bouts(c)[-1])); m = [float(v) for l in nouvelles(n)[1:] if l[0] == "S" for v in l.split()[8].split(",")]; m.sort(); print(f"{c:22} {1000 * len(m) / sum(m):6.0f} i/s   1 % le plus lent : {1000 / m[int(len(m) * .99)]:5.0f}") if m else print(c, "rien")
elif q == "touche": touche(); ailleurs()
elif q == "ailleurs": ailleurs()
elif q == "univers": univers()
elif q == "film": H.x(f"ffmpeg -loglevel error -y -f x11grab -framerate 60 -window_id $(xdotool search --name Minecraft | tail -1) -i $DISPLAY -t {r[1]} -c:v libx264 -preset ultrafast -crf 16 -pix_fmt yuv420p /banc/photos/{r[0]}.mp4"); subprocess.run(["portable", "recevoir", f"{B.L}/photos/{r[0]}.mp4", str(B.T / f"{r[0]}.mp4")], capture_output=True); print(B.T / f"{r[0]}.mp4")
else: print(__doc__)
