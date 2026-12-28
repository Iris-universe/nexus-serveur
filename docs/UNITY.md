# Un jeu Unity dans le multivers

Le même raccord que [Godot](GODOT.md), pour Unity. Deux usages, un seul code :

- **ton projet** : un paquet, un objet à poser. Ta partie devient un univers, ton joueur part par la porte ;
- **un jeu déjà sorti qui accepte les mods** : un greffon BepInEx, le même pour tous. F8 pose une porte.

Unity 2019.4 ou plus, Windows et Linux, 64 bits. Rendu intégré et URP. Rien n'est propre à un jeu.

## Dans ton projet

1. Dézipper `nexus-unity.zip` dans le dossier `Packages/` du projet (`outils/unity/compiler.sh` le fabrique).
2. Menu **GameObject → Nexus → Porte**. Elle se pose au milieu de ce que tu regardes ; la flèche bleue est le côté où l'on se tient, avec du sol sur deux mètres.
3. Dans l'inspecteur : **Ouvert** (personne, sur invitation, tout le monde) et **Mene A** (un code d'invitation ou le nom d'un univers ; vide, le joueur choisit devant la porte avec E).

Lance le jeu : c'est ouvert. Le code d'invitation arrive par l'événement `ouverte` et dans la console.

```csharp
porte.visiteurEntre.AddListener(corps => Debug.Log("bonjour"));
porte.visiteurAgit.AddListener((corps, objet) => objet.SendMessage("Ouvrir"));   // il s'est servi d'un objet
porte.visiteurTombe.AddListener(corps => { });                                   // déjà revenu à la porte
```
Et aussi `visiteurSort`, `ouverte`, `souci`, `parti`, `revenu`. Un visiteur est un objet avec un corps et `NexusVisiteur` : tes zones le voient passer, mais il n'est pas ton joueur. Sur un objet, « Nexus Partage » (facultatif) : privé, bouge, on peut s'en servir.

## Dans un jeu à mods

1. Installer BepInEx 5 dans le jeu, puis dézipper `nexus-greffon.zip` par-dessus.
2. **F8** pose une porte trois mètres devant soi ; F8 encore la range. Devant elle, **E** choisit où elle mène. Un bouton ouvre sa partie, sur invitation.

Ce que le greffon s'interdit :

- **Les modèles, images et sons du jeu ne partent jamais** : les visiteurs voient des boîtes à nous, de la couleur moyenne des objets, et le relief du sol. Le réglage `VraisModeles` existe pour les jeux libres et les siens ; il est éteint.
- Il ne modifie aucun fichier du jeu, n'y ajoute aucun pouvoir et ne touche à aucune protection. Le joueur parti laisse son personnage sur place.
- Il ne sert pas là où l'éditeur interdit les mods, ni dans une partie publique avec des inconnus.

## Essayé pour de vrai

Le 28/12/2026, sur un portable (Ryzen 5 5500U, puce graphique intégrée, Linux), avec deux jeux libres **pas faits pour ça**, déjà compilés, par le greffon.

| | Quadrillion Beets 2 (MIT) | Team-Capture (AGPL-3) |
| --- | --- | --- |
| Unity · rendu · carte | 6000.3 · URP · OpenGL | 2020.2 · URP · Vulkan |
| Images/s en jeu → devant la porte de l'usine → dedans | 106 → 84 → 199 | 102 → 80 → 165 |
| Hébergé : posés · qui bougent | 1 357 · 238 | 45 · 0 |

- **Un vrai Minecraft** entre dans Beets, y voit les arbres, l'épouvantail et l'herbe, sa porte de retour montre Minecraft, et il en ressort par elle. Serveur, Minecraft et jeu Unity sur la même machine, mémoire pleine : 33 images par seconde en moyenne et des à-coups ; ce n'est pas une mesure du raccord.
- **Le joueur de Beets**, dans une vraie partie, passe avec son corps dans l'usine, voit sa ferme par la porte de retour, et rentre où il était.
- **D'un jeu Unity à l'autre** : Team-Capture montre Beets, on y entre, on y marche, on revient (82 images par seconde pour 4,5 millions de points).
- **Freedoom** depuis Team-Capture : armes, monstres, barre d'état.
- **Sur invitation**, par la vraie liaison : Beets ouvert en formes simples ; un visiteur sans écran puis Team-Capture entrent avec le code. Entrée, chute et sortie arrivent en événements.
- **Marcher** sur les deux terrains de roche : aucune correction, aucune chute.
- **Ouvrir** prend 10 à 20 s pour Beets (lecture étalée, puis formes) ; le jeu tourne pendant ce temps, avec quelques à-coups.

## Ce qui ne passe pas, ou n'est pas essayé

- **Les jeux Il2Cpp** : ce greffon vise les jeux Mono. Il2Cpp demande BepInEx 6 ou MelonLoader et une autre couche d'accès : pas faite.
- **HDRP** (Lethal Company) : le chemin est écrit, jamais essayé.
- **L'éditeur Unity** : paquet compilé et essayé dans des jeux, mais jamais ouvert dans l'éditeur (il demande un compte). Le menu, l'inspecteur et une compilation Il2Cpp de ton projet restent à voir.
- **Windows** : la bibliothèque se charge et visite un univers sous Wine ; pas encore essayée dans un jeu Windows.
- **Rendu intégré** : essayé en éteignant URP dans Team-Capture (porte des deux côtés, passage), pas dans un jeu fait avec.
- **Les shaders d'un jeu** ne voyagent jamais : on garde une couleur et une image. Un grand sol dont le shader calcule la couleur est photographié d'en haut (seulement avec les vrais modèles) ; une couture peut se voir entre deux dalles. Herbe dessinée par la carte, particules et eau manquent.
- **Terrains de roche** : les murs sont des boîtes ; plus le terrain est grand et fin, plus elles sont grosses (jusqu'à 1,5 m). On y marche par marches de quelques dizaines de centimètres.
- **Trop de murs** : la couche ressert d'elle-même le rayon (200, 100, 50, 25 m).
- **Un jeu en réseau** : ses autres joueurs ne voient ni la porte ni les visiteurs.

## Phasmophobia : non

Vérifié le 28/12/2026. Le [code de conduite](https://kineticgames.co.uk/code-of-conduct) de Kinetic Games range parmi la triche : modifier les fichiers du jeu, décompiler son code, remplacer textures ou modèles. Les sanctions vont jusqu'au bannissement définitif, et un compte banni n'a plus de multijoueur. Nous n'avons trouvé **aucune exception pour une partie privée entre amis**. Un raccord y est donc interdit et risqué pour le compte : on ne le fait pas, et on n'a essayé aucune de ses protections. Le seul chemin est une autorisation écrite de l'éditeur.

## Quels jeux ensuite

Une fois le raccord fait, ce qui compte est la règle de l'éditeur et le moteur. « Rejoindre » : partir par une porte. « Héberger » : y recevoir, en formes simples. Règles lues le 28/12/2026 ; « pas vérifié » veut dire qu'on n'a pas la source, pas que c'est permis.

| Jeu | Moteur | Rejoindre | Héberger | Effort | Règle de l'éditeur |
| --- | --- | --- | --- | --- | --- |
| **Valheim** | Unity 6, Mono, BepInEx 5 | oui, attendu tel quel | oui | petit | [Mods tolérés](https://valheimgame.com/news/regarding-mods), sans soutien, jamais payants, à dire non officiels |
| **R.E.P.O.** | Unity, BepInEx 5 | oui, attendu tel quel | oui | petit | Le studio est d'accord, [selon PC Gamer](https://www.pcgamer.com/games/horror/best-repo-mods) |
| **Rust** | Unity, Mono, Carbon (serveur) | **non** (client protégé) | **fait** : [RUST.md](RUST.md) | — | [Mods de serveur permis](https://facepunch.com/legal/modding) |
| Satisfactory | Unreal 5 | **déjà fait** | oui | fait | Mods soutenus, [notre mod](SATISFACTORY.md) |
| Garry's Mod | Source, Lua | par un module natif | à écrire | grand | Mods voulus ; [modules natifs documentés](https://wiki.facepunch.com/gmod/Creating_Binary_Modules) |
| Risk of Rain 2 | Unity, BepInEx 5 | probable | oui | petit | Mods encouragés selon la presse (2020), pas relu depuis |
| Subnautica | Unity 2019.4, BepInEx 5 | probable | oui, sous l'eau à voir | petit | Grande scène de mods ; règle écrite pas trouvée |
| PEAK | Unity, BepInEx 5 | probable | oui | petit | [Règles pour les fans](https://landfall.se/peak-fan-policy), surtout contre la vente |
| Lethal Company | Unity, HDRP, BepInEx 5 | à essayer (HDRP) | oui | moyen | Très moddé, **aucune déclaration officielle trouvée** |
| Outer Wilds | Unity, chargeur OWML | probable | mondes qui bougent : dur | moyen | pas vérifié |
| RimWorld · Vintage Story | Unity 2D · moteur maison | non · à écrire | non | grand | Mods prévus par le jeu ; pas relu |
| **Phasmophobia** | Unity | **non** | **non** | — | Interdit, voir plus haut |

**Les deux premiers : Valheim, puis R.E.P.O.** Tous deux en Mono avec BepInEx 5, donc le greffon actuel devrait y marcher sans code propre au jeu. Valheim a la règle écrite la plus claire, de grands paysages, et se joue seul : on peut l'essayer sans personne. Aucun des deux n'a encore été essayé : il faut le jeu, et l'accord de celui à qui il est.

Un autre moteur : [MOTEURS.md](MOTEURS.md).
