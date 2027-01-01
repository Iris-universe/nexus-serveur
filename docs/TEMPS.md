# Un lieu qui a plusieurs dates

Une porte peut viser un lieu **et** une date. Tout se fait avec des données : le mod ne connaît aucun lieu, aucune date.
Premier univers à s'en servir : [ESPACE-TEMPS.md](ESPACE-TEMPS.md). Tout est facultatif, un univers sans temps ne change pas.

## L'idée

Toutes les dates sont dans **une seule scène**. Chaque sommet dit quelle horloge le montre (quatrième nombre de `_CASES`, [SCENE.md](SCENE.md)). Une horloge vaut 1 (visible) ou 0 (caché).
Changer de date, c'est basculer des horloges. Rien ne se recharge, il n'y a pas d'attente.

Une horloge ne vaut pas « une date » mais « une histoire » : l'ensemble des dates où ce mur existe. Tous les murs qui ont la même histoire partagent la leur. 66 dates de Paris tiennent ainsi en 2 050 horloges.

## Les dates : `temps`, dans `bienvenue`

```json
"temps": {"h": 1, "noms": ["1450", "juin 2001", "avril 2019"], "marques": [{"i": 0, "nom": "1450"}, {"i": 2, "nom": "L'incendie"}]}
```

| | |
| --- | --- |
| `h` | l'horloge qui dit où l'on en est, en rangs : 0 = la première date. Elle peut avoir une vitesse : le temps coule |
| `noms` | un par rang, déjà écrits pour être lus |
| `marques` | les moments qui comptent : `i`, le rang, et `nom` |

Le client montre un ruban en bas de l'écran : la date, et les marques. **Molette** : date suivante ou d'avant. **1 à 9** : une marque. Les touches de marche ne changent pas.
Il envoie `{"t": "geste", "temps": RANG}` ; l'univers répond par des horloges, à ce joueur seul.

**Dans la page web** (`scene/web/index.html`), le même ruban. Au doigt il est en haut de l'écran : on le fait glisser, ou on touche une marque. Un doigt posé sur le ruban ne fait ni marcher ni tourner ; les deux autres continuent. Le bloc `<script id="ruban">` ne dépend de rien d'autre : une autre page peut le copier tel quel.
`?porte=ID` : entrer par cette porte, donc à sa date.

**Sans ruban** (Bedrock, Satisfactory, Godot, un logiciel, un ancien mod) : l'univers pose une borne, un `geste` {cible} ordinaire qui ouvre un `menu` avec les marques. À prévoir toujours.

## Se cogner dans un mur d'une date

`collisions` devient `{"boites": […], "temporaires": [[x0, y0, z0, x1, y1, z1, horloge], …]}`. Une boîte temporaire ne barre la route que si son horloge vaut plus de 0,5.
Un client qui l'ignore traverse le mur sur son écran et se fait ramener par le serveur : l'univers a toujours raison.

**Un mur qui apparaît sur quelqu'un** : à l'univers de le poser au plus proche endroit libre (`fn corrige`).

## Un déplacement en ligne droite

Un `chemin` peut porter `"droit": true` : ses points se relient en ligne droite au lieu d'une courbe. C'est ce qu'il faut pour une trajectoire mesurée, à points serrés.

## Côté bibliothèque `scene/`

| | |
| --- | --- |
| `Scene.temporaires`, `Scene.temps` | les murs datés, le ruban |
| `fn nom_porte(porte)` | le nom sur la porte : « Notre-Dame, avril 2019 » |
| `fn ensemble(a, b)` | ces deux-là se voient-ils ? Sinon ni l'un ni l'autre ne reçoit la place de l'autre |
| `fn loin(qui)` | il est sorti et sa faille est refermée : sa porte remontre la date qu'elle vise. Avant cela, elle garde celle qu'il a laissée |
| `fn etat_de(qui)` | les horloges de ce joueur-là, à l'entrée |
