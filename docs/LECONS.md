# Les scènes (leçons) : un seul fichier pour le site et pour le jeu

Une scène montre comment on fait quelque chose : des pièces se posent une à une, la caméra tourne, une phrase courte dit ce qui se passe.
Le site la joue dans le navigateur, le jeu la joue avec les vrais modèles du mod et les blocs du joueur : **les mêmes fichiers**, déjà dans le jar.

- Fichiers : `mod/src/main/resources/assets/nexus/lecons/<id>.json` (38). Un univers a les siennes dans `lecons/`.
- Lecteur en jeu : `Lecon` (lire et borner), `client/LeconScene` (dessiner l'instant `t`), `client/LeconEcran` (l'écran), `client/LeconsSommaire`, `client/LeconTouche`.
- Lecteur web : `wiki/page/scene.js` (une seule fonction compte : `mettre(t)`).
- Assemblage pour le web : `Site.poses_scene` dans `wiki/fabriquer.py`. Il remplace chaque « machine » ou « pièce » par ses formes et leurs places. Le jeu n'en a pas besoin : il a déjà les modèles.
- Voir toutes les scènes d'un coup, deux images par étape : `wiki/essais/sur-hibou SITE scenes.cjs [id…]`, puis regarder `SITE.essais/s-*.png`.

## La règle qui compte

**L'image à l'instant `t` ne dépend que de `t`.** Aucun geste ne garde d'état : le lecteur repart de zéro et rejoue tous les gestes commencés.
C'est ce qui permet de reculer, de sauter d'une étape à l'autre et de mettre en pause. Vrai des deux côtés.

## Unités et repère

- Positions en **blocs**, comme dans le monde : x vers l'est, y vers le haut, z vers le sud. Le sol est à y = 0.
- `mm` : positions en millimètres (1 bloc = 1024 mm, une case du mod = 16 mm).
- Temps en secondes. `quand` part du début de l'étape. `en` = durée du mouvement.
- `rot` : 0 à 23, exactement `Rot.java`. Côtés : `bas haut nord sud ouest est`.

## Le fichier

```json
{
 "format": 1, "id": "petite-mine", "rang": 5,
 "theme": "fabriquer", "image": "face-foreuse", "ensuite": ["cubion-tuyau"],
 "titre": {"fr": "…"}, "resume": {"fr": "…"},
 "sujets": ["atelier:petite-mine", "atelier:face-foreuse"],
 "sol": {"de": [-1, -2], "a": [2, 3]},
 "vue": {"vers": [0.5, 0.25, 0.5], "loin": 2.6, "tour": -52, "haut": 26},
 "etapes": [{"texte": {"fr": "…"}, "dure": 4.6, "gestes": [ … ]}]
}
```

- `sujets` : les pièces et machines dont la page (sur le site) ou l'infobulle (en jeu) propose cette scène.
  `#capteurs` et `#controles` : toutes les pièces de ce rayon du magasin. `minecraft:furnace` marche aussi : une scène peut s'accrocher à un bloc du jeu.
- `theme` : sa place dans le sommaire (`debuter assembler energie capteurs lumiere portes fabriquer bouger donnees porter`, ou un mot à toi) ; `rang` : son ordre dedans.
- `ensuite` : ce qu'on propose à la fin, trois au plus à l'écran.
- `image` : l'objet qui la montre dans le sommaire.
- `sol` : le tapis, de (x, z) à (x, z).
- `vue` : la caméra regarde `vers`, à `loin` blocs. `tour` 0 = elle est au nord et regarde vers le sud ; -90 = elle est à l'ouest. `haut` = degrés au-dessus du sol. Position = `vers + loin · (sin tour · cos haut, sin haut, −cos tour · cos haut)`, champ vertical 32°.
- `{key.nexus.quart|R}` dans un texte : la touche du joueur en jeu, `R` sur le site.
- Un texte par langue. Langue absente : le français.
- `format` : à augmenter si un geste change de sens. Un geste inconnu s'ignore.

## Les gestes

| `fait` | ce que ça fait | champs |
|---|---|---|
| `pose` | une ou plusieurs formes arrivent en glissant | `nom` (pour en reparler), et **un** contenu ci-dessous ; `depuis` (côté d'où elles viennent, `haut` par défaut), `loin` (blocs), `en`, `un_par_un` (écart en s), `taille` |
| `retire` | elles s'en vont | `noms`, `vers`, `loin`, `en` (`loin` 0 = disparaît) |
| `bouge` | elles glissent de `de` (blocs, relatif) | `noms` ou `nom`, `de`, `en` |
| `tourne` | elles pivotent | `noms`, `axe` (`x y z`), `deg`, `pivot` (blocs, **avant** déplacement), `en` |
| `allume` / `eteint` | leurs voyants | `noms`, `lueur` (couleur du halo), `un_par_un` ; `montre` (`arc`, `heure`, `son`, `texte` avec `mot` par langue) : ce qu'affiche un écran ou un mur de matrices |
| `anime` | ce qui tourne tourne (roues, fraise, moteur) | `noms`, `dure` |
| `vue` | la caméra bouge, doucement au départ et à l'arrivée | `vers`, `loin`, `tour`, `haut` (ceux qui changent), `en` |
| `clic` | une souris, bouton `gauche` ou `droit` | `sur` (un nom) ou `ou` (blocs), `avec` (objet tenu) |
| `touche` | une touche du clavier | `texte`, `cle` (`key.nexus.quart` : la touche que le joueur a réglée), `sur` ou `ou`, `dure` |
| `mot` | un petit mot posé dans la scène | `texte` par langue, `sur` ou `ou`, `dure` |
| `fleche` | une flèche orange | `de`, `a` (blocs), `dure` |
| `entoure` | un cadre qui bat | `sur`, `couleur`, `dure` |
| `courant` | des lueurs qui suivent un chemin | `par` (points), `couleur`, `dure`, `plein` (un trait continu : un faisceau) |
| `jette` | un objet qui voyage | `id`, `par` (points), `dure`, `petit` |
| `eclats` | des miettes | `ou`, `couleur`, `dure` |
| `passage` | une porte ouverte, on voit l'autre côté | `nom`, `ou` (milieu), `taille` [l, h], `monde` (`nether`, `orbite`, `neant`, `plaine`), `boule` (trou de ver : une sphère, tout l'autre monde dedans ; `taille` = son diamètre, deux fois), `dechire` (l'ancienne faille), `en` |
| `ferme` | elle se referme | `nom`, `en` |

Contenu d'une `pose`, un seul :

- `id` + `c` (cases) ou `mm` + `rot` : une pièce ;
- `bloc` + `machine`, avec `seulement` : ces pièces-là d'un ensemble, dans l'ordre de son fichier (câbles après les pièces) ;
- `bloc` + `jeu` : un bloc de Minecraft. **Le site ne montre pas les images de Mojang** : il dessine une forme à nous (`wiki/minecraft.py`). Le jeu, lui, affiche le vrai bloc, avec les images du joueur. Une propriété se met entre crochets : `minecraft:furnace[lit=true]` ;
- `bloc` + `cable` : `[[x, y, z], [x, y, z]]`, un câble entre deux points ;
- `bloc` + `forme` : `joueur` (en jeu, c'est celui qui regarde).

## Bien écrire une scène

- Une idée par étape, une phrase, 3 à 6 s. Quatre ou cinq étapes.
- La caméra bouge **avant** la pose qu'elle doit montrer, jamais pendant.
- Un bloc entier cache tout ce qui fait 12 cm : le mettre derrière ou à côté, puis regarder la planche.
- Pas de son au passage d'une porte.
- Ajouter une scène : un fichier ici. Sa page, sa place dans la recherche et le lien depuis les pièces se font seuls.

## Dire vrai

Une scène ne montre que ce que le mod fait. `EssaisLecons` monte chacune dans un vrai monde, étape par étape : toutes ses pièces se posent, ses câbles se tendent, et **ce qu'elle montre allumé l'est, ce qu'elle montre éteint l'est aussi**. Le clic que la scène dessine se fait pour de vrai (`FAIT`). Ce qui se joue ailleurs est nommé dans `AILLEURS`, avec l'essai qui s'en charge.
Une scène de plus : lancer `ESSAIS=EssaisLecons,scene_ outils/essais.sh`, puis la regarder (`outils/banc-pc/essai-lecons.py planche ID`).

## Dans le jeu

- **Garder la touche** (`G`, réglable, « Voir comment ça marche ») sur une pièce d'un inventaire, de JEI, ou en visant un bloc : une jauge se remplit, la scène s'ouvre. Relâchée avant, rien. Un appui bref hors d'un écran : le sommaire.
- Espace : pause. ← → : étape. Début, Fin. Glisser : tourner. Molette : approcher. La frise : aller où on veut. En pause, la souris sur une pièce dit son nom, et la touche ouvre sa scène à elle.
- Dans une recherche, la lettre s'écrit normalement tant que la souris ne vient pas de se poser sur une pièce.
- Les fichiers passent par le gestionnaire de ressources : un pack peut en ajouter, en remplacer, en traduire. `F3 + T` les relit.
- Une scène dont une pièce n'existe pas dans l'univers où l'on est ne se propose pas.
- Rien de Create n'est repris, ni code ni image, et les deux s'installent ensemble : sa touche à lui est W, sur ses objets à lui.

## Les scènes d'un univers

`univers/lecons/<id>.json`, le même format. Le serveur les lit au démarrage et à `/nexus recharger`, puis les donne au joueur quand il entre ; elles arrivent dans le sommaire, à leur thème. Leurs `sujets` peuvent être ses pièces, celles d'un univers inclus (`"lecons": ["id"]` dans `inclus`) ou des blocs du jeu. Capacité `lecon@1`.

```json
{"format": 1, "id": "feu-de-camp", "theme": "Au camp", "image": "minecraft:campfire",
 "titre": {"fr": "Le feu du camp"}, "sujets": ["minecraft:campfire"], "ensuite": ["courant"],
 "sol": {"de": [-1, -1], "a": [3, 2]}, "vue": {"vers": [0.8, 0.4, 0.5], "loin": 3.4},
 "etapes": [{"texte": {"fr": "Ici, on fait du feu."}, "dure": 3, "gestes": [
  {"quand": 0.2, "fait": "pose", "nom": "feu", "bloc": [0, 0, 0], "jeu": "minecraft:campfire[lit=true]"}]}]}
```

Ce ne sont que des données : aucun code ne part chez le joueur. Bornes : 32 Ko par fichier, 16 étapes, 256 gestes, 30 s par étape, 64 blocs de recul ; 200 scènes et 400 Ko serrés par univers. Une scène refusée manque, avec la raison dans le journal ; elle n'arrête ni le serveur ni le jeu.

## Bedrock

Un joueur Bedrock n'a pas le mod : ni touche, ni jauge, ni lecteur dans le jeu. Bedrock n'offre pas de vue 3D dans ses menus à un serveur ; on ne peut y mettre que du texte, des boutons et des images fixes. L'équivalent, c'est la page de la scène, la même, à ouvrir sur un téléphone ou un ordinateur : `https://nexus.januscraft.com/scene/<id>/`.
Faisable plus tard, pas fait : un menu Geyser avec une image fixe par étape (« précédent », « suivant »), tirée de ces fichiers.
