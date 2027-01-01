# Un site 3D du web comme univers

Une porte montre, en vrai relief, un site 3D ; on la passe, on s'y promène, on y zoome, on ressort. Le site n'est ni copié ni modifié : **chaque joueur charge lui-même la page** dans le Chromium de son jeu (MCEF).
Premier usage : les ploxions du xerboxion, tous par le même pont ([LIEUX.md](LIEUX.md)).

> **Un site n'entre dans la liste qu'avec l'accord de son auteur.** C'est son œuvre et son serveur : chaque joueur y charge sa page.

## Qui fait quoi

- **L'univers** (par exemple `scene/src/bin/lieux.rs`) est une scène ordinaire (SCENE.md) sans décor : les gens, les portes, les murs invisibles, l'étage de chacun. Un étage = un lieu ; on ne voit que ceux du même étage.
- **`bienvenue.page`** = `{id, etage, echelle}` : quelle page, à quel étage, combien de mètres de la page dans un mètre d'ici.
- **Le mod** charge la page, lui dit où est l'œil, et pose son image derrière la scène (`client/Pages.java`, `Chromium.page`, `Peintre.page`).
- **`voyageur.vol`** : on vole (saut monte, accroupi descend), même calcul chez l'univers et chez le joueur.

## Le contrat d'un site (`assets/nexus/pages/ID.js`, ou `window.NEXUS_PAGE` posé par le site lui-même)

| | |
| --- | --- |
| `etages` | `[{nom, taille}]`, taille en mètres ; un site sans étages en donne un seul |
| `pret()` | `true`, `false` (pas encore), ou un mot : pourquoi ça n'ira pas |
| `etage()` | l'étage d'à présent, avec des virgules pendant un zoom |
| `aller(n)`, `zoomer(d)` | son propre voyage, sa propre animation |
| `brancher(image)` | appeler `image({pos, dir, haut, champ})` juste avant chaque dessin : elle rend la caméra à prendre, ou `null` (garder la sienne) |

Mètres, y vers le haut, champ vertical en degrés. `noyau.js` fait le reste, pareil pour tous. Ajouter un site : une ligne dans `liste.json`, un `ID.js` d'une dizaine de lignes, un univers comme `lieux.rs`. Une clé qui finit par `/` (« px/ ») vaut pour toutes les pages d'une même adresse, avec un seul script.

Facultatif : `jeu` et `jouer(oui)`, `touche`, `bouge`, `bouton`, `roule` (on y joue avec ses commandes à elle), `plus(d)` (une dimension de plus, à la molette).

Vue par une porte, la page reçoit aussi le plan de cette porte : `ploxion.js` ne dessine pas ce qui est entre elle et l'œil, sinon on verrait le dos d'un mur.

## Le retard

La page rend 30 images par seconde (le Chromium de MCEF ne se règle pas plus haut), avec 50 ms de retard ; le jeu en fait 60 ou 120. Chaque image porte donc dans son coin, en 32 cases noires et blanches, **le numéro de l'œil qui l'a faite**. Le jeu la redessine dans la direction où elle a été vue : la tête et le bord de la porte tournent à la cadence du jeu.
La page dessine 14 % plus large que l'écran, et davantage quand la tête tourne vite ; ce qui manque encore au premier instant d'un demi-tour s'assombrit en douceur. En marchant, le relief suit à 30 images par seconde.

## Sécurité

- L'adresse vient de `liste.json`, **dans le mod** : ni un serveur, ni un univers, ni un pack de ressources ne peut en donner une autre. Un nom inconnu est refusé.
- La page ne quitte pas son site, n'ouvre pas de fenêtre, et ne reçoit touches et souris que pendant qu'on y joue (Échap rend la main). Elle ne peut que dire ses étages et où elle en est ; ses textes sont coupés et ses nombres vérifiés.
- Le site voit l'adresse IP du joueur, comme n'importe quel site visité.

## Quand ça ne va pas

La porte garde son tourbillon et dit pourquoi : « Le site ne répond pas », « La page a changé », « La page ne démarre pas » (45 s), « La page s'est arrêtée ». Si on est dedans, on se retrouve devant la porte. Nouvel essai toutes les 60 s. Sans MCEF, ou avec un mod d'avant, l'univers refuse avec un mot.

## Ce que ça pèse

Un site entier prend 200 à 400 Mo. Le jeu n'en garde que deux : celui où l'on est, et celui qu'on va voir. Dehors, la faille qu'on vient d'ouvrir, sinon la porte la plus proche ; les autres gardent leur tourbillon.

## Mesuré (31/12/2026, Hibou : Ryzen 5 5500U, puce graphique intégrée, 1080p, vrai jeu, un site à étages)

| | |
| --- | --- |
| Le jeu, dedans, tête immobile ou en vol | 116 images/s (plafond du banc : 120), pire image 28 ms |
| La page, en 1600×900 | 30 images/s, 50 à 60 ms de retard ; 25 images/s et 100 ms pendant qu'on filme |
| Du lancement à la page prête | 8 à 15 s, une fois : elle attend que ses images se suivent sans à-coup ; la porte ne se passe pas avant |
| Un cran de molette | environ 4 s, l'animation du site |

## Ce qui manque

- La page règle seule sa qualité d'après la machine ; à chaque changement (une ou deux fois au début) elle se fige environ une seconde. Le jeu, lui, continue : on tourne la tête, le bord s'assombrit.
- Les gens sont dessinés **devant** tout le décor : la page ne donne pas sa profondeur.
- Chacun a sa page : on s'y voit se promener, mais deux joueurs ne jouent pas la même partie, sauf si la page est elle-même à plusieurs.
- Le son de la page n'est pas placé dans l'espace.
- Bedrock : pas de Chromium, donc pas de porte vers une page.
- Pas d'ombre ni de lumière du site sur les joueurs.

## Essayer

`outils/pages/sur-hibou node outils/lieux/relever.cjs --photos --essai ID…` : le contrat sur de vraies pages, sans Minecraft (1 min).
`outils/banc-pc/essai-lieux.py lancer MOD.jar`, puis `jouer`, `ami`, `film` : le vrai jeu.
`-Dnexus.page.essai=URL` remplace l'adresse (site absent, page changée), `-Dnexus.page.large=1600` règle la largeur.
