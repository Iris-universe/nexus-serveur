# Le contrat, version 1

Trois idées, dans cet ordre :
1. **Le serveur commande, le jeu exécute.** Le mod est le même pour tout le monde ; il ne connaît que des *mécaniques*. Tout ce qui
   est propre à un monde (ses pièces, ses règles, ses dimensions) est dans un **univers**, envoyé par le serveur à l'entrée.
2. **Un univers est un dossier git.** On le clone, on en inclut un morceau, on en copie un bout.
3. **Ce qui voyage garde son apparence ; l'univers d'arrivée décide de ce que ça fait.** Rien ne se perd, rien ne se copie.

État : ✅ fait · 🔨 en cours · 💭 prévu, pas construit. Ce fichier change dans la même PR que le code.

## 1. Un univers ✅
```
univers.json      id, nom, contrat: 1, licence, admins, requis / facultatif (capacités), inclus, dimensions, acces, arrivees
pieces/ID.json    une pièce : nom, etat, mm, etiquettes, apparence, effets
mobs/ID.json      un mob : apparence, taille, vie, comportement, étiquettes
shaders/NOM.glsl  un shader : « Le rendu d'un univers », plus bas ; `rendus` dans univers.json, `shader` dans une pièce ou un mob
data/…            un datapack ordinaire du jeu, toujours actif : recettes, dimensions, structures, butin
```
- Le nom complet est `univers:piece` (`neant:eclat`). Jamais de nom court entre deux univers. `nexus` désigne le mod : un univers ne peut pas prendre cet id, ni `minecraft`.
- Le monde sauvegardé, les clés et les adresses des serveurs ne sont **jamais** dans l'univers.
- **Cloner** : `git clone`, on change l'id, on lance. **Inclure** : `inclus` donne le dépôt, le commit exact et les pièces voulues ;
  `outils/univers.py verrouiller` les copie dans `inclus/` avec leur empreinte. Une mise à jour est un changement de commit, relu comme un autre.
  La pièce garde son nom d'origine : `atelier:balise` reste elle-même partout. **Copier** : la pièce prend le nom de l'univers et note `origine` (univers, commit, licence).
- JSON et pas TOML : c'est déjà le format des datapacks, et une seule façon d'écrire suffit.

## 2. Une pièce sans toucher au mod ✅
- Le mod n'enregistre qu'**un** objet générique, `nexus:piece`, et **un** corps générique, `nexus:corps`. L'identité est une donnée.
  Raison : NeoForge refuse un joueur à qui manque un objet enregistré ; un objet par pièce forcerait tout le monde à changer de mod à chaque idée.
- **Voir à travers une porte** : `Fenetre` pose deux portails d'Immersive Portals (Apache-2.0, facultatif) dans la porte : ovales pour la tablette, tout le rectangle pour un cadre, seulement près d'un joueur.
  Ils montrent sans laisser passer : le passage reste à `Porte` et à ses règles d'accès. Un joueur passe par `PortalAPI.teleportEntity`, sans écran de chargement.
  Vers une autre machine : un décor recopié (`Miroir`). Sans ce mod : le tourbillon et le chemin normal.
- **Se monter** (`montage@1`) : une pièce déclare ses `prises` (par où elle s'accroche) et ses `accroches` (ce qui s'accroche à elle), en mm.
  Une prise va sur une accroche du même `type`, face contre face, au mm près. Le mod ne connaît aucune pièce : c'est la liste qui décide.
  `"prises": [{"type": "vis-128", "ou": [56, 23, 56], "vers": "haut"}]` (`vers` : nord, sud, est, ouest, haut, bas). 32 de chaque au plus.
  `"creux": true` : une frame, ce qu'on monte dessus part avec elle. `"fait": "cubion"` : deux exemplaires montés ensemble deviennent cette pièce.
  Pour monter dans les deux sens, un joint a deux noms (`vis-128` / `dos-128`). Le serveur refuse une place qu'aucune accroche ne prévoit.
- `"detail"` (facultatif) : une forme plus fine, seulement pour la pièce en main ; `boites` reste légère pour le décor.
- Les pièces du cubion et leurs accroches sortent des vrais plans : `outils/pieces-cubion.py`.
- Une **apparence** est une liste de boîtes colorées en millimètres (256 au plus, 24 Ko au plus). Elle est nommée par son empreinte sha-256 :
  le jeu la demande une fois et la vérifie. Aucune image ni aucun code ne vient d'un univers. Vrais maillages : 💭 `apparence@2`.
- Un **effet** est `quand` (`utiliser`, `toucher`, `signal`) + une liste d'actions connues du mod (son, particules, effet de potion, signal, poussée).
- Les bions de la 0.1 à la 0.3 restent des objets du mod pour ne pas casser les mondes. Les nouveaux passent par ici ; les anciens suivront.

## 3. Les règles
| | Pour | Contre | |
|---|---|---|---|
| Données (`effets`) | lisibles, aucune faille, pas de coût | limitées aux actions du mod | **v1** |
| KubeJS (LGPL, 2,3 Mo) | puissant, connu | pensé pour le propriétaire du serveur : pas de limite de temps par script | écarté |
| WASM avec Chicory (Apache-2.0, Java pur) | vrai bac à sable, mémoire bornée, marche avec les ploxions en Rust | pas lisible dans une PR sans sa source ; coupure du temps à construire | 💭 `script@1` |
| Un .jar par univers | tout | a tous les droits sur la machine, et chaque joueur doit l'installer | seulement une capacité, par PR sur le mod |

On commence par les données : quand une action manque, on l'ajoute au mod, et **tous** les univers l'ont.

## 4. Les capacités 🔨
- Une mécanique a un nom et un numéro : `piece@1`, `corps@1`, `porte@1`, `tuyau@1`… Un univers liste celles qu'il exige (`requis`) et celles dont il peut se passer (`facultatif`).
- `requis` absent : le serveur ne démarre pas l'univers et dit lequel manque. Joueur trop ancien : refus à l'entrée avec la version à prendre.
- Changement qui casse = nouveau numéro (`piece@2`) ; l'ancien reste au moins une version.
- Pour passer d'un serveur à l'autre, les capacités sont comparées **avant** le départ : on ne se retrouve jamais entre deux.

## 5. Un voyageur ✅
D'un univers à l'autre passent les joueurs, sans leurs affaires, et les bêtes qui ne portent rien (`Voyage.libre` : ni main, ni selle, ni coffre, ni bloc, ni passager). **Chaque univers garde ses objets** : ce qui n'a pas le droit de passer rebondit sur la porte. Entre les dimensions d'un même univers, tout passe comme avant, objets compris.

Passeport : `id` d'origine, univers et commit d'origine, nom, étiquettes, apparence, et **les données d'origine telles quelles**, que personne ne modifie.
À l'arrivée d'une bête (et pour les objets, d'une dimension incluse à l'autre), dans l'ordre : l'univers est son univers d'origine → il redevient exactement lui-même · une règle `arrivees` par id · une règle par étiquette ·
l'univers connaît cette pièce (jeu de base ou incluse) → elle marche · sinon **souvenir** (objet : on le garde, on le pose, il ne fait rien) ou **corps paisible** (mob).
Une règle change le comportement, jamais le passeport.

**Ni perte ni copie**, entre deux serveurs :
1. départ : contrôle de l'accès, puis le voyageur est écrit sur le disque avec un numéro unique, **ensuite** retiré du monde ;
2. l'arrivée écrit le numéro sur son disque avant de le faire apparaître ; le même numéro reçu deux fois ne donne qu'un voyageur ;
3. le départ n'efface qu'après la réponse. Pas de réponse : il réessaie. Refus : le voyageur réapparaît où il était.

Après un plantage, un monde peut revenir à sa dernière sauvegarde : le journal des départs fait disparaître l'original qui reviendrait, le journal des arrivées
refait apparaître celui qui manque. Vérifié par `outils/essai-voyage.py` : deux serveurs, réponse perdue, les deux tués en plein passage, destination éteinte.
L'arrivée refuse aussi un objet ou une bête chargée (409), au cas où l'autre serveur aurait une version trafiquée.

**Passer d'un serveur à l'autre sans écran** (`client/Bascule`, `mixin/`) :
- **À l'approche** (24 blocs), le serveur dit au jeu où mène la porte (`Approche`). Il y ouvre une deuxième connexion, fait contrôles et configuration, et s'arrête sur le seuil (`Porche`). Il s'éloigne : 6 s après, elle est lâchée.
- **À la traversée**, le joueur part avec `Partir` et un petit **billet** signé par l'univers qu'il quitte (deux minutes, à son nom) : par quelle porte, vers où, à quelle place. Son jeu le présente sur le seuil (`Franchir`). Rien d'autre à préparer ni à transporter, aucun échange entre les deux serveurs.
- **Aucune image arrêtée** : le monde d'ici continue d'être joué **et dessiné** pendant que l'autre se construit à côté. `Monde` range une partie entière (monde, joueur, dessin des terrains, caméra, listes d'Immersive Portals) et l'échange avec celle du jeu ; `Monde.avec` y travaille quelques millisecondes puis la repose.
  - À chaque image, un quart de sa durée (2 à 8 ms) sert à lire les messages de l'autre serveur, un par un, puis à préparer ses terrains sans les dessiner (`Bascule.construire`, `viser`). Un message ne se coupe pas : le plus gros fait la pire image. Ce qui se verrait trop tôt (discussion, titres, écrans) attend l'échange.
  - Quand les terrains autour de lui sont prêts (`pret` : moins on en a, plus on attend, jamais d'image figée), l'échange se fait entre deux images, en quelques millisecondes : position relative, élan et regard gardés. Il naît directement à la bonne place (`Passager.situer`).
  - **Une image dessinée de force ne compte pas** (`Bascule.forcer`, `JeuMixin`) : en changeant de dimension, Minecraft dessine l'écran d'attente au milieu de la lecture du message. Lire la suite de la file à ce moment-là mettait le joueur et le jeu dans deux mondes différents (plantage). Essai : `outils/essai-etranger.py file`, qui tient la file huit secondes (`-Dnexus.essai.file=8000`).
  - L'ancien monde se défait ensuite, un morceau par image. Deux dessins de terrains servent à tour de rôle, et les tampons d'envoi de Sodium passent d'un monde à l'autre (`Tampons`).
  - Pendant ces quelques millisecondes, `Minecraft.player` et `level` sont ceux de l'autre monde, et le joueur peut manquer : rien d'autre que le fil du jeu ne doit les lire (`Greffe` corrige Immersive Portals, qui le faisait).
  - Si le monde quitté tombe pendant la construction, on finit d'entrer dans l'autre. S'il tombe, là ou pendant la visite, ses réglages restent chargés (`ArretMixin`) : ils servent encore là où il est. Pendant ce temps le joueur est déjà dans le décor copié d'en face (`Miroir`), donc l'attente se voit peu.
  - **Les listes de l'autre univers** (biomes, sorts, dimensions…) se lisent sur un fil à part dès qu'on est sur le seuil (`Bascule.listes`, `ListesMixin`). Le jeu les lisait d'un coup sur le fil du dessin, une fois la porte passée.
- **Jusqu'à l'échange**, il est encore ici dans un décor : jeter, ramasser, frapper, poser et ouvrir ne font rien, et rien ne le touche. Son inventaire d'ici n'a pas bougé ; un raté ou un plantage n'a donc rien à lui rendre.
- **Le ciel et la lumière glissent** en 1,5 s (`client/Fondu`) : l'ancien ciel est photographié dans six directions pendant la construction, une par image, puis s'efface sur le nouveau. Brouillard, table de lumière et shader d'univers se mélangent. Avec un shaderpack d'Iris, le ciel ne se fond pas, le reste oui.
- **Son monde solo tourne derrière** (`Seuil.derriere`) et reste ouvert au multivers ; il se ferme quand on quitte pour de bon. Il partage les listes statiques du jeu avec la partie en cours : registres, étiquettes, réglages et données de l'autre serveur ne les remplacent pas (`RegistresMixin`, `EtiquettesMixin`, `ReglagesMixin`, `DonneesMixin`).
- **Si ça rate** : refus, silence de 15 s ou coupure, il reste ou rentre chez lui (`Rate`, `coupe`), où son inventaire l'attend.
- **Mesurer** : `Fluidite` relève la durée de chaque image de l'approche à deux secondes après l'arrivée, et en jeu normal juste avant. Chaque passage l'écrit en une ligne dans `logs/latest.log` (« Passage chez … images du passage : pire N ms, … | jeu normal juste avant : … »), avec le plus long morceau de travail. Pour chaque image de plus de 150 ms il dit où est passé le temps : processeur de ce fil, ramasse-miettes, et sous Linux attente d'un processeur et temps volé par l'hébergeur. `Veilleur` écrit où le serveur (1 s) ou l'image (100 ms) était arrêté. Essais : `outils/essai-passage.py` (solo ↔ serveur, porte coupée ou fermée, demi-tour, renvoyé, monde solo tombé, jeu tué ; `mesurer` : plusieurs allers-retours et leur résumé), `outils/essai-visite.py` (serveur à serveur).

### Chaque univers garde ton inventaire (`Passager`) ✅
Inventaire, armure, coffre de l'Ender, expérience, vie, faim, effets : ils restent **dans l'univers où ils sont**, dans la sauvegarde ordinaire du joueur. On revient, on les retrouve. Les dimensions d'un même univers ont le même inventaire. La règle est la même pour un serveur, un voisin de `voisins.json` ou un invité par le multivers.
- **Jamais venu** : les mains vides, ou ce que l'univers donne : `"depart": [{"id": "minecraft:bread", "count": 3}]` dans `univers.json` (36 piles au plus, écrites comme dans `/give`, avec `components` si besoin). Une seule fois par joueur.
- **Pourquoi** : on peut visiter un univers qui n'a rien à voir, avec ses propres objets et ses propres règles. Un sac commun obligeait à tout traduire, à tout compter et à se méfier de tout.
- **Entre deux versions** : la capacité `chacun@1` dit qu'un univers suit cette règle. Un univers resté avant la 0.73 se voit toujours à travers la porte, mais on n'y passe pas : aucun des deux ne peut donc copier un sac.
- Essais : `EssaisSac`, `outils/essai-chacun.py` (un vrai jeu : passer, mourir, serveur gelé ou tué, monde effacé).

**L'ancien sac commun (avant la 0.73, `Anciens`, `Sac`)** se retrouve une seule fois, dans **l'univers où le joueur était en dernier**. Partout ailleurs, il n'y avait qu'une copie : elle est retirée.
- Qui le dit : le fichier de son jeu (`nexus/sacs/JOUEUR.sac`, signé par le dernier univers qui l'a écrit) ; sans lui, la sauvegarde d'ici (parti par une porte, ou non). Les voisins allumés sont interrogés (`/ancien`, 4 s au plus, pendant lesquelles il ne peut rien ranger ni jeter).
- Une fois pris, l'univers le note et le jeu aussi (`JOUEUR.pris`) : ni un redémarrage, ni un vieux fichier, ni un deuxième ordinateur ne le redonnent.
- `/ancien-sac` : où il est resté. `/ancien-sac ici` : cet univers-là n'existe plus, le prendre ici. Refusé s'il est allumé ou s'il l'a déjà rendu.
- Ce qui est retiré ou repris est d'abord écrit dans `nexus_voyages/anciens-sacs/`, dans le monde. Si ça ne s'écrit pas, rien n'est touché.
- Limite : un univers éteint ne peut pas dire qu'il a déjà rendu le sac. Avec `/ancien-sac ici` depuis un ordinateur qui l'ignore aussi, il peut exister deux fois ; le journal du serveur le note.
- Essais : `outils/essai-chacun.py ici|ailleurs|passage|arrivee|disparu|machines ANCIEN.jar`.

**Le sac partagé n'est pas perdu** : tout son code (parts, comptes, numéros d'objets, sceau par objet) est au tag `v0.71.0` et sur la branche `garde/sac-partage`. Il a été retiré plutôt qu'éteint par un réglage : il touchait chaque clic d'inventaire et chaque sauvegarde.

## 6. Les portes et l’accès ✅
- Adresse : `univers / dimension / x y z / moment`. `moment` est réservé : une version passée d'un univers (commit + sauvegarde) ouverte en lecture seule 💭.
- **Le cadre d'un portail** (`Cadre`, bloc `nexus:anneau`) : un rectangle de blocs pleins, passage de 1 × 2 à 8 × 8, dans les deux orientations, coins facultatifs. Tout suit la surface : sa réserve = w × h / 9 de celle d'un 3 × 3 (8 kJ, 8 s à 1000 W). En face, le double a la même taille, ou réduite s'il n'y a pas la place.
- **Où l'on arrive** (`Porte.sure`) : une adresse sans hauteur glisse, au moment où on la choisit, jusqu'à la colonne la plus proche où l'on tient debout : un sol, et à quatre pas autour (deux si rien de mieux) ni lave ni chute de plus de dix blocs (48 blocs au plus, sinon c'est refusé avec une phrase). Avant, la récompense du dernier contrat s'ouvrait au-dessus d'une mer de lave. Une hauteur choisie se respecte. Les failles et l'arrivée depuis un autre univers gardent la colonne exacte.
- **Choisir, puis charger, puis passer** (avant la 0.84 : charger, puis choisir). Sans destination, le cadre ne prend rien au réseau. Dès qu'on en choisit une, il se charge pour elle, prépare l'autre côté, et s'ouvre seul quand **les deux** sont prêts.
  - *Refusée ou éteinte* : dit au moment du choix, avant de prendre du courant. Si elle s'éteint pendant la charge, le cadre s'arrête, garde son énergie, et reprend quand elle revient.
  - *Changer d'avis* : l'énergie reste, seule la préparation recommence. *Annuler* (pupitre, `fermer`) : pareil, et tout ce qui était préparé est lâché.
  - *Coupure* : il vacille, reprend où il en était ; après 30 s il lâche la préparation, jamais l'énergie.
  - *Bouton, badge, radio, programme* : la dernière destination choisie. Rappuyer pendant la charge ne change rien.
  - *Posé avant la 0.84* : il garde sa réserve (ramenée au nouveau maximum) et sa destination.
- **La préparation** (`Preparation`, « où en est ce joueur pour cette porte », de 0 à 1) : la vraie porte est déjà dans le cadre, fermée (`Porte.prepare`), derrière un voile (`client/Voile`). Elle va donc chercher tout ce qu'une porte ouverte va chercher, par les mêmes chemins : terrain des deux côtés, vue, apparences, connexion à l'autre serveur, entrée d'une scène. Chaque joueur proche prépare pour lui ; celui qui arrive plus tard aussi.
  - Attente bornée une fois chargé : 5 s pour le jeu d'un joueur lent (il n'arrête pas les autres, sa vue se complète ensuite), 10 s pour le terrain d'en face.
  - Un jeu d'une version d'avant ne fait attendre personne.
  - La tablette fait pareil pendant que sa porte grandit : 0,7 s, 3 s au plus.
  - Mesures : `outils/banc-pc/essai-charge.py`, avec un réseau lent (`lenteur.py`).
- **Ses connecteurs** : chaque bloc du cadre est aussi un bloc à bions, avec une pièce fixe `cadre_portail` qui porte le connecteur commun sur ses six faces. Aucune règle propre : une batterie ou un bion secteur le nourrit, un signal qui commence (bouton, badge, radio, programme) l'ouvre ou le ferme, une matrice montre où il mène. En charge, le même dessin se remplit de bas en haut. Programmes : `PORTAIL`, `SI_PORTAIL` (ouvert, fermé, chargé, se charge, attend l'autre côté, où il va), et les événements ouvert, fermé, passé, prêt (`PORTAIL_PRET` : juste avant de s'ouvrir). Un câble s'accroche droit dessus. Le pupitre est une option.
- **Sans courant** il vacille 30 s avant de se fermer ; le courant revenu, il se recharge et se rouvre seul si personne ne l'avait fermé.
- **Avant la 0.31** le portail vivait dans son pupitre : `Portail.ancien` et `reveiller` le passent au cadre (douze segments autour de 3 × 3, c'est déjà un cadre).
- **Portail électrique** (`Portail`, sorte `simple`) : le cadre est un nœud de `Courant`, donc il décide même là où rien n'est chargé ; la porte et son double ne font que le suivre. Vers une autre machine, il redit toutes les 10 s qu'il tient (bail de 60 s) ; sans nouvelles, le double se ferme.
- Deux sortes de porte : `simple` et `tablette`. Chaque dimension dit lesquelles marchent, **séparément pour entrer et pour sortir** :
  `"acces": {"neant:neant": {"entrer": ["tablette"], "sortir": ["tablette"]}}`. Sans règle, les deux marchent.
- Le Néant : la tablette seulement, dans les deux sens. Une porte simple posée là-bas ne s'allume pas.
- **Précharger pendant l'ouverture** : près d'une porte vers une autre machine, le jeu reçoit déjà les apparences de ses pièces, vérifiées par leur empreinte. Des données seulement, jamais du code.
- Le contrôle est fait par le serveur de départ **et** par celui d'arrivée, pour les joueurs, les mobs, et pour les autres chemins
  (portails du Nether et de l'End, mods de téléportation, lit et mort : on réapparaît dans la dimension). Un opérateur peut toujours sortir quelqu'un.

## 7. Entre deux serveurs ✅
- HTTP signé (HMAC-SHA256, heure et numéro unique) avec une clé par paire de serveurs, gardée hors de git. Messages bornés à 256 Ko.
- Un voisin ajouté à la liste est ouvert comme les autres : joueurs et bêtes passent, chaque univers garde ses objets (§5). Un sceau le tient dehors comme les autres.
- L'inventaire d'un joueur ne passe jamais par ce courrier. `/ancien` sert seulement à retrouver le sac commun d'avant la 0.73.
- **Voir à travers une porte vers une autre machine** (`Miroir`) : l'autre serveur envoie les blocs autour de l'arrivée (57 × 57 × 37), recopiés dans une dimension cachée où personne n'entre ; la fenêtre donne dessus. Rafraîchi toutes les 10 s, seuls les blocs changés bougent. Le terrain demandé est chargé en tâche de fond des deux côtés : la vue attend, jamais les joueurs. Ni joueurs, ni mobs, ni pièces d'univers : c'est un décor. Ses portes ouvertes y sont, et on l'entend.
- **Le son par une porte, plusieurs portes à la fois, une porte dans une porte** : [PORTES.md](PORTES.md).

## 8. Proposer une PR
La question à se poser : *un deuxième univers peut-il s'en servir sans écrire de Java ?* Si oui, c'est une mécanique, elle va dans le mod. Sinon, c'est une
fonctionnalité, elle va dans un univers. Une mécanique arrive avec ses réglages en données, un essai automatique, et sa ligne ici.

## Qui accepte quoi
| | Qui accepte les PR | Ce que ça touche |
|---|---|---|
| Le mod commun (ce dépôt) | Iris-universe | tout le monde : une mécanique ou une capacité de plus |
| Un univers (son propre dépôt) | **ses** admins, listés dans `admins` de son `univers.json` | seulement ses dimensions, ses pièces, ses règles |

Un univers n'attend personne : ses admins acceptent la PR, vérifient (`univers.py verifier`), la posent chez eux (`univers.py poser`, `/nexus recharger`).
Le mod et les autres univers ne changent pas. Ceux qui l'incluent restent à leur commit jusqu'à ce que *leurs* admins en choisissent un autre.
Il manque une action ou une capacité ? C'est une PR sur le mod commun, d'abord ; l'univers la met ensuite dans `requis`.

## Écarté
- **Un objet du jeu par pièce** : chaque idée obligerait chaque joueur à changer de mod.
- **Traduire tous les mods des autres** : chaque univers garde ses objets, il n'y a donc rien à traduire.
- **Fusionner deux mondes comme git** : on partage la recette d'un monde, pas ses blocs. Deux sauvegardes modifiées ne se fusionnent pas proprement.
- **Suivre la dernière version d'un univers inclus** : un inconnu changerait ton monde pendant la nuit. Toujours un commit exact.

## Envoyer, et remettre à l'origine (`Envoi`, `Remise`, `Terrain`, `Deplacement`)

Deux capacités, `envoi@1` et `remise@1`. Le mod sait faire ; l'univers dit avec quelle pièce, vers où, et pour qui.
- **Un outil** : `"outil": true` dans une pièce, et `"quand": "viser"`. Ce qu'il vise est cherché par le serveur. `{"action": "envoyer", "vers": "neant:neant", "portee": 8, "joueurs": "non|admin|oui"}` (`non` par défaut).
- **Un appareil posé** : `{"action": "remise", "vers": …, "rayon": 8, "max": 32, "secondes": 10, "droit": "admin|tous", "zones": 64, "blocs": 400000}`. `max` ne dépasse pas 48. Une seule remise à la fois.
- **Endroits protégés** : `"protege": [{"dimension": …, "de": [x,y,z], "a": [x,y,z]}]` dans `univers.json`. Ni outil ni remise n'y touche.
- L'envoi suit les règles d'accès comme une tablette. Vers un autre univers, seule une bête qui ne porte rien passe.

**Tout ou rien.** L'état d'avant et l'état voulu des deux côtés sont écrits sur le disque (`nexus_deplacements/N.nbt`) avant de toucher au monde. Après un plantage, tout est refait en entier au démarrage ; les deux endroits sont fermés pendant l'onde, donc refaire ne copie rien. Fini, le fichier devient `N.fait` : les 30 derniers s'annulent. L'annulation ramène ce qui est vraiment là-bas : ce qui a été pris n'est pas recréé.

**Le terrain d'origine** est fabriqué dans un monde caché, avec la même graine et le même générateur, quelques millisecondes par tour. Ce qui n'est pas exact :
- l'ordre de fabrication compte au bord des morceaux de 16 : un arbre ou un minerai peut différer. Mesuré sur terrain neuf : 0, 0 et 1 bloc sur 57 000 (rayon 24) ; sur une copie du vrai monde, né avec Create : 214, 12 et 0 ;
- roche naturelle contre roche naturelle : laissée telle quelle (dont les anciens filons de Create). Herbe, neige, algues et eau qui coule aussi ;
- un coffre d'origine revient vide, sinon il donnerait des trésors sans fin ;
- changer de version de Minecraft ou de générateur change l'origine.

Les bêtes et les joueurs restent. Là-bas, la zone est posée sur un sol vierge, au plus près des mêmes X et Z, jamais sur une autre.
- Commandes : `/nexus envoyer entites|bloc … DIMENSION` (dans l'autre sens, il fait aussi ressortir quelqu'un), `/nexus remise zone X Y Z RAYON DIMENSION`, `liste`, `arreter`, `annuler N`. Le journal : `nexus_deplacements/journal.txt`.
- Essais : `outils/essai-neant.py`, puis `panne`, puis `fidele [MONDE]`.

## Les données (`Liaison`, `client/Donnees`, `outils/pieces-radio.py`, capacité `liaison@1`)
Ce qui touche communique déjà par ses connecteurs. `Liaison` relie ce qui ne se touche pas : un signal ou un fichier part d'un groupe de pièces et arrive dans un autre.

- `"liaison"` dans une pièce, ou dans un composant du catalogue (un bion inventé sait ce que savent ses composants) : `ondes` (`genre`, `portee` et `mur` en blocs, `bits` par seconde, `ms`), `paire` (une onde réservée à sa jumelle), `stock` (octets : c'est une mémoire), `gps`.

| | Portée | Un bloc plein coûte | Débit au mieux | Retard |
|---|---|---|---|---|
| Bluetooth | 30 m | 5 m | 1,3 Mbit/s | 50 ms |
| Wi-Fi | 60 m | 5 m | 20 Mbit/s | 50 ms |
| UWB | 40 m | 10 m | 6,8 Mbit/s | 50 ms |
| Face sans fil (ESP-NOW) | 100 m | 5 m | 214 kbit/s | 50 ms |
| LoRa | 2 km | 10 m, sur 2 km | 5,5 kbit/s | 500 ms |
| 5G | là où une antenne du jeu couvre | — | 100 Mbit/s | 50 ms |

- **Barres et débit** : 4 barres jusqu'au quart de la portée, puis 60, 30 et 10 % du débit. Entre deux radios, la moins bonne décide. Même genre, même canal (1 à 99).
- **Un signal** (`Vague`) retient ce qu'il a touché : il fait le tour de toutes les radios, jamais deux fois la même. Impulsion ou état tenu.
- **Une radio lointaine répond** même si son coin dort : les places sont gardées avec le monde (`nexus_liaisons`), son morceau se réveille le temps de recevoir.
- **Deux faces sans fil** se donnent une clé en se touchant, puis elle les suit partout, démontées comprises. Dans un ensemble, `paire:"*"` : elles se trouvent à la pose.
- **Un fichier** : livre signé, carte ou plan, copié ; 16 par mémoire. Il met `octets × 8 / débit` à passer, débit du passage le plus lent. Une radio éteinte en route : rien n'arrive. Le ressortir coûte le papier. Une copie n'a plus de sceau d'origine. Les autres joueurs reçoivent les noms, jamais le contenu.
- **UWB** : une balise dans la poche, même canal, à moins de 3 m, allume le bion posé. **GPS** : sa place, à l'air libre, donnée à ceux qui l'entendent.
- **Rien ne tourne** : les liens se calculent au moment d'un signal ; les murs sont retenus cinq secondes.

### Les câbles, le testeur, la bobine, le sens unique (`client/Cordons`, `outils/pieces-cables.py`)
| | Longueur | Débit | |
|---|---|---|---|
| USB-C | 3 m | 5 Gbit/s | |
| Ethernet (RJ45) | 100 m | 1 Gbit/s | |
| HDMI | 10 m | 18 Gbit/s | un signal, pas de fichiers |
| I2C (Qwiic) | 1 m | 400 kbit/s | |
| Bobine | 8 cm, face à face | 10 kbit/s | sans contact |
| Sens unique | 4 cm, face à face | 1 Mbit/s | ne revient jamais |

- **Un câble, ce sont deux pièces** : ses bouts. Le premier attend, le second pareil le trouve ; leur clé reste, même débranchés. Chaque bout garde où est l'autre (`bout`) et dessine sa moitié. Les murs ne comptent pas. Trop loin : il ne relie plus.
- **`tiroir`** : un câble dont on ne sait rien. Cassé, charge seulement, USB 2 ou USB 3, tiré de sa clé, donc toujours le même.
- **`testeur`** : les deux bouts du même câble dans ses prises. Vert, les données passent ; rouge, non ; le nombre de LED dit comme il charge. C'est le vrai prototype : un anneau de 12 LED, qui sert d'écran et de charge.
- **La bobine est l'adaptateur contacts / induction** : contacts derrière, anneau devant. Elle ne donne pas de courant à l'autre côté.
- **`sens`** : 1 n'envoie que, 2 ne reçoit que. Une LED et un œil : rien d'électrique ne les relie, donc aucun retour possible, ni signal, ni fichier, ni courant.
- **Bobine et sens unique** ne regardent pas le canal, seulement ce qui est droit devant, à 2 cm près de côté.

Là où le jeu triche : ces chiffres sont des ordres de grandeur en champ libre, pas des mesures ; un bloc de verre ou de laine ne coûte rien ; un câble se dessine en ligne droite, à travers les murs ; il ne porte pas de courant (c'est le câble du secteur qui le fait) ; le morceau de terrain absent de la mémoire compte comme de l'air ; deux envois ne se gênent pas ; entre deux pièces qui se touchent, 40 Mbit/s pour toutes ; une mémoire de 32 Go s'arrête à 16 fichiers. **Le courant ne passe jamais par les ondes** : chaque côté a le sien.

### Penser ensemble (`Cerveau`, `client/Pensee`, `outils/pieces-cerveaux.py`, capacité `cerveau@1`)
**Aucune IA ne tourne dans le jeu.** L'agent suit des règles écrites, l'écran dit « simulé ». Ce qui est vrai, c'est la mesure derrière : un modèle coupé entre 1, 2 ou 4 machines a donné environ 4 mots par seconde à chaque fois. Plus de cerveaux, c'est plus de mémoire, donc un modèle plus gros ; pas plus rapide.

- `"cerveau"` dans une pièce : `ram` (Mo mis en commun), `npu` (10 mots/s au lieu de 4, estimé, pas mesuré), `agent` (on peut lui écrire).
- **Ce qui est collé et a du courant pense ensemble** : 512 Mo, il suit un ordre ; 1 Go, il retient des conditions (nuit, jour, pluie, quelqu'un arrive) et parle aux autres agents ; 2 Go, il compte le temps et enchaîne.
- **Il agit comme un bouton** : allumer, éteindre, signal, sonner, sur tout ce qui le touche, radios comprises. Huit règles, vérifiées une fois par seconde, là où le terrain est en mémoire.
- **Deux agents se parlent** par leurs radios, un câble ou une bobine, un seul relais à la fois : un ordre ne tourne pas en rond.
- La conversation reste dans la pièce ; les autres joueurs ne la reçoivent pas sans l'ouvrir.

Là où le jeu triche : les tailles de modèle sont calculées (0,6 Go par milliard de paramètres, 60 % de la mémoire), un vrai Pi Zero 2 W serait bien plus lent que 4 mots/s, et une attente en cours est oubliée si le serveur redémarre.

### Les broches (`Broches`, capacité `broches@1`)
Une pièce avec des `accroches` de type `broche` les numérote dans l'ordre : 64 sur la face, 16 sur la plaque d'essai. `"broche": "led"` ou `"bouton"` : ce qui s'y plante. Un bion programmé du même groupe les pilote par son fil DATA (blocs « Quand on appuie sur la broche », « Allumer », « Éteindre », « Changer la broche »). Une LED n'écoute que sa broche. En vrai, le protocole marche au banc : 64 écrites et 64 lues en 5 ms ; pas encore essayé sur une carte.

**Le guide du téléphone** (`Telephone`, onglet Infos) : toutes les pièces de l'endroit et ce qu'elles font, lues du catalogue ; rien à tenir à jour, une pièce ajoutée y est.

## L'électricité (`Courant`)

- Un monde a **un graphe** : des nœuds et des câbles. Un nœud est une `Borne` : un bloc (poteau, anciennes machines), ou un bion dans son bloc, reconnu à la case où il est posé. Deux machines dans le même bloc ne se mélangent donc pas. Il vit dans la sauvegarde du monde, pas dans les blocs : un réseau marche aussi là où personne n'est.
- **Aucun bloc ne tourne.** Un réseau se recalcule quand on le change, ou à l'instant, connu d'avance, où une réserve se vide ou se remplit. Entre deux, l'énergie est une droite : on la lit, on ne la compte pas.
- Unités vraies : watts et joules. Un tick de combustible du jeu = 25 J, donc un charbon tient 80 s à 500 W, et bien plus si le réseau demande peu.
- Ordre : le soleil, puis le combustible, enfin les batteries ; le surplus les recharge. Plus de demande que de possible : le disjoncteur saute et attend une main. Plus rien du tout : tout s'éteint, et repart seul quand la production revient.
- Les blocs changent d'état au tick suivant, jamais pendant le calcul : une prise peut commander son propre interrupteur sans boucle.
- Une machine de plus = des bions (section suivante), jamais un bloc.

### Les bions du courant (`Machines`, `outils/pieces-courant.py`, capacité `courant@1`)
Produire, garder, éclairer, couper sont des rôles de bion, dans la clé `machine` de sa pièce. Montés ensemble, ils font une machine, avec ou sans câble : une batterie et une lampe clipsées suffisent.

| Bion | `machine` | Cotes en mm | Masse | Ce qu'il fait |
| --- | --- | --- | --- | --- |
| Foyer | `{"combustible": 2560000}` (joules au plus) | 256 × 256 × 256 | 9 kg | brûle 64 charbons au plus, chauffe les moteurs montés avec lui |
| Moteur Stirling | `{"produit": 500}` (watts) | 192 × 320 × 192 | 25 kg | 500 W tant qu'un foyer a de quoi brûler |
| Panneau solaire | `{"produit": 50, "soleil": true}` | 512 × 32 × 512 | 3 kg | 50 W de jour, à plat, sans rien au-dessus |
| Batterie | `{"reserve": {"joules": 408000, "sort": 324, "entre": 113}}` | 96 × 64 × 64 | 550 g | neuf accus 18650, 113 Wh |
| Lampe | `{"watts": 10, "lampe": 15}` | 64 × 64 × 64 | 140 g | lumière 15 |
| Interrupteur | `{"interrupteur": true}` | 64 × 64 × 64 | 80 g | ouvert : sa machine est coupée, câble compris |
| Relais | `{"watts": 1, "redstone": true}` | 64 × 64 × 64 | 90 g | signal de redstone 15 sous tension |
| Pupitre | `{"portail": true}` | 320 × 256 × 192 | 7 kg | commande le cadre, clipsé dessus ou à 8 blocs au plus |

- Un bion a un seul des rôles `secteur`, `soleil`, `combustible`, `reserve`, `portail` ; un univers qui en met deux est refusé. Les watts s'additionnent sur toute la machine et sont comptés une fois.
- **L'énergie est à un seul endroit** : dans le nœud tant que le bion est posé, dans la pièce (`J`, en joules) dès qu'on la reprend, qu'on casse le bloc ou qu'on l'envoie. Reposée, elle repart de là.
- Un câble se tend de bion secteur à bion secteur ; un bout reste sur chacun.
- **Ce qui était posé avant la 0.30 marche toujours**, réserve et câbles compris. Les câbles d'un cadre passent au chargement sur ses bions secteur. Les anciens blocs n'ont plus de recette quand l'univers a un bion à `combustible` (condition `nexus:sans_bions`) ; seuls sur la table, ils deviennent leur bion. Le poteau et le cadre du portail restent des blocs.
- Dessins à l'échelle, sans plan de fabrication derrière : état « idée ».

**Là où le jeu triche**
- Un charbon donne 40 kJ de courant ; un vrai, brûlé dans un petit Stirling, environ dix fois plus. Le réglage du jeu d'avant est gardé, sinon un charbon éclairerait une base pendant des jours.
- Un moteur chauffe dès qu'il est monté avec le foyer, sans tuyau, sans eau pour le refroidir et sans fumée.
- Le connecteur laisse passer tous les watts. Ses vrais anneaux ne tiendraient que quelques ampères : 500 W demanderaient un câble.
- Le panneau ignore la pluie, la saison et la hauteur du soleil : 50 W ou rien.
- Pas de pertes, ni dans les câbles ni dans les batteries.
- L'interrupteur coupe toute sa machine, où qu'il soit monté dessus.
- Le portail, et ce qu'il consomme, sont imaginaires.

## Les machines montées, les antennes et le vrai internet (`Machines`, `Toile`, `Internet`)
Trois capacités : `machine@1`, `reseau@1`, `internet@1`. Le mod sait faire ; l'univers dit avec quelles pièces et quelles sources.

**Machines.** Pas de bloc « antenne » : c'est ce qui est monté ensemble. Une pièce porte `"machine"` : `{"secteur":true}` (prend le câble), `{"watts":15,"antenne":{"portee":48,"par-metre":8,"max":160}}`, `{"watts":400,"passerelle":{"hauteur":6}}`, `{"donnee":true}`. Relu quand une pièce change, gardé dans la sauvegarde : ça vit même là où rien n'est chargé. Pour le courant, chaque bion secteur est un nœud `CADRE` ; deux machines se câblent directement, d'un bion secteur à l'autre.

**Toile.** Les antennes alimentées se relient à vue (portées additionnées, rien d'opaque), par le même circuit électrique, ou par une porte ouverte. Refaite seulement quand quelque chose change. La vue entre deux antennes est regardée une fois : un mur bâti ensuite compte quand on touche une des deux antennes ou qu'on clique dessus.
La prise pour le reste du mod : `Toile.chemin(monde, position)` → réseau, barres (0 à 4), vrai internet ou non. Le numéro de réseau change avec la toile : ne pas le garder.

**Entre machines.** `/toile`, signé comme le reste, toutes les 5 s, par une porte ouverte des deux côtés et couverte par une antenne : vrai internet ou non, et les textos récents. Un seul saut : un univers ne redonne pas le vrai internet qu'il tient d'un troisième. Les textos restent en mémoire (60, 120 caractères) et se perdent au redémarrage.

**Vrai internet, côté serveur.** Le serveur ne lit que les `sources` de son `univers.json` ; aucun joueur ne donne d'adresse. https, port 443, nom de domaine, jamais d'identifiants ; toutes les adresses du nom doivent être publiques et ne pas être celles de cette machine ; la connexion va à l'adresse vérifiée (pas de deuxième résolution) ; pareil à chaque redirection (3 au plus, vers `hotes`). 64 Ko, 8 s, 20 demandes par minute, cache partagé (60 s au moins), et rien si aucune antenne ne l'utilise.
```json
"internet": {"fuseau": "Europe/Zurich", "telephone": "antenne", "page": {"nom": "…", "url": "https://…"},
  "sources": {"meteo": {"nom": "Météo", "url": "https://…", "secondes": 600, "hotes": [], "donnees": {"pluie": {"nom": "Pluie", "ou": "current.precipitation", "unite": "mm"}}}}}
```
`telephone: "partout"` : le web sans antenne. **Une page web** s'ouvre dans le jeu du joueur, jamais par le serveur ; celle d'un univers demande d'abord son accord, gardé chez lui.

Essais : `outils/essais.sh` (adresses locales, redirections, taille, lenteur, antennes) et `outils/essai-antennes.py` (deux serveurs, vraie météo).

## Les nids de Tic (`Nid`, `Promeneur`, `client/Tic`, `outils/nid/module_nexus.py`, `lien/src/nid`, `scene/src/tic.rs`)

Tic est un vrai petit programme qui voyage d'appareil en appareil, hors du jeu aussi. Il n'y en a qu'un, jamais copié.
- **Il n'est jamais dans le jeu ni dans le monde sauvegardé.** Un nid tourne à côté du serveur et garde son fichier. Le jeu lui dit quels appareils existent et quels chemins sont ouverts ; lui choisit. Un monde restauré ou un serveur tué ne peut donc ni le perdre ni le doubler.
- **Un univers entier est un nid.** Rien à poser : le lieu `univers` est toujours là, dehors, dans un corps d'ici. Les appareils à puce sont d'autres lieux du même nid, où il entre et d'où il ressort à côté. Ses voisins sont les univers derrière une porte ouverte.
- Un lieu = un groupe monté avec au moins une puce, un cubion sur tuyau garni, ou le téléphone d'un joueur. Une pièce d'univers le dit avec `"puce": "radio"`, `"fil"` ou `"non"` ; sinon sa recette le dit (XIAO, ESP32 : radio ; Pico : fil).
- Ce qui le montre : `"montre"` (anneau, hologramme) ou une matrice `leds`. Ce qu'il sent : `"sens"` des composants (micro : son ; gyroscope : mouvement). Rien d'autre, et le jeu ne lui dicte aucun geste.
- **Projeté** (face projecteur, plus bas) : son écran est ce que le projecteur éclaire vraiment. Allumé et devant quelque chose, il passe avant les autres écrans de l'appareil. Là où la lumière ne touche rien, le jeu ramène Tic au bord (`place`), et il le sent comme un mur. Il sent aussi `lumiere` (0 à 100 : à quel point on le voit là) et `sol`, `mur` ou `plafond`.
- **Où est le joueur** (`suit`, projecteur et hologramme) : le jeu donne à son nid l'endroit de la surface le plus près d'un joueur (24 blocs au plus, jamais un spectateur) ; le nid en fait `((axe d) …)`, d en centièmes de pas. C'est une entrée, pas un ordre : ce qu'il en fait vient de lui. `"tic": {"suit": false}` dans `univers.json` : on ne le lui dit pas.
- Chemins : la grande antenne ouvre le vrai internet ; antennes et câbles relient les appareils ; une porte ouverte mène à l'univers d'en face. Plus de chemin : il attend 10 min au plus, puis sa sortie se rouvre. Jeu muet 30 s ou arrêté : il sort tout de suite. Dehors, il passe par toute porte ouverte ; dans un appareil, il faut en plus qu'il soit relié.
- **Deux sortes de nids.** Chez Tic : `nexus/nid.json` (`{"port", "cle"}`) et `module_nexus.py`, reliés à ses autres nids. Partout ailleurs, le mod apporte le sien : `nexus-lien nid`, lancé quand une porte mène dans un autre univers. Rien à installer ni à régler. Il garde Tic dans `nexus/tic/UNIVERS.json`, hors du monde, et s'arrête avec le jeu ; Tic y dort alors, entier.
- **Tout univers ouvert, par les mêmes portes que le reste.** Il faut une porte ouverte (sauf un couloir), un nid qui répond là-bas, et la confiance (ci-dessous). Un univers scellé ne le reçoit pas ; s'il y était, il y reste et rentre quand le sceau tombe.
- **Un passage finit d'un seul côté.** Celui qui l'envoie l'endort, l'écrit sur le disque, puis demande « as-tu tel numéro ? » jusqu'à un oui (il efface le sien) ou un non (il le réveille). Dire non, c'est refuser ce numéro pour toujours. Pas de délai : si l'autre ne répond plus, Tic dort jusqu'à ce qu'il réponde. Messages : `fiche tic as-tu recu refus ici`. Un départ certainement pas parti est un non : il se réveille, et cette porte-là attend 10 s. L'univers qui s'éteint lui laisse 5 s pour rentrer s'il en a envie ; redémarré, il s'y réveille dans un appareil.
- **Un univers étranger peut mentir.** Chez lui, on n'accepte qu'un seul retour, avec le numéro donné au départ, la même naissance, un rang et une taille possibles. Son état revient ; son programme reste celui d'ici, jamais celui qu'on nous rend. D'une fiche étrangère on ne croit que la place et l'odeur, bornées. Un menteur peut le garder ou le copier chez lui, pas le faire rentrer deux fois.
- **La confiance se donne univers par univers.** Au départ : seulement ceux que l'hôte a réglés lui-même (`voisins.json`, `--joindre`). Pour un inconnu : `/nexus tic confiance UNIVERS oui` (niveau 3), gardé avec sa clé dans `nexus/tic/confiance.json`. `non` n'enferme pas Tic là-bas : rentrer chez lui est toujours permis.
- **Ce qu'on ne peut pas empêcher.** Tic là-bas, c'est son programme sur la machine d'un autre : il peut le lire, le garder, le copier, ne jamais le rendre. Aucun code ne l'interdit. On garantit seulement ce qui rentre : une fois, avec le programme d'ici. D'où la confiance.
- **Où il est** : `/nexus tic`, ou un clic droit sur un nid. Sans nouvelles pendant un jour, son nid le dit (`prevenir` dans son réglage) ; rien n'est restauré tout seul.
- Le jeu n'écoute que sur 127.0.0.1, avec une clé.
- Limites : le nid ne sait pas où regarde une personne. Un générateur et une batterie n'ont pas de puce, donc pas de nid ; le pupitre a un Pico, donc un nid par fil.
- Essais, avec un Tic d'essai dans un réseau coupé du monde : `outils/essai-tic-univers.py` (se promener, passer les portes, l'usine, Freedoom, LibreQuake, les pannes, l'univers d'un inconnu ; `suit` : aller vers une personne, puis deux ; `outils/banc-pc/isole.sh` le lance sur un autre PC), `outils/essai-tic-dehors.py` (les deux nids sans Minecraft : pannes au hasard, univers qui ment), `outils/essai-nid.py` (dans le jeu), `outils/essai-projecteur.py` (projeté, et vers le joueur), et `cargo test` dans `lien/`.

### Son corps, dans chaque univers (`Promeneur`, `client/PromeneurVu`, `tic::Etre`)

- L'univers donne le corps et dit ce qu'il **peut** faire (axes, vitesse, saut) ; Tic décide seul. Il sent ce qu'il a vraiment fait (`moteur` : bougé, repoussé), les personnes, le bruit, et où est l'une d'elles (`suit`). Sans ordre, le corps ne bouge pas. Les gestes de marche sont l'allure d'un pas, pas une décision.
- Minecraft : une petite bête en blocs, `nexus:promeneur`. Elle n'est jamais dans le monde sauvegardé, et n'est qu'une image : tuée ou soufflée, Tic n'a rien, il a un autre corps. L'usine : un robot. Freedoom : une bête dessinée comme les siennes, inconnue du moteur. Ailleurs : la petite créature du kit. Toutes portent le même cadran orange.
- **Au passage, jamais deux corps à l'image** : il entre dans la porte en 0,6 s, l'autre côté attend ce temps avant de le montrer sortir. Il ressort par la porte d'où il vient.
- Un univers à plusieurs parties ou niveaux : il est dans une seule, celle où quelqu'un joue.
- **À plusieurs, chacun son tour** (`scene/src/suivi.rs`, `Suivi.java` : la même règle, le même essai). `suit` donne une seule personne : d'abord la plus proche, 45 s, puis celle qui attend depuis le plus longtemps. On passe tout de suite à la suivante si elle part, ou à plus de 28 m. Seule, elle reste la sienne ; quelqu'un arrive après 45 s : c'est à lui.
  - Mesuré au banc (vrai programme de Tic en copie d'essai, 2, 3 et 5 personnes qui marchent, se croisent, restent, partent, courent) : avec « la plus proche », jusqu'à 5,5 changements d'avis par minute, et 1,6 personne oubliée du début à la fin quand personne ne bouge. Avec le tour : 1,2 changement au plus, presque plus d'oubli (0,04), et il est près de quelqu'un aussi souvent.
  - Essayé et laissé de côté : passer à quelqu'un de nettement plus proche. Rien de mieux, une règle de plus. Tours de 20, 30 et 60 s : plus de trajets, ou plus d'attente.

### Passer de proche en proche, jouer, quatre dimensions (`Nid.relier`, `NidJeu`, `outils/pieces-nids.py`, capacité `jeu@1`)

- `Nid.relier` : deux appareils à puce qui s'entendent **dans les deux sens** partagent leurs réseaux, et un à eux (numéro sous -1 000 000). Les ondes, câbles et bobines viennent de `Liaison.voisins` ; `bion_radio` à `Radio.PORTEE`, `bion_ir` face à face sans mur, `bion_nfc` presque collés, une enceinte et un micro de chaque côté à 8 blocs. Relu quand une pièce change, sinon toutes les dix secondes, et seulement si un nid demande.
- `rayon: "jeu"` (`nid-jeu`) : il bouge sur « x,y ». Un clic envoie une balle ; son arc est une formule (`NidJeu.Lancer`), la même au serveur et au jeu, donc un seul réglage à envoyer. Le nid donne le sens `jeu` (0 à 100, oublié en cinq minutes). Rien n'est changé chez Tic.
- `rayon: "quatre"` (`nid-4d`) : il bouge sur « x,y,z,w ». Le serveur le projette (`Nid.pres4`) avant de l'envoyer, et `client/Rayons` dessine la boîte avec la même formule.
- Essais sans Tic : `EssaisNids`. Avec un Tic d'essai, réseau coupé : `outils/essai-nids.py`.

## Le multivers sans serveur (`Lien`, `Multivers`, dossier `lien/`)

- **Un univers est sa clé publique.** La clé privée reste dans `nexus/cles/` sur la machine, jamais dans le monde ni dans git : donner son monde ne donne pas son identité. L'`id` finit par 8 caractères de la clé. Le premier vu avec un nom le garde.
- **`nexus-lien`** (Rust, [iroh](https://github.com/n0-computer/iroh)) tourne à côté du jeu et lui donne des ports locaux qui mènent chez les autres. Connexion directe et chiffrée, à travers les box ; si elle ne passe pas, un relais d'iroh fait suivre sans pouvoir lire.
- **Se trouver** : un tableau de 8 cases dans le réseau distribué de BitTorrent (BEP 44), que tout le monde lit et réécrit, puis de proche en proche (`/connus`). Une ligne du tableau ne prouve rien : c'est la clé qui répond, ou personne. Quelqu'un de malveillant peut vider ou remplir le tableau ; ceux qui se sont déjà rencontrés (`nexus/connus.json`) se retrouvent sans lui.
- **Le courrier** est le même qu'avec `voisins.json`, signé avec un secret que les deux clés calculent chacune de leur côté.
- **Ouvert, c'est ouvert** : on vient, on repart, les bêtes aussi ; chaque univers garde ses objets et l'inventaire de chacun (§5), comme entre deux serveurs de `voisins.json`. Un univers est ouvert ou fermé ; seule une liste blanche posée par l'hôte retient quelqu'un (« Laisser entrer »). **Sur invitation**, il n'est pas annoncé : seul un univers à qui on a donné le code le voit (docs/PROTOCOLE.md §2). Restent des bornes techniques (`Voisins.trop`) : données valides, tailles, 120 envois par minute, à moins de 512 blocs du départ ou d'une porte.
- Ce qui reste limité pour un univers venu par la liaison : arriver, regarder et ouvrir une porte à 512 blocs du point de départ (ou près d'une porte déjà ouverte vers lui), 4 portes, 120 arrivées par minute, et seulement des bêtes sans rien sur elles (pas de wagon à commandes). Le compte Minecraft est toujours vérifié.
- **Un monde solo s'éteint** : ses invités repartent chez eux ; ce qu'ils avaient dans ce monde les y attend.
- **Ce que ça n'empêche pas** : le maître d'un univers peut fabriquer ce qu'il veut chez lui, mais rien n'en sort : ni objet, ni inventaire. Si ça dérange quand même : le sceau.
- Commandes : `/nexus multivers ouvrir NOM`, `fermer`, `liste`, `visiteurs true|false`, et en secours `bloquer|debloquer UNIVERS` (le même effet qu'un sceau, sans l'objet). Essais : `outils/essai-multivers.py`, `outils/essai-visite.py`.

### Le sceau (`Sceau`, `outils/piece-sceau.py`, capacité `sceau@1`)
- **Tenir un univers dehors se fabrique.** Le bion sceau (`nexus:sceau`) est livré par le mod, il existe donc partout. Un sceau vierge, posé à moins de 16 blocs d'une porte ouverte vers l'univers visé et touché par un admin, prend son nom.
- **Posé, engagé, sous tension** (15 W, par un câble ou une batterie clipsée). Clic droit d'un admin (le propriétaire, chez soi) : engagé ou relâché. Il retient l'endroit où on l'a engagé (`r.sceau.la`) : repris, déplacé ou recopié, il faut le réengager.
- **Ce qu'il fait** : plus aucune porte, vue, antenne ni bête entre les deux univers, dans les deux sens. L'autre l'apprend par son `/etat` (`ferme`), ferme ses portes et le dit. **Nos joueurs rentrent toujours**, les leurs repartent. Une bête prise dans la fermeture revient d'où elle vient.
- **Le casser, le débrancher ou le relâcher lève tout**, dans la seconde. Il compte même si son endroit n'est pas chargé (`Machines` le garde) ; au réveil du serveur, il compte tout de suite.
- L'essai utilise le vrai réseau : il lui faut internet.

## Un univers qui n'est pas un Minecraft (`Scenes`, `Preparation`, `nexus.scene`, `client/Ailleurs`, dossier `scene/`, capacité `scene@1`)

Essayé avec le vrai client. Le serveur de l'univers envoie une scène (formes, images, sons, mouvements), le jeu la dessine : dans la porte d'abord, partout une fois passé.
Le format, les bornes, la sécurité, les mesures et les essais : [SCENE.md](SCENE.md). En sortir par une faille : [FAILLES.md](FAILLES.md). En ouvrir un chez soi : [KIT.md](KIT.md).

## Les pions : entrer chez quelqu'un sans son mod (`nexus.pions`, capacité `inconnus@1`)

**But : un seul modpack pour tous les univers.** Un serveur ajoute des blocs, des objets, des plantes, des bêtes ; le visiteur arrive avec le modpack public et les voit, les pose, les mange, les monte. Rien ne s'installe, aucun code ne voyage : son jeu ne reçoit que des nombres, des mots, des images et des sons, tous bornés et relus (`Description`, `Lot`, `Formule`).

- **À l'entrée** (`Accueil`, une étape de la configuration) : le serveur dit la signature de sa *description* (tout ce que ses mods et son dossier `univers/` ont enregistré et que le modpack n'a pas) puis de son *paquet* (images, modèles, sons, textes). Le jeu garde les deux sur le disque (`nexus/pions/`, par signature) : la deuxième visite ne télécharge rien. Un serveur sans rien de plus ne dit rien.
- **Un pion** (`Pions`, `Greffon`) est un nom inconnu devenu un vrai bloc, objet, créature, fluide, effet, menu… de ce jeu : formes de collision, dureté, lumière, états, propriétés. Il est ajouté au bout des listes du jeu, jamais au milieu, et enlevé après. Deux univers peuvent donner le même nom à deux choses.
- **Numéros par connexion** (`Table`) : la liste du jeu ne bouge jamais ; pendant qu'on lit ou écrit un message, ses numéros sont ceux de l'autre bout. C'est ce qui permet d'avoir deux univers ouverts à une porte.
- **Dans une porte** (`Miroir`, `Decalque`, `client/Decors`) : le serveur d'ici ne connaît pas les blocs de là-bas ; il pose un bloc qui leur ressemble et dit aux joueurs proches ce que c'était. Leur jeu, qui a déjà la description, pose le vrai par-dessus.
- **Ses objets restent chez lui** (§5). Ceux rapportés avant la 0.73 sont des souvenirs (`Voyage`), coffres compris, à toute profondeur.
- **Images et droits** : les images d'un mod sont à qui les a faites. Elles partent chez les visiteurs si le mod le dit (`nexusPartage = true` dans `[modproperties.MOD]` de son `neoforge.mods.toml`) ou si l'hôte en répond (`config/nexus-partage.txt`, un nom par ligne). Sinon le bloc garde sa forme et son nom, sans image, et le journal le dit.
- `/nexus recharger` relit le tout sans redémarrer ; les joueurs présents le voient à leur prochaine entrée.
- Essais : `outils/essai-etranger.py` (serveur → serveur, `solo`, `file`, `refuse`), `outils/essai-jardin.py` (tous les gestes), `-Dnexus.epreuves=true` (descriptions fausses ou démesurées).

### Déclarer sans Java (`Declares`, `outils/exemple-univers.py`)

Un univers est un dossier `univers/` à côté du monde. `exemples/jardin` est un univers entier fait ainsi : le copier est la meilleure façon de commencer. Un serveur peut aussi avoir de vrais mods à lui, en plus ou à la place : ses joueurs n'en ont pas besoin.

| Fichier | Champs |
| --- | --- |
| `declares/ESPACE/blocs/NOM.json` (`bloc@1`) | `durete` `resistance` `outil` `son` `lumiere` `glisse` `vitesse` `saut` `traverse` `ajoure` `remplacable` `brule` `couleur` · `forme` : boîtes `[x1,y1,z1,x2,y2,z2]` · `tourne` : `axe` ou `face` · `objet: false` : pas d'objet |
| le même, une plante (`plante@1`) | `sol` : blocs ou `#étiquettes` · `pousse` : `{etapes, chance}` · `cueille` : `{objet, nombre, reste}` · `de_travers` |
| `declares/ESPACE/objets/NOM.json` | `pile` `rarete` `brille` `ignifuge` · `pose` : un bloc · `mange` : `{faim, saturation, toujours, vite, effets: [{effet, duree, force, chance}]}` |
| `declares/ESPACE/creatures/NOM.json` (`creature@1`) | `taille` `yeux` `vie` `vitesse` `degats` `genre` (`paisible`, `hostile`) `vole` `monture` `sieges` `mange` `cri` `mal` |
| `assets/ESPACE/…` | images, modèles, sons, textes : un resource pack ordinaire |
| `data/…` | recettes, butins, dimensions, biomes, apparitions : un datapack ordinaire |

### Les règles d'un univers (`Regles`, `Pesees`, `Rencontres`, `client/Cieux`)

`univers/regles.json`, ou `nexus/regles.json` dans le jar d'un mod du serveur. Le serveur les applique et les envoie ; le jeu applique les mêmes, sinon il se verrait tomber autrement que le serveur ne le croit.

- **`pesanteurs`** (`pesanteur@1`) : `{dimension, facteur, zone}` pour tout un monde ou une boîte ; `{dimension, plan, epaisseur, au_plan}` : elle s'efface en approchant d'un plan ; `{bloc, hauteur, rayon, facteur, fondu}` : une colonne au-dessus d'un bloc. `bloc` s'écrit `espace:nom[propriété=valeur,autre!=valeur]`.
- **`rencontres`** (`rencontre@1`) : `{a, b, plan, bas}`, deux dimensions tête contre tête reliées par un plan sans bord. On voit l'autre à l'envers et on y tombe. La première chute après le passage ne blesse pas.
- **`ciels`** (`ciel@1`) : par nom d'`effects` d'un type de dimension : `nuages` `sol` `genre` (`normal`, `fin`, `aucun`) `eclaire` `ambiante` `teinte` `brume`.
- **`particules`** (`particules@1`) : `{bloc, quoi, chance, x, y, z, vx, vy, vz}` ; des formules avec `h1 h2 h3` (hasards) et `dx dy dz` (une face au hasard).

### Voir plus loin que les chunks (`Panorama`, `client/Panoramas`, capacité `panorama@1`)

Le serveur n'envoie que les chunks proches ; le reste du paysage se dessine quand même, en grosses mailles. Dans `regles.json` : `"panoramas": [{"dimension": "x:plaine", "portee": 1024}]` (128 à 2048 blocs).

- **Aucun chunk n'est créé.** Le serveur calcule des carrés de 64 × 64 mailles (2 à 32 blocs de côté selon l'éloignement) : une hauteur et une couleur par maille, environ 2,5 Ko le carré compressé, une seule fois, dans un fil de fond de basse priorité. Le jeu demande ceux qui lui manquent (40 par seconde au plus).
- **Sans rien d'autre à écrire**, les hauteurs viennent du générateur de la dimension et les couleurs de ses biomes. Un mod du serveur qui connaît son relief va bien plus vite et plus juste : `Panorama.source(dimension, monde -> carre -> …)`, à dire avant le démarrage. Appelé hors du fil du jeu : ne rien y lire du monde vivant.
- **Deux mondes qui se rencontrent** : si les deux ont un panorama, l'autre est dessiné tête en bas dans la même image. Les montagnes qui percent le plan se rejoignent sans rien de plus. Vu aussi par une porte.
- **Le raccord** : le panorama s'efface sous les tronçons déjà affichés depuis un moment, sauf sur la dernière rangée, où il passe dessous pour boucher les différences de hauteur. Sa profondeur est celle d'un point deux fois plus loin : toujours derrière les vrais blocs, jamais coupé au fond. La brume des vrais blocs devient la sienne.
- **Selon le PC** (`Aisance.panorama`) : 512 blocs en léger, 1024 en normal, la portée demandée en beau ; moitié moins quand ça rame, puis plus rien. F9 jusqu'à « aucun » le coupe. `/qualite` dit ce qui est dessiné, `/nexus panorama` ce que ça coûte au serveur.
- **Pas là** : avec un paquet de shaders allumé (Iris), par la porte d'un autre serveur (on n'en reçoit qu'un décor).
- **Écarté** : Distant Horizons (LGPL) s'annonce incompatible avec Immersive Portals et demanderait un mod et des chunks de plus ; Voxy est pour Fabric, tous droits réservés.
- Essais : `EssaisPanorama`.

### Le vrai terrain au loin (`Volume`, `Lointain`, `client/Tailleur`, `client/Volumes`)

Pour les mêmes dimensions que `panoramas`, partout où les chunks existent déjà, les mailles du panorama laissent la place aux **vrais blocs** : arches, falaises creuses, arbres, constructions. Là où rien n'est encore fabriqué, le panorama reste. Aucun réglage de plus.

- **Côté serveur** : seize chunks lus sur le disque (jamais fabriqués) font un carré de 64 × 64 colonnes ; quatre carrés en font un plus gros (1, 2, 4, 8, 16 blocs par maille). Ce que personne ne peut voir (roche enterrée, grottes à plus de 14 blocs du jour) est retiré. Environ 12 Ko le carré, gardé dans `nexus/lointain/MONDE/DIMENSION/` : dossier à jeter sans risque, il se refait. Un seul fil, de basse priorité ; un joueur qui attend passe avant ce qu'on prépare d'avance.
- **Quand on construit** : à l'écriture d'un chunk, l'empreinte de ses blocs est comparée ; si elle a changé, ses carrés sont refaits et les jeux prévenus (une vingtaine de secondes en tout).
- **D'avance** : `/nexus panorama cuire RAYON` autour de soi. `nexus/lointain/modele/ESPACE.DIMENSION/0.x.z` : des carrés tirés du même monde (même graine, mêmes mods) fabriqué sur une autre machine ; ils servent tant que le vrai chunk n'existe pas. C'est ainsi que 1000 blocs autour du départ tiennent en quelques Mo au lieu de centaines de Mo de chunks.
- **Côté joueur** : les faces sont taillées comme celles des chunks (images et finesses de la planche des blocs, teintes de biome, ombre des coins, lumière), celles qui se ressemblent n'en font qu'une dont l'image se répète. Un bloc par maille jusqu'à 304 blocs, 2 jusqu'à 480, 4 jusqu'à 736, 8 ensuite ; la moitié en profil léger, moins quand ça rame. **D'une finesse à l'autre, le passage se fait point par point de l'image** (un grain que les deux carrés partagent) : rien ne saute en marchant. La grosse finesse arrive toute avant que la fine ne parte : leurs surfaces ne sont pas à la même distance, un échange direct laissait des points sans l'une ni l'autre, et le ciel perçait la roche. Ensemble, la fine passe devant (`Volumes.RECUL`). L'eau, transparente, garde l'échange direct.
- **Un univers étranger** : les états de blocs voyagent par leurs numéros de connexion (`Table`), comme les chunks ; un pion s'y dessine donc aussi. Tout ce qui arrive est borné (`Volume.recevoir`).
- `/qualite loin mailles` revient au panorama seul le temps d'une partie, pour comparer. Pas de dimension sans ciel (Nether).
- Méthode inspirée de Distant Horizons et de Voxy (finesses emboîtées, blocs cachés retirés), aucun code repris.
- Essais : `EssaisLointain`.

### Ce qu'un joueur ressent (`Ressenti`, `client/Ressentis`, `client/Oreille`, `client/Regard`, capacité `ressenti@1`)

Le son et l'image d'UN joueur changent un moment ; les autres n'en voient rien. Dans `regles.json` (`ressentis`, une liste), ou un fichier par ressenti : `ressentis/NOM.json` dans l'univers, `nexus/ressentis/NOM.json` dans le jar d'un mod du serveur.
```json
{"effet": "x:brume", "dimension": "x:marais", "force": "doux(0, 10, age) * doux(0, 20, reste)", "entree": 8, "sortie": 8,
 "son": {"aigus": "0.6", "echo": "0.4", "echo_ms": 180, "salle": "0.5", "salle_s": 4, "hauteur": "0.95", "musique": false},
 "image": {"saturation": "0.8", "halo": "0.3 + 0.4 * grave", "voile": "0.4", "couleur": "#4a7090"},
 "lointains": [{"son": "minecraft:ambient.cave", "chance": "0.05 * couvert", "pres": 10, "loin": 30, "volume": 0.4, "hauteur": "0.8"}]}
```
- **Quand** : `effet` (un effet que le joueur a sur lui), `dimension`, ou seulement une `force` : `"force": "eau"` agit sous l'eau, `"couvert * (1 - lumiere)"` au fond d'une grotte.
- **Les formules lisent** `niveau age reste total` (de l'effet, en secondes), `temps`, la musique entendue `musique grave medium aigu` (disques, lecteurs, musique du jeu), `amis` (joueurs à moins de 12 blocs), `jour lumiere couvert eau y vie vitesse force`.
- **Son** : de vrais filtres (OpenAL EFX) sur tous les sons du jeu, ou `"musique": true` pour les morceaux seulement. `hauteur` de 0,6 à 1,4 ; un morceau ralenti finit donc un peu avant sa fin.
- **Image**, de 0 à 1 (1 = normal pour `saturation`) : `teinte saturation chaleur arc vague souffle double flou halo ciel plantes trainee voile roulis`. Une passe sur le monde fini, avant la main et l'interface.
- **`lointains`** : des sons au hasard autour de lui, `chance` par seconde.
- **Les limites sont dans le jeu, pas chez l'univers** : aucune quantité ne va d'un bout à l'autre en moins de deux secondes (`ciel` et `plantes`, qui changent des couleurs et des places, en moins d'une), l'écho est retiré du son direct, tout s'arrête net en changeant d'univers. Réglage du joueur : `/ressentis tout|reduits|son_seul|aucun`. Une carte trop lente perd les flous, puis l'image.

### Une créature animée (`Allure`, `Formule`, `client/Betes`)

`assets/ESPACE/creatures/NOM.json`, pour une bête déclarée comme pour celle d'un mod du serveur. Des **os** (`nom`, `parent`, `pivot`, `rot`, `cubes: [{o, d, uv, gonfle, miroir}]`), une `texture` (ou plusieurs, choisies par `peau`), des `couches` (lueur, selle…) et des **formules** : `"aile*.rz": "sin(batt) * 40"` bouge les deux ailes en miroir. Axes : `rx ry rz` (degrés), `x y z`, `sx sy sz`, `vu` (montré ou caché).

- `entrees` : ce que le serveur en dit en direct (`Gestes.etats(entité, valeurs…)`, dans l'ordre du fichier) ; `tour` : ce qui se souvient, vingt fois par seconde ; `image` : calculs du moment.
- Une formule lit `pas elan age lacet hauteur petit sol eau blesse mort attaque vie vx vy vz vh cap virage poids taille monte moi…` (`Allure.CONNUS`). Fonctions : `sin cos sind cosd abs rac bas angle signe exp min max atan2 hypot puis borne vers doux hasard`, `a ? b : c`.
- `sons` et `particules` partent quand leur formule devient vraie. `roulis`, `tangage`, `garrot` : le corps penche en vol. `echelle`, `ombre`, `camera` (recul).
- **`monture`** : `places`, puis `marche` (à pied, le jeu s'en charge) ou `dx dy dz lacet tangage` : la vitesse du tour suivant, écrite en formules avec `avant cote saut accroupi regard regard_v mx my mz g`. C'est le jeu du cavalier qui la mène, donc sans retard. `retient` : s'accroupir ne fait pas descendre.
- **`touche@1`** : trois touches libres (réglables dans les options). Le serveur les reçoit par l'événement `Gestes.Appui`, une créature les lit par `touche1` à `touche3`.

### Ce qu'un univers peut demander, et ce qui manque

| Au jeu du joueur | |
| --- | --- |
| Blocs, plantes, objets, outils, nourriture, fluides, effets, sons, particules, onglets, recettes | oui |
| Dimensions, biomes, relief, ciel, brume, pesanteur, mondes qui se touchent | oui |
| Créatures animées, qui volent, qu'on monte | oui |
| Coffres et machines à cases d'un mod | oui, dans une fenêtre simple |
| Écrans dessinés en Java (cartes, jauges, onglets) | **non** : la fenêtre simple |
| Bloc ou bête dessinés et animés par du code Java | **non** : son modèle ordinaire, ou une boîte ; une bête se refait en os et formules |
| Touches, sons ou effets décidés par le code client d'un mod | **non**, sauf les trois touches libres |
| Shader propre à un univers | par `rendu` (« Le rendu d'un univers ») |

Règle pour la suite : ce qui manque s'ajoute ici comme une capacité **générique**, utilisable par n'importe quel univers et réglée par des données ; jamais le contenu d'un univers.

### Laisser entrer (`Voisins.attendu`, mixin `Visiteurs`)

Un serveur avec une liste blanche refuse les voyageurs, comme tout le monde. `/nexus multivers visiteurs true` : qui arrive par une porte entre quand même ; son univers l'annonce (signé, dix minutes) quand il s'en approche. Une connexion directe reste soumise à la liste, les bannis restent dehors, et un sceau ferme toujours un univers. `false` : seulement la liste. `/nexus multivers fermer` : plus personne du dehors.

## D'où vient un objet (`Cachet`)

Depuis la 0.73, aucun objet ne passe d'un univers à l'autre (§5) : il n'y a plus rien à signer, à numéroter ni à vérifier. Un objet venu d'ailleurs avant garde sa ligne « ✦ De … » dans son infobulle. Les signatures d'objets, les numéros par exemplaire et le registre sont au tag `v0.71.0`. `Origine` ne garde que la clé de l'univers : elle signe les billets de passage et le courrier.

## Le téléphone (`TelephoneItem`, `client/Telephone`, `client/Chromium`)

La vraie page de xerboxion.org, dans un navigateur du jeu ([MCEF](https://github.com/CinemaMod/mcef), LGPL, du côté du joueur seulement).
- Tout se passe sur la machine du joueur : la page, le compte, ses cookies. Le serveur sait seulement que quelqu'un tient un téléphone ; il ne choisit pas la page (un univers peut en proposer une, le joueur accepte ou non).
- `Chromium` est la seule classe qui connaît MCEF. Sans lui, le mod marche et le téléphone propose le navigateur de l'ordinateur.
- Que des pages `https`. Un lien qui veut ouvrir une fenêtre s'ouvre dans le téléphone.
- Essais : `-Dnexus.telephone=https://…` change la page d'accueil.

## Les plans : inventer un bion en jeu (`Plan`, `Croquis`, `Moule`, `Fiche`, `Programme`, `Plans`, `Etabli`, `client/EtabliEcran`)
Capacité `plan@1`. L'établi est une pièce d'univers (`"machine": {"etabli": {}}`, `outils/piece-etabli.py`), pas un bloc.

**Un plan est une donnée**, la même en jeu, sur le disque, dans un sac ou dans une PR :
```json
{"plan": {"plan": 1, "nom": "Sonnette", "mm": 48, "couleurs": ["#e07a2c"], "forme": ["256 caractères par étage, 16 étages"],
  "composants": [{"id": "xiao_s3", "ou": [3, 3, 3], "rot": 8}], "comportement": [{"fait": "bouton", "p": 0, "ou": [10, 10], "vers": [1]}],
  "auteurs": ["…"], "version": 1}}
```
- Boîte, masse, prix, recette, lumière, puce : **tout est recalculé** par le serveur à partir du plan (`Plan.piece`). Ce qu'un client ou un autre univers affirme à côté est ignoré.
- Son nom est l'empreinte de son contenu (`univers:plan-…`) : modifier un plan fait une autre pièce, celles déjà fabriquées ne changent jamais. Auteurs et version sont écrits par le serveur.
- Taille : 16, 32, 48, 64, 96 ou 128 mm, forme de 16 cases de côté. 220 morceaux au plus, 12 Ko compressé, 64 Ko ouvert.
- `Plan.soucis` : un composant qui dépasse, en touche un autre ou mord la paroi, une forme trop détaillée, une boucle sans « Attendre », un bloc sans son composant. Rouge = refusé, aussi par le serveur.

**Le comportement** ne contient aucun code : des blocs connus du mod, reliés. Il se réveille sur un événement (son, secousse, badge, bouton, cubion allumé, radio), jamais à chaque tour.
Bornes : 64 pas par réveil, 100 par seconde et par bion, 16 attentes, 4 000 pas par tour pour tout le serveur. Au-delà, il est ignoré, avec un peu de fumée.

**Essayer** pose un prototype sur l'établi : en mémoire seulement, 10 minutes au plus, impossible à mettre dans un sac. **Fabriquer** prend les composants et 1 coque par tranche de 50 g. S'il en manque, le même bouton devient **Commander** (`Etabli.manque`) : tout ce qui manque, visserie des connecteurs comprise, livré à côté si un magasin est à 6 blocs.
Chaque plan fabriqué est un fichier dans `data/nexus_plans/` du monde. Pour l'offrir à l'univers : une PR avec `pieces/x.json` = l'export `.json`.

Règle dans `univers.json` : `"plans": {"fabriquer": "tous|admins|personne", "venus": true, "max": 2000, "par-joueur": 200}`. `venus` faux : un bion d'ailleurs reste un décor.

Pour la suite (PCB) : `Plan.besoin()` dit quels composants, `Electronique.de` donne les points à relier, `Plans.inscrire(plan, false)` donne la pièce finie.

**Dessiner en 3D** (`Croquis`, champ `dessin` du plan ; absent : l'ancienne forme en 16 × 16 × 16, qui reste lue et fabriquée telle quelle) :
```json
"dessin": {"paroi": 3, "couvercle": 1, "solides": [[0, 0, 0, 0, 64, 64, 64, 2, 1, 3, 0]], "ajouts": [["connecteur", 0, 32, 32, 28]], "carte": {"…": "…"}}
```
- `solides` (48 au plus) : genre (0 boîte, 1 tube, 2 boule), deux coins en mm, arrondi, axe, couleur, 1 si ça creuse. Les pleins sont vidés ensemble, à `paroi` mm. `miroir` répète tout de l'autre côté.
- `pixels` (`Pixels`, absent s'il n'y en a pas) : une grille de 1 mm par-dessus les formes, un octet par case : 0 rien, 1 à 16 ajouté de cette couleur, -1 retiré, 32 + couleur peint sans changer la forme. En mémoire, des briques de 16³ copiées à l'écriture ; dans le plan, des plages serrées en base64, 38 000 caractères au plus (le serveur refuse au-delà). Ils s'appliquent **après** la mise en coque et **avant** les trous des pièces : un trou reste rond et ne se bouche pas. Un groupe qui ne touche rien par une face est refusé (`Pixels.flottant`).
- L'aperçu se fait par morceaux de 16 ou 32 mm (`Volume.Tuile`) : seuls ceux qui changent sont refaits (environ 60 ms pour un pixel à 128 mm). Le STL d'une pièce de 128 mm prend de 3 à 15 s selon ses détails, hors du fil du jeu.
- `ajouts` (32 au plus) : une pièce sur une face, `[genre, côté, u, v, taille]`. Sa profondeur n'est pas écrite : elle se cherche (`Croquis.Masse.surface`), donc tirer la face emmène la pièce et ses trous.
- `carte` : un vrai circuit, ses boîtes et ses trous de vis, copiés du circuit. Un plot percé pousse sous chaque trou.
- Un composant fait son trou lui-même (`Croquis.figer`) : son vrai contour, une ouverture devant ce qu'on voit, la prise USB d'une carte et la place du câble.
- `Croquis.volume(plan, FERME | CORPS | COUVERCLE, fin)` est la **seule source** : aperçu, vérification, boîtes du monde et STL en sortent. Le couvercle a une lèvre de 3 mm, avec 0,2 mm de jeu.
- `Moule` coupe cette forme en 66 cases au plus par axe, calées sur les faces : poids, air, parois fines, plafonds dans le vide, et les boîtes vues dans le monde. Environ 50 ms, **jamais sur le fil du serveur** : `Plan.prevoir` calcule à côté, puis le geste revient.
- La coque imprimée garde les trous de ce qui viendra dedans (`figes`), donc `Plan.forme` dit toujours laquelle va avec quel plan.
- Retoucher un ancien plan (`Plan.enDessin`) garde ses cases dessous et change ses connecteurs automatiques en `ajouts`, au même endroit.
- **Exporter** (`Fiche`) : `corps.stl` et `couvercle.stl` (ou `coque.stl`), `connecteur.stl`, `circuit.kicad_pcb`, `a-lire.txt` (composants, vis, aimants, étapes, alertes) et le plan.

Ce que le jeu simplifie, et que l'export dit : ni la place des fils et des soudures, courant non compté.
Pas encore vérifié : un bout de coque qui ne tient à rien.

## Imprimer en 3D (`Imprimante`, `client/Impression`, `outils/pieces-imprimante.py`)
Capacité `imprimer@1`. **Aucun bloc imprimante** : la machine est ce qui se trouve autour d'une tête, dans le même bloc ou dans un cubion sur tuyau.

| Il faut | Dans `machine` | Sur un tuyau |
|---|---|---|
| une tête | `tete` | la même |
| de quoi la déplacer | `portique` | les deux faces tuyau (A et B) ; la buse descend au bout de quatre câbles |
| (facultatif) un plateau qui avance | `portique` avec `"lit": true` : la poutre ne fait que monter, le plateau va et vient à sa place, avec ce qui sort dessus (`imp.lit`) | non |
| un plateau dessous | `plateau` | posé dans le bloc du dessous |
| du filament | `bobine` | la même, dans le cubion |
| du courant | bion secteur + câble | une face batterie suffit (60 W) |

- `"imprime": 46` dans une pièce : elle s'imprime, en grammes de plastique. Seulement des pièces sans électronique.
- 8e valeur d'une boîte : 1 s'allume, 2 prend la couleur du filament, 3 bouge à part pendant l'impression.
- Tout l'état est dans `reglage.imp` de la tête : il se sauvegarde, se synchronise et survit à un redémarrage. Le serveur n'envoie rien pendant l'impression, le jeu dessine seul à partir de l'heure de départ.
- Durée : 4 s + 0,5 s par gramme, 2 minutes au plus. S'il manque quelque chose : pause, puis reprise. Arrêter rend le filament non utilisé.
- La coque d'un plan est un plan sans composant, avec `r.coque` = l'empreinte de sa forme : `Etabli.coqueDe` la prend avant les coques toutes faites.

**Le fichier d'un joueur** (`Modele`) : son jeu lit le STL (dossier `nexus-modeles`, 64 Mo et 600 000 triangles au plus), le met en grille, puis en 256 boîtes au plus ; la grille devient plus grossière jusqu'à ce que ça tienne.
- Le serveur ne reçoit que ces boîtes (1,5 Ko au plus). Il revérifie bornes et chevauchements, et recalcule le poids. Son nom vient de son contenu (`univers:modele-…`), comme un plan ; il est gardé dans `data/nexus_plans/`.
- C'est un décor : aucun rôle, aucun effet, quoi que dise le fichier. Il n'est gardé que si l'impression part vraiment.
- Les règles `plans` de l'univers valent aussi pour lui (`fabriquer`, `max`, `par-joueur`).
- Son poids compte 35 % de remplissage ; les pièces de l'univers et les coques de plan sont comptées pleines. Des parois plus fines que la grille sortent plus épaisses.

Ce que le jeu simplifie : bien plus rapide qu'en vrai (des heures), une couleur par pièce, pas de supports ni de raté, la charge de la face batterie n'est pas comptée, 1,5 m de câble tient dans 32 mm.

## Braser (`Brasage`, `Electronique`, `client/Soudage`, `outils/pieces-braser.py`)
Capacité `braser@1`. **Aucun bloc poste à braser** : un fer, et ce qui est posé à moins de 60 cm de lui.

| Il faut | Dans `machine` |
|---|---|
| un fer | `fer` : `pointe` (mm), `broches` de chaque composant, `recettes` (quels bions il sait faire) |
| un tapis à plat, libre | `plateau` (celui d'une imprimante marche aussi) |
| de l'étain | `etain` : dixièmes de gramme, un par point |
| du courant | une face batterie à portée, ou un bion secteur collé au fer et son câble ; 60 W, seulement quand il est chaud |

- **Une électronique est une donnée** : la liste triée des composants. Disposition, points, fils et forme sont recalculés ; son nom (`nexus:elec-…`) est l'empreinte de cette liste. Un objet dont le nom ne va pas avec son contenu ne vaut rien.
- L'ouvrage est dans `reglage.bra` du fer : il se sauvegarde, se synchronise et suit le fer repris en main. Le joueur dit « j'ai touché ce point », le serveur vérifie le courant, l'étain, le tapis et le rythme.
- Tout brasé : l'électronique. Tout dessoudé, ou arrêté au milieu : les composants ; l'étain est perdu.
- Se dessoudent : une électronique, un bion des `recettes`, un bion inventé. Coque et aimant reviennent tout de suite. Un bion garni ou venu d'un autre univers est refusé.
- Montage : les recettes `monter-*` de l'univers (électronique + coque toute faite ou imprimée + reste). L'établi prend l'électronique brasée avant les composants. Les anciennes recettes restent.
- Après avoir changé les composants d'un bion : `outils/pieces-braser.py UNIVERS`.

Ce que le jeu simplifie : 0,26 s par point au lieu de 2 à 3 s, 0,1 g d'étain par point, aucun raté, ni flux ni fumée à aspirer, la charge de la batterie n'est pas comptée. Les fils suivent un trajet lisible, pas un vrai plan de câblage, et l'électronique ne se plie pas à la forme de la coque.

## Les circuits imprimés (`Circuit`, `client/Boites`, `outils/pcb.py`, `outils/pieces-pcb.py`)
Capacité `pcb@1`. Une pièce qui a `pcb` est un vrai PCB : `outils/pcb.py FICHIER.kicad_pcb` lit le contour, les pistes, les pastilles, les vias, les trous et les composants, rien n'est redessiné à la main.

- Tout est en **mm depuis le coin** (x est, z sud) ; face `0` dessus, `1` dessous, `2` les deux. Le mod vérifie tout avant d'accepter : dimensions, faces, composants connus, au moins un composant. Une carte refusée ne casse pas l'univers voisin.
- Sa jumelle `-brasee` est créée d'office, avec ses composants : l'univers n'écrit que la carte nue.
- **La tailler** : une tête à `ms-par-mm` (une fraise) à la place de la buse, sous le même portique, et une plaque `cuivre` sur le plateau. 150 W pendant le travail. Le circuit remplace la plaque quand c'est fini ; arrêtée avant, la plaque reste.
- **L'acheter** : `prix` dans la pièce, le magasin stellaire la livre, batterie pleine. Sans `prix`, elle ne se vend qu'en kit : `outils/prix-pieces.py` propose celui de sa recette (`--ecrire`).
- **La braser** : ses points sont ses pastilles. Un petit composant à plat prend d'un geste, une patte qui traverse se brase de l'autre côté : la carte se retourne seule.
- Des recettes `monter-*` en font un bion.

Ce que le jeu simplifie : le dessous est taillé sans retourner la plaque, les trous sont percés par le même outil et métallisés d'office, le vernis est déjà là, les plans de masse ne sont pas dessinés, les courbes du contour sont faites de petites marches et la fraise va bien plus vite qu'une vraie.

## Le circuit libre, au tapis (`Ouvrage`, `Mesure`, `Paillasse`, `Dossier`, `client/Libre`)
Clic droit sur le fer : le tapis est à soi. On y pose une plaque à trous, du cuivre vierge, un PCB nu, ou rien ; puis des composants, des fils, de l'étain. **Rien n'est interdit** : un montage faux se pose, se soude, et ne marche pas.

- **`Ouvrage`** est la donnée : carte, composants, fils, soudures, ponts. Un « lieu » est une pastille (moins de 10 000), une patte qui n'est sur aucune pastille (10 000 et plus) ou un point du cuivre vierge (100 000 et plus). `caler` aimante, chez le joueur comme au serveur.
- **`Mesure`** est le seul moteur électrique : les réseaux de cuivre de `Circuit.reseaux`, plus fils, ponts et soudures. Une patte non soudée ne touche rien. Elle dit pour chaque composant s'il marche et pourquoi, les tensions, le courant, le court-circuit, et ce que voit la puce.
- **`Paillasse`** fait les gestes au serveur : objet dans le sac, place, atteinte (une soudure se fait du côté qu'on voit), limites (48 composants, 160 fils, 900 soudures, 200 ponts, 256 mm). L'ouvrage est en texte dans `reglage.bra.l` ; `r` change quand les numéros changent, et un geste d'une autre série est refusé. Un court-circuit coupe l'alimentation, ne détruit rien.
- **Fini**, c'est une pièce `univers:libre-<empreinte>` : elle se pose, se rouvre au tapis, se monte dans un bion à l'établi (il faut ce circuit-là, pas ses composants), se donne à une ligne. `Programme` ne voit que les composants vraiment reliés à la puce ; sans puce, un bouton allume ce qu'il commande, sinon c'est toujours allumé.
- **Chez le joueur** : `nexus-circuits/libres/NOM/` = `circuit.json` (à donner à un ami, à mettre dans le même dossier), `schema.svg`, `circuit.kicad_pcb`, `a-lire.txt`. Dans KiCad, les fils deviennent des liaisons à tracer.
- **Modèles** : une recette guidée ou un ancien circuit se montre en transparence ; rien n'oblige à le suivre.
- Ajouter un composant : catalogue, `empreintes.json`, et son rôle dans `Mesure`.

Ce que le jeu simplifie : courant continu seulement ; pas la largeur des pistes, ni l'effet des condensateurs, ni la chaleur, ni la vitesse des signaux. Une résistance se choisit à sa valeur dans un seul objet. Les broches réservées de la puce ne sont pas toutes signalées. Une soudure ne rate jamais.

## Dessiner son circuit (`Trace`, `Kicad`, `client/Traceur`, `outils/empreintes.py`)
Depuis l'écran de la fraise. Un dessin (`trace`) est une donnée comme un plan : composants, pistes, vias. **Les pastilles n'y sont pas** : le serveur les recalcule depuis `empreintes.json`, et son nom vient de son contenu (`univers:circuit-…`).

- Le dessin reste sur la machine du joueur, dans `nexus-circuits/`. Il ne part au serveur (24 Ko compressé au plus) que quand on le taille ; il est alors gardé dans `data/nexus_plans/`, nu et brasé. Les règles `plans` de l'univers valent aussi pour lui.
- `Trace.bilan` : tout cuivre qui se touche est un seul fil. Rouge = refusé, aussi par le serveur : court-circuit, moins de 0,2 mm entre deux fils, cuivre au bord, composants empilés, masse, courant ou signal non relié. Jaune = permis (une patte 3V3 sur du 5V).
- `CarteRecette` : un circuit brasé remplace l'électronique du catalogue faite des mêmes composants, dans les recettes de montage. L'établi le prend aussi. Le bion garde son nom (`r.circuit`) : le dessouder rend le circuit.
- **KiCad** : `Kicad.lire` prend un `.kicad_pcb` (KiCad 6 ou plus, deux couches). Pistes, arcs, zones, contour et trous sont repris ; un composant connu du jeu se brase, les autres pastilles restent nues. Un fichier sorti du jeu se redessine, un autre se taille tel quel et n'est pas contrôlé ici. `Kicad.ecrire` rend un fichier que `kicad-cli pcb drc` accepte sans erreur, prêt pour les Gerbers.
- Ajouter un composant : ses broches dans `pieces-braser.py`, puis `outils/empreintes.py`.

Ce que le jeu simplifie : le contrôle ne regarde que ce qui se touche, pas l'épaisseur d'une piste pour son courant, ni les résistances d'une LED, ni les pattes réservées d'une puce ; seulement les pattes utiles des modules sont là. Avant de commander une vraie carte, relis-la dans KiCad.

## Les lignes de fabrication (`Chaine`, `Ligne`, `Fabrication`, `Tapis`, `client/Lignes`, `outils/pieces-chaine.py`)

Capacité `chaine@1`. **Aucun bloc usine** : une ligne est tout ce qui se touche autour d'une régie. Ses postes sont les machines de la fabrication à la main ; `machine.chaine` (regie, bras, test, convoyeur, caisse) ajoute ce qui les relie.

- **Les postes** : tête sous un portique et au-dessus d'un plateau = imprimer ; fraise = graver ; fer + bras = braser ; prise de test + bras = essayer ; bras seul = assembler. Chaque outil prend le bras le plus proche, à moins de 60 cm. Il faut au moins un bras qui assemble et un qui essaie. Sans imprimante, fer ou fraise, on fournit la coque, l'électronique ou le circuit tout faits.
- **Le modèle** : un plan, un bion ou un cubion garni. `Fabrication` en déduit la recette, rien n'est écrit à la main ; `machine.coques` de la régie dit quelle forme imprimée habille chaque bion du mod. Un bion inventé doit avoir été fait ou essayé une fois à l'établi. D'un cubion on ne copie que la disposition et les dessins, jamais un réglage qui vaudrait de la matière.
- **Un circuit remplace les fils** s'il a les mêmes composants, ou si une recette de montage de l'univers l'accepte pour ce bion.
- **Aucune boucle** : chaque ligne connaît l'heure de son prochain changement. On la réveille aussi quand on y met, prend, monte ou branche quelque chose. Son heure s'arrête sans courant. Elle vit dans la sauvegarde du monde (`nexus_chaine`) et avance donc blocs déchargés, avec son stock. Mesuré avec 50 lignes en marche : environ 0,1 ms par tick ; un jour de jeu rattrapé pour les 50 : moins de 0,1 s.
- **Rien ne se perd** : un poste garde ce qu'il a pris (`pris`, grammes, étain) jusqu'à ce que sa pièce parte. Poste retiré, modèle changé, régie démontée : tout revient, entier.
- **Entonnoirs** : la caisse est un stockage d'objets ; la case 0 reçoit ce qui sert, les autres donnent ce qui est fini.
- **Le dessin** : le serveur n'envoie que les départs et les arrivées ; chaque jeu calcule les mouvements. Les pièces mobiles portent `bouge` et ne sont plus dans le décor.
- **Quand le jeu triche** : bras, prise de test, régie, convoyeur et caisse sont à l'échelle mais sans plan réel (« idée ») ; un vrai bras de cette taille n'aurait pas la précision pour souder. Les durées sont raccourcies, comme pour l'imprimante.

## Les faces qui automatisent (`Convoi`, `Voie`, `Automate`, `Foreuse`, `Pince`, `Poseuse`, `Taupe`, `Comptoir`, `client/Convois`, `outils/pieces-machines.py`)

Capacités `face@1`, `tapis@1`, `foreuse@1`, `tri@1`, `pince@1`, `poseuse@1`, `four@1`, `comptoir@1`. Une pièce d'univers avec `"face": true` se clipse sur le côté d'un cubion comme celles du mod : elle regarde le nord, sa profondeur (16 mm au plus) est son épaisseur. Deux faces voisines partagent leur arête (`Pose.arete`).

- **Un tapis** : `"tapis": {"dessus": "nord", "sens": "haut"}`. Un seul système : le `convoyeur` des lignes en est un aussi (à plat, vers l'est). Un tapis dont le dessus regarde le sol ne porte rien.
- **Une voie** (`Voie`) = les tapis d'une même machine qui se suivent. Une file, l'heure d'arrivée de chaque objet, et un seul rendez-vous : le premier au bout. L'heure s'arrête sans courant. 77 mm entre deux objets, 40 ticks par bloc. Une voie peut se verser au milieu d'une autre.
- **Au bout** : une autre voie, un coffre devant puis dessous, une porte ouverte ; sinon ça attend. Tapis retiré : ses objets tombent ; bloc pas chargé : ils sont rendus quand il l'est (`perdus`). Gardé dans `nexus_convoi`, donc avance blocs déchargés, jusqu'à un coffre qui ne l'est pas.
- **Le dessin** : ni entité, ni paquet par objet et par tick. Le serveur dit ce qui entre et sort (`VoieGestes`), le jeu refait le même calcul.
- **Une foreuse** : `"foreuse": {"outil": "minecraft:iron_pickaxe", "vitesse": 2}`. Durée = dureté × 30 / vitesse. Elle respecte l'outil nécessaire, les protections (`BreakEvent`, `Envoi.protege`, déplacements en cours), ne touche ni aux blocs qui contiennent quelque chose, ni aux pièces, ni aux tuyaux. Ce qui tombe entre dans `reglage.soute` au même tick que le bloc disparaît, puis s'écoule ; dès 4 piles, elle attend. `reglage.fore` dit où elle en est.
- **Une trieuse** : un tapis avec `"tri": true`, toujours le bout de sa voie. L'objet s'arrête en son milieu ; montré (`reglage.tri`, quatre au plus, `Convoi.cle`), il part à droite, ou à gauche s'il n'y a rien à droite ; sinon tout droit. À chaque objet choisi (à tous si rien n'est montré) : un signal de redstone de 8 ticks et « Quand un objet passe » dans les programmes des bions montés avec elle. Le filtre est aussi dans la voie, donc elle trie blocs déchargés.
- **Une pince** (`"pince": true`) prend à 128 mm derrière son milieu et pose à 128 mm devant. Elle ne prend que ce que l'autre côté accepte ; une pile sur un tapis, 16 objets dans un coffre.
- **Une poseuse** (`"poseuse": true`) pose un bloc devant elle dès que la place est libre, par la main d'un faux joueur (les protections s'appliquent). Elle se sert sur le tapis ou dans le coffre d'à côté. **Une pièce** suit le même calcul qu'à la main (`Grille.viser`, puis `BionItem.poser` revérifie) : elle part au ras de la face, va tout droit un bloc au plus, et s'arrête sur ce qu'elle touche. Son avant regarde la poseuse, son haut est le sien ; si les connecteurs ne le permettent que dans un autre quart, elle prend celui-là. Contre une autre pièce, elle ne la pose que reliée (clip, accroche, cage). Un cubion garni se pose sur un tuyau. À la main, on lui donne une pièce par devant.
- **Un four** : un tapis avec `"four": 40` (ticks par objet), toujours le bout de sa voie. Ce qui devient un lingot (recette de four, étiquette `c:ingots`) s'arrête en son milieu, le reste passe. L'heure de fin est dans la voie (`Voie.cuit`), donc il fond aussi blocs déchargés, s'arrête sans courant, et ne prend ses watts que quand il chauffe (`Machines.prendre`).
- **Un comptoir** (`"comptoir": true`) : le magasin dans une usine, au compte de qui l'a posé (`reglage.compte`, retiré dès qu'on le reprend). On lui apporte : ce qui sert à la ligne montée avec lui y va, ce que `Magasin.RACHAT` prend est vendu (même plafond par jour), pierre, terre, sable et gravier sont repris pour rien, le reste va dans 27 bacs où une pince le reprend ; plein, il refuse. Il commande : ce qui manque à la ligne (sous deux exemplaires, il remonte à quatre) et une pile d'avance de ce qu'on lui a montré ; payé à la commande, deux tuyaux ou deux charbons pour un crédit ; la ligne ne dépense jamais ce qui rachètera deux piles de cette avance, sinon plus rien n'entre et tout s'arrête ; livré après `Magasin.DELAI`, gardé dans `reglage.achats` puis `stock`. Un tapis ou une pince nourrit aussi un **foyer** (`Convoi.Foyer`), jamais au-delà de ce qui y tient.
- **La galerie** (`Taupe`) : une foreuse clipsée devant un cubion sur tuyau. Au bout du tuyau elle mine, pose un tuyau de sa réserve (64), avance ; un seul tuyau suffit : elle va là où le joueur regardait, ou du côté cliqué. Les minerais (`c:ores`) qui touchent son tuyau sont pris, et le filon suivi à 3 blocs ; s'il y en a un à deux blocs dans une paroi, son foret y va en cassant la roche qui l'en sépare (sans ça, une galerie coûtait plus de tuyaux qu'elle ne rapportait). Soute pleine (9 piles), plus de tuyaux ou plus assez de courant : il rentre, verse sur le tapis ou dans le coffre qui touche son départ (un coffre à tuyaux ne reçoit le butin que s'il est seul), et repart.
  - **Son courant** est dans les faces batterie clipsées sur lui : les watts de la foreuse quand elle mine, 30 W de moteurs quand il roule. Il garde de quoi revenir (`reglage.loin`), ne repart qu'avec de quoi aller au bout et en revenir (`reglage.long`), et se recharge à 500 W par face sur les batteries et foyers de ce qui touche son départ. Sans courant il attend et le montre ; un cubion sans foreuse roule toujours gratuitement.
  - **Eau, lave, vide** : le tuyau prend la place du liquide et rien ne le traverse. `TUYAU` et `CADRE` sont `forceSolidOn` : sans ça, une coulée les arrachait et tout tombait. Elle renonce après 128 blocs vides (8 à ciel ouvert), ou quand, partie pleine, elle n'a plus rien pu faire au bout : la galerie est trop longue pour ses batteries (vers 1000 blocs). Du gravier qui tombe : elle attend qu'il soit posé. Bloc trop dur ou interdit : elle rentre, se vide et reste là, en disant pourquoi.
  - **La redstone** : avec une foreuse, il n'écoute pas celle des pièces du mod posées contre son tuyau. Le signal d'une trieuse de son quai l'arrêtait.
- **Interdire** : dans `univers.json`, `"creuser": {"neant:neant": false}`. Un univers inclus ne règle que ses propres dimensions.
- **Mesuré** : 200 tapis avec 250 objets et 20 foreuses, 0,3 ms par tick environ (0,2 à 0,7 selon la charge du serveur).
- **Une usine complète, seule sur un vrai terrain** (`outils/essai-usine.py`, le temps accéléré, sans personne) : 3 h de jeu sur cinq terrains, rien de bloqué, perdu ni doublé (autant de bions au coffre que la ligne en a faits). 40 bions à y -57, 23 à -40, 17 à -10, 11 à 16, 6 à 45 : plus c'est profond, plus elle rapporte. Une usine et ses blocs chargés : 0,17 ms par tick. Dix usines : 3,4 à 5,2 ms, contre 3,3 à 4,7 pour les mêmes 1 600 chunks sans elles, donc sous le bruit de la mesure (`--cout`).
- **Quand le jeu triche** : 150 W ne percent pas un mètre cube de roche en une seconde, et la foreuse de 128 mm creuse le bloc entier. Celle de la galerie attrape un minerai à 3 blocs, et ses batteries se rechargent vingt-cinq fois plus vite que de vraies cellules. Le four fond un lingot en deux secondes. Tapis et foreuses n'ont pas de vrai plan (« idée »).

## Les capteurs (`Capteurs`, `Valeurs`, `client/Sonde`, `outils/pieces-capteurs.py`)

Capacité `capteur@1`. `"mesure": {"genre": "distance", "portee": 4}` dans une pièce suffit : elle lit le monde du jeu, montre sa valeur sous le viseur, et un clic ouvre sa jauge (quoi mesurer, seuil, sens). Genres : `distance`, `ultrasons`, `lidar`, `radar`, `camera`, `thermique`, `magneto`, `air`, `lumiere`, `sol` (0.51).

- **La valeur circule par les connecteurs** (`Valeurs.dire`) : une matrice montre le nombre, ou l'image de la caméra, de la thermique, du laser et du lidar ; un comparateur la lit de 0 à 15 ; un bion inventé réagit à « Quand la mesure dépasse / passe sous » et « Seulement si la mesure dépasse ».
- **Le seuil allume** (`Valeurs.tenir`) : comme si on basculait le cubion. Lampes, interrupteurs, faces qui travaillent et radio suivent, seulement au passage du seuil : une main peut reprendre entre-temps. 2 % de jeu, pour ne pas clignoter. Deux capteurs : il suffit d'un, ou les N à la fois (réglage « tous » dans la jauge, le même pour tout l'assemblage).
- **Capteur parti** : ce qui le suivait redevient libre au tour d'après (`Valeurs.change`). Un dessin fait à la main n'est jamais écrasé.
- **Dans un cubion sur tuyau** : seuil passé, il s'arrête ; libre, il repart, sauf ordre donné entre-temps.
- **Ce que ça coûte** : deux mesures par seconde, une pour les images, étalées sur les tours, 200 au plus par tour. 800 capteurs : 2,3 ms par tour. L'image n'est calculée que si une matrice est reliée et un joueur à 24 blocs.
- **Comme en vrai** : le laser traverse le verre ; l'écho non, la laine l'avale et une surface rasante ne le renvoie pas ; le radar traverse les murs, pas le métal.
- **Simplifié** : ils ne prennent pas de courant, comme les autres petits bions. Température, humidité et CO₂ sont calculés (climat du lieu, nuit, pluie, qui respire, feux), le jeu n'en a pas. Portées des vrais modules, sauf la caméra et la thermique (16 et 12 m).

## Les contrôles (`Commandes`, `client/Clavier`, `outils/pieces-controles.py`)

Capacité `controle@1`. `"commande": {"genre": "curseur"}` dans une pièce : `bouton`, `touche`, `clavier`, `trackpad`, `molette`, `joystick`, `curseur`, `tactile`. Une valeur réglée à la main circule comme celle d'un capteur (`Valeurs`) : matrice, comparateur, bions inventés.

- **Où l'on touche compte** (`Commandes.ou`) : de 0 à 1 sur la façade, comme la pièce est tournée. Clic tenu = le jeu le répète tous les 4 tours ; sans nouvelle pendant 6, c'est lâché (`TENUS`).
- **Doser** (`Valeurs.forcer`) : la lumière d'une lampe et ses watts suivent, de 0 à 100 %. À zéro, tout le cubion s'éteint.
- **Piloter** (`Commandes.piloter`, `CubionTuyau.manette`) : à 4 blocs, ou à 128 si les deux ont un bion radio. Lâché, il s'arrête.
- **Touches** : 0 à 25 les lettres, 26 à 35 les chiffres, puis espace, entrée, effacer, haut, droite, bas, gauche. « Quand la touche est tapée » les entend, le joystick donne ses flèches.
- **La molette de la souris** ne change pas d'objet quand on vise un contrôle qui tourne : le serveur le dit (`Lu.roule`).
- **Frapper** (`Commandes.frapper`, capacité `frappe@1`) : main nue, clic sur une pièce qui n'a pas de geste à elle ; le `bion-frappe` de sa machine dit la case, 1 en haut à gauche à 9 en bas à droite, comme un téléphone vu de dehors. Accroupi, on prend la pièce.
- **La bande** (`tsoin`, `Commandes.noter`) : elle s'accroche à `Valeurs.dire`, donc tout contrôle présent ou futur s'enregistre. Un geste = `source << 26 | valeur << 12 | tours depuis le précédent` ; 512 gestes, 16 sources, repérées par « pièce#rang » pour survivre à un déplacement. Ce qu'elle rejoue ne s'enregistre pas (`redit`).

## Les idées qui s'ajoutent (`Serrure`, `Paroles`, `Commandes`, `outils/pieces-idees.py`, `outils/voix-buzzer.py`)

Capacité `serrure@1`, pour ce qui ferme et ce qu'on tient en main ; les autres genres restent dans `controle@1`.

- **`"serrure": true`** : le pêne touche un coffre, une porte, une trappe ou un portillon. Cubion éteint = fermé, pour l'ouvrir comme pour le casser ; fermé, seul celui qui l'a posé le décroche, ou change quelque chose à la machine. **Simplifié** : ni les entonnoirs ni les explosions ne sont arrêtés. Voulu : un cadenas posé sur le coffre d'un autre n'est pas définitif, une TNT ou un admin l'enlève.
- **`"carte": true`** : un numéro, tiré au premier usage. Un bion NFC sans carte apprise obéit à tous les badges ; accroupi, la première apprise devient la maîtresse et ouvre dix secondes pour en ajouter ou en retirer. 32 au plus.
- **`"telecommande": true`** : quatre flèches, un cubion à œil infrarouge (`bion_ir`) chacune. Elle le bascule à 16 blocs, s'il n'y a pas de mur ; le verre laisse passer.
- **`macro`** (clavier pilotable) : retient ce qu'on tape, le retape au signal, y compris les flèches d'un cubion sur tuyau.
- **`empreinte`** : le premier joueur qui le touche est son maître ; accroupi, il ouvre dix secondes pour en ajouter ou en retirer un. La liste ne sort pas avec un plan (`Paquet.propre`).
- **`regard`** : accroupi, regarder un contrôle le presse, sans les mains.
- **`compteur`** : +1 à chaque signal, et il circule comme une mesure. **`buzzer`** : au signal, il dit un mot ou le nombre qui circule (`Paroles`).
- **La voix** : 115 mots enregistrés une fois avec Piper, voix `fr_FR-siwis`, tirée du corpus SIWIS (CC BY 4.0, Université d'Édimbourg). Ces sons gardent cette licence, le reste du dépôt est en MIT.

## Tension, chaleur et gestes (`Nature`, `Chaleur`, `Actionneur`, `outils/pieces-energie.py`)

Trois capacités, toutes dans `machine` : `tension@1`, `chaleur@1`, `geste@1`. Rien n'est propre à une pièce.

- **5 et 12 V** : `"volts": 12` dit qu'une pièce demande du 12 V, `"douze": 36` combien de watts de 12 V elle en donne à sa machine. Sans assez de 12 V, la pièce ne s'allume pas et ne prend rien ; rien ne grille jamais. Un clic dit ce qui manque (`Nature.manque`). Le 12 V reste dans sa machine : un câble n'en transporte pas.
- **La chaleur ne se propage pas** (`Chaleur`) : elle est lue quand une machine est relue ou qu'un voisin change. Le lieu a son climat (le même que le bion air), la lave, le feu et la glace ont leur température au toucher.
- **`"chaud": {"watts": 10, "pour": 250, "cote": "nord"}`** : du courant avec l'écart entre ce côté et l'opposé, au prorata. Un ventilateur dans la même machine : un quart de plus. Un Stirling sur son foyer ne compte pas deux fois.
- **`"chimie"`** d'une réserve : `li` (gelé, moitié moins de force ; trop chaud, charge deux fois plus lente), `fer` (la chaleur ne le gêne pas), `condo` (rien ne le gêne ; il ne donne que ce que les autres réserves ne peuvent pas donner, puis se remplit sur elles). `"abri": true` tient toute la machine à 20 °C et arrête les explosions.
- **`"geste"`** : `souffle`, `froid`, `chaud`, `servo`, `moteur`, `roue`, `vibreur`, `air`, `aimant`. Une face qui travaille comme les autres (`Automate`) : clic, signal, seuil d'un capteur ou « Commander les machines ». Moteur et roue font un quart de tour par ordre puis se rendorment ; un servo garde sa position.
- **`"telecommande": true`** sur un interrupteur : un signal le bascule, donc une radio ou un infrarouge aussi.
- **Protégé** : tout geste qui change un bloc demande à `Foreuse.ferme`, comme une foreuse.
- **Le jeu triche** : la lave ne refroidit pas ; un vrai module Seebeck fondrait contre elle ; un Peltier de 30 W mettrait des heures à geler un mètre cube ; l'aimant porte à trois blocs ; une roue de réaction ne ferait que pencher un cubion posé ; un condensateur ne perd rien au repos. Les accus ne s'usent pas.

## La tenue (`Tenue`, `client/Tenues`, mixin `Chaleur`, `outils/pieces-tenue.py`, capacité `tenue@1`)

L'universal suit du xerboxion. **Un vêtement est une cage** (`creux`) avec des connecteurs vers dehors : posé, on y clipse des bions comme partout ; à main vide on le reprend avec tout ; clic droit, on l'enfile (case d'armure, ou présentoir).

- **`"tenue": {"place": "tete" | "haut" | "bas"}`** : un vêtement. Les bottes restent au joueur. Autour du tissu, la boîte laisse 80 à 96 mm : ce qui est dedans part avec lui. Les connecteurs de 28 prennent les bions, ceux de 64 les faces.
- **Rien n'est propre à un bion** : `Tenue.fiche` déduit ce qu'il fait porté de ce qu'il fait posé (`machine`, `mesure`, `cerveau`, `liaison`). Un bion qui ne sert pas porté le dit à l'écran. Seule la visière est faite pour ça (`"tenue": {"genre": "visiere"}`).
- **Le courant** (`servir`, deux fois par seconde) : le soleil, puis les accus ; le cerveau d'abord, la visière, les capteurs, la lampe, la chaleur en dernier. Le 12 V se compte comme dans une machine. Pas assez : le bion s'éteint et dit pourquoi.
- **Sans cerveau**, pas de capteur, pas de visière, pas de régulation : seulement la lampe, l'aimant, le bouclier.
- **La chaleur** : le tissu suffit de 10 à 30 °C. Au-delà, il manque de 0 à 1,2 ; un chauffant compense 1, un Peltier 0,5, un ventilateur 0,35 (rien si l'air dépasse 40 °C). Ils ne prennent que ce qu'il faut.
- **Ce que ça change** : à bonne température on se fatigue jusqu'à 40 % moins ; un chauffant empêche de geler ; du froid ou un bouclier, et le magma ne brûle plus ; un bouclier retire 40 % du feu et 25 % des explosions, et garde les accus à 20 °C. La lave tue toujours.
- **L'énergie est en mémoire** pendant qu'on porte la tenue, et revient dans les accus (`r.J`) toutes les 5 s, à la mort et au départ. Enlever un vêtement peut perdre jusqu'à 5 s de dépense, jamais en créer plus.
- **Le dessin** : les quads du vêtement et de ses bions, rangés par membre, refaits seulement quand il change. Un joueur fait 960 mm pour 16 pixels de son modèle.
- **La lampe** pose un bloc `light` chez le joueur seulement, jamais dans le monde.

- **Cinq genres faits pour être portés** (`"tenue": {"genre": …}`) : `visiere`, `montre` (l'heure et la charge ; elle a son propre cerveau), `elan`, `coque`, `pas`.
- **La turbine de saut** (`elan`) : la touche saut, en l'air. Lever 80 kg d'un bloc demande 800 J ; elle en prend 1000 d'un coup, deux poussent ensemble au plus, une demi-seconde entre deux. Seuls des supercondensateurs pleins peuvent les donner si vite (`Tenue.reserve`). Elle freine une chute pour 800 J par bloc au-delà de trois. Le client demande, le serveur décide.
- **Une plaque d'acier** (`coque`) : 2 points d'armure et 1 % de vitesse en moins, six comptées au plus.
- **La dynamo de genou** (`pas`) : ses watts au pas ordinaire, au sol, sur ses jambes (`Tenue.marche`) ; deux comptées au plus. Courir ne donne pas plus.
- **Un vibreur et un radar** : le plus proche monstre dans ton dos, à portée du radar, fait battre la ceinture, du côté d'où il vient, toutes les 1,5 s.

Là où le jeu triche : un joueur n'a pas froid dans le jeu de base, donc la tenue ne sauve de rien d'autre que la poudreuse, le magma et la faim ; et 1,4 kWh tient dans quatre batteries légères comme l'air.

## Ce qui roule et ce qui marche (`Robot`, `client/Robots`, `outils/pieces-robots.py`, capacité `robot@1`)

Le joueur monte ce qu'il veut dans un bloc ; des roues ou des pattes clipsées dessous en font un robot. Rien n'est propre à un modèle.

- **`"machine": {"appui": {"type": "roue", "watts": 2}}`** : `roue` (motrice), `folle` ou `patte`. Le devant de la pièce est son côté dehors.
- **Pas une entité** : tout le bloc saute au bloc suivant en un seul tour (`Robot.sauter`), ses pièces passent d'un `CadreBE` à l'autre, énergie comprise. Elles sont toujours dans un bloc et un seul : rien à perdre ni à doubler. Capteurs, programmes, radio et foreuses marchent sans rien savoir. En passant d'un terrain à l'autre, les deux sont écrits sur le disque tout de suite.
- **Le trajet se dessine chez le joueur** (`CadreBE.Va`, `client/Robots`) : un robot n'est jamais dans le décor, même arrêté (`CadreBE.roule`) : le décor se refait trop lentement, on le verrait en double au départ. Ses pièces glissent de l'ancien bloc au nouveau avec deux tours de retard. Les boîtes marquées 3 tournent (roue) ou vont en alternance (patte).
- **Ce qu'il lui faut** (`Robot.examiner`, seule règle) : une roue motrice de chaque côté, de quoi ne pas basculer (roue folle, deuxième essieu ou bion gyro), ou deux pattes de chaque côté ; une batterie ; tenir dans un bloc, sans câble ni pièce posée à côté. L'écran dit ce qui manque.
- **Son devant** est là où regarde son premier capteur, sa pince ou sa foreuse ; sinon, là où regardait celui qui le conduit.
- **Ses ordres** : à la main (clic sur une roue, les touches pour marcher), un joystick à 4 blocs ou par radio, ou les blocs « Avancer » et « Tourner », qui se suivent (16 au plus), avec « Quand il est arrivé » et « Quand il est bloqué ». Un simple signal le fait partir tout droit, un autre l'arrête ; s'il porte un capteur de distance qui regarde devant, il contourne ce qu'il voit, sinon il s'arrête contre. Il n'a aucun autre comportement.
- **Une roue** s'arrête au bord d'un trou et devant une marche ; **une patte** passe un bloc de haut ou de bas. Devant quelqu'un, les deux s'arrêtent.
- **Sa batterie** se remplit sans câble à l'arrêt contre une machine sous tension, ou posé dessus.
- **Le bras** (`Bras`, geste `bras`) : en marche il prend devant lui, dans cet ordre, ce qu'un tapis, un coffre ou le sol tient (16 au plus), sinon un bloc léger (dureté 2 au plus, sans contenu, là où le joueur a le droit). Arrêté, il le repose. Ce qu'il tient est dans sa `soute`, comme une pince : il voyage avec le robot, et tombe si on le démonte. Le robot attend la fin de son geste.
- **La manette** : accroupi sur un robot, elle l'apprend (`rb.id`, gardé par la pièce qui le porte). Elle le retrouve à 32 blocs, 128 avec un bion radio.
- **Une chenille** (0.70.0) va comme une patte (marche d'un bloc, boue) et n'a pas besoin de roue folle. **Un coussin** (`coussin`) porte seul, au sol comme sur une eau dormante.
- **Dans l'air** (`Robot.planer`, capacité `drone@1`) : quatre `helice` droites, un bion gyro, une batterie. `Forme.vole` hors de l'espace : pas d'élan, un bloc en 7 tours, haut et bas compris ; immobile, il dépense autant (`rester`). Plus personne aux commandes, ou à plat : il descend jusqu'au sol (`descendre`), même déchargé puis rechargé.
- **Une porte** ouverte dans le même jeu se passe comme un bloc de plus. Vers une autre machine, il s'arrête devant.
- **Le jeu triche** : il va de bloc en bloc et par quarts de tour ; une patte de 12 cm ne monterait pas un mètre ; la vitesse est la même quel que soit le poids ; la charge sans fil du xerbot passe par une bobine Qi de 5 W, ici par ce que la batterie accepte. Un écran ou un projecteur se redessine à l'arrivée, pas pendant le trajet.

## Dans l'espace (`Espace`, `Amarrage`, `Robot.voler`, `client/Ailes`, `outils/pieces-espace.py`, capacité `vol@1`)

Un engin est un robot (plus haut) qui a des propulseurs au lieu de roues. Tout ce qui vaut pour un robot vaut pour lui : manette, blocs « Avancer » et « Tourner », portes, rien de perdu ni de doublé.

- **Une dimension sans pesanteur** : `"espace": {"atelier:orbite": {"champ": true, "quai": [5, 64, 5], "station": {"structure": "atelier:orbite", "ou": [0, 63, -4]}}}` dans `univers.json`. Gens, bêtes et objets y flottent ; saut monte, accroupi descend, un plancher tout proche retient. Le soleil ne s'y couche pas. Sous le bas du monde, on rentre chez soi : personne n'y reste coincé.
- **La station** est posée par le mod, une fois par monde, au premier passage. Pas une structure du jeu : il la tournerait au hasard, et le quai où arrivent les portes avec. Démontée, elle ne revient pas.
- **`"appui": {"type": "gaz"}`** (60 bouffées), **`"ion"`** (du courant, de plus en plus vite), **`"coupleur"`** (tourne, si `champ`). Un propulseur pousse à l'opposé de sa tuyère. Une poussée lance l'engin, il file ensuite sans rien dépenser ; la poussée contraire l'arrête. Avec un `viseur-etoiles` il freine seul dès qu'on lâche. Sans rien pour tourner, il ne tourne pas. Au sol : « Trop lourd ici ».
- **L'amarrage** (`"amarrage": true`) : deux faces l'une devant l'autre se calent au millimètre, puis courant, données et gaz passent. Le port fixe doit être au ras du bord de son bloc. Un ordre de bouger lâche tout. Au sol aussi, à la même hauteur. Le gaz revient aussi hors de l'espace.
- **`"deplie": "ailes"` ou `"tiges"`** : les boîtes marquées 3 s'ouvrent quand la pièce marche (`client/Ailes`). Elles ne prennent pas de place : un panneau ouvert peut frôler un mur. Un panneau qui se déplie ne fait pas de mur avec ses voisins.
- **Le ciel** : `"vide": true` dans `ciel` montre les étoiles à toute heure, sans brume, et n'éclaire que du côté du soleil.
- Une structure écrite par un outil doit mettre `"liens": 2` dans chaque cadre, sinon ses pièces passent pour posées avant les connecteurs et tout ce qui se touche se relie.
- **Le jeu triche** : il va de bloc en bloc ; un vrai propulseur ionique mettrait des mois ; un vrai port de cubion demande un guidage au millimètre ; la station n'a pas d'orbite, c'est le décor qui est peint ; une bouffée de 10 mN ne lancerait pas 2 kg à 2,5 m/s ; on y respire.

## Copier et découper une forme (`Scan`, `outils/pieces-scan.py`, capacité `scan@1`)

- **Geste `scan`** : trois secondes, puis la forme de ce qui est devant : une pièce de son bloc, sinon ce qui se tient à moins de 3 blocs, 16 × 16 × 16 au plus, sans le sol naturel. Jusqu'à 200 mm, copie à la vraie taille ; au-dessus, réduite à 128 (une bobine y suffit). Gardée dans son réglage `scan`. Une imprimante à 8 blocs ou moins la propose (clé `scan:…`), au prix du filament.
- La copie est une **forme** (`Modele`, 256 boîtes) : jamais ce que fait la pièce, ni ce qu'il y a dans un coffre.
- **Geste `laser`** : une planche, une dalle, de la laine, du cuir ou du papier, au sol ou dans le coffre d'en face, devient des plaques de 128 au dessin 16 × 16 d'une face branchée avec lui, sinon le côté ajouré d'un cubion. Ce qui ne tient à rien tombe : il ne garde que le plus gros morceau. `"face": true` dans un `Modele` : un connecteur derrière.
- **Le jeu triche** : un vrai scan demande de tourner autour de l'objet ; 40 W électriques, c'est une diode de 5 W de lumière, plusieurs minutes par plaque.

## Le baby-foot (`BabyFoot`, `client/Baby`, `outils/pieces-baby.py`, capacité `baby@1`)

- `"machine": {"jeu": "baby-foot"}` : une moitié de table. Deux bout à bout, à la même hauteur, font un jeu ; la moitié qui regarde le nord ou l'ouest est la rouge, et c'est sa place qui nomme la partie.
- **Le serveur joue** (`BabyFoot.Partie`, sans rien du monde, donc essayable seule) : dix petits pas par tour, un message par tour à 32 blocs. Le jeu de chacun dessine entre deux messages. Un client n'envoie que « ma barre va là » et « je tire » : la vitesse des barres est bornée chez le serveur.
- Toutes les barres d'un camp glissent ensemble : une souris suffit. Sans adversaire, un robot joue, avec du retard et des erreurs. Une partie sans joueur s'arrête et ne coûte plus rien.
- Un but tiré d'une barre de cinq est refusé. Les 24 derniers tours sont gardés : après un but, ils repassent quatre fois plus lentement. Dix buts gagnent.
- Chaque moitié garde les buts de son camp (`reglage.buts`) et envoie un signal à son bout.
- **Le jeu triche** : quatre mains tiendraient huit barres une par une ; la balle ne quitte jamais le plateau.

### L'acier et les cadres (`outils/pieces-acier.py`)

Aucun Java : `ossature` fait tout. `coin-acier` (16 mm) + `arete-goupilles` (96 mm) = 128 : huit et douze font la cage d'un cubion, qui se démonte pièce par pièce ; ce qu'une arête reliait se coupe avec elle. `barre-1m` et `barre-128` font les charpentes plus grandes. Dans une cage faite à la main, un bion doit toucher une arête ou un coin pour y être relié (dans un vrai `cubion`, il suffit d'être dedans).

## Les ordinateurs (`Ordi`, `Unite`, `Cadran`, `Souris`, `Disque`, `client/Ordis`, `client/OrdiEcran`, `outils/pieces-ordi.py`, dossier `ordi/`, capacité `ordi@1`)

Une tour, de vraies pièces dedans, et **un vrai Linux** qui tourne sur un processeur RISC-V émulé en Java ([Sedna](https://github.com/fnuecke/sedna), MIT). Rien n'est dessiné à la main à l'écran : ce qu'on voit est la mémoire d'image de la machine.

- **Une pièce dit son rôle** dans son fichier : `"ordi": {"role": "ram", "mo": 32, "watts": 2}`. Rôles : `boitier`, `panneau`, `carte-mere`, `cpu` (`mhz`), `ventirad`, `ram` et `disque` (`mo`), `alim`, `gpu`, `wifi`, `ventilo`, `ecran` (`zone` : son image sur la façade, en mm), `clavier`, `souris`. Une pièce nouvelle ne demande pas de code.
- **Le montage** est celui des autres pièces (`prises`, `accroches`), plus un `cran` : le détrompeur, un seul sens possible. `parois` dit quels côtés d'une pièce creuse sont en tôle : on ne vise et on ne monte rien au travers, ni à travers un panneau posé.
- **Allumer** : un clic sur la façade. `Montee.lire` regarde ce qui est vraiment monté. Pas de courant : rien. 2 bips : processeur, 3 : mémoire, 4 : disque, 6 : trop de machines allumées dans ce monde, 1 : tout va bien. Un clic de plus éteint proprement ; un autre coupe.
- **Chaque pièce compte** : la mémoire est celle que Linux voit ; les MHz sont ceux du processeur ; sans ventirad il chauffe en 15 s, fume et tourne quatre fois moins vite ; sans ventilateur, un quart de moins au bout d'un moment ; la carte graphique passe de 640 × 400 à 1024 × 640 et ouvre un deuxième écran. Il recopie le premier tant qu'aucun programme n'écrit dans `/dev/fb1`. Une pièce retirée allumé : il s'arrête là, ce qui n'était pas écrit est perdu (5 s au plus).
- **Écran, clavier, souris** se branchent en USB-C, à la chaîne si on veut. Un clic dessus et on tape ; l'écran se voit à 32 blocs, par tous.
- **Un disque** (`Disque`) = l'image livrée avec le mod, commune, plus les blocs de 4 Ko changés, dans `monde/nexus_disques/ID.nxd`. La pièce porte l'ID : le système et les fichiers la suivent. Le fichier peut venir d'ailleurs : tout y est vérifié à l'ouverture. Une copie du mode créatif dont l'original tourne reçoit un disque neuf.
- **Serveur arrêté, bloc déchargé** : la machine est figée dans `monde/nexus_ordis/CARTE.gel` et reprend au même endroit, à la bonne heure.
- **Le bac** : la machine n'a ni accès aux fichiers, ni aucun réseau de l'hôte ; elle ne connaît que son disque, son écran, son clavier et sa souris. Elle tourne hors du fil du jeu, sur deux fils de faible priorité qui se partagent un crédit de temps. Plafonds dans `univers.json` : `"ordis": {"machines": 8, "mo": 256, "coeurs": 1, "disques": 2048}` (au plus 16, 512, 2, 16384). Personne à 48 blocs : elle dort et ne coûte rien.
- **Mesuré** (4 cœurs, 24/12) : démarrage en 2 à 4 s ; au repos quelques centièmes de cœur ; 8 PC à fond, 0,7 cœur en tout et 2 à 3 ms par tour de jeu ; environ 70 Mo de mémoire par PC de 64 Mo. `/nexus ordis` montre chacun.
- **Le portable** (`portable`, `portable-ouvert`) : une pièce, deux formes ; ses barrettes, son SSD et sa batterie se montent par le dessous : la touche R, en main, retourne une pièce creuse et plate. Fermé ou emporté, il est figé ; rouvert, il reprend. Sa batterie est une réserve comme les autres et se recharge en USB-C.
- **Le dock** (rôle `dock`, `dock-usb-c`, `outils/pieces-dock.py`) : cinq prises USB-C. Ce qui y est branché appartient à l'ordinateur au bout du câble, comme à la chaîne. Alimenté, il charge la batterie d'un portable **ouvert** à 45 W au plus ; il ne prend que ce qui entre.
- **Pièces usées** (`"r": {"use": 1b}`, ruine `salle-ordi`, `outils/ruines-ordi.py`) : une barrette ne donne que la moitié de sa mémoire, un processeur trois cinquièmes de sa vitesse. Les recettes `recup-*` en retirent puces et étain.
- **Le bureau** (`ordi/programmes/bureau.c`) : un vrai programme de ce Linux, qui dessine dans `/dev/fb0`. Terminal, fichiers, éditeur, navigateur, bion. `killall bureau` rend le terminal simple.
- **Ce qui sort de la machine** (`Prise`) : une prise de texte, `/dev/hvc0`, et rien d'autre. Une demande par ligne (`bions`, `lire N`, `ecrire N` + programme + `.`, `aide N`, `reseau`, `web URL`), réponse `ok` ou `non raison`, puis `.`. Tout est relu comme venant d'un inconnu.
- **Programmer un bion** : la pièce `prise-usb-c` dans son groupe, un câble jusqu'à l'ordinateur. `bion lire`, `bion ecrire`. Un plan est une donnée : le bion posé devient la pièce de son nouveau plan (`CadreBE.transformer`), compté pour le joueur au clavier.
- **Le navigateur tourne chez le joueur** (`client/Navigateur`, MCEF comme au téléphone), jamais dans le Linux ni sur le serveur. L'ordinateur propose une adresse https ; le joueur dit oui une fois par site. Il faut une carte Wi-Fi et une grande antenne.
- **Le Wi-Fi** : les trames d'une carte vont aux ordinateurs allumés à 64 blocs, dans le jeu seulement ; adresse `10.77.x.y` tirée de la carte. Aucun chemin vers le réseau de l'hôte.
- **Un disque passé dans un autre univers avant la 0.73** (`Demenage`, `/disque` ; depuis, les objets ne passent plus) : la pièce porte son nom et la clé de l'univers qui a ses fichiers. Au premier allumage, ils sont tirés par le courrier signé, vérifiés, puis effacés là-bas. Univers éteint : 4 bips, rien n'est perdu, on réessaie. Un univers ne donne que les disques partis de chez lui, et un disque rentré change de nom. L'image figée ne voyage pas : ailleurs, l'ordinateur redémarre.
- **Le Linux** : `ordi/construire.sh` le refait des sources officielles (noyau, BusyBox, nano, Lua, MicroPython), empreintes dans `sources.txt`. Il est sous GPL : `ordi/sources.sh` fait l'archive à poser à côté du modpack, à refaire à chaque changement de `ordi/`. Rien ne vient d'OpenComputers II ; deux petits correctifs du noyau viennent de la version de Buildroot de l'auteur de Sedna (GPL-2.0).
- **Pour un autre objet** (dock, poste de travail) : `Ordi.branches` suit les câbles depuis n'importe quelle pièce qui a une accroche `usb-c`.
- Là où le jeu triche : des disques de 64 et 128 Mo au lieu de gigaoctets, 50 MHz ; l'amorce et le noyau sont fournis par le jeu, pas lus sur le disque ; les câbles internes sont sous-entendus.

## Projeter sur les surfaces (`Projection`, `client/Projecteurs`, `shaders/core/projection`)

Capacité `projection@1`. `"machine": {"watts": 10, "projecteur": {"ouverture": 40, "portee": 8, "lumens": 20}}` : la pièce éclaire droit devant elle (le nord de sa forme), tant qu'elle a du courant. Un clic ou un signal l'arrête et la relance ; sur un tuyau, il faut une face batterie dans le cubion.
- **Rien n'est posé dans le monde, rien ne flotte.** Chez chaque joueur, les faces de blocs que l'objectif voit sont découpées exactement, puis repeintes en lumière par-dessus la vraie, avec leur matière. L'image suit donc le relief, passe les coins et s'étire de biais sans qu'aucune règle ne le dise. Refait seulement si un bloc, la lumière ou le projecteur change.
- **Ce qui l'arrête** : tout ce qui a une forme, cubions compris. Verre, eau et herbes la laissent passer. Joueurs et bêtes y font leur vraie ombre (huit au plus par projecteur).
- **Elle pâlit** avec la distance, de biais, et avec la lumière du lieu : lux du projecteur contre lux ambiants. En plein jour on ne voit presque rien.
- **Plusieurs qui se recouvrent, reliés au même réseau, font un seul terrain**, compté dans l'image du premier. Les autres n'y ajoutent que ce que le premier verrait aussi : une image n'est donc jamais deux fois au même moment.
- **Y mettre autre chose** (vidéo, plan) : un `Projecteurs.Montreur` de plus dans `MONTREURS`, qui rend une texture et sa place. Tic en est un.
- Coût : `-Dnexus.projection.mesure=true` l'écrit dans le journal du client toutes les 200 images.
- Limites : l'image ne se pose pas sur les gens ni les bêtes, seulement leur ombre ; huit projecteurs dessinés à la fois, à 48 blocs ; un pack de shaders peut la cacher.

## Les affiches (`Affiche`, `Scene`, `client/Affiches`, `client/AfficheEcran`, `outils/pieces-affichage.py`)

Tout ce qui montre de la lumière est une seule mécanique, capacité `affiche@1`. Une pièce le devient avec `"affiche": {"genre": "points", "points": [64, 64], "zone": [x0, y0, x1, y1, profondeur], "scene": "ciel", "couleur": "#ffffff", "lumiere": 13}`.

- `genre` : `uni` (une couleur), `dessin`, `points` (on voit les LED), `image` (écran), `encre` (se lit au jour, garde son image éteinte), `fil` (ruban : `"leds": [[x, y, z]…]`, 64 au plus, et `"taille"`).
- Le serveur ne garde que le réglage. L'image est calculée par chaque jeu (`Scene`, sans rien du jeu dedans) à partir du réglage et de l'heure du monde : tout le monde voit la même, rien n'est envoyé.
- Des panneaux pareils, dans le même plan, bord à bord et réglés pareil : un seul mur, une seule texture. Douze images par seconde, 3 ms par image du jeu, seulement ce qu'on voit.
- **Trois corps** : cinq orbites à trois masses égales qui reviennent à leur départ, calculées une fois chez le joueur (`Scene.chemin`), le pas raccourcit quand deux corps se frôlent. Le calcul est vrai, seules les couleurs sont choisies.
- Une valeur (`Valeurs`) arrive par les connecteurs : scènes « Mesure » et « Courbe » ; un curseur dose la lumière. Une affiche ne donne pas de redstone.
- `"socle": true` : un cubion posé dessus lance le film (`Affiche.contact`), joué par tout ce qui s'allume dans la machine.
- Un projecteur montre l'écran allumé de sa machine (`Affiches.projetees`).

### Le xerboxion sur un écran (`Glyphe`, `client/Vitre`, `outils/ensembles-xerboxion.py`)

- Scène `xer` : quatre koins aux coins, le xer au milieu, et un mot du lexique toutes les 5 s, qui se trace puis s'écrit. Les tracés de `Glyphe` sont ceux du lexique du xerboxion ; un mot sans glyphe n'est pas inventé. Elle marche sur tout ce qui a des points, l'encre comprise.
- Scène `page` : la vraie page xerboxion.org, posée sur le mur. Il faut internet dans la machine (`Affiche.tour` le vérifie toutes les deux secondes et écrit `web` dans le réglage) et MCEF chez le joueur ; sinon le mur montre le xer. Une seule page ouverte à la fois, celle du mur le plus proche à moins de 32 blocs, fermée après 10 s sans la voir. Un clic, « Ouvrir la page » : on s'en sert en grand.
- Le téléphone sans internet montre le xer dans son onglet Web.
- `Scene.Quoi` est gardé par son rang : une scène neuve se met toujours à la fin.
- `outils/ensembles-xerboxion.py UNIVERS` : le grand écran et les cubions du catalogue qui sont des assemblages de pièces déjà là.

## La musique (`Son`, `client/Sons`, `client/SonEcran`, `outils/pieces-son.py`)

Capacité `son@1` : `"son": {"lecteur": true}` ou `"son": {"portee": 16}` (blocs, 4 à 64). Un disque tendu est copié : la file ne contient que des noms, aucun objet ne s'y perd ni ne s'y double. Le serveur garde la file, le rang et l'heure de début ; la suite se calcule (`Son.cours`), rien ne tourne. Chaque jeu joue un seul son par lecteur, au haut-parleur le plus proche, et prend le morceau en route. Il mesure seize notes au passage (`Sons.Flux`) : c'est la scène « Musique ». Un signal : lecture ou pause ; un interrupteur tenu : il joue tant qu'il est allumé.

## La lumière qui parle, le plateau, le Rubik (`Rayon`, `client/Rayons`, `outils/pieces-rayons.py`)

Capacité `rayon@1` : `"rayon"` parmi `faisceau`, `oeil`, `porte`, `message`, `plateau`, `rubik`.

- Les faisceaux sont lancés cinq fois par seconde, seulement là où il y en a, à 32 blocs (`Capteurs.rayon` : le verre laisse passer, un mur ou un être vivant coupe). Le serveur écrit leur longueur dans la pièce ; rien ne part tant qu'elle ne change pas.
- Un œil ne voit que par sa façade. Une porte a deux yeux sur ses côtés (`Rayon.Calcul`) et ne suit que la lumière : un signal de sa machine ne lui fait rien.
- Un message : huit bits par lettre, dix par seconde. Coupé pendant qu'une lettre passe, elle devient « ? ». Les écrans de la machine qui reçoit l'écrivent.
- Le plateau retient le nom d'un objet, pas l'objet. Le Rubik garde 24 couleurs ; la pièce cuite dans le décor est cachée, `client/Rayons` la dessine pour que ses couches tournent.

## Les ensembles (`Ensemble`, `Ensembles`, `EnsembleItem`, `EnsembleRecette`, `client/EnsembleVue`, `client/EnsembleEcran`, `client/Jei`, `outils/ensembles.py`)

Capacité `ensemble@1`. **Une machine entière dans un seul objet, et rien de spécial une fois posée** : le mod sait la tenir, la poser, la reprendre en plan ; l'univers dit lesquelles existent.

- **Le fichier** : `ensembles/<nom>.json` = `nom`, `effet`, `mots` (ce qu'on tape pour le trouver), `rang`, `blocs` (`o` sa place, `pieces` avec `id`, `c` en cases de 16 mm ou `mm` si elle est vissée, `rot`, `r` ses réglages ; ou `genre` : `tuyau`, `anneau`), `roulants` (un cubion sur son tuyau) et `cables` (`[bloc, pièce, bloc, pièce]`). Le bouton « Exporter » du plan l'écrit.
- **L'objet porte tout** : son contenu est dans l'objet, pas seulement un nom. Il reste donc posable si l'univers le retire, et il voyage avec les définitions de ses pièces.
- **Poser** : tout ou rien. Chaque bloc et chaque pièce est essayé avant le premier posé ; le fantôme fait le même calcul et montre ce qui gêne.
- **Le prix** est la somme de ses pièces, jamais écrit à la main. Au magasin sa clé est `=univers:nom` ; un ensemble déjà vendu est retenu (`nexus_ensembles.json`), pour qu'une commande en route arrive même si l'univers change.
- **Rien ne se gagne** : monter prend exactement les pièces que démonter rend. Un plan ne garde ni l'énergie ni les objets de ce qu'on a lu ; monté à la main, l'ensemble prend l'état des pièces fournies.
- **Son plan** : la clé lit ce qui se tient (ou le bloc seul) ; il coûte un papier, se copie, et sert de modèle à une ligne de fabrication.
- **L'onglet créatif et JEI** sont construits avant l'arrivée de l'univers. On refait l'onglet à la réception, deux fois avec un réglage différent, car ModernFix saute une reconstruction identique.

## Les contrats (`Contrats`, `Epreuve`, `PlateauBlock`, `PlateauBE`, `client/PlateauVu`)

Capacité `contrat@1`. **Le vaisseau demande une machine, le jeu juge ce qu'elle FAIT, jamais avec quoi elle est faite.** Livrée, elle paie et ouvre un rayon du magasin. Le mod ne connaît aucun contrat : tout vient de l'univers.

- **Un contrat** : `contrats/<nom>.json` = `rang`, `nom`, `demande` (ce que le joueur lit), `image` (une pièce), `paie`, `ouvre` (des rayons), `apres` (ce qu'il faut avoir livré), `pret` (ce que le vaisseau prête en le prenant, une fois), puis soit `epreuve`, soit `geste` (un geste de `Progres` : `monter`, `ouvrir`, quand un portail s'ouvre vraiment, `creer`, un bion dessiné à l'établi, qui réagit à quelque chose (`Programme.agit`) et tout monté…). Limites en option : `pieces`, `watts`. `aide` en option : comment s'y prendre, une ligne par phrase.
- **L'épreuve** : une liste de cas `{"fait": ["nuit", "visiteur"], "attend": ["lumiere"], "secondes": 6}`, mélangés et répétés jusqu'à `tours`. `fait` : `jour`, `nuit`, `visiteur`, `personne`, `signal`, `repos`, `chaud`, `froid`, `tiede`, `bruit`, `silence`, `objets:minecraft:stone:8`. `attend` (« ! » devant : le contraire) : `lumiere`, `signal`, `son`, `porte`, `courant:WATTS`, `coffre:COMBIEN[:OBJET]`. Ce qui est attendu doit tenir une seconde et demie : ni une horloge ni une lampe toujours allumée ne passent.
- **Rien n'est faux hors du plateau** : les 5 × 5 × 5 blocs autour de lui sont trompés, et seulement pour les capteurs. Le soleil, le climat, les joueurs ne bougent pas. Le visiteur vient du côté de la flèche ; un vrai joueur à côté ne compte pas. Une torche ou une lave ne comptent pas comme lumière : seulement ce qui s'allume et s'éteint (pièces du mod, lampes de redstone, ampoules de cuivre). La redstone du jeu a le droit de servir.
- **Ratée, elle dit pourquoi** (`Epreuve.conseil`) : pas de courant (dit au bout de 10 s, sans attendre la fin d'une longue épreuve), capteur jamais réglé, deux capteurs dont un seul suffit.
- **Livrer** : le vaisseau emporte les pièces montées dans cette place, rend ce qu'elles contenaient, et laisse le plan de l'ensemble. Le plateau refuse de se poser près de ce qui est déjà monté. Ceux du camp (la distance de l'abri, 24 blocs au moins) partagent la paie et gagnent tous le rayon et le contrat ; un contrat jugé sur un geste se partage pareil (`Contrats.autour`, `annoncer`). Deux joueurs qui essaient chacun leur machine pour le même contrat : les deux partent et sont payées, une fois chacune (`Contrats.attend`).
- **Les rayons** : `contrats` dans `univers.json` = `rayons` (ferment-ils ?), `libres` (ouverts d'office), `colis` (ce que le vaisseau apporte à qui vient pour la première fois), `sans_fin`. Un rayon qu'aucun contrat n'ouvre n'est jamais fermé. Qui s'était déjà servi du magasin avant les contrats garde tout ouvert. Fermé, il ne vend pas : fabriquer, poser, le créatif, rien d'autre ne change. `/nexus rayons JOUEUR tous` ouvre tout, `contrats` revient à ce qu'il a livré.
- **Sans fin** : après `des` contrats, trois demandes tirées de `quand` × `alors` (OU, ET, sauf, nombre de pièces), les mêmes tant qu'on n'en a pas livré une. Rien n'est gardé qu'un compte.
- **Gardé** dans la sauvegarde (`nexus_contrats`). Une épreuve en cours ne l'est pas : la machine reste où elle est.
- **Vu d'ailleurs** : un univers sans `contrats` n'en a pas et ne ferme rien. Un visiteur en Minecraft voit tout (même mod). D'un autre jeu (Godot, Unity, Freedoom…), le plateau et la machine sont des blocs du décor, et le visiteur de l'épreuve un villageois ; les signes en l'air, la nuit qui tombe et l'écran des demandes ne traversent pas : on regarde, on ne livre pas. Pas encore essayé. Ce qu'on a ouvert reste dans l'univers où on l'a livré.
- **Achetée toute faite** au rayon des ensembles, elle est payée moitié prix, jamais moins que ce qu'elle a coûté : on n'est jamais bloqué, mais inventer rapporte.
- **Le premier colis** (et ce qui est prêté) se pose à la hauteur du joueur, même s'il apparaît dans un arbre (`Magasin.sol`).
- **La nuit, on n'y meurt pas** : `"abri": 48` (0 à 128, absent = 0) dans `contrats` : aucun monstre n'apparaît seul à moins de tant de blocs du plateau, ni en dessous de 6 blocs sous lui (les grottes restent). Ce qui vient de plus loin vient (`Contrats.abrite`, `MobSpawnEvent.PositionCheck`).
- **Un contrat pris, le colis est pressé** : 10 s au lieu de 60 (`Magasin.PRESSE`). Le plan rendu va au fond du sac, pas dans la main (`Registre.ranger`) ; le visiteur est plus petit que nature, pour voir la machine derrière lui.
- **La vraie première heure, rejouée** : `outils/banc-pc/partie-contrats.py`, un robot dans le vrai client, en survie, monstres allumés. Il marche, coupe son bois, commande, monte, règle, creuse, puise eau et lave, dessine un bion et le soude, bâtit le portail. Rien n'est donné. Il filme (`photos/partie.mkv`) et note le temps et les crédits ; `outils/bilan-partie.py` en fait un tableau. `joueur.py` est sa main : ce qu'il n'a pas su faire à pied est écrit dans « aides ».
- **Une demande = une machine essayée** : `EssaisContrats` joue chacune avec de vraies pièces, du clic à la paie, et vérifie que le magasin vend déjà de quoi y répondre. Un contrat en plus, un essai en plus.

## Le connecteur (`Connecteur`, `Volume`, `client/Clips`, `outils/connecteur.py`, `outils/pieces-connecteurs.py`)

Un seul connecteur, hermaphrodite, dans quatre sens. En vrai il est dessiné, jamais fabriqué ni essayé (« à l'essai » partout).

- **La plaque** (28) : 28 × 28 × 3 mm, au ras de la face, vissée. Trois cercles, du centre au bord : +5V, DATA, GND (cotes de connecteur-bion v7). Quatre aimants Ø 5 × 2 à 22,5° + 90k et quatre vis M2 × 6 en acier à 67,5° + 90k, sur le même rayon (11 mm).
- **Pourquoi quatre aimants suffisent** : face à face, le dessin est en miroir ; chaque aimant tombe devant une tête de vis, dans les quatre sens et quel que soit son pôle : 8 couples (essai `un_aimant_tombe_toujours_devant_une_vis`). Il faut des vis magnétiques (pas d'inox A2) et des têtes affleurantes. La force est à essayer en vrai.
- **Une pièce dit où elle en a** (`connecteur@1`) : `"connecteurs": ["sud", {"vers": "haut", "ou": [65, 9.4, 65], "taille": 64}]`. Un nom seul = au milieu de ce côté. Tailles : 28 la plaque, 64 la plaque et la couronne de Mysonied autour, 16 le petit à clés de coin, pour les bions trop petits. Un 16 là où la plaque tient devient une plaque à la lecture. Absent = aucun.
- **La seule règle** (`Connecteur.accouple`) : plaque contre plaque, petit contre petit ; une couronne ne va pas sur une face plate qui dépasse 21 mm du centre (ses dents buteraient).
- **`"ossature": true`** : une pièce qui n'est ni bion ni cage mais relie ce qui la touche (convoyeur, mât, plateau, établi…).
- **Ce qui relie** (`Connecteur.lies`), toujours au contact : deux connecteurs face à face et alignés (à 1,1 mm près) ; une cage ou une ossature ; deux faces côte à côte ; une pièce vissée à la sienne (`montage@1`). Rien d'autre.
- **S'aimanter** : viser un connecteur (`viser`) ou se poser à moins de 20 mm (`appeler`). Hors grille, la pose est au mm ; le serveur la revérifie (`prevu`). Accroupi : pas d'aimant.
- **Le quart de tour** (`Connecteur.quart`, paquet `Quart`, touche R) tourne autour du connecteur qui tient la pièce, et refuse si ça ne tombe pas juste.
- **Les anciennes constructions** : un cadre sauvé sans `liens` date d'avant les connecteurs (`a` : relié au simple contact) ; `liens` 1, d'avant la plaque (`m` : ses connecteurs s'accouplent tous entre eux). Une pièce reprise puis reposée perd la marque.
- **La forme** : `Connecteur.loger` creuse le logement, l'appui, les avant-trous et le passage des fils dans une coque ; `Connecteur.corps` est la plaque à imprimer. `outils/connecteur.py` a les mêmes cotes pour les images. Un connecteur couvert n'est pas dessiné.
- **Le monter** (`Monture`, touche V) : l'état est dans la pièce, `mon`, 12 bits par connecteur (plaque, 4 aimants, 4 vis, 3 fils) ; absent = tout est monté, donc rien ne change pour l'existant. Plaque et moins de 4 manques : il tient ; 1 à 3 manques : il est mou, une secousse le fait tomber s'il n'a rien dessous. Sans ses trois fils, il tient mais ne relie rien.
- **Les plans** en reçoivent d'office (`Plan.connecteurs`) sur chaque face dont le milieu est plein ; dessinés en 3D, ils ont ceux qu'on y pose. `"petit": true` garde un 16 là où la plaque tiendrait : c'est ainsi qu'on fait un adaptateur.
- **`Volume`** : des formes pleines, creusées et arrondies → une peau toujours fermée, simplifiée, en STL. Quelques secondes de calcul : jamais sur le fil du jeu.
- `outils/pieces-connecteurs.py` se relance après les autres `pieces-*.py`, qui réécrivent les pièces.

## Le rendu d'un univers (`Rendus`, `Glsl`, `client/Rendu`, `client/Shaders`, `client/Pochoir`, mixins `Ciel`, `Lumiere`, `Objet`)

Un univers décide de quoi il a l'air, sans mod : des données, envoyées à l'entrée. Deux capacités : `rendu@1` (ciel, brouillard, lumière) et `shader@1`. L'exemple à copier : `univers-neant`.
```json
"rendus": { "neant:neant": {
  "ciel": { "haut": "#07040f", "horizon": "#3a1d72", "bas": "#0a0616", "etoiles": 700, "etoile": "#cbb8ff", "nuages": false,
            "astres": [{ "couleur": "#a78bff", "taille": 26, "azimut": 200, "hauteur": 28, "anneau": true }] },
  "brouillard": { "couleur": "#2c175a", "debut": 16, "fin": 110 }, "lumiere": { "teinte": "#dccfff", "minimum": 0.3 }, "shader": "neant" } }
```
- **Obligatoire ou facultatif** : `shader@1` dans `facultatif` = un jeu qui ne sait pas l'afficher voit le rendu simple. Dans `requis` = un jeu sans ce mod à jour n'entre pas ; si le mod y est mais que la carte ne suit pas, on reste avec le rendu simple et une phrase le dit. Personne n'est mis dehors pour sa carte.
- **Un shader** est une fonction, `shaders/NOM.glsl` : `vec3 rendu(vec3 couleur, vec3 ou, vec3 regard, float loin, float temps)`. Elle reçoit la couleur déjà dessinée, le point (en blocs, recommence tous les 1024), la direction du regard, la distance (10000 = le ciel) et les secondes ; elle rend une couleur.
- **Sur un monde** : quand il est fini de dessiner (`AFTER_LEVEL`), on repasse sur l'image, dans le pochoir qu'Immersive Portals a posé pour sa porte. Le bord est donc exact, dans les deux sens : l'effet du Néant ne déborde pas sur ton monde, et un trou est laissé pour les portes vues depuis le Néant.
- **Sur ce qui en sort** : `"shader": "vide"` dans une pièce ou un mob. Le texte est rangé dans sa description, il voyage donc avec elle. Ses formes sont redessinées par-dessus lui aux mêmes profondeurs, comme le reflet d'un objet enchanté. Au sol, dans une main vue de dehors, dans un cadre, à travers une porte.
- **Écarté, parce que ça déborderait** : lire les points voisins (flou, halo, déformation, bords dessinés). Près du bord d'une porte, le voisin est dans l'autre monde. Un shader ne voit donc que son point, et n'a pas de texture.
- Ne passe pas : les blocs posés (seulement par le shader de leur monde), l'inventaire et la main en première personne. L'air d'un univers enveloppe tout ce qui s'y trouve, visiteurs compris.
- Avec un shaderpack d'Iris allumé, ou sans le pochoir d'Immersive Portals : pas de shader d'univers. En qualité « Fabuleux » : pas sur les objets ni les mobs. Le ciel et le brouillard restent.
- Piège : Iris garde les mobs et les objets en attente jusqu'à la fin ; il faut vider toute sa file (`endBatch()`) avant de dessiner par-dessus, sinon ils recouvrent le shader.

**Ce qui protège le joueur.** Le serveur est un inconnu : le jeu relit tout lui-même.
- `Glsl` relit mot par mot et ne recopie que ce qu'il connaît : ni directive, ni tableau, ni texture, ni `while`. Une boucle a 32 tours au plus, écrits en dur ; une fonction n'appelle que celles d'avant. 4096 octets, 2000 mots, 800 opérations par point.
- 4 passes par image pour les mondes, 8 shaders d'objets, 64 gardés en mémoire. Au-dessus de 6 ms de carte graphique par passe, en moyenne, le shader est coupé.
- Il ne compile pas : rendu simple. Le jeu est mort pendant son premier essai : au lancement suivant il reste coupé (`nexus/shaders/`).
- **F9** : tout, sans shaders, rien du tout. Pareil dans Mods → Nexus → Config. Revenir à « tout » redonne une chance à ceux qui étaient coupés.
- **Pas garanti** : le pilote de la carte compile et exécute le reste. Un pilote qui a un défaut peut encore figer l'écran ou fermer le jeu, une fois. Un clignotement gênant n'est pas reconnu : F9.

### Un ciel qui vit avec les heures (`Ciel`, `Horizon`, `client/Voute`, `client/Lointains`, `client/Ambiance`, `outils/ciel.py`)

Le mod donne un rendu à `minecraft:overworld` (`ciel.json`, écrit par `outils/ciel.py`) : en solo, sur un serveur et à travers les portes, sans rien régler. Un univers qui décrit lui-même son `minecraft:overworld` le remplace. Tout est de la donnée, dans `ciel`, donc un univers peut s'en servir :
- `heures` : quatre palettes (`jour`, `soir`, `nuit`, `aube` ; haut, horizon, bas, nuage, lueur, force), mélangées selon la hauteur du soleil. `soleil`, `lune` (une matrice 6 × 6 qui suit la phase), `etoiles`, `liens` (étoiles reliées), `voile`, `trame`, `arches`.
- `tuyaux` et `silhouettes` : des volumes à des centaines de blocs, faits de boîtes (`formes`). `tuyau` + `vitesse` : la silhouette glisse dedans. Bâtis une fois, gardés sur la carte.
- `univers: true` : chaque autre univers joignable est un astre à sa couleur (`Horizon` envoie la liste toutes les 5 s).
- `ambiance` : quelques lueurs et sons, rares.
- `variantes` : d'autres ciels au choix du joueur. **`/ciel`** les liste, `/ciel trame` change, `/ciel normal` rend celui du jeu. C'est dans la config du joueur, pour lui seul. `brouillard.part` et `lumiere.nuit` (la nuit un peu plus claire dehors, jamais dans une grotte) partent avec.
- **L'aurore** (`Horizon`, `client/Aurore`) : une porte qui s'ouvre quelque part lève trois rideaux à la couleur de l'autre univers, 90 s, pour tout le monde. Pendant ce temps les radios portent deux fois plus loin dans le monde de base (`Liaison.lien` ; ni câble ni contact), comme pendant une vraie : l'air renvoie les ondes. Les barres de signal le montrent, rien ne s'écrit. `/nexus aurore` en lève une pour voir.
- **Profondeur des volumes** : `voute_forme.vsh` écrit `z = w - 0.05`, soit une projection deux fois plus loin que la vraie. Un logarithme par sommet ne s'interpole pas pareil sur deux faces parallèles : elles se mélangeaient.
- Avec un shaderpack d'Iris allumé, c'est son ciel qu'on voit.
- Sans carte graphique (tout au processeur, 1280 × 720) : environ 15 ms par image de plus que le ciel du jeu.
- Essayer : `outils/essai-ciel.sh`.

## Les minerais et le silicium (`Matieres`, `outils/minerais.py`)

Trois minerais, choisis d'après ce que les composants demandent en vrai, et qu'aucun mod du modpack n'apporte. Étiquettes `c:` partout : un autre mod qui en a est accepté dans les recettes.

| | Où (chunks neufs) | Pioche | Sert à |
|---|---|---|---|
| Étain | y −16 à 96, surtout vers 40 | pierre | soudure, cartes, contacts |
| Lithium | y −40 à 48, surtout vers 4 | fer | batteries |
| Néodyme | y −80 à 16, surtout vers −32 | fer | aimants |
| Silicium | pas un minerai : sable ou quartz au haut fourneau | | puces, LED |

- Un minerai : la pierre du jeu, un dessin mat, et une couche d'éclats éclairée à 9 (`neoforge_data`), donc visible dans le noir sans éclairer autour.
- Les recettes `matiere_*` s'ajoutent ; aucune ancienne ne change. Fortune et toucher de soie marchent. Foreuse, trieuse et comptoir les connaissent par leurs étiquettes.
- Un `biome_modifier` les ajoute : **un chunk déjà créé ne change jamais**, et retirer le mod n'abîme que ces blocs.
- Là où le jeu triche : la fonte donne du métal pur en dix secondes ; le vrai lithium vient surtout de saumures, et une plaquette de silicium demande une usine.

## Les ruines (`outils/ruines.py`)

Quatre structures rares sur les chunks neufs du monde de base (étiquette de biomes `nexus:ruines`), écrites en `.nbt` par le script : antenne, atelier, cubion géant à demi enterré, portail éteint. Une de chaque tous les 500 à 700 blocs environ, jamais près d'un village.
- Elles n'ont que des pièces du mod, donc pareilles en solo et partout. Leurs bions sont vrais : on les démonte ou on les rallume. Le cadre du portail se complète et marche.
- Butin : `loot_table/ruines`. Les trouver : `/locate structure #nexus:ruines` (opérateur).

## Le chemin d'un joueur (`Progres`, `data/nexus/advancement`, `outils/essai-survie.sh`)

- **Le premier fil, ce sont les progrès de Minecraft** (touche L). Critère unique `nexus:fait` `{"quoi": "souder"}`, déclenché par `Progres.fait(joueur, quoi)` là où le geste réussit : commander, aimanter, cubion, inventer, monter, souder, imprimer, cabler, ensemble, ouvrir, sceller. Le mod livre les premiers pas ; la suite est dans l'univers (`data/<univers>/advancement`), qui peut accrocher les siens. Leurs `rewards.recipes` remplissent le livre de recettes.
- **Rayon Bions du magasin** : calculé depuis les recettes du jeu, rien à tenir à jour. Un clic met toutes les pièces au panier, clic droit les enlève, la bulle dit ce qu'il reste à apporter.
- **Dans l'éditeur**, un composant lâché sur des vis ou sur un autre va à la place libre la plus proche (`Croquis.ecarter`) ; Maj le laisse là.
- **Un clic sur un plateau ou sa plaque** ouvre la machine au-dessus (`Imprimante.dessus`) ; accroupi, il se prend.
- **Les textes** : `Ecrans.serre` rétrécit jusqu'à 70 % avant de couper. `BionItem.lignes` coupe les infobulles à 44 caractères.
- **Rejouer** : `UNIVERS=… outils/essai-survie.sh [neuf]`, une vraie partie en survie dans /tmp/survie, gardée d'une fois à l'autre.

## Le jeu à la mesure du PC (`client/aisance`, `Poids`, `outils/banc-pc`)
Mesures, profils et bornes : [PC-MODESTE.md](PC-MODESTE.md). Où brancher quoi :
- `Profil` devine léger, normal ou beau ; `Regulateur` compte (essayé sans écran) ; `Aisance` applique. Un nouveau dessin demande `Aisance.detail(blocs)` avant de tracer un détail plus petit que ce nombre de blocs.
- `Reduction` choisit les images à couper d'un univers ; `Images` et `Arrivee` partagent le budget entre les univers gardés.
- `client/Robots` garde sur la carte la forme d'un robot à l'arrêt. Une partie qui bouge doit être déclarée dans `vivants`, sinon elle reste figée. Avec un pack de shaders, l'ancien chemin sert encore.
- `Poids` note le monde côté serveur ; la tablette l'affiche.

## Au final, tout est un bion

Le but : des composants (imprimés, gravés, brasés) font un bion, des bions font un cubion, et une machine **est** un cubion. Le jeu sert à concevoir de vraies machines, puis à en sortir les plans.
- Une machine nouvelle se monte comme un cubion : pas de bloc à part quand on peut l'éviter. Ce qu'elle sait faire vient des bions montés dedans, jamais d'un type caché.
- La démonter rend toutes ses pièces, intactes, pour en faire une autre. Le moins possible de bions qui ne servent qu'à une machine.
- Cotes, masses et consommations réelles ; là où le jeu simplifie, le plan le dit.
- Le générateur, la batterie, le panneau, la lampe, l'interrupteur et le pupitre du portail sont des bions depuis la 0.30 (« Les bions du courant »). Restent des blocs : le poteau, le cadre du portail et les anciennes machines déjà posées.

## Les rayons du magasin (`Famille`, `Ecrans.MagasinEcran`)

Douze familles, une image chacune, en haut des trois onglets. **Rien à écrire dans une pièce** : `Famille.lire` la range d'après ce qu'elle fait (mesure, commande, ordi, appui…) ; `"famille": "energie"` passe devant. Un ensemble est dans chaque rayon où il a une pièce. Une recherche ignore le rayon ouvert : elle cherche partout.

- `accueil` : 20 à 22 pour les vêtements depuis la 0.70.0. Avant, 10 à 12 servaient aussi aux propulseurs, aux ailes et à l'amarrage, qui se laissaient enfiler.
