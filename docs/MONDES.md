# Un monde Minecraft visité sans Minecraft

Un serveur Minecraft (vanille, moddé, ou une partie solo ouverte au multivers) est un univers comme l'usine ou Freedoom : Satisfactory, Godot, une page ou n'importe quel programme qui parle [le protocole](PROTOCOLE.md) y entre, marche, voit les blocs changer, et est vu.
Rien à régler : `/nexus multivers ouvrir` (ou `inviter`) suffit. Même clé, même invitation, mêmes dimensions ouvertes, mêmes sceaux que pour les joueurs Minecraft.

- `/nexus multivers arrivee` : les visiteurs arriveront là où l'on se tient, dans cette dimension. Sinon : au départ du monde. Pris en compte à la prochaine ouverture.
- `/nexus multivers mains rien|ouvrir|batir` : ce que leurs mains peuvent faire. Au départ, rien : ils regardent. « ouvrir » : portes, leviers, boutons. « batir » : casser, et poser de la laine orange. Pris en compte tout de suite.
- `/nexus multivers visites` : combien ils sont, combien de morceaux ont été faits, et ce que ça coûte.

## Comment c'est annoncé

`/etat` gagne la capacité `visite@1` et `visite` : `{"entree":"scene:lien:CLÉ/PASSE","dimensions":[{"id":"scene:overworld","nom":"…"}]}`. Un Minecraft continue d'utiliser l'entrée habituelle (le port du jeu, genre `jeu` de la liaison) ; les autres prennent celle-ci, par le genre `scene`.

## Ce qui part : des morceaux

Un monde ne tient pas dans une scène fixe. Il part par cubes de 16 blocs, du plus près au plus loin, et un cube repart quand un bloc ou sa lumière change. Le visiteur annonce `"cap":{"morceaux":1}` ; sans cela le monde refuse poliment.

`decor.morceaux.matieres` : `[{image?, genre: plein|troue|fondu, lueur?, opacite?, rugueux?}]`. Puis, en binaire, le message **4** (petit-boutiste) :

```
4, numéro u32, puis rien (il n'y a plus rien là) ou, comprimé (zlib) :
  origine 3 × i32, en mètres
  u16 noms : matière u8, rouge, vert, bleu u8, longueur u8, nom (« mekanism/steel_casing »)
  u32 faces de 15 octets : nom u16, sens u8 (0 −x, 1 +x, 2 −y, 3 +y, 4 −z, 5 +z, 6 plante), lumière u8, coins u8 (ombre, 2 bits × 4), d, u0, v0, u1, v1 en 1/256 m
  u16 murs, chacun 6 × u16 en 1/256 m
```

Une face « plante » : deux plans croisés, d et u0, v0 sont le pied, u1 la demi-largeur, v1 la hauteur. Les murs sont ceux du jeu (`getCollisionShape`), mods compris : le visiteur et le serveur font le même pas avec les mêmes boîtes.
`{"t":"corps","immobile":true}` : le sol sous ses pieds n'est pas encore arrivé, il ne bouge pas ; `false` : il peut marcher.

## Ses mains

`{"t":"main","quoi":"ouvrir|casser|poser","regard":[x,y,z]}`. Le visiteur ne dit pas ce qu'il touche : le serveur le cherche, depuis ses yeux, à 4,5 m au plus. Le geste passe par le même chemin que celui d'un joueur, donc par les protections des autres mods. Dans Satisfactory : E, clic gauche, clic droit.

## Les images

Aucune image, aucun modèle, aucun son de Minecraft ou d'un mod ne part. Le serveur lit chez lui les textures de ses mods et n'en garde **qu'une couleur moyenne par face** ; le grain (pierre, bois, feuilles…) est dessiné par nous. Le nom du bloc voyage avec : celui qui a le jeu chez lui pourra poser ses propres images dessus.

## Géométrie, ou image d'un vrai client ?

Mesuré le 27/12/2026 dans le même monde (Mekanism, Farmer's Delight, Naturalist, Another Furniture, Iron Chests).

| | (a) les morceaux, dessinés chez le visiteur | (b) l'image d'un vrai client moddé |
| --- | --- | --- |
| Où ça marche | tout programme qui dessine des triangles | là où Minecraft et les mêmes mods sont installés, avec un compte |
| Avant d'entrer | 0,2 à 0,6 s, puis le décor arrive en 5 à 10 s | 33 s de démarrage |
| Sur la machine du visiteur | 1,7 à 5 Mo reçus en entrant, puis presque rien ; 0,4 à 0,5 ms par image dans Unreal | 2,0 Go de mémoire, 0,9 cœur, 1,4 Go sur le disque |
| Mods | leurs blocs, formes et couleurs | tout, écrans et shaders compris |

On a pris (a) : (b) demande au visiteur le jeu qu'il n'a justement pas.

Dans Unreal, sur DYSNO, 1280×720 hors écran : 115 à 140 images par seconde dans ce monde.

Chez l'hôte (PC, 12 fils) : 0,2 à 0,4 ms par morceau pour copier les blocs sur le fil du jeu, 1 à 2 ms pour faire les faces à côté, environ 4 Ko par morceau, 400 à 440 morceaux en vue.

## Ce qui ne passe pas

- Écrans et menus des machines, et tout ce qu'un mod dessine lui-même (arbres en rotation, contenu des cuves, hologrammes, particules, shaders).
- La forme exacte d'un modèle : on a les boîtes de sa silhouette (`getShape`).
- Un sac : on pose de la laine orange, rien d'autre, et ce qu'on casse tombe par terre. Les coffres et les menus ne s'ouvrent pas.
- Nager et grimper : on marche sur l'eau.
- L'heure du jour est celle de l'arrivée.
- 8 visiteurs à la fois, 7 morceaux à la ronde (`-Dnexus.monde.rayon=`).
