#!/usr/bin/env python3
"""patch-note.py VERSION [--voir] [--silencieux] : poste notes/VERSION.md (+ notes/VERSION.png) dans le salon Discord ⛏️・minecraft-nexus.
patch-note.py --apercu [--voir] : l'aperçu de la prochaine version (notes/SUITE.md, 1re ligne « VERSION · titre », + notes/SUITE.png) ;
un seul aperçu à la fois : l'ancien est remplacé, et retiré quand sa version est sortie.
Une version déjà postée n'est pas repostée. notes/VERSION.md : 1re ligne = le titre, puis une ligne « - » par nouveauté, pour un joueur."""
import json, pathlib, sys
sys.path.insert(0, "/usr/local/lib/iris-py")
from iris_py import discord

NOM = "⛏️・minecraft-nexus"
SUJET = "Le serveur Minecraft du nexus : le patch note de chaque version."
VUES = pathlib.Path.home() / ".local/state/nexus-patch-notes.json"


def salon(e):
    chans = discord.salons(e["serveur"])
    c = next((c for c in chans if c["type"] == 0 and "minecraft-nexus" in c["name"]), None)
    return (c or discord.creer_salon(e, chans, {"name": NOM, "type": 0, "topic": SUJET}))["id"]


def apercu(voir):
    dossier = pathlib.Path(__file__).resolve().parent.parent / "notes"
    titre, _, corps = (dossier / "SUITE.md").read_text().strip().partition("\n")
    texte = f"## 🔜 Bientôt : {titre}\n{corps.strip()}\n-# En préparation : ça peut encore changer."
    if voir:
        return print(texte)
    vues = json.loads(VUES.read_text()) if VUES.exists() else {}
    sid = salon(discord.etat_bot())
    if "apercu" in vues:
        discord.effacer(sid, vues.pop("apercu"))
    sortie = titre.split(" ")[0] in vues
    if not sortie:
        img = dossier / "SUITE.png"
        vues["apercu"] = discord.poster(sid, texte, fichiers=[img] if img.exists() else None)[-1]["id"]
    VUES.write_text(json.dumps(vues))
    print("⚠ notes/SUITE.md annonce une version déjà sortie : écris la suivante, puis patch-note.py --apercu" if sortie else "✓ aperçu " + titre)


def main(a):
    if "--apercu" in a:
        return apercu("--voir" in a)
    v = next((x for x in a if not x.startswith("-")), None)
    if not v:
        sys.exit(__doc__)
    dossier = pathlib.Path(__file__).resolve().parent.parent / "notes"
    titre, _, corps = (dossier / f"{v}.md").read_text().strip().partition("\n")
    texte = f"## ⛏️ {v} · {titre}\n{corps.strip()}"
    if "--voir" in a:
        return print(texte)
    vues = json.loads(VUES.read_text()) if VUES.exists() else {}
    if v in vues:
        return print(v, "déjà postée")
    e, sonne = discord.etat_bot(), "--silencieux" not in a
    if sonne:
        texte += f"\n<@{discord.requete('GET', '/guilds/' + e['serveur'])['owner_id']}>"
    img = dossier / f"{v}.png"
    vues[v] = discord.poster(salon(e), texte, mention=sonne, fichiers=[img] if img.exists() else None)[-1]["id"]
    VUES.parent.mkdir(parents=True, exist_ok=True)
    VUES.write_text(json.dumps(vues))
    print("✓ patch note", v)


main(sys.argv[1:])
