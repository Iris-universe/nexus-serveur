# Traverser un univers comme un couloir

On entre par une porte de Minecraft (A), on traverse un autre univers (un niveau de Freedoom, l'usine…), on ressort par une autre porte (B), ailleurs : plus loin, dans une autre dimension, sur un autre serveur.
L'hôte peut l'imposer : pas de B sans avoir traversé.

## Régler (opérateur)

On se met là où sera chaque porte, tourné comme marchera celui qui la passe.

```
/nexus couloir donjon entree freedoom couloir       à A : quel univers, et par quelle porte de cet univers on y entre
/nexus couloir donjon sortie sortie                 à B : par quelle porte de cet univers on en ressort
/nexus couloir donjon oblige false                  facultatif : on peut passer sans finir (vrai au départ)
/nexus couloir donjon retour true                   facultatif : on peut aussi aller de B à A
/nexus couloir donjon fermer · /nexus couloir liste
```
Deux nombres après `entree …` ou `sortie …` font une porte rectangulaire de cette largeur et de cette hauteur ; sans eux, l'ovale.
B sur un autre serveur : `/nexus couloir donjon ailleurs UNIVERS DIMENSION X Y Z LACET sortie`, tapé à A.
Deux couloirs à la suite : l'entrée du deuxième se pose à la sortie du premier (pas encore essayé).

## Qui fait quoi

1. Le jeu du joueur passe la porte A. Le serveur Minecraft donne un numéro à cette traversée, et le jeu le porte à l'univers (`passage`).
2. L'univers dit « ouverte » quand c'est fait : fin du niveau, clé trouvée, ou tout de suite s'il suffit d'atteindre la porte.
3. Le corps, que personne ne voit, passe alors de A à B. Le terrain de B se charge pendant que le joueur joue encore, et la porte de sortie montre le vrai B.
4. Le joueur franchit la sortie : l'image ne change pas. L'univers finit de jouer ses derniers pas, regarde s'il est bien au cadre, et dit « franchie ». Le corps est libre.

« Ouverte » et « franchie » sont signées par l'univers avec la clé qu'il partage avec ce serveur, pour ce numéro-là, cette porte-là, et valables deux minutes. Le jeu du joueur les porte sans pouvoir les écrire. Un numéro ne sert qu'une fois.

| Il arrive | Où l'on se retrouve |
| --- | --- |
| Échap, porte A repassée, univers éteint ou muet | à A (écran noir le temps que le corps revienne, jamais une vue de B) |
| Jeu fermé, serveur arrêté ou tué | à A : la sauvegarde du joueur porte une note qui le dit |
| `/kill` | ramené à A, puis il y meurt : son sac tombe à A |
| « Franchie » n'arrive pas en 8 secondes | à A |
| B est sur un autre serveur qui ne répond plus | à A |

L'inventaire ne bouge jamais : il reste sur le corps. Vers un autre serveur, c'est la règle habituelle, chacun garde le sien.
Entre les deux, le corps ne prend rien, ne pose rien, ne frappe pas, et le serveur le remet en place s'il bouge.

## Contourner

Quand le couloir est obligé, aucune autre porte (tablette, simple, d'un autre serveur) ne s'ouvre à moins de 24 blocs de B. Restent :

- **Marcher jusqu'à B**, s'il n'est pas fermé : l'hôte met des murs, ou choisit une dimension à part.
- **Une porte de tablette plus loin** dans la même dimension, puis à pied. Pour l'empêcher, dans `univers.json` : `"acces": {"ma:dimension": {"entrer": ["couloir"]}}`. Cette dimension ne s'atteint alors que par un couloir ; c'est aussi le réglage à mettre chez l'autre serveur.
- **Un lit ou une ancre** posés à B : on y réapparaît.
- **Faire finir le niveau par un ami** : le numéro peut se donner. L'univers sait que quelqu'un a fini, pas qui tenait la souris.
- Un opérateur se téléporte où il veut.

## Pour un univers

Dans `scene/`, trois fonctions, toutes facultatives (`serveur.rs`) :

| | |
| --- | --- |
| `ouverte(qui, porte, corps)` | cette porte de sortie est-elle ouverte pour lui ? Vrai par défaut : il suffit de l'atteindre |
| `franchie(qui, porte)` | il est ressorti ; Freedoom remet le niveau au début |
| `entrer(porte)` | par quelles sortes de portes on entre ici : `simple`, `tablette`, `couloir` |

Freedoom : portes `couloir` et `sortie`, niveau choisi par `--couloir N` (1 à 9). La sortie est devant l'interrupteur de fin. Une fois le niveau fini, les monstres disparaissent, plus rien ne bouge, et la porte s'ouvre. La partie d'un couloir est à part de celle de la porte « seul » ; partir par Échap la garde.

## Essais

`scene/essais/couloir.py USINE [FREEDOOM]` : le côté univers, signatures et refus, sans Minecraft (10 s).
`outils/banc-pc/essai-couloir.py` : le vrai jeu, le niveau joué d'un bout à l'autre, le retour, un autre serveur, le jeu ou le serveur tué en route, la vidéo.

## Limites

- On ne voit pas A et B en même temps : quand le corps est à B, l'entrée ne montre plus rien si l'on se retourne.
- Un couloir ne donne pas directement dans un autre univers sans Minecraft : il faut quelques pas de Minecraft entre les deux.
- Dans les deux sens, il faut que le niveau se traverse aussi à l'envers : le premier de Freedoom, oui (un ascenseur à appeler) ; les autres n'ont pas été essayés.
- La sortie des niveaux 2 à 9 de Freedoom est placée par calcul ; seul le premier a été joué d'un bout à l'autre.
- Sans Immersive Portals, changer de dimension pendant la traversée n'a pas été essayé.
