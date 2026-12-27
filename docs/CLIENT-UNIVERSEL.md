# Client universel : jusqu'où ça va

Question (26/12/2026) : des mods Java posés **seulement sur le serveur**, et un seul mod côté joueur qui sait tout montrer, sans jamais recevoir de code.
Réponse mesurée sur 14 mods, avec un vrai jeu qui n'a aucun de ces mods. Code : `proto/universel/` (essai, pas dans le mod publié).

**Décision : oui.** Le niveau A tient et **remplace le stock de blocs génériques** prévu. Le niveau B marche aussi, pour un joueur par jumeau. Le niveau C reste impossible par principe.

## Les trois niveaux
- **A, le contenu.** Le serveur (NeoForge 21.1.268, les vrais mods) décrit ses registres : blocs et états, objets, composants, fluides, sons, menus, créatures.
  Le jeu crée des **pions** du même nom, du même numéro, avec les mêmes formes, dureté et lumière, puis reçoit modèles, images, sons et textes dans un paquet gardé par empreinte.
- **B, ce que le mod dessine en Java.** Un **jumeau** (un vrai jeu sans écran, chez l'hôte, qui a les mods) ouvre les mêmes écrans que le joueur, **note les dessins au lieu de les peindre**
  (rectangles, images, textes, objets, maillages de créatures et de machines) et les envoie. Clics et touches repartent au jumeau. Les cases restent de vraies cases du jeu du joueur.
- **C, ce qui change le jeu du joueur lui-même.** Moteurs de rendu, shaders, mini-cartes, mixins côté client.

## Ce qui a été essayé
Même essai pour chacun : entrer ; poser, ouvrir, casser et ramasser un bloc avec de vrais clics ; puis, avec un jumeau, voir le vrai écran, les blocs et 12 créatures au plus.
« 1 bloc essayé » veut dire cela : le reste du mod n'a **pas** été joué (réseaux AE2, machines Mekanism alimentées, contraptions Create, sorts, dimensions, boss…).

| Mod | Genre | Entre | Blocs vus (A) | Se joue (1 bloc) | Écran avec jumeau (B) | Créatures et blocs animés (B) |
| --- | --- | --- | --- | --- | --- | --- |
| Another Furniture | décor | oui | 174 | oui | coffre du jeu | pas essayé |
| Farmer's Delight | cuisine | oui | 132 | oui | **oui**, la marmite | **oui** |
| Iron Chests | coffres | oui | seulement avec le jumeau | oui | **oui** | **oui**, les 14 coffres |
| Iron Furnaces | fours | oui | 14 | oui | **oui**, onglets compris | aucun |
| Mekanism | technique | oui | 200, sauf les tuyaux et câbles (damier violet) | oui | **oui** | en partie |
| AE2 | réseau de stockage | oui | 102 | oui | **oui** | coffres oui |
| Create | mécanique | oui | 643 | oui | **oui**, table à schéma avec son aperçu 3D | **oui**, 21 machines à la fois |
| Occultism | magie | oui | 165 | oui | **oui** | **oui** (GeckoLib), animés |
| Ars Nouveau | magie | oui | 157 | oui | **oui**, le grimoire entier | **oui** |
| Silent Gear | outils | oui | 64 | oui | **oui** | aucun |
| Powah | énergie | oui | 106 | oui | **oui** | réacteurs : non regardés |
| Aether | dimension | oui | 131 | oui | **oui**, l'autel | **oui**, animés |
| Mutant Monsters | monstres | oui | 2 | le monde oui, le combat non essayé | aucun écran | **oui**, animés |
| Naturalist | animaux | oui | 35 | le monde oui | aucun écran | **oui**, animés |

**14 sur 14 entrent**, les 12 mods qui ont des blocs à jouer laissent poser, casser et ramasser leur bloc d'essai, et les 11 mods qui ont un écran à eux le montrent avec le jumeau.

![Un jeu sans aucun de ces mods : Mekanism, Ars Nouveau, Occultism, Iron Chests, Mutant Monsters, Naturalist](client-universel.webp)

Sans jumeau, les créatures sont des boîtes et les écrans sont des cases nues : jouable, pas beau.

## Ce que ça coûte
Sur un VPS 4 cœurs chargé, sans carte graphique, tout en local (**pas de vrai réseau** : ajouter le ping du joueur).
| Mesure | Valeur |
| --- | --- |
| Fiche des registres | 1 à 60 Ko |
| Paquet d'images et de sons | 0,1 à 33 Mo (Aether), une seule fois, puis en cache |
| Contrôle + pions à l'entrée | 0,3 à 3,3 s |
| Rechargement des images du jeu | 3 à 9 s |
| Un écran, pendant qu'on clique | 0,4 à 1,5 Ko/s (Ars Nouveau : 7 Ko/s) |
| Clic → nouvelle image | 60 à 145 ms de médiane, 370 ms pour le grimoire d'Ars |
| Un clic sur une vraie case | immédiat, comme dans le jeu |
| Créatures animées à côté du joueur | 2 à 60 Ko/s pour 8 à 49 corps |
| Hôte (serveur + jumeau), Mekanism | 1,3 à 1,4 Go ; le même serveur seul : 0,8 Go et 0,2 cœur |
| Processeur de l'hôte | 0,2 cœur sans rien autour, 0,4 devant des machines et créatures, 0,5 écran ouvert (0,7, 0,7 et 3,1 avant) |

Donc **environ 0,5 Go de mémoire et un quart de cœur par jumeau**. Il ne sert qu'un vrai écran à la fois : pendant ce temps, l'autre joueur a une version simple avec les mêmes cases. Bon entre amis, pas pour 50 joueurs.
Les animations sont calculées une fois et envoyées à tous les joueurs proches. Détail des mesures : [PC-MODESTE.md](PC-MODESTE.md).

## Ce qui manque, et pourquoi
- **Tuyaux de Mekanism, quelques blocs** : leur modèle est fabriqué par du code Java du mod. Le jumeau peut le fabriquer et envoyer le résultat (étape 4).
- **Certains objets en main ou en case** (7 à 42 par mod chez Iron Chests, Mekanism, Ars, Powah, Silent Gear) sont dessinés par du code : même remède.
- **Animations de Create** : un tour d'aube arrive par images successives, 5 à 10 par seconde lissées. Beau de près, cher pour une usine entière (non mesuré).
- **Un clic qui se fie au jeu du joueur** (touches spéciales, molette, objets qui visent) n'est pas relié : seulement clic, touche et molette **dans un écran**.
- **Particules** des mods : une simple par défaut. **Dimensions** des mods : pas essayées. **Deux joueurs à la fois** : essayé avec Mekanism, voir [PC-MODESTE.md](PC-MODESTE.md).

## Niveau C : ce qui reste impossible
Raisonné, pas mesuré.
- Un mod qui n'agit que chez le joueur (Sodium, Iris, mini-carte, JEI, Jade) n'a rien à faire sur le serveur : s'il le veut, le joueur l'installe lui-même. Le client universel n'a pas à le remplacer.
- Les mixins client d'un mod de contenu (caméra, bras, animations du joueur, particules écrites à la main, shaders, affichages par-dessus le jeu) ne partent pas : c'est du code.
  Le jumeau peut un jour noter ces dessins, mais tout ce qui doit réagir **à l'image près** (viser, bouger la caméra, prédire un déplacement) aura toujours l'aller-retour en retard.
- Un écran qui dessine avec son propre shader, ou qui lit la carte graphique, n'arrive pas : seuls des dessins connus sont acceptés.

## Sécurité
Aucune classe n'est chargée : le paquet n'accepte que `.png`, `.json`, `.mcmeta`, `.ogg` sous des dossiers connus. Il reste en mémoire ; sur le disque, le nom du fichier est l'empreinte calculée **par le joueur**,
et le cache ne dépasse pas 1 Go. 20 envois malveillants donnés aux vrais lecteurs du jeu :
| Envoi | Réponse |
| --- | --- |
| Chemin qui remonte, absolu, à la Windows ; classe Java ; shader | refusé |
| Image de 60 000 px, fausse image, texte imbriqué 100 000 fois | jetée, le reste passe |
| 80 images de 4096 px ; 100 000 fichiers ; 1 Go de zéros compressés ; 512 Mo dans la fiche | refusé en 4 s au plus, hors du fil du jeu |
| Fiche : 2 milliards de noms, nombre négatif, coupée, nom pris au jeu | refusé, et les registres reviennent comme avant |
| Dessin d'un milliard de points, image inconnue, 1000 dessins de 4 Mo d'affilée | refusé (budget par seconde et en tout) |
| Fichiers écrits chez le joueur par ces essais | aucun |

- Échap ferme toujours l'écran, et un écran sans cases ne peut pas se rouvrir avant 3 s : on peut toujours atteindre « Déconnexion ».
- Un refus rend la main au joueur avec la raison. Un défaut trouvé par ces essais (deux univers avec un même mod bloquaient l'entrée) est corrigé.
- **À durcir** : un serveur peut encore remplacer une image *du jeu* (`minecraft:`), comme un pack de ressources ordinaire, le temps de la session. À refuser hors atlas. Le lecteur d'images du jeu et le pilote graphique
  restent des programmes ordinaires : une faille chez eux n'est pas couverte. Ces 20 essais ne sont pas un audit.

**Côté hôte, rien n'est protégé** : un mod posé sur le serveur (et dans le jumeau) est du vrai code Java, avec tous les droits du compte qui le lance. L'hôte n'y met que des mods en qui il a confiance,
sous un compte à part, sans rien d'autre sur la machine. Le client universel protège **le joueur**, pas l'hôte.

**Licences des images.** Envoyer le paquet, c'est redistribuer les images du mod. Le prototype relève la licence déclarée par chaque mod et l'écrit au journal, mais cette déclaration ne suffit pas :
| Mod | Déclaré dans le jar | En vrai pour les images |
| --- | --- | --- |
| Create | « voir LICENSE.md » | **tous droits réservés** : accord demandé, sinon sans images |
| Aether | réservées (code LGPL) | **tous droits réservés** : pareil |
| AE2 | « voir GitHub » | CC BY-NC-SA 3.0 : permis avec le nom des auteurs, **jamais** sur un serveur payant |
| Naturalist | MIT | « personnalisée » sur Modrinth : à lire avant |
| Iron Chests, Ars Nouveau (GPL), Mutant Monsters (AGPL), Powah (LGPL) | pareil | permis en gardant la licence et l'adresse des sources |
| Another Furniture, Farmer's Delight, Mekanism, Occultism, Silent Gear (MIT), Iron Furnaces (Apache) | pareil | permis en gardant la mention |

À construire : l'hôte accepte chaque licence une fois (`licences.json` : mod, version, licence, accepté), et sans accord le mod part **sans ses images** (pions gris avec leur nom). Pour un mod réservé, le joueur
peut avoir le jar chez lui : le jeu n'y lit que les images, sans charger le mod.

## Deux univers en même temps
Deux serveurs donnent des numéros différents au même bloc. Le jeu garde donc **une table de numéros par connexion** au lieu d'une seule.
Essai avec les vrais octets de **quatre** serveurs (Aether, Mekanism, Occultism, Create), lus en alternance :
- table par connexion : 131 072 blocs justes, 0 faux ; 2 057 objets relus et rendus **à l'octet près**, 0 faux ;
- une seule table (aujourd'hui) : 329 blocs faux et **1 597 objets faux sur 2 057**.
- Une donnée d'objet que le jeu ne connaît pas est gardée scellée et rendue telle quelle.

Pas prouvé : passer une vraie porte d'Immersive Portals avec deux connexions ouvertes en jeu. Et si deux univers ont le même mod dans **deux versions différentes**, le premier arrivé donne la forme des blocs : il faudra
des pions par connexion, ou refuser la porte en le disant.

## L'existant
- **Polymer** (LGPL-3.0, Fabric, vivant) : le mod est écrit pour lui, et montre du contenu à un jeu *normal* en le déguisant en blocs du jeu. Les vieux mods doivent être adaptés.
- **PolyMc** (LGPL-3.0, Fabric, dernier dépôt en janvier 2025) : même idée, appliquée d'office aux paquets de n'importe quel mod. Les blocs du jeu utilisables comme déguisement sont en nombre limité, et les écrans faits en Java ne passent pas.
- Nous avons un mod chez le joueur : pas besoin de déguiser, d'où des pions exacts. **Aucun code repris** de l'un ni de l'autre.
- Chez nous : `Donnees` (écran dessiné à partir de données du serveur), `Glsl` (shader relu mot par mot) et `Fenetre` (portails) restent. `NumerosMixin` est remplacé par les numéros par connexion.

## Ce que #2043 construit
1. **Pas de stock de blocs génériques.** Reprendre `Pions`, `Fiche`, `Paquet`, `Entree`, `Client`, `Envois`, `Negociation` du prototype : le contenu d'un univers (le sien ou celui d'un mod) devient des pions.
   Une créature animée = un corps de mailles (`Maille`, `Rendu`), que l'univers la décrive ou que le jumeau l'envoie. **Gain : le mod du joueur ne change plus quand un univers ajoute un bloc.**
2. **Numéros par connexion** (`Numeros`) à la place de `NumerosMixin`, puis l'essai d'une vraie porte entre deux serveurs aux mods différents.
3. **Licences** : le fichier d'accord de l'hôte, sans lequel les images ne partent pas. **Avant toute publication.**
4. **Jumeau pour un joueur** (hôte entre amis) : écrans et animations, option éteinte d'office. Y ajouter les modèles et objets fabriqués par du code.
5. **Jumeau partagé** : un seul par hôte pour les maillages de tous ; les écrans restent un par joueur. À ne faire que si l'étape 4 sert vraiment.
6. Niveau C : rien. Dire à l'hôte, à la pose d'un mod, « ce mod ne touche que le jeu du joueur : inutile ici ».

Ordre de grandeur du code : prototype complet 1700 lignes de Java (niveaux A et B, banc compris). Les étapes 1 à 3 sont le vrai produit ; 4 est un plus.

## Refaire l'essai
`proto/universel/` : `./construire.sh`, puis `./tour.sh MOD ESPACE BLOC` (niveau A), `./jouer.sh MOD BLOC` (clics), `./ecran.sh MOD BLOC` (niveau B). Les mods ne sont pas dans le dépôt : `~/.cache/universel/mods/<nom>/`.
