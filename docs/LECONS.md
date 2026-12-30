# Les scènes (leçons) : un seul fichier pour le site et pour le jeu

Une scène montre comment on fait quelque chose : des pièces se posent une à une, la caméra tourne, une phrase courte dit ce qui se passe.
Le site la joue dans le navigateur ; le jeu doit lire **les mêmes fichiers**, déjà dans le jar.

- Fichiers : `mod/src/main/resources/assets/nexus/lecons/<id>.json` (neuf pour l'instant).
- Lecteur web : `wiki/page/scene.js` (une seule fonction compte : `mettre(t)`).
- Assemblage pour le web : `Site.poses_scene` dans `wiki/fabriquer.py`. Il remplace chaque « machine » ou « pièce » par ses formes et leurs places. Le jeu n'en a pas besoin : il a déjà les modèles.
- Voir toutes les scènes d'un coup, deux images par étape : `wiki/essais/sur-hibou SITE scenes.cjs [id…]`, puis regarder `SITE.essais/s-*.png`.

## La règle qui compte

**L'image à l'instant `t` ne dépend que de `t`.** Aucun geste ne garde d'état : le lecteur repart de zéro et rejoue tous les gestes commencés.
C'est ce qui permet de reculer, de sauter d'une étape à l'autre et de mettre en pause. Ne pas l'enlever dans le jeu.

## Unités et repère

- Positions en **blocs**, comme dans le monde : x vers l'est, y vers le haut, z vers le sud. Le sol est à y = 0.
- `mm` : positions en millimètres (1 bloc = 1024 mm, une case du mod = 16 mm).
- Temps en secondes. `quand` part du début de l'étape. `en` = durée du mouvement.
- `rot` : 0 à 23, exactement `Rot.java`. Côtés : `bas haut nord sud ouest est`.

## Le fichier

```json
{
 "format": 1, "id": "petite-mine", "rang": 5,
 "image": "m-petite-mine",
 "titre": {"fr": "…"}, "resume": {"fr": "…"},
 "sujets": ["atelier:petite-mine", "atelier:face-foreuse"],
 "sol": {"de": [-1, -2], "a": [2, 3]},
 "vue": {"vers": [0.5, 0.25, 0.5], "loin": 2.6, "tour": -52, "haut": 26},
 "etapes": [{"texte": {"fr": "…"}, "dure": 4.6, "gestes": [ … ]}]
}
```

- `sujets` : les pièces et machines dont la page (sur le site) ou l'infobulle (en jeu) propose cette scène.
- `sol` : le tapis, de (x, z) à (x, z).
- `vue` : la caméra regarde `vers`, à `loin` blocs. `tour` 0 = elle est au nord et regarde vers le sud ; -90 = elle est à l'ouest. `haut` = degrés au-dessus du sol. Position = `vers + loin · (sin tour · cos haut, sin haut, −cos tour · cos haut)`, champ vertical 32°.
- Un texte par langue. Langue absente : le français.
- `format` : à augmenter si un geste change de sens. Un geste inconnu s'ignore.

## Les gestes

| `fait` | ce que ça fait | champs |
|---|---|---|
| `pose` | une ou plusieurs formes arrivent en glissant | `nom` (pour en reparler), et **un** contenu ci-dessous ; `depuis` (côté d'où elles viennent, `haut` par défaut), `loin` (blocs), `en`, `un_par_un` (écart en s), `taille` |
| `retire` | elles s'en vont | `noms`, `vers`, `loin`, `en` (`loin` 0 = disparaît) |
| `bouge` | elles glissent de `de` (blocs, relatif) | `noms` ou `nom`, `de`, `en` |
| `tourne` | elles pivotent | `noms`, `axe` (`x y z`), `deg`, `pivot` (blocs, **avant** déplacement), `en` |
| `allume` / `eteint` | leurs voyants | `noms`, `lueur` (couleur du halo), `un_par_un` |
| `anime` | ce qui tourne tourne (roues, fraise, moteur) | `noms`, `dure` |
| `vue` | la caméra bouge, doucement au départ et à l'arrivée | `vers`, `loin`, `tour`, `haut` (ceux qui changent), `en` |
| `clic` | une souris, bouton `gauche` ou `droit` | `sur` (un nom) ou `ou` (blocs), `avec` (objet tenu) |
| `touche` | une touche du clavier | `texte`, `sur` ou `ou`, `dure` |
| `mot` | un petit mot posé dans la scène | `texte` par langue, `sur` ou `ou`, `dure` |
| `fleche` | une flèche orange | `de`, `a` (blocs), `dure` |
| `entoure` | un cadre qui bat | `sur`, `couleur`, `dure` |
| `courant` | des lueurs qui suivent un chemin | `par` (points), `couleur`, `dure` |
| `jette` | un objet qui voyage | `id`, `par` (points), `dure`, `petit` |
| `eclats` | des miettes | `ou`, `couleur`, `dure` |
| `passage` | une porte ouverte, on voit l'autre côté | `nom`, `ou` (milieu), `taille` [l, h], `monde` (`nether`, `orbite`, `neant`, `plaine`), `dechire` (faille), `en` |
| `ferme` | elle se referme | `nom`, `en` |

Contenu d'une `pose`, un seul :

- `id` + `c` (cases) ou `mm` + `rot` : une pièce ;
- `bloc` + `machine`, avec `seulement` : ces pièces-là d'un ensemble, dans l'ordre de son fichier (câbles après les pièces) ;
- `bloc` + `jeu` : un bloc de Minecraft. **Le site ne montre pas les images de Mojang** : il dessine une forme à nous (`wiki/minecraft.py`). Le jeu, lui, peut afficher le vrai bloc ;
- `bloc` + `forme` : `joueur`.

## Bien écrire une scène

- Une idée par étape, une phrase, 3 à 6 s. Quatre ou cinq étapes.
- La caméra bouge **avant** la pose qu'elle doit montrer, jamais pendant.
- Un bloc entier cache tout ce qui fait 12 cm : le mettre derrière ou à côté, puis regarder la planche.
- Pas de son au passage d'une porte.
- Ajouter une scène : un fichier ici. Sa page, sa place dans la recherche et le lien depuis les pièces se font seuls.

## Dans le jeu (à faire)

Lire les fichiers par le gestionnaire de ressources (`nexus:lecons/`), donc un pack peut en ajouter ou en traduire. Les noms `sur`, `clic`, `touche` et `mot` se dessinent à plat, par-dessus, à la projection de leur point.
