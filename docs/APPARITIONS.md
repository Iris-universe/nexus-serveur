# Apparitions

Voir chez soi ce qui vit ou se dresse **en ce moment** dans un autre univers : un monstre d'un jeu, un joueur d'un autre monde, un bout de terrain. Ni porte ni faille : c'est posé sur le sol d'ici, à la lumière d'ici, derrière ce qui le cache, et ça s'efface.

Le mod n'en déclenche aucune : c'est au code d'un univers de le demander (un objet, un lieu, un moment à lui). Rien d'inventé : un univers éteint ne montre rien.

## Pour le code d'un univers

```java
Apparitions.voir(joueur, .6, false);   // à redire au moins toutes les 2 s ; se taire suffit à tout effacer
Apparitions.CACHES.add("monmod:reserve");   // un monde à ne jamais montrer
```

- `force` (0 à 1) : plus ou moins net ; à partir de 0,6, deux à la fois.
- `doux` : rien d'hostile, aucun jeu de combat, une seule à la fois, plus pâle.
- `peut(j)` : son jeu sait les dessiner. Un jeu plus ancien n'en sait rien, il ne reçoit rien.
- `etat(j)`, `forcer(j, "freedoom")` : pour les commandes et les essais. `-Dnexus.apparitions.dire` : le journal dit où elles sont.
- Un univers voisin peut dire qu'il a besoin de `apparition@1`.

Le joueur garde la main : `/ressentis reduits` enlève l'ondulation, `son_seul` et `aucun` les enlèvent toutes.

## D'où ça vient

| Source | Qui regarde | Ce qu'on voit |
|---|---|---|
| Une scène voisine avec du monde dedans | le jeu du joueur s'y relie, en simple spectateur | ses vrais voyageurs, où ils sont, comme ils marchent |
| Un jeu où chacun a sa partie (`seul`) | un **sosie** (`scene/Sosie`) entre dans une partie neuve, trouve un habitant, le réveille, puis fait les pas du joueur | les vrais monstres du jeu, que le jeu fait vivre lui-même |
| Une scène sans habitant | spectateur | ses machines, dans une bulle de cinq mètres |
| Un autre monde de ce serveur | le serveur envoie les êtres (dix fois par seconde) et les blocs (une fois par seconde s'ils changent) | d'abord un joueur ; sinon une bête, ou un coin varié à moins de cinq blocs |

Le sosie est là parce qu'une partie sans personne attend : rien n'y bougerait. Il marche deux pas et demi devant le joueur, donc ce qui l'attaque s'arrête sous nos yeux. Il trouve son chemin avec la vraie physique du lieu : `Sentier` sur un plan de salles, `Marche` dans un arbre de murs (elle essaie les pas un à un).

Le serveur n'écrit rien et ne fabrique aucun terrain : seuls des chunks déjà entiers sur le disque se réveillent, le temps d'une apparition.

## Un seul moteur

Tout est dessiné par le moteur de scène (`scene/`), y compris ce qui vient de Minecraft :

- `client/Empreinte` : un `MultiBufferSource` qui prend au vol les faces que Minecraft allait dessiner, avec leur vraie texture. Modèles, armures, animations : ceux du jeu, rien n'est refait.
- `scene/Copie` : ces faces, rangées par image, dessinées par nous. Aucune classe de Minecraft dedans.
- `scene/Couche` : une image à part (couleur et profondeur), posée d'un coup sur celle du jeu. C'est ce qui permet le fondu d'un bloc, sans voir à travers les membres, et le décor d'ici devant.
- `Peintre.apparaitre` : une scène sans son décor ni ses lampes ; `uIci` est la lumière d'ici, `uBulle` l'endroit où ça s'effrite.

Aucun choc, aucun dégât, aucune entité ajoutée au monde, aucun bloc changé.

## Mesures

Ryzen 5 5500U, puce intégrée, 1080p, même séance, mods du modpack : 265 i/s sans rien ; 136 (monstres), 131 (machines), 149 (blocs et bêtes) pendant une apparition, effet d'écran du ressenti compris. Clignotement : au pire 2 changements de lumière par seconde (la règle : 3 éclairs).

Premier regard sur une scène : le temps de la charger (jusqu'à une quinzaine de secondes). Ensuite, Freedoom se montre en 3 s, LibreQuake en 5 à 7 s. Une recherche trop longue n'en retient pas une autre.

## Limites

- Les mondes d'**un autre serveur Minecraft** ne se montrent pas encore : il faudrait que les serveurs se parlent de leurs êtres (la vue des portes ne porte que des blocs).
- Un coffre, une cloche, un panneau (blocs dessinés à part par le jeu) manquent dans un morceau de terrain ; les bêtes d'un autre monde sont muettes.
- Quelques gestes propres à une bête (une aile, une oreille) ne suivent pas ; sa marche, sa tête, sa tenue, ses coups, si.
- Bedrock : rien. Son client ne laisse pas dessiner un moteur à nous.

## Essais

`EssaisApparitions` (ce qui part arrive tel quel, un jeu ancien ne reçoit rien) ; `outils/scene/banc.sh apparition seul PREFIXE 10` avec `ADRESSE=` un jeu allumé : le sosie et le dessin sans Minecraft.
