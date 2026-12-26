# Client universel : jusqu'où ça va

Question (26/12/2026) : des mods Java posés **seulement sur le serveur**, et un seul mod côté joueur qui sait tout montrer, sans jamais recevoir de code.
Réponse mesurée sur 14 mods, avec un vrai jeu qui n'a aucun de ces mods. Code : `proto/universel/` (essai, pas dans le mod publié).

**Décision : oui.** Le niveau A tient et **remplace le stock de blocs génériques** prévu. Le niveau B marche aussi, pour un joueur par jumeau. Le niveau C reste impossible par principe.

## Les trois niveaux
- **A, le contenu.** Le serveur (NeoForge 21.1.268, les vrais mods) décrit ses registres : blocs et états, objets, composants, fluides, sons, menus, créatures.
  Le jeu crée des **pions** du même nom, du même numéro, avec les mêmes formes, dureté et lumière, puis reçoit modèles, images, sons et textes dans un paquet gardé par empreinte.
- **B, ce que le mod dessine en Java.** Un **jumeau** (un vrai jeu sans écran, chez l'hôte, qui a les mods) ouvre les mêmes écrans que le joueur, **note les dessins au lieu de les peindre**
  (rectangles, images, textes, objets, maillages de créatures et de machines) et les envoie. Clics et touches repartent au jumeau. Les cases restent de vraies cases du jeu du joueur.
- **C, ce qui change le jeu du joueur lui-même.** Moteurs de rendu, shaders, mini-cartes, mixins côté client.

## Ce qui a été essayé
@TABLEAU@

## Ce que ça coûte
@COUT@

## Ce qui manque, et pourquoi
@MANQUE@

## Niveau C : ce qui reste impossible
Raisonné, pas mesuré.
- Un mod qui n'agit que chez le joueur (Sodium, Iris, mini-carte, JEI, Jade) n'a rien à faire sur le serveur : s'il le veut, le joueur l'installe lui-même. Le client universel n'a pas à le remplacer.
- Les mixins client d'un mod de contenu (caméra, bras, animations du joueur, particules écrites à la main, shaders, affichages par-dessus le jeu) ne partent pas : c'est du code.
  Le jumeau peut un jour noter ces dessins, mais tout ce qui doit réagir **à l'image près** (viser, bouger la caméra, prédire un déplacement) aura toujours l'aller-retour en retard.
- Un écran qui dessine avec son propre shader, ou qui lit la carte graphique, n'arrive pas : seuls des dessins connus sont acceptés.

## Sécurité
@SECURITE@

**Côté hôte, rien n'est protégé** : un mod posé sur le serveur (et dans le jumeau) est du vrai code Java, avec tous les droits du compte qui le lance. L'hôte n'y met que des mods en qui il a confiance,
sous un compte à part, sans rien d'autre sur la machine. Le client universel protège **le joueur**, pas l'hôte.

**Licences des images.** Envoyer le paquet, c'est redistribuer les images du mod. Le prototype relève la licence déclarée par chaque mod et l'écrit au journal, mais cette déclaration ne suffit pas :
@LICENCES@
À construire : l'hôte accepte chaque licence une fois (`licences.json` : mod, version, licence, accepté), et sans accord le mod part **sans ses images** (pions gris avec leur nom). Pour un mod réservé, le joueur
peut avoir le jar chez lui : le jeu n'y lit que les images, sans charger le mod.

## Deux univers en même temps
@DEUX@

## L'existant
- **Polymer** (LGPL-3.0, Fabric, vivant) : le mod est écrit pour lui, et montre du contenu à un jeu *normal* en le déguisant en blocs du jeu. Les vieux mods doivent être adaptés.
- **PolyMc** (LGPL-3.0, Fabric, dernier dépôt en janvier 2025) : même idée, appliquée d'office aux paquets de n'importe quel mod. Les blocs du jeu utilisables comme déguisement sont en nombre limité, et les écrans faits en Java ne passent pas.
- Nous avons un mod chez le joueur : pas besoin de déguiser, d'où des pions exacts. **Aucun code repris** de l'un ni de l'autre.
- Chez nous : `Donnees` (écran dessiné à partir de données du serveur), `Glsl` (shader relu mot par mot) et `Fenetre` (portails) restent. `NumerosMixin` est remplacé par les numéros par connexion.

@SUITE@
