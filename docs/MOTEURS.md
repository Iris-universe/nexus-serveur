# Brancher un moteur de jeu

Un jeu qui tourne, fait avec Godot, Unity ou autre chose, devient un univers : ses visiteurs y voient tout bouger, et son joueur part par une porte. Le plus gros est commun et ne connaît aucun moteur ; chaque moteur n'ajoute qu'une fine couche. Ce texte dit ce qu'elle doit fournir. Godot l'a déjà : [GODOT.md](GODOT.md), `outils/godot/` ; Unity aussi : [UNITY.md](UNITY.md), `outils/unity/`.

## Ce que le cœur fait déjà

`pont/` se compile en une bibliothèque (`.dll`, `.so`) avec une API en C, `pont/nexus_pont.h`. Un moteur l'appelle directement (P/Invoke pour Unity, C++ pour Unreal) ou par une petite crate (Godot : `outils/godot/coeur`). Tout s'appelle depuis le fil du jeu ; rien n'attend le réseau.

- le [protocole](PROTOCOLE.md), dans les deux sens ; n'envoyer que ce qui change, moins souvent ce qui est loin ;
- la liaison entre deux maisons sans port à ouvrir, les invitations, la liste des univers, la confiance, les clés ;
- la reconnexion ;
- les pas des visiteurs : l'hôte les refait et a toujours raison ; une plateforme qui bouge porte celui qui est dessus, avec le retard compté ;
- les bornes de tout ce qui arrive d'ailleurs. Jamais de code ni de shader venu d'un univers ;
- alléger les formes pour les petites machines.

## Ce que la couche fournit

### 1. Héberger : dire ce qu'il y a

Une fois, à l'ouverture, dans cet ordre (`nx_vivant_…`) :

| Appel | Le moteur donne |
| --- | --- |
| `creer` | nom, porte (place, sens), taille et vitesse des visiteurs, ciel, brouillard |
| `image`, `forme` | chaque maille **une seule fois**, avec ses matières ; si elle a un squelette : ses os au repos et quatre poids par point |
| `fixe` | où est posé ce qui ne bougera jamais |
| `murs` | les triangles des **vrais** murs du jeu (ses collisions), pas ceux de ses images |
| `boites` | des murs déjà en boîtes droites : pour un grand terrain, plus fin et plus sûr que des triangles ([Rust](RUST.md)) |
| `lumiere`, `son`, `cible` | facultatif ; une cible est un objet dont on peut se servir |
| `ouvrir` | puis `etat` : ouvert, l'invitation à montrer, ou ce qui ne va pas |

À **chaque image**, ensuite :

| Appel | |
| --- | --- |
| `choses` | la liste de **tout** ce qui bouge et se voit : n°, forme, place, sens, taille, os. Une chose absente de la liste a disparu. Le cœur trouve seul ce qui a changé |
| `venus` | où sont les visiteurs → les montrer, avec un corps que les zones du jeu reconnaissent |
| `geste` | ce qu'ils ont fait → un événement du moteur (signal, UnityEvent…) |
| `bruit` | un son vient de partir, à tel endroit |
| `placer` | le jeu déplace un visiteur (blessé, téléporté) |

Le travail propre au moteur est de décider **ce qui bouge** sans le demander au créateur. Dans Godot : un corps physique, un nœud qui a du code, ou une animation qui le nomme. Dans Unity : un `Rigidbody`, un `Animator`, un script, tout objet non `static`. Dans le doute, il bouge : un objet immobile dans `choses` ne coûte rien sur le réseau.

### 2. Rejoindre : montrer l'autre côté

`nx_visite_ouvrir`, puis `nx_visite_tour` à chaque image. La couche construit une scène du moteur avec `nx_forme`, `nx_maille`, `nx_image`, `nx_fixes`, et y replace à chaque image `nx_mobiles`, `nx_dresses` (images debout), `nx_calques` (l'écran), `nx_bruits`, `nx_lumieres`. C'est aussi ce que fait la DLL dans Satisfactory.

- **La porte** : une deuxième caméra dessine l'autre côté dans une image, posée sur le plan de la porte. Le plan proche de cette caméra est **la porte elle-même**, sinon on voit ce qui est derrière.
- **Passer** : le joueur traverse le plan → `nx_entrer`. Le jeu d'ici continue, son joueur ne bouge plus. Ensuite, touches et souris → `nx_marcher` ; `nx_pieds` dit où est la caméra. La porte de retour montre le jeu d'ici, et on revient en la traversant.
- **Des deux côtés** : prévoir d'emblée qu'on arrive par derrière.

### 3. Ce que voit le créateur

Un seul objet à poser : la porte. Deux réglages : **qui peut venir** (personne, sur invitation, tout le monde) et **où elle mène** (vide : le joueur choisit). Tout le reste a une valeur trouvée seule. Des cases facultatives sur les objets : partagé, privé, on peut s'en servir. Ses règles restent les siennes : on ne touche ni à ses scripts ni à ses scènes.

### 4. Durer

- **Le jeu recommence sa scène** (on a perdu) : garder l'univers ouvert, les formes déjà données et leurs numéros ; relire seulement ce qui bouge. Sinon chaque défaite met les visiteurs dehors. Reconnaître une forme à sa ressource, jamais à l'objet qui la porte.
- **Soixante relevés par seconde** suffisent : rien ne part plus de vingt fois. Relever à 170 coûte cher pour rien.
- **Un niveau n'est pas mobile parce qu'il a un script.** Regarder si ce code déplace quelque chose ; sinon le sol disparaît des murs et l'univers refuse d'ouvrir.

## Les conventions, là où l'on se trompe

- Mètres, **Y en haut, main droite**. Unity est main gauche : retourner Z (places, sens, triangles).
- **Le sens de la porte.** Dans une scène, `yaw` regarde celui qui arrive par l'autre bout : il en sort de l'autre côté. Pour `nx_vivant_creer`, donner simplement le côté où l'on se tient devant ; le cœur retourne.
- Lacet : 0 regarde **+Z** et tourne vers −X. En radians, sauf `yaw` d'une porte, en degrés.
- Faces : sens **anti-horaire** vues de devant. Godot et Unity : l'inverse.
- Couleurs **linéaires**. Un sélecteur de couleur donne presque toujours du sRGB.
- **Dessiner un univers visité** : le moteur peut calculer en linéaire ou directement en sRGB (Godot « compatibilité », Unity en espace « Gamma »). Mesurer d'abord : un gris 0,5 écrit par un shader sort à 188 (linéaire) ou à 128 (sRGB). Dans le second cas, ne pas convertir les images, convertir les quantités de lumière, et baisser les lampes ; sinon tout sort presque noir.
- La boîte d'une chose solide est autour de sa place, dans les axes **du monde**. Une chose qui se téléporte porte le drapeau 2, sinon elle glisse.
- Une taille négative (objet en miroir) ne se dit pas : graver le miroir dans les points.
- Garder le même n° à une chose tant qu'elle vit ; ne pas le redonner aussitôt.

- **Une matière opaque ignore la transparence de son image** : beaucoup de jeux y rangent la rugosité. Mettre l'alpha à 1, sinon le sol devient du verre.
- **Un shader maison** : son image n'est pas forcément la première trouvée (« splat », « mask », « control » sont des cartes de mélange). Pour un grand sol, le photographier d'en haut, seul et **de près** : la brume du jeu est souvent dans ses shaders.
- **Le fond de la caméra ment** : un fond uni peut cacher une voûte à lui.
- **Peindre l'écran** : selon le rendu, l'interface d'Unity convertit une fois ou deux. Peindre un gris connu, le relire, puis choisir.
- **La caméra du jeu bouge en dernier** : tester le passage juste avant le dessin, pas dans une mise à jour ordinaire.

## Vérifier une nouvelle couche

1. Héberger un jeu **pas fait pour ça**, puis le visiter sans écran : `pont/essais/visite.rs`.
2. Avec Minecraft : `outils/banc-pc/essai-godot.py`, `outils/banc-pc/essai-unity.py`. Des murs qui posent souci : `NEXUS_MURS=` les écrit (Unity), `pont/essais/murs.rs` les héberge sans le jeu.
3. `SUIVRE=` note où le visiteur voit une chose et `outils/godot/retard.py` la compare à sa vraie place.
4. Faire passer un joueur du moteur dans l'usine, puis dans un deuxième jeu, puis le faire revenir.
5. Regarder un visiteur sur une plateforme qui bouge, puis sur une qui disparaît.
