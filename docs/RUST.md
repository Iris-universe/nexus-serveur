# Un serveur Rust dans le multivers

Rust, le jeu de Facepunch. Un greffon **de serveur** (Carbon) fait d'un serveur privé un univers : on y entre depuis Minecraft ou n'importe quel univers, on y voit l'île, les constructions, les joueurs et les bêtes. Personne ne modifie son jeu. Rien d'officiel : ni Facepunch ni Carbon n'y sont pour quelque chose.

## Ce que les règles permettent

Lu le 28/12/2026.

| Question | Réponse | Source |
| --- | --- | --- |
| Un serveur privé et moddé ? | **Oui.** Sans se dire officiel, ni donner un contenu payant à qui ne l'a pas. | [Serveurs](https://facepunch.com/legal/servers) |
| Un greffon à nous ? | **Oui**, sans contourner ni abîmer le jeu, et sans copier le jeu. | [Mods](https://facepunch.com/legal/modding) |
| Montrer les modèles de Rust ailleurs ? | **Non** : un mod qui contient leur contenu ne va pas dans un autre jeu. D'où nos formes. | même page |
| Des visiteurs qui gonflent le nombre de joueurs ? | **Non.** Les nôtres ne sont pas comptés. | [Conditions](https://facepunch.com/legal/tos), « Inflate Engagement » |
| Que reçoit un client normal ? | Les entités que le jeu connaît déjà. Pas de modèle ni de code nouveau ; le décor de la carte ne se déplace pas. | [Wiki](https://wiki.facepunch.com/rust/Modding_Overview) |
| Un client modifié, sans anti-triche, sur un serveur privé qui l'a coupé ? | **Flou.** Seuls des hébergeurs en parlent ; aucun texte de Facepunch trouvé qui le permette. **On ne le fait pas.** | – |

Le serveur garde son anti-triche. Rien ici ne touche au client, à EAC ou à un compte Steam.

## Ouvrir son serveur

1. Un serveur Rust dédié, avec [Carbon](https://carbonmod.gg) (l'essai : version 2.0.274).
2. `libnexus_pont.so` (Linux) ou `nexus_pont.dll` (Windows) dans `carbon/data/nexus/`.
3. `NexusUnivers.cszip` (fait par `jeux/rust/construire.sh`) dans `carbon/plugins/`. Carbon le compile seul.
4. En jeu, admin, debout là où l'on veut la porte : `nexus.porte`, puis `nexus.ouvrir`. L'invitation s'affiche dans la console du serveur.

| Commande (console, RCON, admin) | |
| --- | --- |
| `nexus.porte [x z angle]` | pose la porte ici, ou à cet endroit |
| `nexus.ouvrir` · `nexus.fermer` | fermé au départ, sur invitation |
| `nexus.etat` | invitation, visiteurs, coût, en JSON |

Réglages dans `carbon/configs/NexusUnivers.json` : `Nom`, `Ouvert` (dès le démarrage), `SurInvitation`, `RayonMarche` (100 m), `RayonVie` (180 m : joueurs, bêtes, constructions), `RayonVue` (600 m).

## Ce qu'on y voit

- **Le visiteur** : relief, mer, rochers, monuments en masses taillées, forêts, constructions pièce par pièce, meubles, bêtes et joueurs qui marchent. Tout est dessiné par `Formes.cs` ; aucun modèle, image ni son de Rust ne part.
- **Une construction posée pendant la visite apparaît aussitôt.** L'île se redessine (4 s) dès qu'il n'y a plus personne dedans.
- **Dans Rust** : un cadre en bois et deux lanternes marquent la porte ; le visiteur est un personnage du jeu en toile de jute, nommé « Visiteur ». Ni dégâts, ni pillage, ni sauvegarde. Il ne peut que marcher et faire signe.
- **Une porte fermée l'arrête**, ouverte il passe ; il n'ouvre rien.
- **Restent cachés** : les administrateurs invisibles, les trésors enterrés, ce qu'un joueur tient en main. Mais une invitation montre les bases et les joueurs à 180 m : sur un serveur où l'on se combat, c'est un avantage. À réserver à des amis.

## Essayé pour de vrai

Le 28/12/2026 : serveur dédié officiel, carte de 1000 m, sur un portable (Ryzen 5 5500U, 7,2 Go), sans aucun vrai joueur Rust.

| | |
| --- | --- |
| Mémoire du serveur : seul → ouvert | 2,8 Go → 3,0 à 3,3 Go |
| Dessiner l'île | 3,5 à 4,5 s, étalées |
| Coût par relevé (20 par seconde) | 0,6 à 1,3 ms ; pire vu 19 ms |
| Par la vraie liaison, sur invitation, visiteur sans écran | aller-retour 9 ms, 0 correction en 14 s de marche |
| Un vrai Minecraft entre, monte les marches, visite la maison, rentre | 165 images/s, 1 % le plus lent à 59 (serveurs et client sur la même machine) |
| Porte de biais : fermée, puis ouverte | bloqué, puis passé |

**Pas vu ou pas essayé** : l'aspect du visiteur et de la porte dans un vrai client Rust ; de vrais joueurs ; une grande carte ; Windows ; Oxide (le greffon est écrit pour Carbon).

**Limites** : le ciel garde l'heure de l'ouverture. Les monuments sont des masses, sans leurs détails. Un mur de biais posé pendant la visite arrête par une rangée de poteaux invisibles.

## Rejoindre depuis Rust

**Partir d'un Rust normal et voir l'autre univers en vrai : non.** Il faudrait dessiner dans le client, donc le modifier.

Ce que le serveur seul pourrait montrer (étudié, pas construit) :

| Idée | Possible ? | Avis |
| --- | --- | --- |
| Une porte en objets du jeu | oui, déjà posée | bonne enseigne |
| Une image de l'autre univers sur un grand panneau peint | sans doute : le serveur écrit déjà ces images | une photo qui change lentement, pas une vue ; le meilleur rapport effort/effet |
| Passer la porte et arriver dans une copie bâtie en fondations et murs | oui : bâtir au loin puis téléporter | grille de 3 m, peu de couleurs, milliers d'entités par lieu ; rien n'y vit vraiment |
| Voir les gens de l'autre univers dans la copie | oui, en personnages du jeu | leurs places suivent, pas leurs gestes ni leurs objets |

**Verdict : la copie n'en vaut pas la peine.** Beaucoup de travail pour un décor grossier qui ne ressemble pas à l'univers visité. Rust est un bon **hôte**, pas un bon point de départ. Si l'envie vient quand même : commencer par le panneau. Pour partir de Rust, le plus simple reste d'ouvrir le nexus dans un navigateur ou Minecraft.

## Pour développer

`jeux/rust/essai/lancer.sh` (serveur, cœur, greffon, console) et `minecraft.sh` (un vrai Minecraft devant la porte), sur la machine d'essai, jamais sur le VPS. `EssaiNexus.cs` pose une maison, des bêtes et un faux joueur : banc seulement. Les fichiers du jeu servent à compiler là-bas et ne vont jamais dans le dépôt.

Ajouté au raccord commun : `nx_vivant_boites`, des murs déjà en boîtes, pour un moteur qui taille lui-même ses grands sols.
