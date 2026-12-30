# Frissons

De quoi mettre en scène une peur chez **un seul joueur** : une brume, des sons qui s'éteignent, des pas derrière lui, des êtres d'ailleurs tenus en place, des blocs qu'il est seul à voir autrement. Le mod n'en déclenche aucune et n'en raconte aucune : c'est au code d'un univers.

Rien n'est changé dans le monde : ni bloc, ni objet, ni dégât, ni créature ajoutée. Se taire deux secondes suffit à tout rendre comme avant, même si le serveur s'arrête net.

## Pour le code d'un univers

```java
if (Frissons.reglage(j) == Frissons.Reglage.COUPE) return;      // ce qu'il accepte ; COUPE tant que son jeu n'a rien dit
Frissons.sentir(j, new Frissons.Etat(force, brume, couleur, ferme, coeur, pas, ecart, regards, nappe, nappeV, sons));   // cinq fois par seconde
Frissons.bruit(j, son, 1, new Vec3(0, 0, 5), .5, 1);            // 0 : dans le monde, 1 : derrière lui, 2 : dans sa tête
Frissons.masquer(j, pos, etat); Frissons.demasquer(j);          // 256 blocs au plus
Apparitions.hanter(j);                                          // toutes les secondes : quelqu'un d'ailleurs attend, caché
Apparitions.placer(j, List.of(new Place((byte) 1, ici, .1f, 0)), son, visible);
```

| Champ | Ce que ça fait |
|---|---|
| `force` | 0 à 1, à lire dans un ressenti sous le nom `frisson` |
| `brume`, `couleur` | à combien de blocs on ne voit plus rien (0 : aucune) ; le ciel y passe aussi |
| `ferme` | les paupières |
| `coeur` | le sien, plus vite et plus fort |
| `pas`, `ecart` | quelqu'un marche dans ses traces, à son rythme ; il fait un pas de trop quand on s'arrête et se tait dès qu'on se retourne |
| `regards` | les bêtes tournent la tête vers lui |
| `nappe`, `nappeV` | un fond sonore qui tourne |
| `sons` | ce qui reste de chaque sorte de son du jeu, dans l'ordre de `SoundSource` |

## Des êtres d'ailleurs tenus en place

Une apparition ordinaire se pose où elle peut. `hanter` en garde une cachée, venue d'un vrai jeu voisin, et `placer` dit où sont ses habitants. Quatre modes :

| Mode | |
|---|---|
| 0 | caché (il attend d'être hors du regard pour disparaître) |
| 1 | il guette : il ne change de place que **hors du regard**, et sous le regard plus rien ne bouge |
| 2 | il vient jusque-là en marchant, à `vite` blocs par seconde |
| 3 | il fonce vers le joueur |

`prets(j)` : combien attendent (0 : rien d'allumé ailleurs, prévoir une suite sans eux). `vus(j)` : lesquels il a sous les yeux, un bit chacun ; ni derrière un mur, ni mangés par la brume.

## Les limites, toujours dans le jeu du joueur

- **Son réglage l'emporte** : options du mod, `frissons` (complet, doux, coupé). `/ressentis aucun` et `son_seul` coupent, `reduits` adoucit. Le serveur ne peut pas passer outre.
- Rien ne clignote : brume, paupières et silence glissent, avec une vitesse plafonnée.
- Rien ne dépasse son volume : tout suit le curseur « Ambiance ».
- Un bloc ne se masque que par un autre de **même boîte de choc** : on ne se cogne jamais à ce qu'on ne voit pas.
- Sans nouvelles pendant deux secondes, tout revient.
- Avec un paquet de shaders, la brume est celle du jeu au lieu de la nôtre.

Capacité : `frisson@1`. Bedrock : rien ; ce client ne laisse dessiner ni brume à soi, ni être d'un autre jeu.

Sons : `outils/sons-frisson.py`, calculés, à nous.

Mesures (Ryzen 5 5500U, puce intégrée, 1080p, mods du modpack) : 356 i/s sans rien, 219 au plus fort d'une mise en scène (brume, ressenti et êtres d'ailleurs ensemble). Clignotement sur cinq films entiers : au pire 1,5 éclair par seconde (la règle : 3). Pointe du son : 0,50.
