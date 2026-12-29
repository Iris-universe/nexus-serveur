# Un jeu Godot dans le multivers

Ton jeu tourne, et il fait partie du multivers : ceux qui viennent d'un vrai Minecraft ou d'un autre jeu y voient tout bouger, et ton joueur part ailleurs par une porte. Godot 4.3 ou plus, Linux et Windows.

## En trois gestes

1. Dézipper `nexus-godot.zip` dans le projet (`outils/godot/compiler.sh` le fabrique) ; Projet → Paramètres → Extensions → cocher **Nexus**.
2. Dans ta scène, ajouter un nœud **NexusPorte**, là où l'on doit arriver. La flèche bleue regarde l'endroit où l'on se tient devant ; du sol sur deux mètres.
3. Dans l'inspecteur : **Ouvert** (personne, sur invitation, tout le monde) et **Mène à** (un code d'invitation ou le nom d'un univers ; vide, le joueur choisit devant la porte avec E).

Lance le jeu : c'est ouvert. Le code d'invitation s'écrit dans la console et arrive par le signal `ouverte`. Ferme-le : les visiteurs rentrent chez eux.

## Ce que voient les visiteurs

Tout ce qui se voit, trouvé tout seul : maillages, GridMap, MultiMesh, CSG, squelettes, lumières, ciel, brouillard, sons, et les vrais murs du jeu. Bouge ce qui a un corps physique, du code ou une animation, y compris ce qui naît en cours de partie. Une plateforme porte le visiteur.

Cases facultatives, dans l'inspecteur de chaque objet : **Partagé** (si `partage` vaut « seulement cochés »), **Privé**, **Bouge**, **On peut s'en servir**.

## Tes règles restent les tiennes

Un visiteur est un `CharacterBody3D` dans le groupe `nexus_visiteur` : tes `Area3D` et tes plateformes le reconnaissent comme un autre corps. Il n'est pas ton joueur : tes pièces et tes ennemis n'agissent sur lui que si ton code le veut.

```gdscript
func _ready():
    $NexusPorte.visiteur_entre.connect(func(corps, nom): print("bonjour ", nom))
    $NexusPorte.visiteur_agit.connect(func(corps, objet): objet.ouvrir())      # il s'est servi d'un objet
    $NexusPorte.visiteur_tombe.connect(func(corps): pass)                       # déjà revenu à la porte
```
`deplacer(corps, ou)` le téléporte ; `envoyer(corps, message)` lui parle. Et aussi `visiteur_sorti`, `ouverte`, `souci`, `parti`, `revenu`.

## Partir

La porte montre l'autre univers. Ton joueur la passe : ton jeu continue sans lui (les visiteurs y sont toujours), il marche là-bas avec les flèches ou ZQSD et la souris, à la première personne. La porte de retour montre ton jeu ; il la repasse et reprend où il était.

## Recommencer

Beaucoup de jeux rechargent leur scène quand on perd. Les visiteurs restent dedans : la porte de la scène rechargée reprend l'univers, qui n'a que ce qui bouge à relire. Une **autre** scène ferme l'univers, sauf si elle a sa propre porte, qui en ouvre un nouveau.

## Essayé pour de vrai

Le 28/12/2026, sur un portable (Ryzen 5 5500U, puce graphique intégrée), avec deux jeux libres (MIT) pas faits pour ça. Rien changé dans leur code : un nœud porte ajouté, c'est tout.

| | Starter Kit 3D Platformer (Kenney) | Platformer 3D (démo de Godot) |
| --- | --- | --- |
| Formes · choses qui bougent · posées | 16 · 33 · 19 | 21 · 151 · 2 923 |
| Première visite | 54 Ko de formes | 1 image, 4 sons en plus |
| Débit par visiteur | 12 Ko/s | 39 Ko/s |
| Images par seconde de l'hôte, sans et avec la porte ouverte | 370 → 370 | 246 → 221 |

- **Un vrai Minecraft** entre dans le jeu de Kenney, voit son personnage marcher, les pièces tourner puis disparaître quand il les prend, et ressort par la porte : 90 à 130 images par seconde en 1080p pendant qu'on filme, serveur et jeu Godot sur la même machine.
- **Le joueur de Kenney** part dans l'usine, s'y promène, voit son jeu par la porte de retour, et rentre. Il passe aussi dans l'autre jeu Godot et y voit le robot animé.
- **Sur invitation**, par la vraie liaison : entrée, action sur un objet, chute et sortie arrivent toutes en signaux.
- **Depuis le jeu de Kenney, chaque genre d'univers** : l'usine, Freedoom et un monde Minecraft moddé en ligne, par la vraie liaison ; un univers du kit, une usine Satisfactory et un autre jeu Godot sur la même machine. On y entre, on y marche, on revient. LibreQuake, non (plus bas).
- **Les trois rendus de Godot** : « compatibilité » et « Forward+ » comparés côte à côte. Freedoom est identique ; l'usine un peu plus contrastée en compatibilité. « Mobile » : le calcul des couleurs seulement.
- **Un « recommencer »** pendant une visite : personne n'est mis dehors.
- **Retard** de ce qui bouge : 122 ms sur la même machine, 162 ms avec 40 ms de distance (aller simple). Une plateforme sur laquelle on tient est montrée en avance, de la durée du trajet : on ne glisse pas.

## Ce qui ne passe pas

- **Aller dans LibreQuake** : la porte dit « ce monde demande une version plus récente ». Il manque à l'extension le dessin de ses corps et de sa lumière peinte.
- **Les shaders** : un visiteur ne reçoit jamais de code. On garde leur couleur et leur image.
- **Particules, décalcomanies, sprites et textes 3D, lignes, vidéos, interface (HUD)** : rien pour l'instant. La console dit combien il y en avait.
- **Les visages animés** (blend shapes), les squelettes de plus de 64 os.
- **La caméra du jeu.** Le visiteur est à la première personne et marche comme un voyageur, avec la vitesse et le saut réglés sur la porte : pas le double saut ni les pouvoirs de ton personnage.
- **Les pentes qui bougent** : une chose solide est une boîte droite. Une plateforme qui penche se tient comme un palier.
- **Ce que ton code déplace sans que rien ne l'annonce** : coche « Bouge ».
- **Un jeu 2D** : rien à montrer en trois dimensions.
- **Un jeu en réseau** : c'est la partie de la machine qui a la porte qui est montrée.
- **Un vieux client du nexus** (avant cette version) voit le décor, pas ce qui bouge.

Un autre moteur : [MOTEURS.md](MOTEURS.md). Les messages : [PROTOCOLE.md](PROTOCOLE.md).
