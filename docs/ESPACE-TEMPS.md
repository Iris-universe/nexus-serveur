# L'espace-temps : une porte vers un lieu et une date

Les rectangles 4D du ploxion espace-temps (xerboxion), devenus un univers du nexus. **P**, on choisit « Notre-Dame, 1450 » ou « Notre-Dame, juin 2001 », l'air se fend, on voit l'autre époque, on y entre.

| Lieu | Portes | Dates |
| --- | --- | --- |
| Paris, l'île de la Cité | aujourd'hui · 2001 · après l'incendie · vers 1450 | 66 |
| Mars, cratère Jezero | un vol de l'hélicoptère Ingenuity, qui recommence | le vol entier |
| Lausanne, la Riponne et la cathédrale | aujourd'hui | 5 |

- **Changer de date** : la molette, ou 1 à 9 pour les grands moments. On reste où l'on est, le monde change autour.
- **Deux failles au même endroit** peuvent viser deux époques : chacune montre la sienne.
- **On se voit** quand on est au même lieu et à la même date.
- **Repartir** : P (vers n'importe quel univers), Échap, ou la faille d'où l'on vient tant qu'elle est ouverte.
- **Jamais dans un mur** : si un bâtiment apparaît là où l'on est, on est posé au plus près. Tombé dans la Seine ou dans un creux sans issue, on est reposé au bord après 0,7 s.

## Pourquoi pas la page web du ploxion

La page 3D existe, et le mod sait mettre une page derrière une porte. À droite, mesuré le 31/12/2026 dans le vrai jeu, sur le PC d'essai (puce graphique AMD intégrée, 1080p). À gauche, ce que donne une page derrière une porte sur le même PC, mesuré pour un autre ploxion :

| | Une page dans la porte | Les rectangles, dessinés par le jeu |
| --- | --- | --- |
| Images par seconde | 30 au plus | **141** à Paris, **141** sur Mars, **130** à Lausanne |
| Retard à la souris | 50 à 60 ms | aucun |
| Se cogner, marcher sur le sol | non | oui |
| Voir les autres voyageurs | non | oui |
| Les autres jeux du nexus | non | oui : ils lisent déjà ce format |
| Si le ploxion est hors ligne | porte vide | rien ne change |
| À télécharger | la page et ses données | 9,1 Mo pour Paris, une fois |

## Comment c'est fait

`lieux.rs` lit les fichiers du ploxion (`.b4` : les murs dans le temps, `.s4` : le sol et la ville), `monde.rs` et `faces.rs` en gardent les faces visibles à au moins une date, `forme.rs` les écrit en formes de scène, `marche.rs` en tire les murs et le sol où l'on marche. Le reste est le format commun : [TEMPS.md](TEMPS.md).
Le cœur de lecture (`coeur/`) est celui du ploxion, copié tel quel par `coeur/prendre.sh` ; `pris.txt` garde ses empreintes.

| | Paris | Mars | Lausanne |
| --- | --- | --- | --- |
| Faces | 513 099 | 207 217 | 471 636 |
| Murs, dont ceux qui changent | 30 919 · 24 069 | 16 152 | 35 441 |

- **Changer de date** : 19 Ko au pire (de 2026 à 1450). Regarder un vol : 2 Ko/s.
- **Démarrer** : environ 13 s, le temps de tout cuire. Aucune cuisson ensuite.
- **La faille s'ouvre** en 1,4 s après le choix.

## Ajouter un lieu

1. Poser ses `.b4` et `.s4` dans le dossier `--donnees`.
2. Écrire sa fonction dans `lieux.rs`, sur le modèle de `lausanne` : où est la porte, quelles dates, quelles marques, quels noms de portes.
3. `nexus-espace-temps --donnees DOSSIER --sonde` : faces, poids, murs. Puis `DONNEES=DOSSIER cargo test` : des promeneurs au hasard à toutes les dates, jamais dans un mur ni tombés.

`essais.py PROGRAMME DONNEES` : trois visiteurs par le vrai protocole. `outils/banc-pc/essai-espace-temps.py` : le vrai jeu, mesuré et filmé.

## Ce qui manque

- **Deux joueurs ensemble dans le vrai jeu** : essayé avec des visiteurs du protocole seulement. Le PC d'essai n'a pas la mémoire pour deux Minecraft.
- **Satisfactory et un logiciel** : leur code commun entre, ouvre le menu de la borne et change la date (visiteur sans écran). Leur image n'a pas été vue.
- **Bedrock** : vu avec un faux jeu, dans un Windows sans puce graphique (une image par seconde) : Notre-Dame en 2001, la borne, puis 1450. Pas encore vu dans le vrai Minecraft Bedrock.
- **Pas de ruban ni de molette** dans Bedrock, Satisfactory, Godot et les logiciels : la borne seulement.

## Vu ailleurs que dans Minecraft Java

| | |
| --- | --- |
| La page web, ordinateur et téléphone | Paris, Mars et Lausanne ; ruban au doigt, debout et couché ; on marche pendant qu'on remonte le temps ; 57 à 60 images/s, aucune correction (`outils/scene/temps.sh`) |
| L'univers en briques | on passe la faille vers Paris, même ruban ; 41 images/s, 60 sur un écran de téléphone |
| Godot | vrai jeu : la borne, 1450, puis aujourd'hui |

Les deux téléphones sont des écrans simulés, avec de vrais gestes envoyés au navigateur. Aucun iPhone ne l'a encore ouvert.
- **Le grain** : des blocs d'un mètre au plus fin près de la porte, plus gros au loin. C'est celui des données.
- **Le sol sous l'eau** n'est pas connu : on ne nage pas.
- **L'ISS, à une date** : aucune donnée 4D n'en existe encore. Il faut d'abord la faire dans le ploxion.

## Les données

Paris : © les contributeurs d'OpenStreetMap (ODbL) ; IGN, LiDAR HD et photos aériennes (Licence Ouverte 2.0). Les dates viennent de photos publiques situées, listées dans le ploxion.
Mars : film, relief et trajectoire de la NASA/JPL-Caltech/ASU, relief HiRISE. Lausanne : © les contributeurs d'OpenStreetMap (ODbL) ; swisstopo ; Sentinel-2 (Copernicus) ; photos Panoramax.
