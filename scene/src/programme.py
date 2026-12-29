"""Ce qui se passe dans cet univers : une ligne de JSON arrive par événement, une ligne de JSON part par réponse.
Reçu   : regarde, entre, sort {qui} · geste {qui, p, cible} ou {qui, p, menu, bouton} · tour {heure, joueurs} dix fois par seconde
Envoyé : horloge {h, v} (ce qui y est accroché va à cette allure) · menu {qui, …} · place {qui, p, lacet}"""
import json, sys

def dire(**m): print(json.dumps(m), flush=True)
marche = True

def menu(qui):
    dire(t="menu", qui=qui, id="levier", titre="Le moulin", lignes=[{"texte": "Il tourne" if marche else "Il est arrêté"}, {"bouton": "change", "nom": "Arrêter" if marche else "Relancer"}])

for ligne in sys.stdin:
    e = json.loads(ligne)
    if e["t"] == "geste" and "levier" in (e.get("cible"), e.get("menu")):
        if e.get("bouton") == "change":
            marche = not marche
            dire(t="horloge", h=1, v=1.0 if marche else 0.0)
        menu(e["qui"])
