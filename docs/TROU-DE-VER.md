# La faille est un trou de ver

Depuis la 0.90.0, P n'ouvre plus une fente plate : une **bouche ronde**, où l'on voit tout l'autre univers, où l'on entre de tous les côtés, et qui courbe ce qu'il y a derrière elle.
Pour les joueurs : [nexus.januscraft.com/guide/trou-de-ver](https://nexus.januscraft.com/guide/trou-de-ver/). Les gestes, les règles et le protocole n'ont pas changé : [FAILLES.md](FAILLES.md).

## Choisir, pour un univers

Dans `univers.json` : `"failles": {"ouverture": "trou de ver"}` (sans rien dire, c'est elle) ou `"failles": {"ouverture": "déchirure"}`, l'ancienne faille, gardée entière.
Un `contour` écrit à la main reste une déchirure : sa forme n'a de sens que plate. Sans Immersive Portals (d'un Minecraft à l'autre), avec un pack de shaders, ou vers un voisin qui n'annonce pas `ver@1`, la déchirure sert aussi.

## La forme

On ne dessine pas un effet : on donne une forme à l'espace, et les rayons en découlent.
Une géométrie sphérique `ds² = −dt² + dl² + r(l)² dΩ²` ; `l` est la distance à la gorge (négative de l'autre côté), `r(l)` le rayon de la sphère à cet endroit. Un rayon de lumière garde `b = r · sin ψ` : s'il est plus petit que la gorge, il passe ; sinon il fait demi-tour dans notre monde, dévié.

| Forme | À quoi elle sert |
| --- | --- |
| `bornee(.01, 1, 6)` | **celle du jeu** : courbée jusqu'à 1,86 rayon du centre, puis l'espace est exactement plat. Morris et Thorne demandent eux-mêmes que la matière exotique soit confinée. On peut donc couper l'image au bord sans qu'une couture se voie |
| Ellis 1973, `r² = ρ² + l²` | vérifier : solution connue, intégrale elliptique |
| James et al. 2015 (Interstellar) | vérifier : gorge en cylindre, puis raccord |

L'autre bouche est recollée en miroir sur la première : on ressort en continuant droit devant, et entrer de biais fait ressortir tourné. La bouche est à hauteur des yeux de chaque monde ; le regard, penché par le passage, se redresse tout seul.

## Ce qui est su, ce qui est permis, ce qui est inventé

Calculs : `outils/trou-de-ver/chiffres.py` (`--essais` : comparés à des valeurs connues). Ici, pour la bouche du jeu, 1,2 m de rayon.

| | Chiffre | Où c'est écrit |
| --- | --- | --- |
| **Établi** | | |
| Horloges | Station −24,3 µs par jour, Mars +477 µs par jour | relativité générale ; Ashby et Patla 2025, arXiv 2507.21388 |
| Air, si rien ne l'arrête | Terre vers vide ou Mars : 4,4 t/s, 311 m/s au col. Station : même pression, pas de vent | col sonique |
| Vitesse à rattraper | Station : 7,66 km/s, soit 2,2 GJ pour 75 kg | |
| Énergie négative | mesurée en quantités infimes (effet Casimir) | |
| **Permis par les équations, jamais observé** | | |
| Un trou de ver où l'on passe | matière exotique : −3,1 × 10²⁷ kg, 1,6 Jupiter. Tension à la gorge : 3,3 × 10⁴² Pa | Morris et Thorne 1988, éq. 51 |
| Marées, entre deux épaules (0,5 m) | nulles au repos, 1 g à 2,2 m/s | idem, éq. 49-50 |
| Masse des bouches | celle où l'on entre gagne ta masse, celle d'où l'on sort la perd | Cramer et al. 1995, astro-ph/9409051 |
| Remonter le temps | quand l'écart des horloges dépasse distance ÷ c : Station 58 jours, Mars au plus près 1 070 ans. Jamais avant l'ouverture | Morris, Thorne, Yurtsever 1988 ; Frolov et Novikov 1990 |
| **Contesté ou improbable** | | |
| Assez grand pour quelqu'un | l'énergie négative devrait tenir dans une bande infiniment plus fine que la gorge | Ford et Roman 1996, gr-qc/9510071 |
| La boucle dans le temps | conjecture de protection de la chronologie, non démontrée | Hawking 1992 |
| **Inventé** | | |
| L'ouverture | un point de l'écume quantique agrandi : image de Morris, Thorne et Yurtsever, pas un procédé | |
| La destination | un autre jeu, un lieu à une date. Une date passée est un **autre univers**, reconstitué | |
| Ce qu'on ne fait pas subir | ni vent, ni marées, ni vitesse relative, ni horloge décalée | |

## Ce que le jeu laisse de côté, et pourquoi

- **L'air qui souffle** : aucun univers ne déclare sa pression aujourd'hui. Le vent vrai (311 m/s) jetterait joueurs et objets dehors. À reprendre avec le premier lieu sans air.
- **Les vitesses** : on ressort posé. Sinon, une porte vers l'orbite tuerait.
- **Les horloges** : 24 millionièmes de seconde par jour ne se voient pas en jeu. Le chiffre est sur le wiki.

## Dans le code

`scene/Metrique` (la forme, les rayons, deux tables de 40 à 50 ms), `scene/Trou` (où l'on est, passage), `scene/Bouche` et `scene/Autour` (image : six faces de l'autre monde, lentille), `client/Trous` (Minecraft et scènes), `client/Ailleurs` (les six faces d'un autre Minecraft).

**Pour un PC modeste** : une à quelques faces par image selon le profil, sans les portes voisines ; la lentille ne dessine que sa zone d'écran, à pas doublés.

## Essais

- `outils/scene/banc.sh ver` : Ellis contre l'intégrale elliptique, James et al., espace plat hors du bord, limite à paroi mince, calcul pas à pas (≤ 10⁻⁸), puis une mire peinte comparée à la théorie, à 8, 3, 1,3 et 1,02 rayon, de face et de dos.
- `outils/banc-pc/essai-ver-objets.py` : rien ne se perd.
- `outils/banc-pc/essai-faille.py mc | scenes | retours | regles | film` : le vrai jeu.
- `wiki/essais/sur-hibou SITE ver.cjs` : la page, sous Chromium et WebKit.

## Mesures (Hibou, puce graphique intégrée AMD, 1920 × 1080, profil léger)

Même session, à 3 m de la bouche. « 1 % » : les images les plus lentes.

| Images par seconde | Trou de ver | Ancienne déchirure |
| --- | --- | --- |
| Rien d'ouvert | 332 (1 % : 139) | 387 (1 % : 175) |
| Vers le Nether | 110 (1 % : 53) | 126 (1 % : 108) |
| Vers Freedoom | 112 (1 % : 57) | 180 (1 % : 98) |

Il coûte donc plus cher : six faces au lieu d'une vue, puis la lentille. La pire image reste à 26 ms. La machine n'était pas seule à travailler : « rien d'ouvert » a varié de 302 à 412 dans la matinée, à lire comme un ordre de grandeur.
Passable 0,7 à 1 s après le choix. Le serveur met 102 à 161 ms à faire passer le joueur, sans écran noir. Le film Minecraft → Freedoom → usine : 149 images/s, 1 % à 45.
Vers un autre serveur Minecraft : 3,7 à 4 s, comme la déchirure dans la même session (3,2 à 3,7), 7 à 9 s la toute première fois.
Huit objets lancés de huit côtés et trois cochons : tous passés, aucun perdu (`essai-ver-objets.py`). Ils gardent leur élan : au bord d'une falaise du Nether, ils tombent, comme avant.

## Ce qui manque

| | |
| --- | --- |
| Bedrock | rien : ni la faille ni le trou de ver, le client n'a pas de portail |
| Satisfactory, Godot, Unity, page web, téléphone | l'ancienne faille, ou la porte. Un trou de ver ouvert depuis le mod vers eux se voit du côté du mod |
