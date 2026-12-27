# Jouer sur un PC modeste

But : un portable à puce graphique intégrée, 8 Go de mémoire, 4 cœurs. 60 images par seconde en 1080p, 30 au pire dans les scènes chargées, 3 Go au plus pour le jeu.

## La machine de mesure
HP ENVY x360 : Ryzen 5 5500U (puce Radeon intégrée), 7 Go visibles. Le jeu n'y a que 4 cœurs. Écran virtuel de 1920 × 1080 dessiné par la vraie puce, images par seconde non limitées, vue à 8 tronçons (celle du serveur).
Le serveur d'essai tourne sur la même machine, sur les deux autres cœurs : les chiffres sont donc plutôt pessimistes. Le banc refuse de mesurer si le jeu et le serveur n'ont pas exactement le même mod.

## Avant, après
Avant : la 0.71.0 publiée, telle quelle, avec 5 Go. Après : cette branche, avec 3 Go, profil léger choisi tout seul. Images par seconde, joueur immobile ; entre parenthèses, le 1 % d'images le plus lent.

| Scène | Avant | Après |
|---|---|---|
| Vide (l'End) | 375 (192) | 342 (175) |
| Terrain | 371 (139) | 361 (159) |
| Marche, terrain qui arrive | 349 (172) | 373 (185) |
| **Base de 186 machines** | **54 (38)** | **128 (83)** |
| 140 créatures à l'écran | 169 (88) | 223 (115) |
| Porte ouverte qui remplit l'écran | 180 (119) | 210 (152) |
| Téléphone ouvert | 331 (185) | 350 (185) |
| **Mods que le joueur n'a pas** : 1600 blocs de Mekanism, Farmer's Delight, etc. et 80 bêtes de Naturalist | entrée refusée | 224 (108), entrée en 55 s |
| Mémoire du jeu | 2,0 à 2,2 Go | 1,8 à 2,1 Go |
| Navigateur, téléphone fermé | 0,3 Go | 0 |
| Navigateur, téléphone ouvert | 0,57 Go | 0,57 Go |
| Du lancement à l'entrée dans le monde | 40 s | 40 s |

D'une série à l'autre, la même scène varie de 10 % (la base d'avant : 54 puis 61 ; la porte d'avant : 134 puis 180). Vide, terrain, marche et téléphone sont donc inchangés ; la base, elle, fait plus que doubler.

## Ce qui coûtait vraiment
1. **Les robots posés, la moitié du temps d'une image devant une base.** Leur forme était recalculée au processeur à chaque image, même à l'arrêt. Elle reste maintenant sur la carte graphique (`client/Robots`) et ne se refait que si la lumière, les images ou le robot changent. Ce qui bouge (roue, hélice, panneau) reste vivant.
2. **Les petites boîtes** (`Impression.boite`) : même dessin, sans rien allouer.
3. **Les détails plus petits qu'un quart de pixel** : fils de 6 mm, LED de 4 mm, barres de tapis. `Aisance.detail` dit jusqu'où.
4. **Chromium**, 0,3 Go dès l'écran-titre : il ne démarre qu'à la première page ouverte (`aisance/Paresse`). Dans la 0.74.0, ce démarrage tardif a coûté cher : tant que Chromium n'est pas là, MCEF dort une seconde sur le fil du jeu à chaque écran ouvert ou fermé. Depuis la 0.74.1, `mixin/Greffe` retire cette attente ; `outils/banc-pc/essai-premier.py` le vérifie, ainsi que l'image d'une visite et le plan de rencontre.

## Deux portes fermées, trouvées en mesurant
La 0.71.0 refusait d'entrer chez un serveur dont un mod a ses propres messages en jeu (Mekanism, Farmer's Delight) ou se sert du lait de NeoForge. Les deux sont corrigés (`PionNegociationMixin`, `Etranger.base`). C'est le serveur qui doit avoir le nouveau mod pour le premier.

## Les profils (`client/aisance/Profil`)
Choisi au premier lancement d'après la puce, les cœurs et la mémoire. Un joueur qui a déjà réglé son jeu garde ses options. En jeu : `/qualite`, `/qualite auto|leger|normal|beau`.

| | léger | normal | beau |
|---|---|---|---|
| Vue, en tronçons | 8 | 12 | 16 |
| Vue par une porte, en tronçons | 4 | 8 | 32 |
| Portes en direct dans la même vue ([PORTES.md](PORTES.md)) | 3 | 6 | 16 |
| Étages : une porte vue dans une porte | 2 | 2 | 3 |
| Sons venus d'autres mondes à la fois | 12 | 20 | 32 |
| Créatures entières / en silhouettes | 60 / 120 | 200 / 300 | 1000 / 1000 |
| Créatures visibles jusqu'à, en blocs | 40 | 64 | 128 |
| Particules nouvelles par tour | 40 | 200 | 1000 |
| Côté d'une image reçue | 512 | 1024 | 4096 |
| Images d'un univers, en millions de points | 24 | 64 | 256 |
| Données lues par seconde | 4 Mo | 12 Mo | 64 Mo |
| Shaders | non | oui | oui |

**Par une porte on voit toujours l'autre monde** : moins loin sur un petit PC, jamais un voile. Baisser aussi sa netteté ou sa cadence n'a pas été fait : une porte qui remplit l'écran ne le demande pas (tableau).

**La qualité suit** (`Regulateur`) : après 4 s sous 80 % du but, un cran de moins ; elle remonte quand il y a de la marge, de moins en moins vite si elle a dû redescendre. Cinq crans : portes et particules, créatures, vue, shaders, vue courte.

**Essai dur** : la même puce, mais un seul fil de processeur pour tout le jeu (`--coeurs 0-0`). La qualité est descendue seule jusqu'au dernier cran : terrain 77 images par seconde (27), base 35 (17), porte 61 (35), la porte montrant toujours l'autre monde. Entrée en 86 s.

## Ce qu'aucun serveur ne peut dépasser
Ces bornes sont dans le jeu du joueur. Le serveur n'est pas consulté, et rien n'est refusé : on réduit.
- **Images d'un univers** : coupées en deux autant de fois qu'il faut, les plus grandes d'abord (`Reduction`). Les univers visités dans une même partie se partagent le budget ; tout est rendu au menu.
- **Créatures** : les plus proches en entier, les suivantes en silhouette de la couleur de leur œuf, puis rien.
- **Particules, blocs animés, données par seconde** : le surplus attend ou ne se dessine pas.

## Le poids d'un univers (`Poids`)
Léger, moyen ou lourd, écrit sur la tablette avant d'entrer. Compté par le serveur une fois par minute : créatures et machines dans le carré de 64 blocs le plus chargé, images envoyées, distance de vue, shader. S'il ment, les bornes ci-dessus tiennent quand même.

## Le jumeau caché (`proto/universel`)
Serveur compris, 4 fils, Mekanism, sans carte graphique (`outils/banc-pc/jumeau.py`) :

| | Avant | Après |
|---|---|---|
| Personne en jeu | 0,53 cœur | 0,18 |
| Un joueur, rien autour | 0,66 | 0,23 |
| Un joueur près des machines et créatures | 0,69 | 0,40 |
| **Un écran de machine ouvert** | **3,08** | **0,46** |
| Deux joueurs près des machines | non mesuré | 0,35 |
| Deux joueurs, chacun sa machine ouverte | non mesuré | 0,44 |
| Mémoire | 1,41 à 1,48 Go | 1,29 à 1,42 Go |

Le jumeau peignait chaque image au processeur, pour personne : il envoie des triangles, pas une photo. Il ne peint plus. Il dort quand aucun écran n'est ouvert et que rien ne bouge près d'un joueur. Une animation est calculée une fois et envoyée à tous les joueurs à moins de 48 blocs. Les écrans, eux, servent un joueur à la fois : l'autre garde une version simple, avec les mêmes cases (vu à deux).
Avec les bêtes animées de Naturalist devant un joueur : 0,42 cœur et 12 Ko/s pour 13 bêtes.
Il dort mais ne s'éteint pas : il vit dans le même programme que le serveur, et le rallumer prendrait 45 s. Sa mémoire (environ 0,5 Go) reste donc prise.

## Le paysage au-delà des chunks (0.81.0)
Même machine, profil léger (512 blocs), deux mondes qui se rencontrent. Au même endroit, avec puis sans : 186 et 201 images par seconde immobile, 174 et 208 en tournant. Dessiné avant les vrais blocs, il coûtait bien plus (173 contre 295) : il l'est maintenant après, et la carte écarte d'avance ce qui est caché.

## Refaire les mesures
`outils/banc-pc/banc.py` (aide en tête de fichier), `profil.py` (où passe le temps), `jumeau.py` (coût pour l'hôte), `compiler.sh` (compiler sur le PC d'essai). Essais de la logique : `outils/essais.sh EssaisAisance`.

## Ce qui n'est pas prouvé
- **Une seule machine modeste.** Une puce Intel plus vieille (UHD 620, par exemple) est bien plus faible : jamais essayée.
- **Pas « tous les serveurs ».** Un hôte peut toujours bâtir plus lourd que nos scènes. Les bornes et la qualité qui baisse limitent la chute, elles ne garantissent pas 60 images par seconde.
- **Les bornes de données et d'images** sont vérifiées par des essais de calcul, pas avec un vrai serveur malveillant. Un shader d'univers trop lourd est coupé au cran 4, comme les autres.
- **Plus de deux joueurs avec le jumeau**, et le retour du vrai écran quand l'autre joueur ferme le sien : pas essayés.
- **Le jumeau n'est pas dans le mod publié.** Sans lui, un univers à mods montre ses blocs, mais ses bêtes ne sont que des contours ou des silhouettes ; les blocs dont le modèle est fabriqué par du code Java (tuyaux de Mekanism) restent en damier violet.
- **Mémoire des univers visités** : bornée pendant la partie, rendue seulement en revenant au menu.

## Deux mondes qui se rencontrent, profil beau (0.74.1)
Même machine, sans shaders, vue du serveur à 8 tronçons. Terrain ordinaire : 300 images par seconde immobile, 228 en tournant. Sous un plan de rencontre, l'autre monde dessiné au-dessus de la tête : 296 à 300 immobile, 232 à 242 en tournant. Le second monde ne coûte donc presque rien ici.
