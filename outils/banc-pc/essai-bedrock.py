#!/usr/bin/env python3
"""Une porte vers un monde Bedrock, dans un vrai jeu, sur Hibou (docs/BEDROCK.md). nexus-banc prendre 30 hibou, banc.py libre, puis :
  essai-bedrock.py poser BDS PASSERELLE   copie là-bas le serveur Bedrock officiel (déjà réglé : port 29132, hors ligne) et la passerelle (ViaProxy.jar, plugins/, jars/)
  essai-bedrock.py bds | servir MOD.jar | jouer MOD.jar   le serveur Bedrock ; le serveur Java et sa porte ; le jeu
  essai-bedrock.py voir | passer | gestes | habits | marche | touches | mort | revenir | pannes | vitesse | coupejava | quitter       ce qu'on voit par la porte ; y entrer ; y casser, poser, ouvrir un coffre, parler ; en sortir
  essai-bedrock.py photo NOM ; journal ; arreter"""
import importlib.util, os, re, subprocess, sys, time
from pathlib import Path
A = Path(__file__).resolve().parent; s = importlib.util.spec_from_file_location("banc", A / "banc.py"); B = importlib.util.module_from_spec(s); s.loader.exec_module(B); J, Y, RATE, X, Z = f"{B.L}/jeu", B.Y, [], 700.5, 200.5
ADR, CB = "127.0.0.1:29132", B.C + "bds"; FEN = 'xdotool search --name "Minecraft" | tail -1'
def x(c): return B.la(f"docker exec {B.C} bash -c 'export DISPLAY=$(cat /tmp/ecran); {c}'")
def ok(q, v, d=""): print("✓" if v else "✗", q, d, flush=True); v or RATE.append(q)
def ordre(*l): t = "\n".join(l); B.la(f"printf '%s\\n' '{t}' > {J}/o.tmp; mv {J}/o.tmp {J}/mesure.txt.ordre")
def bds(*c, d=.6): B.la("".join(f"echo '{k}' > {B.L}/bds.in; " for k in c)); time.sleep(d); return B.la(f"tail -12 {B.L}/bds.log")
def journal(motif, n=400): return [l for l in B.la(f"docker logs --tail {n} {B.C} 2>&1").splitlines() if re.search(motif, l)]
def compte(motif): return len(journal(motif, 6000))
def attendre(motif, secondes, deja=0):
    """La ligne qui vient après les `deja` premières."""
    for _ in range(int(secondes * 2)):
        l = journal(motif, 6000)
        if len(l) > deja: return l[-1]
        time.sleep(.5)
    return ""
def poser(b, p):
    e = subprocess.run(["portable", "ssh-cmd"], capture_output=True, text=True).stdout.strip(); h = subprocess.run(["portable", "hote"], capture_output=True, text=True).stdout.strip(); B.la(f"mkdir -p {J}/nexus/passerelle-bedrock {B.L}/bds")
    subprocess.run(["rsync", "-a", "--exclude", "*.log", "-e", e, f"{b}/", f"{h}:{B.L}/bds/"], check=True); subprocess.run(["rsync", "-a", "--exclude", "logs", "--exclude", "saves.json", "--exclude", "viabedrock", "-e", e, f"{p}/", f"{h}:{J}/nexus/passerelle-bedrock/"], check=True)
    subprocess.run(["portable", f"cat > {B.L}/bds.sh"], input="#!/bin/bash\ncd /b/bds; [ -p ../bds.in ] || mkfifo ../bds.in; exec 3<>../bds.in; LD_LIBRARY_PATH=. exec ./bedrock_server <&3 >../bds.log 2>&1\n", text=True); B.la(f"rm -f {B.L}/bds.in; echo '{{\"oui\":[\"{ADR}\",\"habits:{ADR}\"]}}' > {J}/nexus/bedrock.json")
def bds_lancer():
    """Relancé trop vite, il démarre sans rouvrir son port : on recommence."""
    for _ in range(6):
        B.la(f"docker rm -f {CB}; docker run -d --name {CB} --network host --cpuset-cpus 8-11 -v {B.L}:/b nexus-banc bash /b/bds.sh"); time.sleep(5)
        if B.la("ss -ltn | grep -c ':29132 ' || true").strip() != "0": print("serveur Bedrock prêt"); return
        B.la(f"docker rm -f {CB}"); time.sleep(8)
    ok("le serveur Bedrock ouvre son port", False)
def servir(jar):
    subprocess.run([sys.executable, A / "banc.py", "servir", "monde"], env={**os.environ, "JAR_SERVEUR": os.path.abspath(jar)}, check=True)
    print(*B.rcon("forceload add 676 176 724 224", "time set noon", "gamerule doDaylightCycle false", f"fill 684 {Y - 1} 184 716 {Y - 1} 216 smooth_stone", f"fill 684 {Y} 184 716 {Y + 12} 216 air", f'nexus bedrock ajouter maison "{ADR}" Maison', "nexus bedrock liste"), sep="\n"); porte()
def porte(): print(B.rcon(f"kill @e[type=nexus:porte,x={X},y={Y},z={Z},distance=..3]", f"execute positioned {X} {Y} {Z} rotated 0 0 run nexus porte simple maison scene:monde 0 0 0")[1])
def jouer(jar, *plus): subprocess.run([sys.executable, A / "banc.py", "jeu", "bedrock", "--jar", os.path.abspath(jar), "--garder", "--mem", "2560", "--scenes", "vide", "--options", "guiScale:2 fov:0.0", *plus], check=True)
def tp(z=207.5): B.rcon("gamemode creative Essai", f"tp Essai {X} {Y} {z} 180 0"); ordre("regard 180 0")
def photo(n): x(f"ffmpeg -loglevel error -y -f x11grab -window_id $({FEN}) -i $DISPLAY -frames:v 1 /banc/photos/bedrock-{n}.png"); subprocess.run(["portable", "recevoir", f"{B.L}/photos/bedrock-{n}.png", str(B.T)], capture_output=True); print(B.T / f"bedrock-{n}.png")
def ou(): r = bds("querytarget Essai", d=.8); m = re.findall(r'"x"\s*:\s*(-?[\d.]+)[\s\S]*?"y"\s*:\s*(-?[\d.]+)[\s\S]*?"z"\s*:\s*(-?[\d.]+)', r); return tuple(map(float, m[-1])) if m else None
def marcher(t): ordre("tenir avant"); time.sleep(t); ordre("lacher avant"); time.sleep(.6)
def voir():
    """Toujours du même endroit plat : la porte s'ouvre là où le joueur se trouvait dans le monde Bedrock."""
    P = r"Monde Bedrock .* prêt en"; ordre("commande bedrock revenir"); time.sleep(.4); tp(); l = attendre(P, 35); bds("fill -34 72 -2 -24 72 26 grass_block", "fill -34 73 -2 -24 77 26 air", "kill @e[type=!player,r=60]", "tp Essai -29.5 73 8.5 0 0", d=1.2); n = compte(P); ordre("commande bedrock habits"); l = l and attendre(P, 25, n); ok("le monde Bedrock est prêt derrière la porte", l, l[-110:]); time.sleep(1.5); photo("voir")
def passer():
    tp(203.5); time.sleep(1.5); a = ou(); d = compte("Entré dans le monde Bedrock"); c = compte("Replacé en"); marcher(1.6); l = attendre("Entré dans le monde Bedrock", 3, d); ok("il est entré", l, l[-90:]); time.sleep(.5); b = ou(); ok("le serveur Bedrock le voit avancer", a and b and (abs(a[0] - b[0]) + abs(a[2] - b[2])) > 1, (a, b)); print("corrigé", compte("Replacé en") - c, "fois en entrant"); photo("dedans")
def bloc(X, y, z, b): return "Successfully found" in bds(f"testforblock {X} {y} {z} {b}", d=.5).splitlines()[-1]
def dernier(*c): return bds(*c, d=.7).splitlines()[-1]
def gestes():
    """Une fois entré : tout se fait par le jeu, et c'est le serveur Bedrock qui dit si c'est vrai."""
    bds("gamemode survival Essai", "clear Essai", "fill -32 73 9 -28 75 12 air", "setblock -31 73 11 dirt", "setblock -29 73 11 chest", "setblock -31 73 12 stone", "replaceitem block -29 73 11 slot.container 0 diamond 7", "give Essai cobblestone 16", "tp Essai -30.5 73 8.5 0 0", d=1.2)
    ordre("regard 0 20"); time.sleep(.6); x("xdotool mousedown 1; sleep 1.6; xdotool mouseup 1"); time.sleep(.5); ok("casser", bloc(-31, 73, 11, "air"))
    ordre("regard 0 45"); time.sleep(.5); x("xdotool key 1; sleep .2; xdotool click 3"); time.sleep(.7); ok("poser", bloc(-31, 73, 10, "cobblestone") or bloc(-31, 73, 11, "cobblestone") or "has 15 items" in dernier("clear Essai cobblestone 0 0"))
    bds("tp Essai -28.5 73 8.5 0 0"); ordre("regard 0 25"); time.sleep(.6); ordre("utiliser"); time.sleep(1); photo("coffre")
    ordre("case 0 QUICK_MOVE"); time.sleep(1); ordre("fermerCoffre"); time.sleep(.5); r = dernier("clear Essai diamond 0 0"); ok("prendre dans le coffre", "has 7 items" in r, r[-60:]); ok("le coffre est vide", "has no items" in (r := dernier("testfor @p[hasitem={item=diamond,quantity=7}]")) or "Found Essai" in r, r[-60:])
    ordre("dire bonjour de Java"); time.sleep(.8); r = B.la(f"grep -c 'bonjour de Java' {B.L}/bds.log"); photo("parler")
def habits():
    """Avec l'addon d'essai (essais/addon de la passerelle) : un bloc plein, un bloc à forme, une créature, un objet, un menu."""
    ordre("fermerCoffre"); bds("gamemode survival Essai", "clear Essai", "kill @e[type=essai:bete]", "fill -33 73 9 -27 76 13 air", "setblock -31 73 12 essai:lampe", "setblock -30 73 12 essai:champi", "summon essai:bete -28.5 73 12.5", "give Essai essai:cle", "tp Essai -29.5 73 8.5 0 12", d=1.5); ordre("regard 0 12"); time.sleep(1); photo("habits")
    bds("scriptevent essai:menu"); time.sleep(1); photo("menu"); ordre("case 1 PICKUP"); time.sleep(1); r = B.la(f"grep -a MENU {B.L}/bds.log | tail -1"); ok("un clic dans le menu arrive au script du serveur", "MENU 0" in r, r[-60:])
def revenir():
    """Juste après « passer » : demi-tour, et tout droit par où il est venu."""
    y = float(re.findall(r'"yRot"\s*:\s*(-?[\d.]+)', bds("querytarget Essai", d=.8))[-1]); ordre(f"regard {(y + 360) % 360 - 180} 0"); time.sleep(.4); n = compte("Revenu du monde Bedrock"), compte("Entré dans le monde Bedrock"); marcher(2.6); m = compte("Revenu du monde Bedrock"), compte("Entré dans le monde Bedrock"); ok("il est revenu, une fois, sans rebond", m == (n[0] + 1, n[1]), (n, m)); photo("revenu"); print(B.rcon("data get entity Essai Pos")[0][-70:])
def touches():
    """S'accroupir, sauter : le serveur Bedrock le sait."""
    ordre("tenir bas"); time.sleep(.8); bds("scriptevent essai:etat"); r = B.la(f"grep -a ETAT {B.L}/bds.log | tail -1"); ordre("lacher bas"); time.sleep(.5); ok("accroupi", "accroupi=true" in r, r[-60:]); bds("scriptevent essai:etat"); r = B.la(f"grep -a ETAT {B.L}/bds.log | tail -1"); ok("debout", "accroupi=false" in r, r[-60:])
    ordre("tenir saut"); n = 0
    for _ in range(4): p = ou(); n = max(n, p[1] if p else 0)
    ordre("lacher saut"); ok("il saute", n > 74.9, n)
def mort():
    """Mourir là-bas : on s'y réveille, et la partie Java n'en sait rien."""
    ordre("reapparaitre"); d = compte("Essai (died|was killed|fell)"); bds("kill Essai"); time.sleep(1.5); photo("mort"); ordre("reapparaitre"); time.sleep(3); a = ou(); ok("il se réveille là-bas", a, a); photo("reveil"); ordre("commande bedrock revenir"); time.sleep(1); r = B.rcon("data get entity Essai Health")[0]; ok("toute sa vie en Java", "20.0f" in r, r[-40:]); photo("apres")
def marche():
    """Une fois entré, sur un jeu neuf (après une mort, la porte peut être sur la piste). Le serveur Bedrock corrige-t-il ses pas ? À plat, dix secondes sans bouger puis quatre à marcher."""
    ordre("fermerCoffre"); bds("fill -14 72 0 -6 72 30 stone", "fill -14 73 0 -6 78 30 air", "kill @e[type=!player,r=60]", "tp Essai -10 73 1 0 0", d=1.5); ordre("regard 0 0"); n = compte("Replacé en"); time.sleep(6); m = compte("Replacé en"); a = ou(); marcher(4); b = ou(); k = compte("Replacé en"); ok("immobile : aucune correction", m == n, m - n); ok("en marchant : aucune correction", k == m, k - m); ok("il a marché", a and b and b[2] - a[2] > 12, (a, b))
def ips(s=6):
    """Images par seconde de maintenant, et la plus lente des images sur cent."""
    a = B.la(f"wc -l < {J}/mesure.txt"); time.sleep(s); v = [float(k) for l in B.la(f"tail -n +{int(a) + 1} {J}/mesure.txt").splitlines() if l.startswith("S ") for k in l.split()[-1].split(",")]; v.sort(); return round(1000 * len(v) / sum(v)), round(1000 / v[int(len(v) * .99)])
def vitesse():
    """Devant la porte, le monde Bedrock dedans ; puis la même vue, la porte dans le dos ; puis dans le monde Bedrock."""
    tp(204.5); time.sleep(3); print("devant la porte, i/s et 1 % bas :", ips()); ordre("regard 0 0"); time.sleep(1); print("dos à la porte :", ips()); ordre("regard 180 0"); passer(); print("dans le monde Bedrock :", ips()); ordre("commande bedrock revenir")
def quitter():
    """« Se déconnecter » depuis le monde Bedrock : les deux parties se ferment, la passerelle s'arrête."""
    n = compte("quitté : quitte"); ordre("quitter"); l = attendre("quitté : quitte", 5, n); ok("quitté depuis là-bas", l, l[-80:]); time.sleep(3); photo("quitte"); ok("la passerelle est arrêtée", B.la(f"docker exec {B.C} pgrep -fc ViaProxy.jar || true").strip() == "0"); ok("le serveur Bedrock ne le voit plus", "Player disconnected" in B.la(f"grep -a 'Player disc\\|Player conn' {B.L}/bds.log | tail -1"))
def coupejava():
    """Dedans, c'est le serveur Java qui s'arrête : l'écran de déconnexion habituel, sans planter."""
    n = compte("Revenu du monde Bedrock"); B.la(f"docker kill -s KILL {B.C}s"); l = attendre("Revenu du monde Bedrock", 40, n); ok("serveur Java coupé : la visite se ferme", l, l[-90:]); time.sleep(3); photo("coupejava"); ok("le jeu tourne toujours", B.la(f"docker inspect -f '{{{{.State.Running}}}}' {B.C}").strip() == "true")
def pannes():
    """Dedans, le serveur Bedrock s'arrête : retour à la porte, la partie Java n'a pas bougé ; le serveur revient : la porte aussi."""
    n = compte("Revenu du monde Bedrock .*coupé"); bds("stop"); l = attendre("Revenu du monde Bedrock .*coupé", 35, n); ok("serveur coupé : revenu à la porte", l, l[-90:]); r = B.rcon("data get entity Essai Pos", "list"); ok("toujours dans la partie Java", "Essai" in r[1], r[0][-80:]); time.sleep(1); photo("coupe"); n = compte("prêt en"); bds_lancer()
    for _ in range(40):
        if compte("Monde Bedrock .* prêt en") > n: break
        time.sleep(1)
    ok("le serveur revenu, la porte aussi", compte("Monde Bedrock .* prêt en") > n)
if __name__ == "__main__":
    q, a = (sys.argv[1:2] or ["aide"])[0], sys.argv[2:]
    if q == "bds": bds_lancer()
    elif q in ("poser", "servir", "jouer", "voir", "passer", "gestes", "habits", "marche", "touches", "mort", "vitesse", "coupejava", "quitter", "pannes", "revenir", "photo", "porte", "tp"): globals()[q](*a); sys.exit(bool(RATE))
    elif q == "journal": print("\n".join(journal(a[0] if a else "edrock|Exception|ERROR", 1500)[-40:]))
    elif q == "arreter": B.la(f"docker rm -f {CB}"); subprocess.run([sys.executable, A / "banc.py", "arreter"])
    else: print(__doc__)
