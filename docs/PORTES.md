# Entendre et voir par les portes

Ouvrir soi-même un passage, n'importe où : [FAILLES.md](FAILLES.md).

## 1. Le son (`client/Ecoute`, `scene/Ouie`, `scene/Etouffe`)

Chaque son garde **le monde où il est né**. Dans celui de l'oreille, rien ne change. Dans un autre, il passe par l'ouverture la plus courte : il vient de la porte, sa distance est la longueur du chemin plié, et il est étouffé.

- **À quelle force** (`Ouie`) : tout dans l'ouverture, un tiers à 3 m, un murmure à 5 m, rien au-delà de 16 m. Les aigus tombent plus vite (passe-bas d'OpenAL ; sans lui, c'est seulement plus bas).
- **Au passage, rien ne démarre ni ne s'arrête.** Dans l'ouverture, « par la porte » et « ici » donnent la même direction, la même distance et la même force. Les sons changent seulement de côté ; ceux du monde quitté sortent maintenant de la porte, derrière soi.
- **Porte fermée** : plus d'ouverture, plus de son.
- **Le volume du joueur commande**, catégorie par catégorie : ses réglages s'appliquent avant la porte.
- **Jamais par une porte** : la musique de fond, l'interface, la voix, les sons sans place.
- **Bornes** : 12, 20 ou 32 sons du dehors à la fois selon le profil. Le plus faible cède sa place.
- **Un seul étage** : on entend le monde derrière la porte, pas celui derrière la porte d'après.

| Derrière la porte | D'où viennent les sons |
|---|---|
| Une autre dimension | Immersive Portals envoie déjà ses sons au jeu ; `Ecoute` les place. Son propre « son par portail », posé une fois et jamais étouffé, est coupé. Pluie et ambiance du lieu : jouées ici |
| Un autre serveur | Il **raconte** ses sons (`Bruits`, `/sons`), rejoués dans le décor (`Miroir`) |
| Un univers qui n'est pas Minecraft | La scène a ses propres sources (`Oreille`), qui passent par la même `Ouie` |

**`/sons`** (capacité `sons@1`), signé comme le reste. Demandé deux fois par seconde, seulement si quelqu'un est à moins de 18 blocs de la porte. Réponse : les noms, places, forces et tons de ce qui a sonné à moins de 24 blocs de l'arrivée depuis la dernière demande (48 au plus), s'il pleut, et les morceaux en cours avec leur avance (4 au plus). Aucun enregistrement. On rejoue tout 650 ms plus tard : le rythme reste juste. Un univers sans cette capacité est muet par la porte.

Passer vers un autre serveur (`Bascule`) : les sons du décor deviennent ceux du vrai monde, au même endroit. Un morceau continue sans se couper : le lecteur d'arrivée reprend celui qui joue déjà. Ce que le serveur quitté redit une seconde plus tard et qu'on a déjà entendu n'est pas rejoué.

## 2. Plusieurs portes dans la même vue (`client/Vues`)

Chaque porte en direct est un monde dessiné de plus. Le profil dit combien ; quand l'image ralentit, il en reste la moitié, puis une. **La plus proche reste toujours ouverte.** Les autres gardent leur tourbillon et se rouvrent en approchant.

| | léger | normal | beau |
|---|---|---|---|
| Portes en direct | 3 | 6 | 16 |
| Étages (une porte dans une porte) | 2 | 2 | 3 |
| Sons du dehors | 12 | 20 | 32 |

Vers plusieurs serveurs à la fois : toutes se voient, mais le jeu ne se connecte d'avance qu'à **la plus proche** (`Porte.prochaine`).

## 3. Une porte vue dans une porte

Une porte ouvre sa fenêtre quand quelqu'un est tout près **ou qu'on la voit par une autre porte**. Le serveur fait deux étages, trois portes au plus dans le deuxième, à moins de 24 blocs de l'arrivée. Une porte du deuxième étage n'en ouvre pas d'autres : deux portes face à face s'arrêtent là. Au-delà, le tourbillon.

| A → B → C | |
|---|---|
| B et C sont des dimensions du même serveur | en direct |
| B est un autre serveur, C une de ses dimensions | la vue de C, copiée |
| B et C sont deux autres serveurs | la vue de C, demandée **par B** |
| B est un autre serveur, C est chez nous | le vrai endroit de chez nous |
| B est une dimension, C un univers qui n'est pas Minecraft | en direct |
| B est un autre serveur, C n'est pas Minecraft | tourbillon |
| B n'est pas Minecraft | sa porte montre Minecraft ; les autres portes de là, un tourbillon |

### Qui a le droit de voir quoi

- **Le joueur ne se connecte jamais à C pour regarder**, ni son serveur. A demande à B ; B va chercher la vue chez C avec sa propre clé et dit **pour qui** (`pour` : la clé de A).
- **B** ne répond que pour une porte ouverte, à moins de 24 blocs d'une arrivée que A peut atteindre, vers une dimension qui accepte les visiteurs. Il dit où sont ses portes et leur nom, jamais où elles mènent.
- **C** décide. S'il a scellé A, la réponse est non, même demandée par B. Un univers qui ne connaît pas cette règle (`relais@1`) n'est pas montré.
- C se fie à B pour dire qui regarde. B voit déjà C : il pourrait de toute façon le montrer autrement.
- Une porte de B qui « ramène chez A » ne choisit pas l'endroit : A ne le montre que s'il a là une vraie porte vers B.

**`/vue`** accepte donc `par` (le numéro d'une porte de B) et `pour`, et rend `portes` en plus des blocs.

## 4. Ce que ça coûte

Portable modeste, puce graphique intégrée, 1920 × 1080, tout le modpack, profil léger, le joueur à six mètres. Le serveur tourne sur la même machine.

| Dans la vue | images/s | 1 % le plus lent |
|---|---|---|
| aucune porte | 460 | 217 |
| 1 porte | 227 | 169 |
| 2 portes | 190 | 141 |
| 4 portes, les 3 plus proches en direct (ce que fait le profil léger) | 165 | 103 |
| 4 portes, toutes en direct (la quatrième donne sur une base de 186 machines) | 41 | 26 |
| 1 porte, et une autre dedans (deux étages) | 184 | 145 |

Une porte coûte ce que coûte le monde qu'elle montre : c'est pourquoi leur nombre est compté, et baisse seul si l'image ralentit.

## 5. Essayer

`outils/essais.sh Ouie` · `outils/essai-portes.py` (trois serveurs, droits compris) · `outils/banc-pc/essai-portes.py` (vrai jeu : passages écoutés toutes les 50 ms, images par seconde, films avec le son). `-Dnexus.essai.ecoute=FICHIER` écrit ce qu'on entend ; `-Dnexus.essai.budget=PORTESxÉTAGES` fige le budget.

`outils/banc-pc/essai-sol.py` : le sol d'un autre serveur vu par une porte, biome par biome, puis la même teinte une fois passé. Avec `SOL_BOB=normal`, le voisin a du relief.

**Les couleurs d'un autre serveur.** L'herbe et les feuilles prennent leur couleur dans une image que seul le jeu d'un joueur possède : sur un serveur, `Biome.getGrassColor` rend du noir. `/vue` donne donc le climat de chaque biome (`climats`), et le jeu lit sa propre image ; `teintes` garde une couleur approchée pour les jeux plus anciens. Un vieux serveur qui envoie du noir est montré avec la couleur d'un pré.
