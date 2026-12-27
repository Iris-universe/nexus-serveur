# Ce qui passe d'un univers à l'autre

**Par défaut, rien** : chaque univers garde ton inventaire. L'hôte d'un univers peut choisir deux choses, voisin par voisin :

| | Ce qui se passe | Qui doit être d'accord |
| --- | --- | --- |
| **Lire** (le bagage) | l'univers quitté décrit le joueur ; l'arrivée lit cette copie et en fait ce qu'elle veut. Les objets n'ont pas bougé. | celui qui donne, et celui qui lit, chacun de son côté |
| **Synchroniser** (l'inventaire commun) | deux Minecraft n'ont plus qu'un inventaire pour ce joueur : il le suit | les deux, l'un pour l'autre |

## Régler

`/nexus echanges` montre ce qui passe. Le reste demande le niveau 3 ; `tous` à la place d'un nom vaut pour chaque voisin qui n'a pas son propre réglage.

```
/nexus echanges donner usine nexus:objets true
/nexus echanges accepter usine nexus:score true
/nexus echanges cadeau usine usine:plaque minecraft:iron_ingot 16
/nexus echanges synchroniser neant true
```

Ou le fichier `nexus_echanges.json`, dans le dossier du monde, relu tout seul en 5 secondes. Une erreur dedans : le journal la dit, les réglages d'avant restent.

```json
{"tous": {"donner": ["nexus:apparence"]},
 "voisins": {
  "usine": {"donner": ["nexus:objets"], "objets": ["#c:ores", "nexus:*"], "scores": ["mineur"],
            "cadeaux": {"usine:plaque": {"objet": "minecraft:iron_ingot", "par_jour": 16}},
            "fonction": "monunivers:arrivee"},
  "neant": {"synchroniser": true}}}
```

- `objets` : seulement ceux-là (`#étiquette`, `univers:objet`, `univers:*`). `scores` : les tableaux de score à dire, en plus du niveau.
- `cadeaux` : ce que l'autre peut donner, en quoi ça se change ici, combien par joueur et par jour. Le reste est ignoré.
- `fonction` : lancée au nom du joueur quand un bagage arrive. Ce qu'on a accepté de lire est dans `NeoForgeData.PlayerPersisted.nexus_bagage` : `{de, nom, cle, sujets}`.

```mcfunction
execute if data entity @s NeoForgeData.PlayerPersisted.nexus_bagage.sujets."nexus:objets"[{mots:["diamant"]}] run give @s torch 7
```

## Ce que voit le joueur

La première fois qu'il approche d'une porte, une étiquette dans un coin dit ce que l'autre pourra lire. Rien ne bloque le passage. `/bagage` : tout ce qui partirait, et le dernier bagage donné. `/bagage couper` : plus rien ne part, vers aucun univers ; `/bagage remettre`. `/inventaire garder` : son inventaire d'ici ne le suit plus ; `/inventaire suivre`.

**Jamais dedans** : son nom, son compte, son adresse IP, ses messages, l'endroit où il est, les noms qu'il a donnés aux objets, ce qu'il écrit dans les livres.

## Le format

Le même pour un Minecraft et pour une scène. 64 octets de signature Ed25519, puis du JSON (24 000 octets au plus). La signature porte sur `nexus/bagage/1`, un retour à la ligne, puis le JSON tel quel.

```json
{"bagage": 1, "de": {"cle": "clé publique, 64 caractères", "nom": "L'atelier"}, "vers": "clé de l'arrivée",
 "pour": "le nombre tiré pour ce passage", "retour": "le nombre à redire au retour", "heure": 1798000000000,
 "sujets": {"nexus:objets": [{"id": "minecraft:iron_ore", "nom": "Iron Ore", "nombre": 40, "mots": ["bloc", "fer", "minerai"], "couleur": "#707070"}]}}
```

| Sujet | Contenu |
| --- | --- |
| `nexus:objets` | une liste : `id`, `nom`, `nombre`, et si possible `mots`, `couleur`, `image` (PNG en `data:`, 8 Ko) |
| `nexus:apparence` | `taille`, `main`, `tenue` |
| `nexus:score` | une liste : `id`, `nom`, `valeur` |
| `nexus:cadeau` | comme `nexus:objets` : ce qu'on donne pour de vrai |
| `monunivers:truc` | ce que tu veux. Depuis un Minecraft : `/nexus echanges dire JOUEUR monunivers:rang {"nom":"apprenti"}`, puis le mettre dans `donner` |

**Lire sans connaître le jeu d'origine** : regarde `mots`, pas `id`. Matières : `fer or cuivre charbon diamant emeraude lapis redstone quartz netherite etain lithium neodyme silicium bois pierre sable verre laine`. Sortes : `minerai lingot pepite gemme poudre brut bloc nourriture outil graine recolte teinture tige seau armure epee hache pioche pelle houe feuille fleur plante bateau piece souvenir`. Un mot inconnu se saute.

Bornes : 16 sujets, 6 étages, 4 000 valeurs, 200 caractères par texte. Des données seulement, jamais de code.

### Le passage

1. Le joueur passe une porte. L’arrivée tire un nombre au hasard. Une scène l'envoie dans `bienvenue.jeton` ; entre deux Minecraft, c'est l'empreinte SHA-256 du billet de passage.
2. L'univers quitté écrit ce nombre dans `pour`, la clé de l'arrivée dans `vers`, et signe. Le jeu du joueur porte le tout : il peut le lire ou le jeter, pas le changer.
3. L'arrivée refuse ce qui n'est pas pour elle, pas pour ce passage, déjà servi, vieux de plus de 2 minutes, mal signé, ou signé par un univers qui n'est pas son voisin.
4. En sortant d'une scène, elle peut donner à son tour : même format, avec dans `pour` le nombre reçu dans `retour`.

Dans une scène en Rust (`scene/`), deux méthodes suffisent, et ne rien écrire marche aussi :

```rust
fn bagage(&mut self, qui: u16, b: &Bagage, heure: f64, e: &mut Envoi) { for o in b.objets("nexus:objets") { /* o.mots, o.nombre */ } }
fn sortie(&mut self, qui: u16, heure: f64, e: &mut Envoi) -> Value { json!({"nexus:cadeau": [{"id": "usine:plaque", "nom": "Plaque", "nombre": 4}]}) }
```

![Les minerais du joueur passent en copie sur le tapis des voyageurs](bagage.webp)

L'usine (`scene/src/bin/usine.rs`) s'en sert : les minerais dont on lui parle passent en copie sur un tapis à gauche en entrant, et deux minerais arrivés au bout font une plaque à emporter.

### On sait qui le dit, pas si c'est vrai

La signature prouve quel univers parle. Elle ne prouve pas ce qu'il raconte : son hôte peut annoncer mille diamants. L'arrivée voit `de` et `cle`, et décide. C'est pour ça que les cadeaux ont un plafond choisi par celui qui reçoit.

## L'inventaire commun

Inventaire, armure, coffre de l'Ender, expérience. Pas la vie, la faim ni les effets.

**Une seule règle : l'inventaire n'est qu'à un endroit.** L'univers où le joueur entre le demande aux autres, par le courrier signé entre serveurs (`/commun`). Celui qui l'a le donne et s'en défait. Le jeu du joueur n'y est pour rien : le tuer, ou jouer depuis un autre ordinateur, n'y change rien.

- **Chaque départ a un numéro, écrit sur le disque avant d'agir** (`nexus_voyages/commun/JOUEUR.nbt`). La réponse se perd ? Le même départ est redonné, et ne compte qu'une fois.
- **Le joueur revient sans que l'autre l'ait reçu** : l'univers de départ demande. L'autre jure qu'il ne l'a jamais eu et ne l'acceptera plus ; alors seulement, il est repris.
- **Les coffres partent avec** : les terrains où il a pris ou rangé quelque chose sont sauvés avant de donner. Une panne ne remet donc pas dans le coffre ce qu'il vient d'emporter.
- **Deux inventaires se rejoignent** (option activée après coup) : chaque chose garde sa place si elle est libre. Ce qui ne tient pas attend et entre dès qu'il y a de la place ; rien n'est jeté.
- **Éteindre l'option**, d'un seul côté, suffit. L'inventaire reste à l'univers où le joueur était en dernier. `/nexus echanges inventaire JOUEUR` dit où.
- **Qui n'active rien ne passe par rien de tout ça** : ni clic, ni sauvegarde en plus.

Le sac partagé d'avant (tag `v0.71.0`) passait par le jeu du joueur, numérotait chaque objet et gardait des comptes. Ici, seul le transport de ses objets a été repris (`Voyage`, `Demenage`).

### Ses limites

- **L'univers qui a l'inventaire est éteint** : on arrive sans, et un mot le dit. Il rejoint le joueur dès que cet univers se rallume. S'il ne revient jamais : `/nexus echanges inventaire JOUEUR reprendre` rend la copie d'ici. S'il revient quand même, il en a une aussi.
- **Synchroniser, c'est faire confiance à l'autre hôte** : il est maître de son serveur, il peut copier ou inventer des objets. Pour un inconnu, préférer *lire*.
- **Pas de proche en proche** : si A partage avec B et B avec C, mais pas A avec C, l'inventaire ne va pas de A à C sans passer par B.
- **Un inventaire énorme** (plus de 185 Ko une fois compressé) reste où il est ; le journal le dit.
- Hors passage, un serveur tué perd ce qu'un Minecraft ordinaire perd : ce qui a changé depuis la dernière sauvegarde.

## Essais

`EssaisCommun` : 3 000 vies au hasard, trois univers, des réponses perdues ou dans le désordre, des pannes ; le compte y est toujours. `EssaisBagage` : format, bornes, vie privée. Avec un vrai jeu : `outils/essai-commun.py passe|pannes|machines`, `outils/essai-bagage.py usine|minecraft`.
