# Les vrais modèles d'un jeu, chez qui l'a

Un univers peut **nommer** une chose d'un jeu au lieu de l'envoyer : `"jeu": {"nom": "satisfactory/Build_ConstructorMk1_C", "taille": [8, 6, 10]}` sur une instance. Celui qui regarde met le vrai modèle s'il l'a, sinon il garde la forme fournie. Rien du jeu ne passe par le réseau ni par ce dépôt : un nom et trois nombres.

## Le format

- `nom` : `jeu/Nom`, lettres, chiffres, `_` et `-` seulement. Ce n'est jamais un chemin (`scene/src/lecture.rs`, essai `noms_de_ressources`).
- `taille` : x, y (haut), z en mètres. Une version du jeu où la chose n'a plus cette taille garde la forme fournie. L'instance est placée au milieu de la base de cette boîte.
- La forme `f` reste **obligatoire** : c'est elle que voient ceux qui n'ont pas le jeu, et les collisions viennent toujours de l'univers.
- `"jeu": "~satisfactory/Build_ConstructorMk1_C"` : un morceau du remplaçant (un ventilateur ajouté), caché quand le vrai est là.
- Dans la bibliothèque : `nx_ressources` donne les noms, `nx_avoir` dit celles qu'on a.

## Ce qui marche

**D'un Satisfactory à un autre** (`NxpScene::Vrais`). Le jeu du visiteur tourne, ses modèles sont déjà en mémoire : le mod prend ceux de la classe nommée. Aucun fichier ouvert, rien d'extrait, donc rien à autoriser. Éteindre : `nexus.VraisModeles 0`. Gardent nos formes : rampes, portes, passerelles, tapis, tuyaux, et les pièces animées par un squelette.
Essayé au banc avec une ressource d'essai (présente, absente). **Pas encore dans le vrai jeu.**

## Ce qui serait possible : depuis Minecraft, chez qui a le jeu installé

Pas fait. Ce qu'on sait :

- Les fichiers du jeu sont des paquets Unreal 5 compressés. La table qu'il faut pour les lire, `CommunityResources/FactoryGame.usmap`, est livrée avec le jeu par ses auteurs, pour les moddeurs ([leur documentation](https://docs.ficsit.app/satisfactory-modding/latest/Development/ExtractGameFiles.html)) : a priori aucune protection à contourner. S'il s'en trouvait une, on s'arrêterait.
- La même page dit que redistribuer ces fichiers demande la permission de Coffee Stain. Ici rien n'est redistribué : chacun lirait les siens.
- Le contrat du jeu (EULA) n'a pas pu être lu en ligne. **À lire avant de commencer** : s'il interdit de lire les fichiers hors du jeu, on ne le fait pas.
- Le travail : un lecteur de paquets (index, décompression, maillages, textures) dans `nexus-lien` ou à côté, jamais dans le jeu ; matières refaites à peu près, car leurs vrais programmes ne se lisent pas ; un cache. À refaire quand le jeu change de version de moteur.

Règles, si on le fait : dossier trouvé par Steam ou Epic, jamais demandé par l'univers ; lecture seule ; seuls les fichiers dont le nom est dans notre table ; tout chemin qui sort du dossier est refusé ; l'accord du joueur demandé une fois, et retirable.

**Doom et Quake** : le même mécanisme, en plus simple, car leurs formats sont connus et documentés. Un univers nommerait `doom/…` ou `quake/…`, et le lecteur chercherait le fichier d'origine chez le joueur. Freedoom et LibreQuake restent le repli.
