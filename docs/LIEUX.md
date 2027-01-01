# Un ploxion est un univers

Un ploxion en 3D du xerboxion est un lieu : on y entre par une porte ou une faille (touche P), on s'y promène à pied, on y joue avec ses propres commandes, et on repart vers n'importe quel autre univers, un autre ploxion compris. Rien n'est copié : chaque joueur charge lui-même la page (PAGES.md).

## La règle

**Est un lieu** ce qui a les trois ensemble : un monde (une scène en 3D), une caméra qu'on peut mettre où l'on veut, un endroit où arriver. On le vérifie en ouvrant vraiment la page. Une liste, un graphique, une carte, un réglage n'en sont pas ; un objet seul qu'on fait tourner non plus.

**C'est l'auteur qui ouvre.** Un ploxion devient un univers par une ligne de son manifeste, et redevient fermé si on la retire :

```js
manifest: { id: ID, name: 'Mon monde', icon: '❒', lieu: { v: 1 } }
```

Le mod regarde cette ligne dans la page elle-même. Sans elle : « Ce ploxion ne s'est pas ouvert au nexus ».

| | |
| --- | --- |
| `echelle` | combien d'unités de la page font un mètre (1) |
| `arrivee`, `regard` | où l'on pose les pieds, vers où l'on regarde ; sinon sous sa caméra, face à ce qu'elle montre |
| `haut` | `'z'` si son monde a z vers le haut |
| `jouer`, `demarrer` | `false` : rien à jouer ; le bouton qui lance la partie |
| `vol`, `murs` | on y vole ; `false` : on traverse tout |
| `sol`, `bornes`, `rayon` | si ce qu'on lit dans son monde ne convient pas |
| `plus` | une dimension de plus à la molette : `{nom, de, a, crans, bouton, curseur}` ou `pointeur` |

`ploxion neuf mon-monde --lieu` crée un ploxion qui est déjà un univers.

## Comment ça tient

- **Le pont** (`assets/nexus/pages/ploxion.js`), le même pour tous : il prend la main sur la caméra de la page le temps d'un dessin, puis la lui rend. Il n'y a pas une ligne propre à un ploxion dans le mod.
- **Le relevé** (`outils/lieux/relever.cjs`) ouvre la page et lit ses boîtes : ce sont les murs et les sols de l'univers.
- **L'univers** (`scene/src/bin/lieux.rs`) : un programme pour tous, une porte par ploxion. Il ne tient que les gens et les murs.
- **`lieux@1`** dans ses `capacites` : ses portes sont des lieux séparés, une faille va donc aussi de l'un à l'autre (`fn separes` pour un univers à soi).
- **Le guet** (`nexus-lieux-guet`, chaque matin) cherche les ploxions que leur auteur vient d'ouvrir, les relève et ouvre leur porte ; il la referme si la ligne part. Il n'y a rien à faire à la main.

## Dedans

| | |
| --- | --- |
| Marcher, sauter, courir | comme partout |
| Clic | jouer : sa caméra, ses touches, sa souris |
| Échap | arrêter de jouer, on s'y promène de nouveau |
| Molette | la dimension de plus, s'il en a une |
| P | une faille vers un autre univers |

## Essayer

`outils/pages/sur-hibou node outils/lieux/relever.cjs --photos --essai ID…` : les pages seules. `outils/banc-pc/essai-lieux.py lancer MOD.jar` : le vrai jeu.
Une déclaration préparée pour quelqu'un d'autre se met dans `outils/lieux/lieux/ID.json` : elle ne sert qu'au banc (`lieux --prepares`, `-Dnexus.pages=DOSSIER`), jamais en ligne.

## Mesures

Vrai jeu en 1920×1080 (carte GTX de portable), décor en 1600×900 à 30 images/s, une autre tâche légère en cours.

| Lieu | Images/s du jeu | Ouverture |
|---|---|---|
| le plus lourd des cinq essayés (jeu de balle en 4D) | 110 | 4 à 15 s la première fois, 0,7 s ensuite |
| les trois autres jeux | 152 à 188 | idem |
| un ploxion tout neuf (`ploxion neuf --lieu`), vu par sa porte | 181 à 203 | idem |

Pire image : 21 à 63 ms. Le décor a 50 à 100 ms de retard sur la tête.

## Ce qui manque

- La page rend 30 images par seconde, le jeu davantage : en tournant la tête c'est fluide, en marchant un peu moins.
- Une première ouverture prend 4 à 15 s, le temps que le site se charge.
- Les gens passent devant le décor, même derrière un mur.
- Les murs sont les boîtes droites de la page, relevées une fois : ce qui bouge ou se construit ensuite se traverse.
- Chacun joue sa partie. Bedrock et le web n'ont pas de Chromium à mettre derrière une porte : pas de ploxions là-bas.
