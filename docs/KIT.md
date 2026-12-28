# Ouvrir un univers chez soi

Quelqu'un lance un univers sur sa machine ; il apparaît dans la tablette et les portails des autres ; ils ouvrent une porte et y sont. Il l'arrête : il disparaît, et ses visiteurs sont ramenés chez eux avec leur inventaire.
Aucun port à ouvrir, aucune adresse à donner, aucun serveur au milieu, rien à demander à un admin.

| Tu as | Tu fais |
| --- | --- |
| un monde Minecraft solo | Échap → « Ouvrir au multivers » |
| envie d'essayer | double-clic sur `usine` ou `freedoom` ([paquet](../outils/heberger/paquet.sh)) |
| un monde 3D fait ailleurs | `univers MONDE.glb` |
| une idée | `univers neuf MON_UNIVERS`, puis `univers MON_UNIVERS` |
| un programme en Rust | la bibliothèque `scene/`, exemple complet : [`minimal.rs`](../scene/examples/minimal.rs), moins de 60 lignes |
| un autre langage, tout à la main | [PROTOCOLE.md](PROTOCOLE.md) |

`univers verifier ADRESSE` s'y rend comme un joueur et dit ce qui est bon et ce qui manque.

## Ouvert à tous, ou sur invitation

- Par défaut, tout le monde le voit. `--nom "Chez moi"` : le nom montré.
- `--invitation` : personne ne le voit. Un code s'affiche ; on le colle dans Minecraft (Échap → Multivers → « Rejoindre », ou `/nexus multivers rejoindre CODE`). Une fois suffit, il revient seul ensuite. `--nouveau-code` retire tout le monde.
- L'invitation est donnée à un **univers**, pas à une personne : si on la colle sur un serveur, tous ses joueurs peuvent venir.
- En Minecraft : le bouton « Ouvert à tous / Sur invitation », ou `/nexus multivers inviter NOM`.
- En direct, un visiteur peut voir l'IP de l'hôte. `--relais` la cache (plus lent).

- On peut quitter ton univers par une faille (P), vers n'importe quel autre : [FAILLES.md](FAILLES.md). `--sans-failles` l'interdit.

## Brancher un monde qui existe déjà

1. **L'exporter en glTF** (`.glb`). Blender : Fichier → Exporter → glTF. Unity : le paquet glTFast. three.js : `GLTFExporter`. Godot : l'extension `outils/godot/addons/nexus`, à copier dans `addons/` du projet, puis Projet → Outils → « Exporter vers le nexus » (elle prend aussi les vrais murs du jeu, le ciel et le brouillard) ; pour que le jeu lui-même soit l'univers, avec tout ce qui bouge : [GODOT.md](GODOT.md).
2. **`univers voir monde.glb`** : ce qu'on en comprend, et ce qui est laissé.
3. **`univers monde.glb`** : il est ouvert.

Pour affiner, sans code, par le nom des objets : un objet vide `porte` (ou `porte_NOM`, plusieurs portes) dit où l'on arrive, `depart` où l'on retombe, `…-colonly` est un mur invisible, `…-nocol` se traverse. Sans porte, un endroit plat et dégagé est choisi. Un mètre du fichier est un mètre ; sinon `"echelle"`.

### Un dossier, pour aller plus loin

```
monde.glb        le décor
formes/NOM.glb   ce qui bouge
sons/NOM.wav     16 bits, une voix, 1 Mo au plus
univers.json     { nom, echelle, depart, portes: [{id, p, yaw}], boites: [[x,y,z,X,Y,Z]…], decor: {…}, programme }
programme.py     ce qui se passe (facultatif ; .js, ou n'importe quel exécutable)
```

`decor` complète ou remplace ce qui vient du monde (`instances` s'ajoute). Ses champs sont dans [PROTOCOLE.md](PROTOCOLE.md) §4.
Le programme lit une ligne de JSON par événement et en écrit une par réponse :

| Il reçoit | |
| --- | --- |
| `regarde` `entre` `sort` {qui} | `visiteur` : le même nom à chaque visite, propre à cet univers |
| `geste` {qui, p, cible} ou {qui, p, menu, bouton} | on a touché une cible, un bouton |
| `tour` {heure, joueurs: [{qui, p, lacet}]} | dix fois par seconde, s'il y a quelqu'un |

| Il envoie | |
| --- | --- |
| `horloge` {h, v} | tout ce qui est accroché à l'horloge `h` va à l'allure `v` |
| `place` {qui, p} | déplacer quelqu'un |
| `menu`, `voile`, `calques`… | un message du protocole, à `qui` ou à tous |

## Tic peut y venir

Tic est un petit programme qui se promène d'univers en univers ; il n'y en a qu'un. Rien à faire : ton univers entier lui sert de nid, avec un corps par défaut.

- Un corps à toi, dans `univers.json` : `"tic": {"forme": "NOM", "axes": "x,y,z", "largeur": 0.5, "hauteur": 0.7, "marche": 2.2, "saut": 5, "gravite": 20}`. `forme` est un fichier de `formes/`. Tu dis ce que ce corps peut faire ; ce qu'il en fait vient de lui.
- `"tic": false`, ou `--sans-tic` : il ne vient pas.
- Il ne vient que si son hôte t'a fait confiance (`/nexus tic confiance TON_UNIVERS oui`), et par une porte ouverte.
- Tu fermes pendant qu'il est là : il dort dans ton dossier, entier, et se réveille à la prochaine ouverture. **N'efface pas ce dossier** : ce serait le perdre.
- Univers réglé à la main (`--voisin`) : ajoute `--joindre VOISIN=http://ADRESSE:PORT` (son courrier), sinon Tic ne peut pas repartir.

## Essayé pour de vrai

Deux démos de Godot (licence MIT), pas faites pour ça, le 27/12/2026. Aucune ligne changée dans leurs projets, aucune écrite pour elles :

| | Platformer 3D | Truck Town |
| --- | --- | --- |
| Export, tout seul | quelques secondes | quelques secondes |
| Objets · triangles | 3 074 · 27 000 | 40 · 36 000 |
| Première visite | 0,4 Mo | 9 Mo |
| Murs et sols | 12 000 boîtes, à 35 cm près | 31 000 boîtes, à 1 m près |
| Prêt à ouvrir en | 2 s | 1 s |
| Ce qui manque | pièces et ennemis immobiles, sons | les camions : on y va à pied |

Ce qui a été pénible et ne l'est plus : tenir `voisins.json` des deux côtés, attendre dix minutes que le tableau se relise, deux univers du même nom, un sol de 2 km qui comptait des millions de cases, chercher à la main où poser la porte.

## Ce qui ne s'adapte pas

- **Les règles du jeu**, quand on branche un *fichier* : les ennemis, les véhicules, les quêtes restent dans le moteur. Un jeu Godot **en marche** les garde toutes : [GODOT.md](GODOT.md). Un autre moteur : [MOTEURS.md](MOTEURS.md).
- **Les effets propres à un moteur** : ses shaders, l'eau, l'herbe qui bouge, les images de relief, la lumière précalculée, les particules. La couleur, le métal, la rugosité et la lueur passent.
- **Les animations du fichier** : pas encore lues. Ce qui bouge se met dans `formes/`, avec une horloge.
- **Les longues pentes** : les murs sont des boîtes, donc une colline est un escalier fin. Très grand et très vallonné = marches plus grosses. Donner ses murs (`-colonly`) aide. On marche dans un carré de 400 m, on voit plus loin.
- **Les jeux fermés** : ni code ni modèles à nous. Un jeu à mods peut héberger par un mod, avec des formes à soi.
- **Les compressions Draco, meshopt, Basis** : exporter sans.
- **Tir, course, bagarre** à 80 ms de distance : voir « Quels jeux passent bien » dans [SCENE.md](SCENE.md).

Le visiteur ne reçoit que des données, jamais de code. Le `programme` tourne chez l'hôte, avec les droits de l'hôte : ne lance pas le dossier d'un inconnu sans le lire.
Essais : `outils/essai-heberger.py` (d'une machine à l'autre, avec le vrai jeu), `outils/essai-solo-loin.py` (un monde solo ailleurs).
