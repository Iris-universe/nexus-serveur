# Passer dans un monde à plat, ou dans un logiciel

Un essai, pour juger à l'œil. Deux univers : `jeux/plat` (`nexus-plat`, un petit jeu de plateforme, images faites ici) et `nexus-logiciel` (un vrai logiciel Linux). Aucun n'est ouvert sur un serveur public.

## L'avis

**Oui, ça passe sans que ça fasse moche.** À garder :

| Pour | Le passage | Pourquoi |
| --- | --- | --- |
| un monde 2D | **on s'aplatit** | par la porte on voit un vrai décor en épaisseur ; en entrant, il perd sa profondeur sous nos yeux. Le plus beau |
| un logiciel, une vidéo, une page | **le cadre grandit** | l'image est déjà plate : elle vient remplir la vue, sans une déformation |

La porte de face est moins belle que celle par le bout : on y tourne le dos au chemin, et le regard doit pivoter avec le personnage.

## Voir le monde par la porte

| Essayé | De face | De biais | De très près | Verdict |
| --- | --- | --- | --- | --- |
| **Des plans décalés** (la tranche a 40 m de fond) | profond | les plans glissent l'un devant l'autre | du ciel et du sol partout | **gardé** pour le monde 2D |
| **Une image derrière la porte** | juste | on voit que c'est un écran | elle finit : il lui faut une lueur tout autour | **gardé** pour le logiciel, où c'est la vérité |
| **La tranche par le côté** | on regarde le chemin de bout en bout | se lit d'un coup | rien à cacher | **gardé** : c'est la porte « par le bout » |

Ce qui faisait laid, et ce qui l'a réglé :

- du vide au bout de la tranche → des haies, des monts à facettes et le vrai ciel de la scène, jamais peint ;
- le ciel changeait de teinte pendant le passage → sa direction se calcule dans la vue peinte ;
- la porte montrait le monde à l'envers par derrière → ses deux faces le montrent à l'endroit ;
- la main et la barre du bas disparaissaient d'un coup → elles s'effacent avec le reste ;
- l'écran d'un logiciel s'arrêtait net → il déborde en lueur et se reflète au sol.

Reste moins beau : le contour de la porte est un peu anguleux de très près, et un logiciel vu presque par la tranche ne montre que sa lueur.

## Le passage

- La touche tenue garde son sens : avancer devient aller à droite tant qu'on ne la lâche pas. Ensuite : gauche, droite, saut, course ; haut ou bas devant une porte la repasse.
- 0,8 s, dit par l'univers (`duree`, de 0,1 à 3) ; `-Dnexus.plat.duree=0.6` chez soi. On peut faire demi-tour en plein milieu.
- **Ressortir par le bout** : la vue repart d'autant plus tôt qu'on court, sinon on franchissait la porte avant qu'elle ait fini, le passage était manqué et on tombait au bout de la tranche (à chaque fois en courant). `outils/scene/banc.sh sortie` : 2720 sorties, marche, course et saut, de 20 à 144 images/s.
- Ni noir, ni chargement, ni son. Le retour est le même film à l'envers.
- **Sans mouvement de caméra** : un fondu d'un quart de seconde, dès que « Effets de distorsion » est à 0 dans Minecraft (ou `-Dnexus.plat.calme=true`).
- Celui resté dehors voit le voyageur, devenu mince, marcher et sauter dans la tranche.

## Un vrai logiciel

`docker build -t nexus-logiciel jeux/plat`, puis :

```bash
jeux/plat/logiciel.sh ouvrir dessin ~/ecran-dessin mtpaint /depart/tableau.png
nexus-logiciel --bureau ~/ecran-dessin --titre "Le dessin"
```

On entre : l'écran remplit la vue, point pour point en 1920 × 1080. La souris et le clavier vont à lui, accents compris. **F12** ramène dehors ; Échap reste au logiciel. Ce qu'on y a fait se voit encore par la porte.

**Enfermé** : un conteneur sans réseau, au disque en lecture seule, sans aucun droit, sous un compte ordinaire, avec mémoire, processus et processeur comptés. Il ne voit ni le bureau ni les fichiers de l'hôte ; son dossier vit en mémoire et disparaît avec lui (il n'y a donc **pas encore d'endroit où enregistrer**).
**À une personne** : la première qui regarde la porte en devient propriétaire (gardé dans `DOSSIER-proprietaire`), ou `--proprietaire`. Les autres ne reçoivent que le rideau. `--partage` : ils voient, sans toucher.
Un conteneur n'est pas une machine virtuelle : pour un logiciel en qui on n'a pas confiance, il en faudrait une.

Le serveur compare l'écran à la dernière image par carrés de 64 points, et n'envoie que ceux qui ont changé.

## Mesures

Portable à puce graphique **intégrée** (Ryzen 5 5500U), vrai Minecraft avec tout le modpack, 1920 × 1080, pendant qu'un film s'enregistre, 28/12/2026. De l'approche au retour :

| | Images par seconde | 1 % les plus lentes | La pire |
| --- | --- | --- | --- |
| On s'aplatit, par le bout | 190 à 253 | 58 à 105 | 36 à 252 ms |
| On s'aplatit, de face | 236 | 92 | 21 ms |
| Le cadre grandit | 174 | 52 | 57 ms |
| Le logiciel, en dessinant | 224 à 234 | 68 à 81 | 22 à 96 ms |
| Tourner autour des portes, dehors | 120 à 194 | 52 à 78 | 23 à 87 ms, un à-coup |

- Deux films sur une vingtaine ont eu un à-coup : 252 ms à un passage, et 1,2 s en découvrant le logiciel juste après le lancement du jeu (refait ensuite : 23 ms). Cause pas trouvée.
- Logiciel : de la souris à l'image, **1 à 29 ms**, l'univers sur le même PC ; de loin, ajouter l'aller-retour du réseau. Une ligne qu'on trace : 25 à 60 images par seconde et 200 à 250 Ko/s au plus ; immobile : rien. Première image : 50 à 80 Ko.
- Lire l'écran prend 1,6 à 2,6 ms, 20 fois par seconde au moins ; le serveur prend 10 % d'un cœur, la boîte 75 Mo.

## Pas fait

- Une vidéo ou un jeu plein écran dans le logiciel : tout change à chaque image, ce serait lourd. Il faudrait un vrai codec.
- Le son du logiciel, le copier-coller, enregistrer un fichier, choisir son logiciel depuis le jeu.
- « É » tapé par le robot arrive en « é » (les autres majuscules passent) : à vérifier avec un vrai clavier.
- Essayé avec un robot, pas à la main ; deux voyageurs, mais un seul vrai Minecraft.

## Refaire les essais

`outils/scene/banc.sh plat …` (sans Minecraft) ; `outils/banc-pc/plat.sh` (pareil, sur le PC d'essai) ; `LEQUEL=plat LOGICIEL="mtpaint /depart/tableau.png" outils/banc-pc/essai-jeu.py lancer …` (vrai jeu : trois portes et le logiciel).

## Dans la scène

`Scene.plat` (donc `plat` dans `bienvenue`) : `p` le milieu, `axe` la droite de l'image, `haut` les mètres visibles de bas en haut, `loin` le recul, `epais` ce qui reste d'épaisseur, `bornes`, `duree`, `portes` {id: {passe: `aplatir` | `grandir`}}, `ecran` {image, l, h, large, haut}.

- Univers → joueur, binaire `6` : n° (u32), largeur, hauteur, combien (u16), puis autant de carrés (x, y, l, h : u16), puis leurs points en RVB, serrés par zlib. Deux images en route au plus.
- Joueur → univers, binaire `5` : la dernière image montrée (u32), puis 8 octets par geste (souris, bouton, molette, touche). Lu seulement s'il est dedans.
