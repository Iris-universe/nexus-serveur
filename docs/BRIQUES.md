# Un univers en briques

De petites planètes en briques, une gravité par face, et 14 756 briques : jamais une de plus, jamais une de moins. `jeux/briques/` en fait un univers du nexus. On y entre depuis Minecraft, Doom ou l'usine ; le jeu lui-même (une page web) ouvre des portails vers les autres.

## Les trois lois, à plusieurs

1. **Une brique ne se crée pas et ne se perd pas.** `hote.js` fait tourner les règles du jeu (`univers.js`, le même fichier que la page) dans Node et compte. La poche d'un visiteur en fait partie.
2. **Le bas, c'est la face où l'on se tient.** On passe une arête, la planète bascule.
3. **Rien ne pousse gratuitement.** Tenir le saut en l'air jette une brique ; poche vide, on retombe.

| Une brique… | Ce qu'elle devient |
| --- | --- |
| dans la poche d'un visiteur | comptée. Il sort : elle reste ici. Il a dix minutes pour revenir la reprendre, puis elle retourne sur une planète |
| lancée dans un portail (page) | « dehors », toujours comptée. Elle tombe chez le voisin, et le portail la rend au bout de 18 à 26 s |
| un cœur de planète | il ne se casse pas quand on est plusieurs : plus de sol pour les autres |
| dans l'ouverture d'un portail | impossible : un portail est un trou de 3 × 3, pas des briques |

Le sac de Minecraft n'entre pas, les briques ne sortent pas en objets.

## La gravité dans le protocole

Une scène n'a qu'un bas, −Y. L'univers y est donc posé **six fois**, une fois par sens du haut, à 512 m l'une de l'autre. À l'arête, l'hôte envoie le message qui existe déjà, `{"t": "place", "p", "lacet"}`, vers la même brique dans la copie tournée. Tous les raccords savent le lire sans changement. Un champ facultatif, `"bascule": [x, y, z, w]`, dit de combien l'image a tourné, à qui veut l'adoucir : la page le fait, Minecraft change de bas d'un coup.

Limites :

- un visiteur a toujours une pesanteur entière : elle ne faiblit pas entre deux planètes, et ne disparaît pas ;
- on voit les autres visiteurs, mais ceux qui sont sur une autre face apparaissent comme une petite figure couchée ou à l'envers ;
- une planète qu'on change en objet l'est dans la page seulement, pas dans l'univers à plusieurs.

## Lancer

    cargo build --profile vite --bin nexus-briques
    nexus-briques --seul --garde briques.json      # il faut Node, avec hote.js et univers.js à côté

`poser.sh` en fait un service qui n'écoute que sur la machine. Porte : `briques`. Règles du visiteur : largeur 0,6, hauteur 1,8, marche 5,2, saut 5,6, gravité 10.

## Essais

- `cargo test` : les six copies ont les mêmes briques, l'arête mène à la même brique.
- `essais/essai.sh` : deux visiteurs font le tour d'une planète en même temps, cassent, posent, s'envolent ; puis la sauvegarde est recomptée.
- `outils/banc-pc/essai-briques.py`, dans le vrai Minecraft : `porte` (vu, passé, revenu, sac intact), `main` (l'arête, la casse, le compte), `doom` (Freedoom → briques → Nether avec P, sans repasser par Minecraft).

![Une faille ouverte depuis Freedoom sur l'univers en briques](briques.webp)
