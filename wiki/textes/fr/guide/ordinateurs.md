titre: Les ordinateurs
resume: Une tour à monter soi-même, et un vrai Linux qui tourne dedans.
rang: 10
image: tour-boitier
mots: pc linux portable processeur mémoire disque écran clavier programmer
---
L'écran ne fait pas semblant : c'est la vraie image d'un petit Linux, sur un processeur simulé par le mod.

## Monter la tour

1. Pose un [[tour-boitier]].
2. Visse une [[carte-mere]] dedans.
3. Sur elle : un [[processeur-25]], son [[ventirad]], une barrette de [[memoire-32]].
4. Un [[ssd-64]] dans la baie, une [[alimentation]] en bas, avec du courant.
5. Un [[ecran-24]], un [[clavier-ordi]] et une [[souris-ordi]] en USB-C.
6. Un clic sur la façade.

{{machine ordinateur-complet}}

## Il ne démarre pas ?

Écoute-le.

| Bips | Il manque |
|---|---|
| aucun | le courant |
| 1 | rien, tout va bien |
| 2 | le processeur |
| 3 | la mémoire |
| 4 | le disque |
| 6 | trop d'ordinateurs allumés dans ce monde |

## Ce que chaque pièce change

- Sans ventirad, il chauffe, fume, et ralentit.
- Plus de mémoire : Linux la voit vraiment.
- Une [[carte-graphique]] : une image plus grande.
- Le disque garde tout. Mets-le dans une autre tour : tes fichiers te suivent.

## Quoi en faire

Un bureau avec un terminal, des fichiers, un éditeur. Il y a aussi MicroPython et Lua. Branche une [[prise-usb-c]] sur un bion : la commande `bion` lit son programme et le réécrit.

Avec une [[carte-wifi]] et une grande antenne, il ouvre de vraies pages web, dans ton jeu à toi, après t'avoir demandé.

## Le portable

Le [[portable]] s'ouvre, se ferme et s'emporte. Fermé, il se fige ; rouvert, il reprend où il en était.

{{machine poste-de-travail}}
