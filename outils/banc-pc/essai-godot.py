#!/usr/bin/env python3
"""D'un vrai Minecraft à un jeu Godot en marche, sur Hibou (accord : nexus-banc prendre 30 hibou).
  essai-godot.py lancer MOD.jar JEU [ORDRES]   le jeu Godot (dossier importé, avec un NexusPorte), le serveur, Minecraft et son joueur devant la porte
  essai-godot.py hote JEU [ORDRES]             seulement le jeu Godot, relancé ; Minecraft reste là
  essai-godot.py client MOD.jar                seulement Minecraft, relancé
  essai-godot.py route NOM FEUILLE             le joueur de Minecraft suit la feuille (Pilote.java), filmé ; ORDRES_GODOT= : en même temps, ce que fait le joueur du jeu Godot (essai.gd)
  essai-godot.py godot ORDRES ; photo NOM ; journal ; films NOM (le film côté Godot) ; arreter"""
import importlib.util, os, secrets, subprocess, sys, time
from pathlib import Path
A = Path(__file__).resolve().parent; R = A.parents[1]; s = importlib.util.spec_from_file_location("jeu", A / "essai-jeu.py"); E = importlib.util.module_from_spec(s); s.loader.exec_module(E); B = E.B; D = f"{B.L}/godot"; C = B.C + "g"
def sh(*a, **k): return subprocess.run(a, check=True, capture_output=True, text=True, **k).stdout.strip()
def envoyer(de, vers, *o): sh("rsync", "-a", *o, "-e", sh("portable", "ssh-cmd"), str(de), f"{sh('portable', 'hote')}:{vers}")
def hote(jeu, ordres="attends 1"):
    k = B.T / "godot.cle"; k.exists() or k.write_text(secrets.token_hex(32)); cle = k.read_text(); B.la(f"docker rm -f {C}; docker run --rm -v {B.L}:/b nexus-banc rm -rf /b/godot/sortie; mkdir -p {D}/jeu {D}/sortie {D}/bin")
    envoyer(f"{jeu}/", f"{D}/jeu/", "--delete", "--exclude", "addons/nexus"); B.la(f"mkdir -p {D}/jeu/addons/nexus/bin"); envoyer(f"{R}/outils/godot/addons/nexus/", f"{D}/jeu/addons/nexus/")
    envoyer(R / "outils/godot/essai/essai.gd", f"{D}/jeu/essai_nexus.gd"); envoyer(Path.home() / ".cache/godot/Godot_v4.8-stable_linux.x86_64", f"{D}/bin/godot4"); sh("portable", f"cat > {D}/jeu/override.cfg", input='[autoload]\nEssai="*res://essai_nexus.gd"\n')
    B.la(f"docker run -d --name {C} --network host --cpuset-cpus 8-11 --device /dev/dri --group-add 992 --group-add 44 --security-opt seccomp=unconfined --shm-size 512m -e HOME=/tmp -e vblank_mode=0 -e NEXUS_SEUL=1 -e NEXUS_DOSSIER=/tmp/nx -e NEXUS_ECOUTE=127.0.0.1:26693 -e NEXUS_VOISIN=godot=atelier={cle} -e SORTIE=/g/sortie -e SUITE=/g/ordres -e 'ESSAI={ordres}' -v {D}:/g -v {B.L}:/banc:ro nexus-banc bash /banc/outils/ecran.sh /g/bin/godot4 --path /g/jeu --rendering-method gl_compatibility --resolution 1280x720 --max-fps 60")
    for _ in range(40):
        time.sleep(1)
        if "est ouvert" in (l := B.la(f"docker logs {C} 2>&1")): break
    else: sys.exit("le jeu Godot n'a pas ouvert : " + l[-1500:])
    print([x for x in l.splitlines() if "nexus :" in x]); return cle
def lancer(jar, jeu, ordres="attends 1"):
    os.environ["GODOT"] = hote(jeu, ordres); env = {**os.environ, "JAR_SERVEUR": os.path.abspath(jar)}; subprocess.run([sys.executable, A / "banc.py", "servir", "monde"], env=env, check=True)
    client(jar)
def client(jar):
    r = subprocess.run([sys.executable, A / "banc.py", "jeu", "jeu", "--jar", os.path.abspath(jar), "--plus", str(B.T / "pilote.jar"), "--garder", "--mem", "2560", "--scenes", "vide", "--jvm=-Dpilote=/banc/jeu/pilote.txt", "--options", "guiScale:3"], capture_output=True, text=True); print(r.stdout[-600:], r.stderr[-600:]); E.poser(); print("devant la porte")
def godot(ordres): sh("portable", f"cat > {D}/o.tmp && mv {D}/o.tmp {D}/ordres", input=ordres)
def route(nom, feuille):
    if os.environ.get("ORDRES_GODOT"): godot(os.environ["ORDRES_GODOT"])
    E.route(nom, feuille); journal()
def journal(): print("\n".join(x[:300] for x in B.la(f"docker logs --tail 60 {C} 2>&1").splitlines() if any(m in x for m in ("essai]", "nexus", "ERROR", "SCRIPT"))))
def films(nom):
    """Le film côté Godot : ses images, à leur vraie heure."""
    d = B.T / f"godot-{nom}"; subprocess.run(["rm", "-rf", d]); d.mkdir(); subprocess.run(["bash", "-c", f"rsync -a -e \"$(portable ssh-cmd)\" $(portable hote):{D}/sortie/ {d}/"], check=True); print(d, len(list((d / "film").glob("*.jpg"))), "images")
if __name__ == "__main__":
    q, a = (sys.argv[1:2] or ["aide"])[0], sys.argv[2:]
    if q in ("lancer", "client", "hote", "route", "godot", "journal", "films"): globals()[q](*a)
    elif q == "photo": E.photo(*a)
    elif q == "arreter": B.la(f"docker rm -f {C}"); subprocess.run([sys.executable, A / "banc.py", "arreter"])
    else: print(__doc__)
