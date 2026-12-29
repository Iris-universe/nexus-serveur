# Nexus — le serveur Minecraft moddé

Un monde où les **bions** existent en vrais blocs, même ceux qui ne marchent pas encore dans la vraie vie. On les fabrique avec
de vraies pièces, on les pose au pixel près, on commande ses composants à un vaisseau, on vend ses inventions aux autres.

Java 1.21.1, NeoForge. Tout le code d'ici est libre (MIT).

## Jouer
1. Installe [Prism Launcher](https://prismlauncher.org/) ou l'appli Modrinth.
2. Importe le fichier `nexus.mrpack` de la [dernière version](../../releases/latest) : il va chercher tous les mods tout seul.
3. Donne 3 Go de mémoire au jeu, puis entre l'adresse du serveur (liste blanche : demande une invitation).

## Ton serveur, sur ta machine
Avec [xb](https://labo.j0bot.ch/px/installer), sur un ordinateur Linux, Windows ou macOS (64 bits, 3 Go de mémoire au moins, 8 pour être à l'aise) :
```
xb serveur-mc lancer            # l'installe la première fois (Java compris), puis l'ouvre
xb serveur-mc inviter PSEUDO    # liste blanche : sans invitation, personne n'entre (--admin : admin)
xb serveur-mc etat              # qui joue, l'adresse à donner, le port à ouvrir
xb serveur-mc maj               # la dernière version ; le monde est sauvegardé avant, et gardé
xb serveur-mc arreter · journal · aide
```
Sans xb, avec Node 18 : `node serveur-mc.mjs lancer` (le fichier est dans la [dernière version](../../releases/latest)). Tout est dans `~/xerboxion/minecraft`, jamais en root.
C'est à toi d'accepter le [contrat de Minecraft](https://aka.ms/MinecraftEULA). Comptes vérifiés et liste blanche dès le départ, RCON éteint. Le ploxion Minecraft (▣ mon serveur) le lance et l'arrête, même du téléphone.
Le modifier : `serveur/serveur-mc.mjs` (une seule adresse de téléchargement, `SOURCE`), `outils/serveur.py` fabrique ce qu'il télécharge, `--source DOSSIER` pour essayer. `serveur/installer.sh` reste celui de notre serveur (systemd).

## Ton univers à toi
Un dossier `univers/` à côté du monde : des blocs, des plantes, des bêtes qu'on monte, des dimensions, une pesanteur, un ciel, en fichiers JSON et en images, sans Java. Personne n'installe quoi que ce soit pour y entrer : le modpack public suffit. Pour commencer, copie [`exemples/jardin`](exemples/jardin) ; tout est dans [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md), « Déclarer sans Java ». Un serveur en liste blanche laisse entrer ceux qui passent une porte avec `/nexus multivers visiteurs true`.

## Ton monde 3D, dans le nexus
Un monde fait dans Godot, Blender, Unity ou ailleurs s'ouvre depuis ta machine, sans port ni réglage : `univers monde.glb`. Il apparaît dans la tablette et les portails des autres, à tous ou sur invitation ; tu fermes, ils rentrent chez eux. `univers neuf NOM` pour partir d'un exemple. Tout est dans [docs/KIT.md](docs/KIT.md). Un jeu Godot peut aussi être visité pendant qu'il tourne, et son joueur partir ailleurs : [docs/GODOT.md](docs/GODOT.md) ; un jeu Unity aussi : [docs/UNITY.md](docs/UNITY.md) (un autre moteur : [docs/MOTEURS.md](docs/MOTEURS.md)).

## Depuis Satisfactory
Un mod en cours d'essai : une porte dans ton usine mène à un autre univers, et un ami resté dans Minecraft peut venir se promener chez toi. Voir [docs/SATISFACTORY.md](docs/SATISFACTORY.md).

## Dans le jeu
| | |
|---|---|
| **Taille réelle** | 1 bloc = 1 mètre (1024 mm). Un cubion fait 128 mm, soit 1/8 de bloc ; la grille est de 16 mm |
| **Vraies formes** | les pièces viennent des vrais plans, allégées (`mailles/`) ; le tuyau est rond (Ø35) |
| **Voir de près** | touche **C** (à garder enfoncée) |
| **Poser** | un fantôme montre l'endroit exact, l'aimant l'aligne avec ses voisins. Dans un cubion : vise à travers la cage. **Accroupi** : zoom, pas de 16 mm, molette = tourner |
| **Prendre dans les mains** | main vide, clic droit : gros plan, on tourne à la souris, on repose. Un cubion garde tout ce qu'il contient. **V** : revoir ce qu'on a en main |
| **Décrocher** | clic gauche : seulement ce qu'on vise |
| **Signal** | micro, gyroscope, badge NFC, interface ou redstone allument le cubion et ses voisins ; la radio porte à 128 blocs, l'infrarouge à 16, droit devant et sans mur ; la face RGB et le bion lumière éclairent ; il sort de la redstone |
| **Faces matrice LED** | 8 × 8 en couleurs ou 16 × 16 rouge : clic droit pour dessiner dessus. Le dessin suit la face ; accroupi + clic droit pour la reprendre |
| **Connecteur** | sur chaque face libre d'un bion, le même partout, quatre sens. Vise-en un : le bion s'aligne et se clipse, courant et données passent (anneaux allumés). De travers, rien ne passe. Accroupi + molette : un quart de tour |
| **Dock** | ce qui est posé dessus a du courant ; clic droit pour allumer ou couper |
| **Magasin stellaire** | une borne : panier, coordonnées, 1 minute, et un vaisseau pose le colis |
| **Crédits** | 500 au départ ; le magasin rachète des minerais (1000 par jour au plus) ; `/credits`, `/credits payer` |
| **Étal** | ta boutique : elle vend même quand tu n'es pas là |
| **Tuyaux** | deux tuyaux voisins se relient seuls. **Clé à tuyau** : clic droit sur une branche pour la couper, encore un clic pour la remettre |
| **Cubion sur tuyau** | pose une frame autour d'un tuyau, puis ses deux faces miroir (A et B) : il roule, tourne sur lui-même et s'arrête au bout. Une seule face, il ne bouge pas |
| **Multivers** | en solo : Échap, « Ouvrir au multivers ». Ton monde tourne chez toi, les autres y entrent par une porte ; chaque monde garde l'inventaire qu'on y a |
| **Chez les autres** | un univers peut avoir ses propres blocs, plantes, bêtes et mondes : tu les vois et tu joues avec, sans rien installer. Ce que tu en rapportes devient un souvenir, et redevient lui-même là-bas |
| **Portes** | tablette (60 s, partout) ou portail électrique (un rectangle de cadres, du courant ; partout sauf le Néant). Clic droit sur le cadre : où aller ; il se charge, prépare l'autre côté, puis s'ouvre seul |
| **Vers le Néant** | un bâton (ce qu'il vise part, intact) et un bion d'origine (une zone redevient comme au premier jour, ce qui était bâti part en un morceau) ; un admin peut ramener la zone |
| **Origine** | un objet venu d'un autre univers dit d'où il vient, signé ; une copie dit qu'elle en est une |
| **Antennes** | bion antenne + bion secteur + câble : le réseau du jeu (textos, cubions à distance). Une parabole à 6 m de haut, à l'air libre : le vrai internet pour tout le réseau |
| **Tic** | il se promène dans tout l'univers, avec un corps d'ici, et passe les portes ouvertes vers les autres univers (l'usine, Freedoom…), puis revient ; tout appareil à puce est aussi un nid où il peut venir, par une grande antenne puis les antennes, les câbles et les portes, jusque dans les autres univers ; en volume sur une face hologramme |
| **Face projecteur** | clipsée sur un cubion, avec du courant : elle éclaire le mur, le sol, les coins, comme une vraie. Mieux dans le noir. Tic peut venir s'y promener ; plusieurs qui se recouvrent font un terrain plus grand. Clic droit : allumer, éteindre |
| **Bions radio** | Bluetooth 30 m, Wi-Fi 60 m, LoRa 2 km mais très lent, 5G par les antennes du jeu : un signal ou un fichier passe entre deux du même canal. Clic droit : qui on entend, à quel débit |
| **Face sans fil** | colle-la une fois à une autre : ce qui touche l'une commande ce qui touche l'autre, jusqu'à 100 m |
| **Mémoire, clé USB, dock** | tends-leur un livre signé, une carte ou un plan : ils le copient, l'envoient et le réimpriment |
| **Prises et câbles** | USB-C 3 m, Ethernet 100 m, HDMI 10 m, I2C 1 m : pose un bout, puis l'autre |
| **Testeur de câbles** | les deux bouts d'un câble du tiroir dans ses prises : vert, les données passent ; rouge, non |
| **Bobine, sens unique** | deux bobines face à face se parlent sans se toucher ; le sens unique laisse entrer et jamais ressortir |
| **Bion agent** | écris-lui « allume », « quand il fait nuit, allume ». Des règles, pas une vraie IA. Colle-lui des cerveaux : il comprend plus de choses |
| **Broches** | des LED et des boutons plantés sur la face à 64 places ou la plaque d'essai, pilotés par un bion programmé |
| **Guide** | téléphone, Infos, « Guide des pièces » : ce que fait chaque pièce, et si elle marche en vrai |
| **Téléphone** | clic droit : web, infos, textos, objets. Barres orange : réseau du jeu ; vertes : vrai internet. Ton compte reste sur ta machine |
| **Bion info** | une vraie donnée (météo, heure…) et un seuil : quand c'est vrai, il allume son cubion |
| **Établi à bions** | un tapis de coupe : dessine un bion, mets-y des composants à leur vraie taille, relie ce qu'il fait, essaie-le sur place, fabrique-le. Le plan se garde sur papier et s'exporte (STL, liste) |
| **Imprimante 3D** | un châssis, un plateau, un portique, une tête, une bobine, du courant ; clic droit sur la tête. Marche aussi dans un cubion sur tuyau, sur batterie. Tes STL : glisse-les sur l'écran, ou dossier `nexus-modeles` |
| **Poste à braser** | un fer, un tapis, de l'étain, une face batterie ou un bion secteur, posés à moins de 60 cm ; clic droit sur le fer. Braser chaque point donne l'électronique d'un bion, dessouder rend les composants |
| **Ligne de fabrication** | une régie, des bras, une prise de test, des convoyeurs, une caisse, avec ton imprimante, ta fraise et ton fer, posés pour se toucher ; clic droit sur la régie, montre-lui un bion, un plan ou un cubion garni |
| **Couleur** | vert : marche en vrai · orange : à l'essai · violet : seulement une idée |

Peu d'autres mods, exprès : Immersive Portals (on voit à travers les portes), JEI (chercher une recette), MCEF (la page du téléphone), et de quoi rester fluide (Sodium, Iris, Lithium…).

## Ajouter une pièce, sans toucher au mod
Une pièce est un fichier JSON dans un **univers**, un dossier git à part (`docs/ARCHITECTURE.md`). Elle arrive chez tous les joueurs sans rien télécharger.
```
python3 outils/univers.py nouveau ~/mon-univers mon-univers "Mon univers"
outils/piece.py plan.stl ~/mon-univers support "Mon support"     # un vrai plan devient une pièce à sa vraie taille
python3 outils/univers.py poser ~/mon-univers DOSSIER_DU_SERVEUR  # puis en jeu : /nexus recharger, /nexus piece mon-univers:support
```

Sans STL ni JSON : l'établi en jeu, puis « Exporter ». Mettre un établi dans ton univers : `outils/piece-etabli.py ~/mon-univers`.

## Ajouter un bion dans le mod
Une entrée dans `mod/src/main/resources/catalogue.json` (nom, taille en mm, recette, état), puis `python3 outils/ressources.py`
fabrique recette, modèle et texture. Sa forme vient d'un vrai plan : une ligne dans `outils/mailles.py`. `leds` : 8 ou 16 en fait une face où l'on dessine. Un comportement se code dans `CadreBE`.

## Pourquoi ça ne lague pas
Tous les bions d'un bloc tiennent dans un seul bloc spécial, qui n'a **aucune boucle** : il se réveille sur un événement, s'éteint
par un rendez-vous. Son dessin est cuit dans le décor. Un bion fait 6 faces dans le décor (sa vraie pièce en fait 4 000 : on la voit seulement en main).
Un signal qui traverse 1 600 cubions collés d'un coup : environ 2 ms (un tour de jeu en dure 50).

## Travailler dessus
```
cd mod && ./gradlew build        # Java 21
outils/essais.sh                 # vérifications sur un serveur sans écran
outils/essai-voyage.py · essai-chacun.py · essai-antennes.py · essai-nid.py · essai-tic-dehors.py · essai-tic-univers.py · essai-multivers.py · essai-visite.py · essai-solo.py   # entre machines : deux serveurs, deux inconnus, un vrai jeu, un monde solo
outils/essai-survie.sh [neuf]   # jouer pour de vrai : survie, modpack complet, sans écran
outils/vue.sh demarrer           # vrai jeu sans écran + vitrine ; outils/photos.sh pour les captures
outils/mailles.py                # refaire les formes depuis les plans
# écrire notes/VERSION.md (patch note, posté sur Discord), puis :
outils/publier.sh "ce qui change"  # essais, serveur, modpack, version GitHub d'un coup
python3 outils/pack.py           # figer les mods, fabriquer le modpack
serveur/installer.sh             # installer ou mettre à jour le serveur (Linux, systemd), puis : nexus-mc
```

## Les portes et le multivers
La **tablette** ouvre une porte de 60 s vers n'importe quelle dimension ; le **portail électrique** reste ouvert tant que le réseau le nourrit, mais ne mène pas au Néant. Ce qu'il coûte se règle dans `univers.json` : `"portail": {"reserve": 8000, "charge": 1000, "ici": 150, "ailleurs": 400}` (joules, puis watts). Une dimension peut être sur une autre
machine : `voisins.json` à côté du monde (format en tête de `Voisins.java`, jamais dans git), une clé par paire. Les joueurs et les bêtes passent ;
chaque univers garde ses objets et ton inventaire : tu le retrouves en revenant. Pour accueillir des joueurs : `accepts-transfers=true` dans `server.properties` et `"public": "adresse:port"` dans `voisins.json`. L’hôte peut aussi choisir de laisser lire une copie, ou de n’avoir qu’un inventaire pour deux univers : [docs/BAGAGE.md](docs/BAGAGE.md).

Sans serveur ni adresse, `/nexus multivers ouvrir NOM` (ou le menu d'un monde solo) ouvre son univers à tous ceux du multivers : ouvert, on y passe ; fermé, rien. Pour en tenir **un** dehors, on fabrique un **sceau** : posé près d'une porte ouverte vers cet univers et touché par un admin, il prend son nom ; engagé et sous tension, il ferme la route. Le casser la rouvre.

`outils/essai-voyage.py` et `outils/essai-chacun.py` rejouent tout avec deux serveurs, un vrai jeu et des pannes.

## Licences
Le Linux des ordinateurs du jeu (`mod/src/main/resources/ordi`) : logiciels libres, surtout GPL, liste dans `LICENCES.txt` à côté ; sources et recette dans `ordi/`, archive complète `Nexus-linux-sources.tar` au même endroit que le modpack. L'émulateur Sedna et Ceres : MIT.
`nexus-lien` contient des bibliothèques Rust libres : `LICENCES-nexus-lien.txt`, dans le mod (`outils/licences-lien.py`). Les formes du cubion et des bions viennent de plans du [xerboxion](https://labo.j0bot.ch) (MIT, © J0bot).
Le code et les images de ce dépôt : MIT. Les sons de la voix (`sounds/voix`) : CC BY 4.0, voix Piper `fr_FR-siwis`, corpus SIWIS. Les autres mods gardent leur licence ; aucun n'est recopié ici, `mods.lock.json` ne contient que
leurs adresses de téléchargement et leurs empreintes.
