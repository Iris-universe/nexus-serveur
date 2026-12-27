# Un vrai jeu derrière une porte

`jeux/freedoom` : les neuf niveaux du premier épisode de Freedoom, joués par le moteur de Doom d'origine, vus et joués par le moteur de scène ([SCENE.md](SCENE.md)).
Nom affiché : « Outpost Freedoom ». Ce n'est pas un produit officiel de DOOM, et on ne le présente jamais comme tel.

## Trois programmes, deux licences

| | Quoi | Licence |
| --- | --- | --- |
| `pont` (`jeux/freedoom/moteur/`) | le moteur (doomgeneric, version fixée dans `preparer.sh`) sans écran ni son, avancé pas à pas | **GPL-2.0** ; ses sources complètes sont rangées à côté du programme : `pont-sources.tar.gz` |
| `nexus-freedoom` (`jeux/freedoom/src/`) | lit les niveaux, en fait des scènes, lance un `pont` par partie, traduit | MIT, rien du moteur dedans : il lui parle par son entrée et sa sortie |
| le mod | ne connaît ni Doom ni Freedoom : seulement le format de scène | MIT |

Niveaux, images et sons : **Freedoom 0.13.0** (licence BSD à trois clauses, texte et crédits copiés par `preparer.sh`). Jamais les fichiers du jeu du commerce.
Pourquoi le vrai moteur plutôt qu'un Doom réécrit : c'est le vrai comportement (monstres, armes, secrets, dégâts), pour 170 lignes à nous. rust-doom ne fait que l'affichage ; le cœur natif de Doomion est ce même genre de moteur, fait pour un écran.

## Essayer

```
bash jeux/freedoom/moteur/preparer.sh            # le pont et Freedoom, dans ~/.cache/nexus-jeu/pret
cd jeux/freedoom && cargo run --release -- --ecoute 127.0.0.1:26610     # --help : toutes les options
```
Deux portes : `scene:seul` (chacun sa partie, retrouvée à chaque visite) et `scene:ensemble` (jusqu'à quatre dans la même).
Commandes : avancer et côtés comme d'habitude, clic gauche tirer, clic droit ou E ouvrir, chiffres ou molette changer d'arme, Maj marcher lentement, Échap revenir.

## Qui décide de quoi

- **Le moteur** décide de tout : blessures, objets, portes, monstres, fin de niveau. 35 pas par seconde, 0,2 ms chacun.
- **La marche** est devinée par le client, refaite à l'identique par le serveur (`pas_plan` = `Plan.java`, au bit près), puis donnée au moteur comme un élan : ses propres règles (glisse, objets, déclencheurs, monstres qui bloquent) s'appliquent. S'il n'est pas d'accord, sa place fait foi.
- **Le tir** se juge sur ce que le joueur voyait. Le client dit l'heure de l'image regardée ; pendant le tour du joueur, les monstres reprennent la place qu'ils avaient alors (400 ms au plus).
- **La partie** d'un visiteur est gardée toutes les 20 s, à la sortie et à chaque niveau, par la sauvegarde du moteur. Il est reconnu par un nom tiré d'un secret gardé chez lui, différent pour chaque univers : personne ne peut le suivre d'un univers à l'autre.
- Porte « ensemble » : la partie vit tant que le programme tourne, elle n'est pas gardée sur le disque.

## Mesures (27/12/2026)

Tir, retard ajouté (`banc.sh tir`, joueur qui court et tire) :

| Aller-retour | Gâchette → balle partie, vue chez le joueur | Corrections en 15 s |
| --- | --- | --- |
| 0 ms | 164 ms | 0 |
| 40 ms | 198 ms | 0 |
| 80 ms | 246 ms | 0 |
| 150 ms | 300 ms | 0 |

Les 164 ms sans retard sont ceux du jeu : le pistolet part quatre pas après la gâchette. Le bruit et la flamme attendent la réponse du serveur : à 150 ms, cela se sent.
En errant au hasard dans les neuf niveaux (monstres, portes, ascenseurs), 0 à 6 petites corrections par seconde, lissées, la pire de 0,8 m.

Justesse (`essais/tir.py` : coups isolés sur des bêtes qui courent, 450 à 470 coups par case) :

| Aller-retour | En revenant en arrière | Sans |
| --- | --- | --- |
| 0 ms | 75 % | 77 % |
| 40 ms | 76 % | 75 % |
| 80 ms | 73 % | 74 % |
| 150 ms | 65 % | 60 % |

Jusqu'à 80 ms, rien ne change, avec ou sans : ces monstres viennent droit sur le joueur, et l'écart est dans le hasard de la mesure (± 2 %). À 150 ms on perd dix points, et le retour en arrière n'en rend qu'une partie.

Images par seconde, moteur de scène seul, 1920 × 1080, puce intégrée de Hibou (Ryzen 5 5500U) : 415 à 562, le 1 % le plus lent au-dessus de 240.
Dans le vrai client Minecraft (même machine, même définition, en filmant) : 250 en moyenne sur l'aller-retour complet, le 1 % le plus lent 105, la pire image 18 ms. Le film se refait avec `outils/banc-pc/essai-jeu.py` (`lancer JAR`, `route passage`, `arreter`).
Réseau : 17 Ko/s reçus en plein combat, 1,2 Ko/s envoyés. Premier chargement : 3,3 Mo, gardés ensuite.

## Mise en ligne

`jeux/freedoom/poser.sh` installe le service `nexus-freedoom` (127.0.0.1:26797, bridé en mémoire et en calcul), avec les sources du moteur et la licence des niveaux à côté. Dans `voisins.json` du serveur Minecraft : un voisin `freedoom`, à cette adresse, avec le même secret que `/etc/nexus-freedoom.env`. Puis `nexus porte simple freedoom scene:seul 0 0 0` là où on veut la porte.
Retirer : ôter le voisin, relancer le serveur, `systemctl disable --now nexus-freedoom`.
**Tic** y vient par la même porte, dessiné comme les bêtes du jeu (`bete.rs`). Le moteur ne le connaît pas : rien ne le vise ni ne le blesse. `--joindre atelier=http://127.0.0.1:26796` (le courrier du serveur Minecraft) lui permet d'en repartir.

## Limites

- Pas de musique (les morceaux de Freedoom sont en MIDI ; il faudrait un synthétiseur ou des fichiers rendus d'avance).
- On peut lever les yeux, mais le tir vise à l'horizontale et trouve seul la hauteur, comme le jeu d'origine.
- Épisode 1 seulement (neuf niveaux) ; les autres se liraient pareil.
- Quand personne n'est dedans, la partie attend : par la porte, on la voit arrêtée.
- La flamme et le bruit du tir attendent la réponse du serveur (voir la mesure plus haut) ; la marche, elle, est devinée.
- La partie à plusieurs n'est pas gardée sur disque ; la partie seul l'est.
- Pas de menu : la difficulté se choisit au lancement (`--difficulte`).

## Le dialogue avec `pont`

Entrée : un octet d'ordre, puis ses valeurs (petit-boutiste). Après chaque ordre, une réponse : longueur (u32), puis l'état entier. Places en 1/65536 d'unité (i32), angles sur 32 bits.

| Ordre | Valeurs |
| --- | --- |
| 1 avancer d'un pas | pour chacun des 4 joueurs : là u8, boutons u8 (1 tirer, 2 ouvrir), arme u8, avance i8, côté i8, recul u8 (en pas), angle u32, x y z i32 |
| 2 commencer | difficulté, épisode, carte, ensemble (u8) |
| 3 garder · 4 reprendre | |
| 5 joindre · 6 quitter | joueur u8 |
| 7 niveau suivant | |
| 8 poser | joueur u8, x y i32, angle u32, puis x y i32 d'une place sûre d'où l'on vient |
| 9 tricher (essais) | joueur u8, 1 tout avoir + 2 ne rien craindre + 4 finir le niveau |

État : réussite, puis partie (mode, épisode, carte, difficulté, compteur de niveaux, temps, totaux), joueurs, secteurs (sol, plafond, lumière, image), murs dont l'image a changé, choses (numéro, image, vue, drapeaux, place, angle, secteur, taille), bruits. L'ordre exact des champs est dans `etat()` de `pont.c` et `moteur.rs`.
La toute première réponse, avant tout ordre : les noms des images, des sons et des sols.
