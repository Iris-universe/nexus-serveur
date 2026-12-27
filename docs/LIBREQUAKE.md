# Un vrai jeu en vraie 3D derrière une porte

`jeux/librequake` : trente niveaux de LibreQuake, joués par le moteur d'origine, vus et joués par le moteur de scène du nexus ([SCENE.md](SCENE.md)). On vise en haut et en bas, il y a des étages, de l'eau, des ascenseurs, des monstres en volume.
Nom affiché : « Rouille et Runes ». Ce n'est pas un produit officiel de QUAKE (marque d'id Software) et on ne le présente jamais comme tel. LibreQuake demande aussi que son nom ne serve pas de publicité.

| Morceau | Ce qu'il fait | Licence |
| --- | --- | --- |
| `pont` (`jeux/librequake/moteur/`) | le moteur (QuakeSpasm, version fixée dans `preparer.sh`) sans écran ni son, avancé pas à pas | **GPL-2.0-ou-plus**, un programme à part ; ses sources sont rangées à côté (`pont-sources.tar.gz`) |
| règles du jeu (`progs.dat`, dans les données) | monstres, armes, portes | **GPL-2.0**, sources à côté (`regles-sources.tar.gz`) |
| niveaux, modèles, images, sons | LibreQuake v0.09-beta | BSD à trois clauses, textes dans `licences/` |
| `nexus-librequake` (`jeux/librequake/src/`) | lit les niveaux, en fait des scènes, lance un `pont` par partie, traduit | MIT, rien du moteur dedans : ils se parlent par un tuyau |
| le mod | ne connaît ni le jeu ni son moteur : seulement le format de scène | MIT |

Jamais les fichiers du jeu du commerce. LibreQuake est une bêta : l'épisode 0 (huit niveaux) est complet ; dix niveaux vides des autres épisodes sont sautés (table `VIDES`), on passe au suivant.

## Essayer

```
bash jeux/librequake/moteur/preparer.sh          # le pont et les niveaux, dans ~/.cache/nexus-librequake/pret
cd jeux/librequake && cargo run --release -- --ecoute 127.0.0.1:26610     # --help : toutes les options
```
Trois portes : `scene:seul` (chacun sa partie, retrouvée à chaque visite), `scene:ensemble` (quatre contre les monstres), `scene:duel` (les uns contre les autres).
Commandes : clic gauche tirer, espace ou clic droit sauter et nager vers le haut, Maj ou course marcher moins vite, chiffres ou molette changer d'arme, Échap revenir. Les portes s'ouvrent en s'approchant.

## Qui décide de quoi

- **Le moteur** décide de tout : blessures, objets, portes, monstres, fin de niveau. 60 pas par seconde.
- **La marche** est devinée par le client et refaite à l'identique par le serveur (`arbre.rs` = `Arbre.java`), puis donnée au moteur, qui fait jouer objets et déclencheurs à cette place. Chaque paquet de pas dit l'heure de son dernier pas : un ascenseur est donc au même endroit des deux côtés.
- **Le tir** se juge sur ce que le joueur voyait : pendant son tour, les créatures reprennent la place qu'elles avaient alors (une demi-seconde au plus).
- **La partie** seul est gardée toutes les 20 s, à la sortie et à chaque niveau. Mort, puis reparti : la dernière sauvegarde l'attend. À plusieurs, elle vit tant que le programme tourne.

## Ce que cela a appris au kit

Rien de propre à ce jeu n'est entré dans le mod. Il manquait au format de scène, et c'est maintenant à tout le monde :

| Manque | Ajout |
| --- | --- |
| un monde de pentes, d'étages et d'eau où marcher | collisions `arbre` : des plans rangés en arbre |
| viser en hauteur | `vise`, et le tangage dans les pas |
| la lumière calculée d'avance des vieux niveaux | formes à lumière peinte (`_ECART`, `_LAMPES`) |
| des créatures en volume, animées par le serveur | `corps` à poses, message binaire `3` |
| ce qu'on tient dans la main | message `tenu` |
| étincelles, éclairs, foudre | événements `g`, `l`, `b` |
| l'eau qui ondule, le ciel à nuages, la brume | `onde`, `nuages`, `voilage` |
| des sols qui bougent sans à-coups | l'heure des pas voyage avec eux |
| la mémoire du serveur | formes et images libérées dès qu'elles sont rangées |

Le reste (accueil, porte, parties, réseau, prédiction, sons, installation) vient du kit tel quel.

## Les vraies images du jeu, si le visiteur le possède ?

Étudié, pas fait : le mécanisme commun (une scène nomme une ressource, le mod la lit dans l'installation du visiteur, rien ne passe par le réseau) se construit avec Satisfactory. Ce qu'il en est pour ce moteur-ci :

- **Le format s'y prête.** Un `.pak` d'époque est une simple liste (nom, début, taille), sans compression ni chiffrement ni protection à contourner. Une image y est une plage d'octets, une par point, avec une palette de 768 octets ; un bruit y est un WAV entier. Le mod n'aurait donc rien à savoir du jeu : « tant d'octets à partir de tant, dans tel fichier, dont voici l'empreinte ».
- **Les bruits et la barre d'état se remplaceraient un pour un** : LibreQuake garde les mêmes noms de fichiers, exprès.
- **Pas les murs ni les peaux seuls** : les niveaux et les modèles de LibreQuake sont d'autres dessins, avec d'autres découpes. Il faudrait prendre aussi les modèles et les niveaux d'origine, donc que le serveur du visiteur les ait : une partie hébergée par quelqu'un qui possède le jeu, chez lui.
- **Conditions d'usage** : lire chez soi un jeu qu'on possède, sans le copier ailleurs, est ce que font tous les moteurs libres depuis 1999. Distribuer ses fichiers, même un seul bruit, est interdit.

## Mesures (27/12/2026)

Tir et marche, retard ajouté, un joueur qui court et tire au fusil (`banc.sh tir`) :

| Aller-retour | Gâchette → balle partie, vue chez le joueur | Corrections en 15 s |
| --- | --- | --- |
| 7 ms | 33 ms | 0 |
| 46 ms | 83 ms | 0 |
| 86 ms | 130 ms | 0 |
| 157 ms | 199 ms | 0 |

Au milieu des monstres, on est poussé : 5 à 10 petites corrections en 15 s, 18 cm au pire sans délai, 1,65 m à 155 ms. Le souffle de ses propres roquettes n'est pas deviné : jusqu'à 9 m d'écart d'un coup à 155 ms.
Ascenseur : 3 corrections (au départ et à l'arrêt), contre 27 avant que les pas portent leur heure.
Réseau : 5 à 9 Ko/s reçus, 1,9 Ko/s envoyés. Premier chargement : 7 Mo, gardés ensuite. Carte graphique : 25 à 29 Mo.
Lecture des trente niveaux au démarrage : 17 s (0,6 s pour un seul).

## Le dialogue avec `pont`

Entrée : un octet d'ordre, puis ses valeurs (petit-boutiste ; places et angles en f32). Après chaque ordre, une réponse : longueur (u32), puis l'état entier.

| Ordre | Valeurs |
| --- | --- |
| 1 avancer | durée, puis pour chacun des 4 joueurs : là, boutons (1 tirer, 2 sauter), arme, recul (en pas), au sol (u8) ; où il vise (2), sa place, son élan, ce qu'il a heurté (3 chacun) |
| 2 commencer | difficulté, mode (0 seul, 1 ensemble, 2 duel), niveau |
| 3 garder · 4 reprendre | |
| 5 joindre · 6 quitter | joueur |
| 7 niveau suivant | son nom |
| 8 poser | joueur, place, regard |
| 9 tricher (essais) | joueur, 1 tout avoir + 2 ne rien craindre |

L'ordre exact des champs de la réponse est dans `repondre()` de `pont.c` et dans `moteur.rs`.

## Mise en ligne

`jeux/librequake/poser.sh` installe le service `nexus-librequake` (127.0.0.1:26798), avec les sources du moteur et des règles, et les licences, à côté. Dans `voisins.json` du serveur Minecraft : un voisin `librequake`, avec le secret de `/etc/nexus-librequake.env`. Puis `nexus porte simple librequake scene:seul 0 0 0`.
**Tic** y vient aussi, avec le corps par défaut du kit ; le moteur ne le connaît pas.
**Posé le 27/12** sur le serveur Minecraft, avec son accord : deux portes au départ, dans la clairière à l'ouest, à côté de celles de Freedoom, (-10.5, 67, -27.25) seul et (-10.5, 67, -25) ensemble. Le duel est déclaré mais n'a pas de porte à lui : `nexus porte simple librequake scene:duel 0 0 0`. Le service sert les 30 niveaux (`--cartes toutes`) : prêt en 7 s, 1,1 Go de mémoire.
Piège : une position entière dans une commande (`-25`) est recentrée par Minecraft sur le bloc (-24,5) ; écrire `-25.0`.
Retirer : ôter le voisin, relancer le serveur, `systemctl disable --now nexus-librequake`, et enlever les deux portes.

## Limites

- Pas de musique (LibreQuake n'en livre pas dans ses paquets).
- Le bruit et la flamme du tir attendent la réponse du serveur ; la marche, elle, est devinée.
- Certains niveaux sont très sombres, comme sur un écran d'époque sans réglage de luminosité.
- En filmant, le jeu a gelé une fois trois secondes ; pas revu dans les quatre passages suivants.
- Pas de menu : la difficulté se choisit au lancement (`--difficulte`).
