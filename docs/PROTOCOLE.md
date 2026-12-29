# Le protocole d'un univers, version 1

Pour l'écrire soi-même, dans n'importe quel langage. Sinon [KIT.md](KIT.md) suffit. ● obligatoire, ○ facultatif. `univers verifier ADRESSE` contrôle les points ●.
Mètres, secondes, Y vers le haut. `yaw` et `lacet` : 0 = vers +Z, en tournant vers -X (`yaw` en degrés, `lacet` en radians). Nombres binaires : petit bout d'abord.

**Versions.** `scene` (1) ne change que si un ancien client ne peut plus suivre ; il est alors refusé avec `non`. Ce qui s'ajoute est facultatif ; un champ inconnu s'ignore. Un univers dit ce qu'il sait dans `capacites`.

## 1. Un port, trois choses ●

| | |
| --- | --- |
| `GET /scene` | un WebSocket (§3) |
| `GET /f/SHA256` | un fichier, désigné par l'empreinte de son contenu déplié ; `Content-Encoding: gzip` permis |
| `POST /etat` | qui on est (§2) |

## 2. Être trouvé

`nexus-lien FICHIER_CLE`, lancé à côté, donne une clé publique et traverse les box. On lui parle ligne par ligne :

1. ● il dit `moi CLE`. Lui répondre `servir jeu 127.0.0.1:PORT` et `servir courrier 127.0.0.1:PORT`.
2. ● `annoncer nexus` : présent à tous. Il dit `vu CLE` pour chaque univers trouvé. Sur invitation : ne pas annoncer.
3. ○ à chaque `vu`, dire bonjour : `vers CLE courrier` → `porte CLE courrier PORT`, puis `POST /etat` sur ce port. L'autre nous connaît alors en une seconde au lieu de dix minutes.
4. ○ en partant : `POST /adieu` à ceux qu'on connaît, puis fermer son entrée.

**Le courrier est signé** ●. `cle CLE` → `cle CLE SECRET`. En-têtes : `X-Nexus-De` (notre id), `-Heure` (millisecondes), `-Numero` (un UUID), `-Cle` (notre clé), `-Signe` = HMAC-SHA256(SECRET en texte, `chemin\nheure\nnuméro\nde\nà\ncorps`), en hexadécimal ; `à` = la clé de celui qui reçoit. Refuser (403) plus de 2 minutes d'écart ou une signature fausse. La réponse porte `X-Nexus-Signe` sur `reponse\ncode\nnuméro\nnotre clé\nson id\ncorps`.

`/etat` répond ● :
```json
{"id": "phare_1a2b3c4d", "nom": "Le phare", "capacites": ["scene@1"], "joueurs": false, "prive": false,
 "entree": "scene:lien:CLE", "dimensions": [{"id": "scene:place", "nom": "Le phare", "entrer": ["simple", "tablette"]}]}
```
`id` : minuscules, chiffres, `_`, 40 au plus ; finir par le début de sa clé évite les doublons. Une dimension par porte. `/connus` ○ reçoit et rend une liste de clés (48 au plus). `/porte`, `/fermer`, `/attendu` : répondre 200.

**Sur invitation** ○ : `prive: true`, et le code `nexus-CLE-SECRET32`. Le premier `/etat` de l'invité a le secret pour corps ; retenir sa clé, répondre 403 aux autres. `entree` finit par `/PASSE`, que le joueur redonne dans `bonjour`.

**Tic** ○ : un univers peut lui servir de nid. Sans cela, il ne vient pas, et rien d'autre ne manque. Deux courriers signés, ensemble :

- `/toile` {paire, ou: {dimension}} toutes les 5 s tant qu'une porte est ouverte ; sans nouvelles 15 s, elle est fermée.
- `/nid` : un message de nid à nid (`fiche tic as-tu recu refus ici`). `200` : reçu ; `409` : jamais entré, l'autre peut le réveiller. Le nid lui-même est `nexus-lien nid` ; la bibliothèque `scene/` branche tout cela seule.

## 3. La visite

| Du joueur | |
| --- | --- |
| ● `bonjour` {scene, cap, visiteur, porte, passe} | `cap` : {trois_d, memoire_mo, triangles, debit_kbps} ; `visiteur` : 64 lettres, propres à cet univers |
| ● `entre` {porte, p, v, lacet} | il passe la porte ; ramener `p` près d'elle |
| ● `sors` | il est reparti (et regarde peut-être encore) |
| ● binaire 1 : `1`, combien, puis n° (u32), avance, côté (i8), boutons (u8 : 1 saut, 2 course), lacet (f32) | un pas de 1/60 s chacun |
| ○ binaire 2 : pareil, avec l'heure de ce qu'il voyait (f64) après « combien » | pour juger un tir |
| ○ `faille` {n, lacet, forme} · {fin} | il voudrait ouvrir une faille : [FAILLES.md](FAILLES.md) |
| ○ `montre` | il a chargé la scène : on peut lui envoyer le binaire 5, en entier la première fois |
| ○ `geste` {cible} ou {menu, bouton} · `echo` {n} · `pret` {seq} | |

| De l'univers | |
| --- | --- |
| ● `bienvenue` | §4 |
| ● `dedans` | après `entre` |
| ● binaire 1, 20 fois par seconde | `1`, heure (f64), dernier pas compté (u32), drapeaux (u8 : 1 dedans, 2 au sol) ; si dedans : place, vitesse, vitesse du sol (9 × f64) ; combien d'autres (u16), puis n° (u16), x, y, z, lacet (f32), allure (u8 : 0 arrêté, 1 marche, 2 en l'air) |
| ● `echo` {n, heure} | il se cale sur notre heure |
| `voyageur` {id, forme} · `part` {id} | les autres ; `forme` (facultatif) : une forme de la scène au lieu de celle des voyageurs. Le numéro 0 est Tic |
| `e` {h: [[horloge, position, depuis, vitesse]]} | ce qui bouge |
| `non` {mot} | refusé, et pourquoi |
| ○ `faille` {n, p, yaw} · {n, non} | où elle s'ouvre, ou pourquoi pas ; à annoncer par `failles: true` dans `bienvenue` |
| ○ binaire 4 | un morceau d'un monde de blocs, si `cap.morceaux` : [MONDES.md](MONDES.md) |
| ○ `formes` {formes, images, choses} | pendant la visite : des formes de plus. Même écriture que dans `bienvenue` ; `choses` s'ajoute à la suite de `decor.choses` |
| ○ `place` {p} | l'hôte l'a déplacé d'un coup |
| ○ binaire 5, jusqu'à 20 fois par seconde | les choses d'un jeu en marche, si `cap.choses` : §5 |
| ○ `menu` · `calques` · `voile` · `corps` · `regard` · binaire 2 | [SCENE.md](SCENE.md) |
| ○ `plat` dans `bienvenue`, binaire 6 (et 5 du joueur) | un monde en 2D ou un écran en direct : [PLAT.md](PLAT.md) |

**Les pas** ● : l'univers les refait et a toujours raison. Le joueur devine avec le même calcul (`scene/src/pas.rs`, `nexus/scene/Pas.java`, et en JavaScript dans `scene/web/index.html`) ; `scene/essais/pas.json` est un trajet à refaire au milliardième. Un calcul approché marche aussi : on se sent corrigé, c'est tout. Jamais plus de pas que de temps écoulé.

## 4. `bienvenue`

```json
{"t": "bienvenue", "scene": 1, "univers": "phare_1a2b3c4d", "nom": "Le phare", "moi": 1, "heure": 12.5,
 "formes": {"sol": {"sha": "…", "octets": 4000, "gz": 900}}, "images": {}, "sons": {},
 "decor": {"sha": "…", "octets": 0, "gz": 0}, "collisions": {"sha": "…", "octets": 0, "gz": 0},
 "depart": [0, 0, -6], "portes": [{"id": "place", "p": [0, 0, -8], "yaw": 0}],
 "voyageur": {"forme": "voyageur", "largeur": 0.6, "hauteur": 1.8, "oeil": 1.62, "marche": 4.6, "course": 7.5, "saut": 6.2,
              "gravite": 18, "accel_sol": 55, "accel_air": 14, "marche_haute": 0.55}, "commandes": [{"id": "agir", "nom": "Utiliser"}]}
```
- ● **formes** : glTF binaire, triangles, une forme par fichier ; matière avec couleur, métal, rugosité, lueur, une image (`"uri": "scene:NOM"`). Images : PNG, 2048 au plus. Sons : WAV 16 bits, une voix.
- ● **decor** : `instances` [{f, p, yaw ou r (quaternion), e, teinte, m}] ; ○ `lumieres`, `ciel`, `brouillard`, `particules`, `sources`, `cibles` [{id, p, r, texte}], `chemins`, `horloges` [[n°, vitesse]].
  `m`, un mouvement : {h, genre: `tourne` | `va` | `anim` | `defile`, axe, k, ampl}. Sa place se calcule d'après l'horloge : rien ne circule tant que l'allure ne change pas.
- ● **collisions** : [[x, y, z, X, Y, Z]…], ou avec `horloge, dx, dy, dz` en plus pour un tapis.
- ● **portes** : `p`, le bas du passage au milieu ; `yaw`, par où l'on arrive. Du sol sur 2 m devant.

Les bornes sont dans [SCENE.md](SCENE.md) ; au-delà, l'univers est refusé sans planter le jeu. Jamais de shader, de script ni de code.

## 5. Un jeu en marche : les choses ○

Le décor dit ce qui ne bouge pas ou bouge tout seul. Un moteur de jeu, lui, ne sait pas d'avance ce que feront ses objets : il dit où ils sont. `decor.choses` est la liste des formes qu'ils peuvent avoir (`{"forme": NOM, "os": [...]}`) ; le visiteur annonce `cap.choses: 1`, envoie `montre`, et reçoit des messages binaires 5. Écrit et lu par `scene/src/choses.rs` et `nexus/scene/Choses.java` ; `scene/essais/choses.json` est un exemple à relire.

`5`, heure (f64), combien (u16), puis pour chacune : n° (u16), rang de sa forme (u16), drapeaux (u8), place (3 × f32), sens (4 × i16, sur 32 767), et selon les drapeaux :

| Drapeau | Ce qui suit |
| --- | --- |
| 1 solide · 2 déplacée d'un coup · 4 elle repart après un arrêt | rien |
| 8 | taille (3 × f32) |
| 16 | sa boîte autour de sa place, axes du monde (6 × f32) |
| 64 | sa vitesse (3 × f32) |
| 32 | des os : combien (u8), puis rang (u8) et sens (4 × i16) ; combien (u8), puis rang et place (3 × f32) |

Puis combien ont disparu (u16) et leurs n°. Seul ce qui a changé est dit, moins souvent au-delà de 40 m, encore moins au-delà de 120 m. 4 096 choses, 64 os chacune.

Une chose ordinaire se montre 0,12 s en retard, en glissant d'une place à la suivante. Une chose **solide** se dessine en avance, là où elle sera quand nos pas arriveront chez l'hôte : c'est la même place pour les yeux et pour les pieds, on tient donc sur une plateforme qui bouge malgré la distance.
