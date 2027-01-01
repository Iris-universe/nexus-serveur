# L'espace-temps : une porte vers un lieu et une date

Les rectangles 4D du ploxion espace-temps (xerboxion), devenus un univers du nexus. **P**, on choisit « Notre-Dame, 1450 » ou « Notre-Dame, juin 2001 », l'air se fend, on voit l'autre époque, on y entre.

| Lieu | Portes | Dates |
| --- | --- | --- |
| Paris, l'île de la Cité | aujourd'hui · 2001 · après l'incendie · vers 1450 | 66 |
| Mars, cratère Jezero | un vol de l'hélicoptère Ingenuity, qui recommence | le vol entier |
| Lausanne, la Riponne et la cathédrale | aujourd'hui | 5 |
| La Station spatiale | dedans · la Coupole · vue de dehors · premier équipage (2000) · Zarya (1998) | 85, de la veille de Zarya à maintenant |

- **Changer de date** : la molette, 1 à 9 pour les grands moments, ou E pour la liste. On reste où l'on est, le monde change autour.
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

## La Station spatiale

On flotte : ni haut ni bas, on avance où l'on regarde, l'élan reste, une paroi le rend un peu. La molette change de moment et la Station se construit ou se vide autour. **E** ouvre le choix des dates n'importe où : il dit la date, qui est à bord, fait aller le temps à ×1, ×10 ou ×60, et fait sortir ou rentrer.

**Une seule Station dans les données** : la page du ploxion et le mod lisent la même histoire, la même orbite et les mêmes formes (`~/projets/iss`, `paquet.py` et `paquet_mod.py`).

| Ce qu'on voit | D'où ça vient | Vérifié contre |
| --- | --- | --- |
| Où elle est | Horizons (NASA/JPL) depuis 1998, puis les éléments du jour (CelesTrak), relus toutes les 12 h | 210 bulletins de trajectoire de Houston : 58,8 km au pire, soit 8 secondes de vol. 32 photos d'astronautes : 6,2 km en médiane |
| Ses pièces, ses vaisseaux, son équipage, à chaque date | fiches Wikipédia des missions (faits, CC BY-SA 4.0) | 50 pièces, 336 séjours de vaisseaux, 255 d'équipage : aucun port pris deux fois, personne à bord sans vaisseau |
| L'extérieur et l'intérieur américain, européen, japonais | modèles de la NASA (Johnson Space Center, IGOAL), libres avec mention | — |
| La Terre, ses nuages du jour, ses villes | NASA EOSDIS GIBS : Terra, Suomi NPP, NOAA-20 ; Blue Marble avant février 2000 ; Black Marble la nuit | l'heure, le Soleil et la date sont calculés |

**Ce qui est simplifié, et qu'on ne doit pas prendre pour vrai :**

- L'intérieur est celui de 2024, à toutes les dates. Une pièce absente ce jour-là n'existe pas, mais un meuble de 2024 est déjà là en 2010.
- La partie russe n'a pas de modèle libre de son intérieur : des volumes simples, à la bonne taille.
- Les vaisseaux amarrés ont une forme simple, sans intérieur, et leur porte est fermée. Les modules logistiques des navettes et les équipages des navettes de passage ne sont pas là.
- Les panneaux solaires ne suivent pas le Soleil.
- Les nuages sont ceux du passage du satellite ce jour-là, pas de la minute même. Là où il n'est pas passé, ceux du lendemain ou de la veille.
- Les villes la nuit sont celles de 2016.
- L'heure d'une étape est décalée de moins d'un tour de Terre, pour arriver de jour.
- Les jours de manœuvre, l'orbite peut s'écarter davantage.
- La Coupole est élargie de quelques centimètres pour qu'un corps y tienne, et on traverse ses équipements.

**Chacun a son heure** : deux voyageurs se voient à la même étape, même si l'un fait filer le temps. **Dehors**, on n'étouffe pas.

La Terre arrive par morceaux, demandés là où l'on passe (`terre.rs`, gardés sur disque, 400 Mo au plus). Sans internet, elle est là quand même, sans les nuages du jour.

| La scène de la Station | |
| --- | --- |
| À télécharger | 14,5 Mo, une fois |
| Parois | 28 603 |
| Images par seconde, PC d'essai | 101 à 141 |

`essais.py station PORT` : la Station seule, sur un univers qui tourne. Le vrai jeu : `outils/banc-pc/essai-station.py`.

## Ajouter un lieu

1. Poser ses `.b4` et `.s4` dans le dossier `--donnees`.
2. Écrire sa fonction dans `lieux.rs`, sur le modèle de `lausanne` : où est la porte, quelles dates, quelles marques, quels noms de portes.
3. `nexus-espace-temps --donnees DOSSIER --sonde` : faces, poids, murs. Puis `DONNEES=DOSSIER cargo test` : des promeneurs au hasard à toutes les dates, jamais dans un mur ni tombés.

`essais.py PROGRAMME DONNEES` : trois visiteurs par le vrai protocole. `outils/banc-pc/essai-espace-temps.py` : le vrai jeu, mesuré et filmé.

## Ce qui manque

- **Deux joueurs ensemble dans le vrai jeu** : essayé avec des visiteurs du protocole seulement. Le PC d'essai n'a pas la mémoire pour deux Minecraft.
- **Bedrock, Satisfactory, Godot, un logiciel** : leur code commun entre, reçoit la ville et marche (visiteur sans écran). L'image et le changement de date par la borne n'ont pas été vus dans ces jeux. Pas de ruban ni de molette chez eux.
- **Le téléphone** : pas de client pour les scènes, donc pas de geste au doigt.
- **Le grain** : des blocs d'un mètre au plus fin près de la porte, plus gros au loin. C'est celui des données.
- **Le sol sous l'eau** n'est pas connu : on ne nage pas.

## Les données

Paris : © les contributeurs d'OpenStreetMap (ODbL) ; IGN, LiDAR HD et photos aériennes (Licence Ouverte 2.0). Les dates viennent de photos publiques situées, listées dans le ploxion.
Mars : film, relief et trajectoire de la NASA/JPL-Caltech/ASU, relief HiRISE. Lausanne : © les contributeurs d'OpenStreetMap (ODbL) ; swisstopo ; Sentinel-2 (Copernicus) ; photos Panoramax.
La Station : NASA (modèles 3D, GIBS/EOSDIS, Blue Marble, Black Marble), NASA/JPL Horizons, CelesTrak, et les contributeurs de Wikipédia (CC BY-SA 4.0). La NASA ne soutient ni n'approuve ce projet.
