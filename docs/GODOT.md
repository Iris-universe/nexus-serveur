# Un jeu Godot dans le multivers

Ton jeu tourne, et il fait partie du multivers : ceux qui viennent d'un vrai Minecraft ou d'un autre jeu y voient tout bouger, et ton joueur part ailleurs par une porte. Godot 4.3 ou plus, Linux et Windows.

## En trois gestes

1. Copier `addons/nexus` dans le projet ; Projet → Paramètres → Extensions → cocher **Nexus**.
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

## Ce qui ne passe pas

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
