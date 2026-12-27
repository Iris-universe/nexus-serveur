# Un univers qui n'est pas un Minecraft

Le serveur de l'univers fait la logique. Le client reçoit une **scène** (des données) et la dessine à la qualité que son PC permet.
Aujourd'hui le client est le mod nexus : on voit l'autre univers dans le cadre de la porte, on passe, et plus rien de Minecraft ne reste.

| Où | Quoi |
| --- | --- |
| `scene/` (Rust) | le côté serveur, sans Minecraft : `forme.rs` (fabrique des glTF), `serveur.rs` (réseau, visiteurs), `pas.rs` (déplacement), `bin/usine.rs` (un univers complet en 170 lignes) |
| `mod/…/nexus/scene/` (Java) | la visite et le dessin, sans une ligne de Minecraft : OpenGL 3.3, OpenAL, Gson |
| `mod/…/nexus/client/Ailleurs.java` | le raccord avec Minecraft : la porte, le passage, ce qui se cache, le retour |
| `mod/…/nexus/Scenes.java`, `Preparation.java` | le côté serveur Minecraft : le corps qui attend à la porte ; « prépare cette destination » / « prêt » |
| `outils/scene/banc.sh`, `outils/essai-scene.py` | essais sans Minecraft ; essai complet avec le vrai client |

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
| `geste` {cible} ou {menu, bouton} | se servir de quelque chose |

| Du serveur | |
| --- | --- |
| `bienvenue` | nom, listes de fichiers (empreintes, poids), voyageur, portes, départ |
| `e` {h, n, x} | horloges changées ; objets posés ; objets arrivés |
| binaire `1` | 20 fois par seconde : heure, dernier pas compté, sa place exacte, celle des autres |
| `voyageur` · `part` · `menu` · `non` | |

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
Ensuite, chez lui, le client règle seul ombres, lampes, détails et distance d'après le temps que prend chaque image.

## Une nouvelle sorte d'univers (Bedrock…)

Les portes ne connaissent que : une capacité (`Voisins`), une entrée, et `Preparation` (« prépare », « où en es-tu », « prêt »). Les commandes du voyageur sont des intentions (avancer, côté, sauter, courir, se servir), pas des touches.
Un monde Bedrock entrerait par un programme qui parle Bedrock d'un côté et cette scène de l'autre ; il faudra ajouter au format des blocs par tronçons (envoyer un monde entier en glTF serait trop lourd) et des créatures.
