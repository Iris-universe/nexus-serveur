# Ouvrir une faille : P, et un trou de ver s'ouvre

On appuie sur **P**, on choisit un univers, un point grandit devant soi et devient une bouche ronde : tout l'autre univers est dedans, on y entre de tous les côtés ([TROU-DE-VER.md](TROU-DE-VER.md) : la forme, la science, les mesures). Depuis Minecraft comme depuis une scène (Freedoom, LibreQuake, l'usine…).
Elle peut viser un lieu **et** une date : [ESPACE-TEMPS.md](ESPACE-TEMPS.md). Ou un ploxion du xerboxion : [LIEUX.md](LIEUX.md).

| Le geste | |
| --- | --- |
| P | le choix : les derniers univers et les préférés d'abord ; on tape pour chercher, Entrée ouvre, Tab garde en préféré |
| P tenu | la dernière destination, sans rien demander |
| P devant sa faille | la referme. Celle qu'on a dans le dos ne gêne pas : P en ouvre une autre |
| Dans les commandes | la touche se change. « Interactions sociales » était aussi sur P : tant que les deux se gênent, elle passe à Ctrl+P |

- **Une par joueur**, ouverte 30 s. On peut revenir par elle.
- **Où** : à 2 ou 3 m devant soi, là où le sol continue ; sinon elle cherche à côté, en dernier derrière. Nulle part : « Pas la place ici ».
- **Quand** : la fissure court tout de suite, et ne s'écarte que quand l'autre univers est prêt (20 s au plus, puis elle se recoud).
- **Le son** : à l'ouverture et à la fermeture. Aucun au passage.

## Ce qu'elle coûte

| | |
| --- | --- |
| En créatif, ou depuis une scène | rien |
| Sinon | une tablette dans son sac (elle ne s'use pas), et le droit de construire là où l'on est |

Elle ne donne accès à rien de plus que la tablette : mêmes univers, mêmes invitations, mêmes refus.

## Ce que l'hôte peut interdire

Un Minecraft, dans `univers.json` :

```json
"failles": false
"failles": {"interdites": ["minecraft:the_end", {"dimension": "minecraft:overworld", "x": 0, "z": 0, "rayon": 200}], "contour": "-1,0 1,0 1.3,1.2 0,2.6 -1.3,1.2"}
```

`"ouverture": "déchirure"` rend l'ancienne faille, une fente plate qui se déchire.
`interdites` vaut pour ouvrir et pour arriver. `contour` (facultatif) : la forme de toutes ses failles, 3 à 64 points en mètres, sans se croiser. Sans lui, chacune a la sienne, tirée d'une graine : tout le monde voit la même.

Une scène : `--sans-failles`, ou `fn faille` (bibliothèque `scene/`) pour en décider par joueur et par niveau. Un univers qui ne dit rien n'en permet pas.
**Un couloir reste un couloir** : tant qu'il n'est pas fini, on n'en sort pas par une faille ([COULOIR.md](COULOIR.md)).

## Pour écrire un univers dans un autre langage

`bienvenue` porte `"failles": true`. Sans ce champ, la touche répond « Rien ne se déchire ici ».

| Du joueur | |
| --- | --- |
| `faille` {n, lacet, forme} | puis-je en ouvrir une ? `n` : numéro de la demande ; `forme` : son contour, à redire tel quel aux autres (1024 signes). Un trou de ver y écrit `ver:GRAINE[:RAYON]` |
| `faille` {fin: true} | je la referme |

| De l'univers | |
| --- | --- |
| `faille` {n, p, yaw} | oui, là : pied de la faille, tournée vers lui |
| `faille` {n, non} | non, et pourquoi en quelques mots |
| `faille` {de, p, yaw, forme} · {de, fin: true} | celle d'un autre visiteur, pour la dessiner |

L'univers ne dit que **si** et **où** : on ne lui dit jamais vers où elle mène. Quand le joueur y passe, il reçoit `sors` comme d'habitude (pause, sauvegarde). S'il revient par elle, `entre` avec `"porte": "faille"`.

## Dedans

- `scene/Contour` : le contour (texte → points, triangles). `scene/Dechirure` : fissure, éclats, bords, lueur au sol. Les deux n'ont rien de Minecraft.
- `Failles` (serveur) : règles, place, qui en a une. `client/Failles` : la touche, le choix, les sons. `client/Decoupe` : le contour donné à Immersive Portals (facultatif).
- D'une scène à l'autre, le corps ne bouge pas : il reste là où on est entré dans la première. D'une scène vers Minecraft, il y va par une traversée de `Couloirs`.

## Mesures de la déchirure (Hibou, puce graphique intégrée AMD)

De la touche Entrée à une faille passable : 0,6 s vers ou depuis une scène, 0,6 à 1,3 s vers une autre dimension, 1,2 à 4,5 s la première fois. Pendant le film (Minecraft → Freedoom → usine) : 119 à 161 images/s, 1 % le plus lent 35 à 47.

Essais : `scene/essais/faille.py`, `EssaisFaille`, `outils/banc-pc/essai-faille.py` (mc, regles, scenes, retours, film).
