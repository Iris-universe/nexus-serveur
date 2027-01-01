# Un univers qui n'est pas un Minecraft

Pour ouvrir le sien : [KIT.md](KIT.md). Pour écrire le sien dans un autre langage : [PROTOCOLE.md](PROTOCOLE.md).
Un lieu qui a plusieurs dates : [TEMPS.md](TEMPS.md). Un univers entier fait ainsi : [ESPACE-TEMPS.md](ESPACE-TEMPS.md).

Le serveur de l'univers fait la logique. Le client reçoit une **scène** (des données) et la dessine à la qualité que son PC permet.
Aujourd'hui le client est le mod nexus : on voit l'autre univers dans le cadre de la porte, on passe, et plus rien de Minecraft ne reste.

| Où | Quoi |
| --- | --- |
| `scene/` (Rust) | le côté serveur, sans Minecraft : `forme.rs` (fabrique des glTF), `serveur.rs` (réseau, visiteurs), `pas.rs` (déplacement), `bin/usine.rs` (un univers complet en 170 lignes) |
| `mod/…/nexus/scene/` (Java) | la visite et le dessin, sans une ligne de Minecraft : OpenGL 3.3, OpenAL, Gson |
| `mod/…/nexus/client/Ailleurs.java` | le raccord avec Minecraft : la porte, le passage, ce qui se cache, le retour |
| `mod/…/nexus/Scenes.java`, `Preparation.java` | le côté serveur Minecraft : le corps qui attend à la porte ; « prépare cette destination » / « prêt » |
| `jeux/freedoom/` | un vrai jeu par ce format : [JEU.md](JEU.md) |
| `jeux/librequake/` | un jeu en vraie 3D : [LIBREQUAKE.md](LIBREQUAKE.md) |
| `outils/scene/banc.sh`, `outils/essai-scene.py` | essais sans Minecraft ; essai complet avec le vrai client |
| `outils/scene/banc.sh lieux\|cache`, `outils/banc-pc/essai-deux-faces.py` | une image animée gardée d’un niveau à l’autre, six portes sur le même cache ; en vrai jeu, regarder et passer la porte par ses deux faces et revoir Minecraft de l’autre côté |

## Qui fait quoi

| | Serveur de l'univers | Client |
| --- | --- | --- |
| Règles, machines, créatures, sac | tout | rien |
| Déplacement du voyageur | refait chaque pas, a toujours raison | avance tout de suite, se corrige sans saut |
| Ce qui tourne, roule, fume, sonne | dit seulement quand l'allure change | calcule la place à chaque image d'après l'heure |
| Image, son, qualité | rien | tout |

Aucun sac n'est partagé : chaque univers garde le sien, aucun objet ne passe la porte.

## La liaison

`POST /etat` : le courrier signé du multivers (capacité `scene@1`, `entree` = `scene:HÔTE:PORT`, ou `scene:lien:CLÉ` par nexus-lien).
`GET /f/SHA256` : une forme, une image, un son, le décor ou les collisions ; gardé d'une visite à l'autre. `/scene` : un WebSocket.

| Du client | |
| --- | --- |
| `bonjour` {scene, cap} | version du format et capacités : `trois_d`, `memoire_mo`, `triangles`, `debit_kbps` |
| `entre` {porte, p, v, lacet} · `sors` | il passe la porte, avec sa place et son élan · il repart |
| binaire `1` | les pas : numéro, avance, côté, boutons, lacet (11 octets chacun, 60 par seconde) |
| binaire `2` | pareil dans un jeu, avec l'heure de l'image que le joueur regardait : de quoi juger un tir |
| binaire `3` | si la scène dit `vise` : comme `2`, plus l'heure du dernier pas du paquet (ce qui bouge est alors au même endroit des deux côtés) et le tangage de chaque pas (15 octets) |
| `pret` {seq} | le nouveau lieu est chargé, il y est |
| `geste` {cible} ou {menu, bouton} | se servir de quelque chose |

| Du serveur | |
| --- | --- |
| `bienvenue` | nom, listes de fichiers (empreintes, poids), voyageur, portes, départ |
| `e` {h, n, x} | horloges changées ; objets posés ; objets arrivés |
| binaire `1` | 20 fois par seconde : heure, dernier pas compté, sa place exacte, celle des autres |
| binaire `2` | les créatures et objets dressés qui ont changé : numéro, figure, place, sens, lumière, drapeaux |
| binaire `3` | les corps en volume qui ont changé, 29 octets chacun : numéro, corps, pose, peau, drapeaux (1 barre la route, 8 vit, 16 file, 32 éclaire), place, angles, lumière, boîte |
| `tenu` {c} | le corps qu'on tient devant soi, sa pose |
| `e` {g, l, b} | gerbes d'étincelles, éclairs, traits de foudre |
| `calques` · `voile` · `corps` · `regard` | ce qu'on tient, la barre, un tableau · une couleur sur l'écran · immobile, hauteur de l'œil · où regarder |
| `bienvenue` une deuxième fois | un autre lieu du même univers (un niveau) : seules les images nouvelles se chargent |
| `voyageur` · `part` · `menu` · `non` | |

`bonjour` peut aussi porter `visiteur` (un nom propre à cet univers, pour y retrouver sa partie) et `porte`.

**Une horloge** est (position, vitesse, depuis quand). Un tapis de 200 objets coûte zéro octet tant qu'il roule.

## La scène

Bornes vérifiées à la lecture (`Scene.java`, `Forme.java`) : tout ce qui dépasse fait refuser l'univers, sans planter le jeu.

| Quoi | Format | Borne |
| --- | --- | --- |
| Formes | glTF 2.0 binaire, `MSFT_lod` (6 niveaux), `KHR_mesh_quantization`, `KHR_materials_emissive_strength`, un squelette, des animations | 512 formes, 24 Mo, 1,5 M sommets, 64 os |
| Images | PNG, partagées entre formes par `uri: "scene:NOM"` | 2048 × 2048, 256 |
| Sons | WAV 16 bits, une voix | 1 Mo, 64 |
| Instances | forme, place, teinte, mouvement (`tourne`, `va`, `anim`, `defile`) + horloge | 100 000 |
| Chemins et convois | des points, une horloge ; ce qui roule dessus | 4 096 chemins, 20 000 objets |
| Lumières, particules, sources, cibles, ciel, brume | des nombres | 512 / 1 024 / 512 / 4 096 |
| Collisions | des boîtes ; un tapis emporte | 50 000 |
| Salles (`plan`) | des lignes dans tous les sens entre des salles ; sols et plafonds de hauteurs différentes, qui suivent une horloge | 16 384 salles, 65 536 lignes |
| Arbre (`arbre`) | un monde de plans : pentes, étages, plafonds, eau ; des volumes suivent une horloge (portes, ascenseurs) | bornes dans `Arbre.java` |
| Lumière peinte (`TEXCOORD_1`, `_ECART`, `_LAMPES`) | jusqu'à quatre couches de lumière par mur, chacune à l'allure d'une horloge ; `onde`, `ciel`, `eclats` sur la matière | pages de 1024 |
| Corps à poses (`mesh.extras.poses`) | un modèle et ses poses, mélangées deux à deux sur la carte graphique | |
| `motifs`, `voilage`, `ciel.nuages` | des lampes qui clignotent, une brume, un ciel à deux couches | |
| Cases (`_CASES`, u16 × 4 par sommet) | l'horloge qui monte ce sommet, celle où s'accroche l'image, celle de sa lumière, celle qui le montre | |
| Figures | des images dressées face au joueur, une ou plusieurs vues tout autour, découpées dans des pages | 8 192 à la fois |
| Calques | des figures posées sur l'écran, sur une toile de 320 × 200 ou autre | 512 par calque, 4 calques |
| Images | `net` (points nets), `page`, `bord`, `suite` et `periode` (images qui s'enchaînent) | |
| Ciel et pénombre | une image tout autour ; la lumière d'une salle qui baisse avec la distance | |
| Planète (`ciel.planete`) | une vraie boule aplatie sous soi, à sa taille, avec air, nuit et étoiles ; neuf horloges de suite disent où l'on est au-dessus et d'où vient le Soleil ; `{"t":"planete","l":[[lon, lat, taille, empreinte]…]}` y pose des morceaux plus fins, demandés en route à `/f/` | 32 morceaux |
| Flotter (`voyageur.flotte`) | ni sol ni pesanteur : on avance où l'on regarde, l'élan reste ; les portes se passent par leur milieu | |
| Voyageur | taille, œil, marche, course, saut, pesanteur… | |
| Menus | lignes de texte et boutons ; le client les dessine avec sa police | |
| Portes | place, sens, nom | 64 |

En tout : 512 Mo compressés au plus, 768 Mo sur la carte graphique.
Prévu, pas fait : KTX2 (images compressées sur la carte) et meshopt (formes plus légères). Le client le dira dans `cap`, comme le reste.

## Sécurité : pas de shader venu d'un univers

**Décision : en version 1, un univers n'envoie aucun shader, aucun script, aucun code.** Seuls les nôtres tournent (`Nuances.java`).

- Un shader est un programme : une boucle trop longue gèle tout le PC, et chaque pilote de carte graphique le compile avec son propre code, plein de failles connues. Aucune borne sérieuse ne se vérifie avant de le lancer.
- Ce qu'on perd : un univers ne peut pas inventer un rendu (eau, dessin animé…). Il le demande, et on l'ajoute chez nous, pour tous.
- Plus tard, si besoin : un petit graphe de matière (additions, bruit, dégradés), que notre code traduit et dont il compte les opérations. Jamais de GLSL.

Aussi : PNG seul (un seul lecteur d'images exposé, taille lue avant d'ouvrir) ; empreinte vérifiée pour chaque fichier ; textes sans caractères cachés ; un serveur d'internet ne peut pas envoyer le client vers une adresse du réseau de la maison ; 3 300 fichiers abîmés ou piégés passent au banc (`banc.sh mechants`).
Ce qui reste : l'univers voit l'IP du visiteur en direct (pas par un relais), et une scène peut être laide, forte ou clignotante. Échap ramène toujours.

## S'adapter à l'appareil

Le serveur fabrique quatre versions de chaque forme et choisit d'après `cap` : fine, moyenne, légère, plate (une boîte et une couleur, pour ceux qui n'ont pas de 3D). La logique est la même : deux appareils très différents sont dans le même univers en même temps.
La preuve est `scene/web/index.html`, servie par l'univers lui-même à `/` : 3D légère sur un téléphone, plan vu de dessus sans 3D (`?plat`). Une seule page, sans bibliothèque ; elle refait les pas du voyageur au bit près (`outils/scene/web.mjs`).
Ensuite, chez lui, le client règle seul ombres, lampes, détails et distance d'après le temps que prend chaque image.

## Un décor qui est un site du web

Voir [PAGES.md](PAGES.md) : la scène garde les gens, les portes et les murs, la page fait l'image.

## Une nouvelle sorte d'univers (Bedrock…)

Les portes ne connaissent que : une capacité (`Voisins`), une entrée, et `Preparation` (« prépare », « où en es-tu », « prêt »). Les commandes du voyageur sont des intentions (avancer, côté, sauter, courir, se servir), pas des touches.
Un monde Bedrock entrerait par un programme qui parle Bedrock d'un côté et cette scène de l'autre ; il faudra ajouter au format des blocs par tronçons (envoyer un monde entier en glTF serait trop lourd) et des créatures.

## Mesures

Moteur de scène seul, 1920 × 1080, puce graphique **intégrée** d'un portable (Ryzen 5 5500U, 27/12/2026), images par seconde (`banc.sh charge`) :

| Machines posées (vues) | Légère | Moyenne | Haute | Ultra |
| --- | --- | --- | --- | --- |
| L'usine telle quelle | 315 | 242 | 195 | 144 |
| + 1 500 (1 400) | 227 | 159 | 127 | 87 |
| + 6 000 (5 000) | 167 | 120 | 98 | 69 |
| + 25 000 (11 000) | 140 | 81 | 71 | 54 |

Le fil du jeu n'y passe jamais plus de 2,1 ms : 4,3 millions de triangles tiennent en 157 dessins. Un bloc de Minecraft animé un par un coûte un dessin chacun ; ici, toutes les machines d'une même forme n'en font qu'un.

**Dans Minecraft**, avec tout le modpack (NeoForge, Sodium, Iris, Immersive Portals), même portable, 1920 × 1080, vue à 8 tronçons, pendant qu'un film s'enregistre, l'usine jointe par nexus-lien depuis une autre maison :

| | Images par seconde | 1 % les plus lentes |
| --- | --- | --- |
| Devant la porte, l'usine visible dedans | 137 | 64 |
| Dans l'usine, juste après le passage | 117 | 51 |
| Demi-tour : Minecraft visible dans la porte | 129 | 60 |
| Promenade dans l'usine | 137 | 56 |

L'image la plus lente du passage dure 40 ms : aucun chargement ne se voit. Pas encore essayé : un paquet de shaders Iris, une carte NVIDIA ou Intel, deux joueurs avec le vrai jeu.

Réseau (`banc.sh latence`, même portable, retard ajouté) : reçu 3,3 Ko/s, envoyé 0,8 Ko/s par joueur qui court. Premier chargement : 1,8 Mo (le mod), 115 Ko (page web en 3D), 22 Ko (sans 3D) ; ensuite tout est gardé.

| Aller-retour | Touche → mouvement, deviné | sans deviner | Corrections en 20 s |
| --- | --- | --- | --- |
| 0 ms | 17 ms | 30 ms | 0 |
| 40 ms | 21 ms | 77 ms | 0 |
| 80 ms | 17 ms | 119 ms | 0 |
| 150 ms | 21 ms | 200 ms | 0 |

Zéro correction parce que le client et le serveur font le même calcul au bit près (`banc.sh pas`, `web.mjs`). Le retard est simulé, sans perte de paquets.

## Quand faudra-t-il un moteur à part ?

Pas pour le nombre d'objets : 25 000 machines passent sur une puce intégrée. Minecraft reste la fenêtre, la souris, les réglages et le lanceur ; dedans, son rendu ne tourne pas.
Il en faudra un pour : un téléphone ou une console (pas de Java) ; un démarrage en quelques secondes au lieu d'une à deux minutes et 2 à 3 Go de mémoire de moins ; Vulkan, lancer de rayons, ou plus de 5 millions de triangles vus ; la VR. Le format et la liaison ne changeraient pas : la page web en est déjà un deuxième client.

## Quels jeux passent bien

| | Genres | Pourquoi |
| --- | --- | --- |
| Bien | usine, gestion, exploration, aventure, énigmes, visite, course de plateforme calme, jeux de plateau | le serveur dit peu, le client anime d'après l'heure ; seul le voyageur est deviné |
| Avec du travail | tir et combat rapide (revenir en arrière côté serveur pour juger un coup), véhicules (leur physique à deviner aussi), foules de créatures (plus de débit, animations à mélanger), terrain que l'on creuse (envoyer des morceaux de forme) | faisable, chaque genre ajoute une pièce au moteur |
| Mal | jeux de combat ou de rythme à l'image près, course serrée entre joueurs, physique d'objets que tout le monde pousse | 80 ms ne se cachent pas quand deux joueurs touchent la même chose |
| Pas du tout | un jeu du commerce existant (Satisfactory…) sans son moteur : sa logique et son rendu sont soudés, et ses modèles ne sont pas à nous ; un rendu très particulier qui exige ses propres shaders | il faudrait réécrire le jeu, pas le brancher |

## Nos programmes, s'ils devenaient des univers

Rien n'est commencé. Chacun garde sa logique et ajoute `scene/` comme bibliothèque (`Univers` : dire son état, recevoir des gestes).

- **IrisLab** : le plus simple. Déjà en Rust ; le calcul tourne à côté, la scène montre la barre, les aimants, les bobines colorées par le champ, avec un pupitre pour lancer un essai. Manque : des couleurs qui changent sur une forme (teinte par instance, en direct).
- **Univers du nexus** : leurs pièces ont déjà une apparence décrite en données ; il faut un traducteur pièce → glTF. Leur terrain, lui, reste à Minecraft.
- **Bions et cubions** : les modèles existent (OpenSCAD, CAO) ; à alléger et à exporter en glTF. Un cubion qui tourne = 27 instances et une horloge par tranche. Son écran demande une image qui change (petit flux d'images, pas prévu en version 1).
- **IrisNeuro** : grille et créatures simples, tout se passe déjà côté calcul ; il manque l'envoi de nombreuses créatures qui bougent librement (le paquet des voyageurs s'étend sans peine à quelques centaines).
- **Tic** : fait. On n'y a pas touché : tout univers de la bibliothèque est un nid (`scene/src/tic.rs`, [ARCHITECTURE.md](ARCHITECTURE.md)). La scène lui donne un corps (`Scene::tic`) ; `Univers::tic_lieu`, `tic_voit`, `tic_marche` et `tic` servent aux univers à plusieurs parties, à physique ou à dessin particuliers.
- **IrisBench** : pas un univers, mais l'atelier : son export glTF suffirait à fournir des modèles.
