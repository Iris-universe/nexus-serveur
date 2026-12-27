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

