# Satisfactory dans le nexus

Un mod (`jeux/satisfactory`, SML 3.12) : aller d'une usine à un autre univers, et recevoir quelqu'un dans la sienne.

| | État |
| --- | --- |
| Une porte vers l'usine d'essai ou Freedoom : voir, entrer, agir, revenir à pied | essayé dans le moteur du jeu, hors écran |
| Accueillir : un vrai Minecraft entre dans l'usine, voit l'hôte, est vu, sonne, arrête une machine | essayé dans le moteur avec une usine inventée, par internet ; environ 100 images par seconde côté Minecraft (RTX 5060) |
| Lire les vrais bâtiments du jeu | écrit, compile ; **lancé dans un vrai jeu le 27/12** : 261 constructions lues en 1 ms ; le visiteur tombait sans fin, corrigé en 0.1.1, à revoir dans le vrai jeu (l'outil des moddeurs n'a que des coquilles vides) |

## S'en servir

**J** ouvre le menu : flèches ou molette, Entrée. **V** colle une invitation, **Suppr** enlève la porte proche. De l'autre côté : les touches de marche, la souris, **E**, **1** à **9**, **Échap** pour revenir.

« Accueillir ici » pose un cadre devant soi ; c'est par là qu'on arrive. Le menu donne ensuite l'invitation à copier, « tout le monde » ou « avec l'invitation », le droit d'arrêter les machines (non au départ), et la fermeture.

Dans Minecraft : Échap → Multivers → « Rejoindre », coller, puis choisir l'univers sur une porte.

Le menu ne montre que les univers ouverts à tous et ceux où l'on est invité. `Saved/NexusPortes/invitations.txt` (un code par ligne) évite de les coller : ils sont acceptés seuls, et redemandés toutes les 20 s tant qu'ils sont fermés. Sur le serveur, `nexus-invite@usine` et `nexus-invite@freedoom` sont là pour ça ; `outils/poser-tour.sh` pose leurs codes. Les mondes de Rouille et Runes demandent une collision que `pont/` ne sait pas encore lire.

## Ce que voit le visiteur

- Le sol et ce qui est construit à 60 m autour du cadre, avec **nos** formes : bloc, machine, four, foreuse, générateur, coffre, tapis, tuyau, poteau, rampe. Pas un modèle, une texture ni un son du jeu ne part ; seulement des genres, des places, des tailles, et le nom affiché des machines. S'il a lui-même Satisfactory : `RESSOURCES.md`.
- Les machines tournent quand elles tournent, les tapis avancent à leur vitesse et l'emportent.
- Il ne peut rien casser ni prendre. Sonner est toujours permis ; arrêter et relancer une machine, seulement si l'hôte l'a permis (le même bouton que lui).
- Une construction ajoutée paraît quand plus personne n'est en visite (l'univers se rouvre, même invitation).

## Ce qui ne se fait pas, ou pas encore

- **Impossible sans copie du jeu** : construire, ouvrir les vrais menus, conduire, se battre avec ses créatures. C'est la logique du jeu, et elle ne sort pas du jeu.
- Prendre un objet : attend le bagage commun (`agent/bagage`), éteint pour l'instant.
- Pas encore : les objets sur les tapis, les véhicules et les trains, les arbres et les rochers, les plans d'eau, le son de l'autre côté d'une porte, Tic dans l'usine de l'hôte.
- L'hôte met le jeu en pause : tout s'arrête aussi pour le visiteur. Il quitte : le visiteur rentre chez lui.

## Vers un univers Minecraft, depuis Satisfactory

Chiffré, pas commencé. Une scène est un monde tout fait ; un Minecraft est un monde de blocs qui change, avec son protocole. Il faudrait :

1. parler le protocole de Minecraft 1.21.1 et de NeoForge, compte du joueur compris : le plus long, et à refaire à chaque version ;
2. les morceaux de monde : blocs, états, lumière, maillage au fil de l'eau ;
3. les modèles et textures des blocs, lus dans le Minecraft du joueur (`RESSOURCES.md`) ou remplacés ; ceux des mods n'existent que dans leur code ;
4. les créatures, les objets, l'inventaire, les menus : presque tout Minecraft à redessiner.

1 à 3 donnent une visite où l'on marche et regarde, pour plus de code que tout ce mod. Bien plus court : que le serveur Minecraft se **décrive** en scène, comme Satisfactory le fait ici. On y marche et on voit les gens, sans casser de blocs ; tout client du format en profite. C'est la voie à prendre si on la veut.

## La sauvegarde

Rien n'y entre. Les portes sont dans `Saved/NexusPortes/<partie>.json`, les acteurs sont temporaires. La seule chose qu'un visiteur puisse changer est la pause d'une machine, si on le permet.

## Comment c'est fait

`pont/` (Rust, liaison comprise) est liée dans le mod : aucun programme à côté, donc aucun .exe non signé. `src/lib.rs` : aller. `src/accueil.rs` : accueillir. `nexus_pont.h` : le contrat, réutilisable par tout jeu qui sait appeler du C. Côté Unreal : `NxpScene` dessine, `NxpHote` lit l'usine, `NxpSubsystem` tient les portes et les touches.

- Sans le jeu : `pont/essais/visite.rs` (un visiteur), `accueil.rs` (une usine inventée).
- Dans le moteur : `outils/embarquer.sh`, puis `outils/nxp.sh envoyer compiler essai usine retour accueil` ; `accueil` attend `outils/venir.sh`.
- Dans le vrai jeu : `outils/poser-tour.sh verifier|installer|retirer` (jeu fermé ; sauvegardes copiées et comparées d'abord). Journal : `Saved/Logs/FactoryGame.log`, lignes `LogNexusPortes`.
- Un vrai Minecraft qui vient : `outils/banc-pc/essai-satisfactory.py`.

## D'autres jeux

Il faut trois choses : des mods permis, qui chargent du vrai code ; un moteur où l'on peut dessiner une deuxième vue ; pas d'anti-triche. Avis d'après ce qu'on sait de ces jeux, rien n'a été essayé.

| | Jeux | Pourquoi |
| --- | --- | --- |
| Le même raccord | **Vintage Story** ; **Valheim**, **Subnautica**, **Outer Wilds**, **Kerbal Space Program**, **Cities: Skylines** | mods en C#, qui appelle `nexus_pont` directement ; un dessinateur Unity écrit une fois servirait aux cinq derniers. Kerbal et Cities sont de bons hôtes : beaucoup à voir |
| Avec réserve | **Skyrim**, **Fallout 4** (code natif permis par SKSE et F4SE, mais dessiner une deuxième vue y est dur) ; **Luanti** (moteur libre, mais ses mods sont en Lua : il faut modifier le client) | |
| Seulement accueillir | **Stardew Valley**, **Terraria** (tModLoader) | mods en C#, mais jeux en 2D : on montrerait leur monde en relief ; y dessiner un univers 3D n'a pas de sens |
| Non | **Factorio**, **Teardown** | mods en Lua enfermé : ni réseau, ni code à nous |
| Jamais | Fortnite, Valorant, Counter-Strike 2, GTA Online, Roblox, et tout jeu en ligne à anti-triche | y ajouter du code fait bannir le joueur |
