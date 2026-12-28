#!/usr/bin/env python3
"""D'un vrai Minecraft à un jeu Unity en marche, sur Hibou (accord : nexus-banc prendre 30 hibou). Le jeu et le greffon y sont déjà : outils/unity/essai/lancer.sh.
  essai-unity.py lancer MOD.jar JEU "ESSAI"    le jeu Unity (dossier sur Hibou, ex. beets), le serveur, Minecraft et son joueur devant la porte ; ESSAI (Essai.cs) finit par « ouvre vrais;attends 900 »
  essai-unity.py hote JEU "ESSAI" ; client MOD.jar ; route NOM FEUILLE ; photo NOM ; journal ; arreter     comme essai-godot.py"""
import importlib.util, os, sys, time
from pathlib import Path
A = Path(__file__).resolve().parent; s = importlib.util.spec_from_file_location("godot", A / "essai-godot.py"); G = importlib.util.module_from_spec(s); s.loader.exec_module(G); B = G.B; D = f"{B.L}/unity-{A.parents[1].name}"; G.C = C = B.C + "unity"
def hote(jeu, ordres):
    k = B.T / "godot.cle"; k.exists() or k.write_text(G.secrets.token_hex(32)); cle = k.read_text(); B.la(f"docker rm -f {C} >/dev/null 2>&1; docker run --rm -v {D}:/b nexus-banc rm -rf /b/sortie; mkdir -p {D}/sortie"); G.sh("portable", f"cat > {D}/bin/script.sh", input='unity "$JEU" "$JEU" "$ORDRES"\n')
    B.la(f"docker run -d --name {C} --network host --device /dev/dri --group-add 992 --group-add 44 --security-opt seccomp=unconfined --shm-size 512m -e vblank_mode=0 -e NEXUS_ECOUTE=127.0.0.1:26693 -e NEXUS_VOISIN=godot=atelier={cle} -e JEU={jeu} -e 'ORDRES={ordres}' -v {D}:/b -v {B.L}:/banc:ro nexus-banc bash /banc/outils/ecran.sh bash /b/bin/dedans.sh")
    for _ in range(50):
        time.sleep(1); l = B.la(f"grep -a '^nexus' {D}/sortie/{jeu}.log || true")
        if "est ouvert" in l: print(l); return cle
    sys.exit("le jeu Unity n'a pas ouvert : " + l[-1500:])
def journal(): print(B.la(f"grep -ahE '^nexus|^.essai|Exception' {D}/sortie/*.log | tail -40 || true"))
G.hote, G.journal = hote, journal
if __name__ == "__main__":
    q, a = (sys.argv[1:2] or ["aide"])[0], sys.argv[2:]
    if q in ("hote", "journal"): globals()[q](*a)
    elif q in ("lancer", "client", "route"): getattr(G, q)(*a)
    elif q == "photo": G.E.photo(*a)
    elif q == "arreter": B.la(f"docker rm -f {C}"); G.subprocess.run([sys.executable, A / "banc.py", "arreter"])
    else: print(__doc__)
