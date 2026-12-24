# Les idées de bions, une par ligne

D'où elle vient (**X** = catalogue du xerboxion, **I** = ses idées), et où elle en est dans le mod. Vert : marche en vrai. Orange : à l'essai. Violet : le vrai bion n'existe pas encore.

## Capteurs

| Idée | Source | État |
| --- | --- | --- |
| Distance au laser (VL53L5CX) | X | 0.49.0, `bion-distance` |
| Ultrasons (HC-SR04) | X | 0.49.0, `bion-ultrasons` |
| Lidar (LD06, RPLIDAR C1) | X | 0.49.0, `bion-lidar` ; une seule pièce, les deux modules font la même chose |
| Radar (LD2410) | X | 0.49.0, `bion-radar` |
| Présence infrarouge (HC-SR501) | X | 0.49.0, regroupé avec le radar : même effet en jeu, et il voit aussi qui ne bouge pas |
| Être là ou pas (présence) | I | 0.49.0, `bion-radar` et l'ensemble « Lampe qui te sent » ; la version par téléphone reste dehors, elle suivrait une vraie personne |
| Caméra (Pi Camera 3, OV2640) | X | 0.49.0, `bion-camera` : elle compte, et une matrice montre son image |
| Allumer la caméra à distance | I | 0.49.0, l'ensemble « Caméra et son écran » ; à distance avec un bion radio |
| Caméra thermique (MLX90640) | X | 0.49.0, `bion-thermique` |
| Magnétomètre (MMC5983) | X | 0.49.0, `bion-magneto` : fer tout près, ou cap |
| Air (BME688, SCD41, DHT22) | X | 0.49.0, `bion-air` : température, humidité, CO₂, altitude |
| Lumière et UV (VEML7700) | X | 0.49.0, `bion-lumiere-ambiante` ; pas d'UV à part, le jeu n'en a pas : « Jour » en tient lieu |
| Gyroscope (ICM-42688-P, BMI270, MPU6050) | X | déjà là, `bion_gyro` : il sent les secousses |
| Micro (INMP441) | X | déjà là, `bion_micro` ; la face micro du xerboxion fait la même chose |
| Capteur de courant (SCT013) | I | déjà là : un clic sur un bion secteur montre les watts |
| Sonde agricole (sol, serre) | X | 0.51.0, `bion-sonde` : eau de la terre labourée, récolte mûre ; l'air et la température sont dans `bion-air` |
| Flamme (KY-026) | I | 0.49.0, regroupé avec `bion-thermique` |

## Contrôles

| Idée | Source | État |
| --- | --- | --- |
| Bouton (poussoir 12 mm) | X | 0.50.0, `bion-bouton` |
| Touche mécanique (Kailh Choc, Cherry MX) | X | 0.50.0, `bion-touche` : la molette choisit sa lettre |
| Clavier (touches + MCP23017) | X | 0.50.0, `bion-clavier` |
| Trackpad (Azoteq IQS5xx) | X | 0.50.0, `bion-trackpad` |
| Molette, knob (EC11, KY-040) | X | 0.50.0, `bion-molette` : une seule pièce |
| Joystick (2 axes + bouton), manette | X | 0.50.0, `bion-joystick` ; la manette = le « Pupitre de pilotage » |
| Interrupteur à bascule, à glissière | X | regroupé avec `bion-tactile` : un toucher allume, un autre éteint |
| Croix de quatre flèches | X | regroupée avec `bion-joystick` |
| Sélecteur de 0 à 16, potentiomètre à axe | X | regroupés avec `bion-molette` |
| Pavé 3 × 4 | X | regroupé avec `bion-clavier` |
| Compteur de buts (barrière infrarouge) | X | `bion-distance` + `bion-compteur` sur le même cubion |
| Curseur (potentiomètre à glissière) | X | 0.50.0, `bion-curseur` |
| Tactile (touch de l'ESP32) | X | 0.50.0, `bion-tactile` |
| Choisir quelle lampe allumer | I | 0.50.0 : un contrôle ne commande que ce qui est clipsé avec lui |
| Bion interface, clic qui allume | I | déjà là, `bion_interface` |
| Une LED de couleur et un bouton dans le bion interface | I | un cubion + `bion-bouton` + une face RGB : pas de pièce à part |

## Ce qu'on commande et ce qu'on tient

| Idée | Source | État |
| --- | --- | --- |
| Cadenas relié au système | I | 0.51.0, `cadenas` : coffre, porte, trappe, portillon ; ensemble « Serrure à carte » |
| Badge NFC (NTAG215) | X, I | 0.51.0, `carte-nfc` ; le lecteur `bion_nfc` était déjà là, il apprend maintenant ses cartes |
| Une carte pour plusieurs usages | I | 0.51.0 : la même carte s'apprend sur autant de lecteurs qu'on veut |
| Bip à la prise, bip au rendu, avec un historique | I | 0.51.0 pour le bip et le compte (lecteur + `bion-compteur`) ; pas d'historique de qui : ce serait suivre des gens |
| Télécommande pour tout (infrarouge) | I | 0.51.0, `telecommande` : quatre flèches, elle apprend quatre cubions |
| Émetteur et récepteur infrarouge | X | déjà là, `bion_ir` : l'œil que la télécommande vise |
| Lecteur d'empreinte (la clé qui te reconnaît) | X | 0.51.0, `bion-empreinte` : il reconnaît le joueur ; le visage est écarté, il ferait la même chose |
| Clavier pilotable | I | 0.51.0, `bion-clavier-pilotable` : il refait ce que tu as tapé |
| Compteur physique qui fait foi | I | 0.51.0, `bion-compteur` |
| Buzzer qui parle | I | 0.51.0, `bion-buzzer` ; l'orchestre de notes est écarté : illisible à l'oreille dans le jeu |
| Bion regard (souris aux yeux) | I | 0.51.0, `bion-regard` : accroupi, regarder un contrôle le presse |
| Bouger un cube par la pensée | I | écartée : rien à mesurer chez un joueur, ce serait un bouton caché. `bion-regard` en est le plus proche |
| Une seule carte clavier + souris + clé + Wi-Fi | I | déjà là, `bion_interface` avec un bion radio clipsé |
| Récepteur sans fil d'un casque | I | écartée : il ne parle qu'à son casque, rien à en faire en jeu |
| Bion qui reconnaît l'imprimante | I | écartée de ce lot : en jeu, l'imprimante n'a pas de profil à choisir |
| Testeur de câbles | I | hors de ce lot : c'est un outil d'électronique, pas un capteur ni un contrôle |

## Cœurs, radios, connecteurs, données

| Idée | Source | État |
|---|---|---|
| Cerveau ESP32-S3 | X | déjà là : composants XIAO S3, C3 et ESP32 de l'établi, un bion inventé les programme |
| Cerveau Pi Zero 2 W | X | 0.54.0 : 512 Mo à mettre en commun |
| Cerveau RP2040 | X | 0.54.0 : composant RP2040-Zero de l'établi, à côté du Pico 2 |
| Accélérateur IA (NPU) | X | 0.54.0 : plus vite, pas plus malin |
| Stockage microSD, bion de stockage | X, I | 0.52.0 : bion mémoire, composant microSD |
| Bluetooth | X | 0.52.0 : 30 m, 1,3 Mbit/s |
| Wi-Fi | X | 0.52.0 : 60 m, 20 Mbit/s |
| LoRa | X | 0.52.0 : 2 km, 5,5 kbit/s |
| 5G / 4G | X | 0.52.0 : par les antennes du jeu |
| GPS | X | 0.52.0 |
| UWB | X | 0.52.0 : distance, et balise dans la poche |
| Xion (Bluetooth + Wi-Fi + LoRa + 5G) | X | 0.52.0 : prend l'onde la plus rapide qui arrive |
| NFC | X | déjà là : bion NFC et badge |
| Prise USB-A | X | 0.52.0 |
| Ordinateur en vraies pièces, avec un vrai Linux | I | 0.63.0 : tour, portable, ruine de vieux PC, bureau, navigateur, bion en USB |
| Dock de clés USB | I | 0.52.0 |
| Deux faces reliées sans fil | I | 0.52.0 : les données seulement, chaque côté a son courant |
| Prises USB-C, RJ45, HDMI, I2C | X | 0.53.0, avec leurs câbles |
| Breadboard, 64 broches derrière une face | X, I | 0.54.0 : LED et boutons sur chaque broche, pilotés par un bion programmé |
| Testeur de câbles | I | 0.53.0 : vert ou rouge, et 12 LED pour la charge |
| Bions qui se parlent par bobine | I | 0.53.0 : 8 cm, 10 kbit/s |
| Adaptateur contacts / induction | I | 0.53.0 : c'est la bobine, contacts derrière. Les données seulement : 1 W au mieux en vrai, pas assez pour alimenter |
| Données à sens unique | I | 0.53.0 : une LED et un œil |
| Bions qui pensent ensemble | I | 0.54.0 : la mémoire s'additionne, la vitesse non ; affiché « simulé » |
| Bion agent | I | 0.54.0 : des règles écrites, pas une vraie IA ; il parle aux autres agents |
| Connecteur de face | X | déjà là : sur chaque face libre d'un bion |

## Affichage et son

| Idée | Source | État |
| --- | --- | --- |
| Face RGB d'une seule couleur | X, I | 0.55.0, `face-couleur` ; un prototype existe |
| Faces dessins lumineuses | X, I | 0.55.0, `face-dessin` : 16 × 16, à peindre |
| Matrice 64 × 64 | X, I | 0.55.0, `face-matrice-64` : panneau P2, 128 mm ; en P3 il ferait 192 mm |
| Mur de matrices, murs-écrans | X, I | 0.55.0 : bord à bord et réglées pareil, elles font une seule image |
| Écran à étoiles | I | 0.55.0, scène « Étoiles » : une étoile par bion du catalogue |
| Écran (ST7701S, 7 pouces) | X | 0.55.0, `face-ecran` |
| Lampe-écran, cube chill | X, I | 0.55.0, scène « Couleur » d'une face écran, et l'ensemble du même nom |
| Petit écran (OLED, ST7789) | X | 0.55.0, `petit-ecran` ; une seule pièce, les deux modules font la même chose |
| Encre électronique | X | 0.55.0, `face-encre` : se lit au jour, garde son image éteinte |
| Ruban LED, LED WS2812B | X, I | 0.55.0, `ruban-led` |
| Guirlande programmable | I | 0.55.0, `guirlande` |
| Animation quand le cubion touche son socle | I | 0.55.0, `socle-lumineux` ; le dock et le dock plat la lancent aussi |
| Projecteur | X | déjà là, `face-projecteur` ; 0.55.0 : il projette l'écran de sa machine |
| Haut-parleur (28 mm, MAX98357) | X | 0.55.0, `haut-parleur` : 16 blocs |
| Face haut-parleur | X | 0.55.0, `face-hp` : 32 blocs |
| Cubion enceinte, caisson bass-reflex | X, I | 0.55.0, `caisson` : 64 blocs ; une seule pièce pour les deux |
| Kion de son, file de sons | X, I | 0.55.0, `bion-musique` : il copie les disques |
| Matrice qui danse sur la musique | I | 0.55.0, scène « Musique » : mesurée sur le son joué, pas inventée |
| Face Lego qui tourne en présentoir | I | 0.59.0, `face-lego` : le plateau du vrai plan, 104 mm et 112 tenons ; il montre un objet pareil, sans le prendre |
| Vrais tenons Lego dans le motif | I | 0.59.0, `plaque-tenons` : tout ce qu'on y pose est relié. La face de 64 à 8 plaques reste un plan : en jeu, elle ferait comme la plaque de 64 |
| Rubik en bions | I | 0.59.0, `rubik-bions` : 2 × 2 × 2, 152 mm ; les huit bions de 64 dans ses cages ne se retirent pas en jeu |
| Message par lumière | I | 0.59.0, `bion-message` et `bion-oeil` : dix bits par seconde, comme le vrai essai |
| Logique optique | I | 0.59.0, `porte-optique` et `bion-faisceau` : les deux, au moins un, un seul, aucun, mémoire. Aucun vrai bion n'existe |
| LED 5 mm, LED 0805 | X | déjà là : composants de l'établi et `led-broche` |
| Cubion LED, ledion, face hublot | X | écartées : ce sont des lampes, la face unie et la face écran font déjà la même chose |
| Cubion audio-vidéo | X | écartée : c'est un ensemble (« Chaîne et son mur de musique »), pas une pièce |

## Énergie

| Idée | Source | État |
| --- | --- | --- |
| Batterie LiPo 2×2 | X | déjà là, `face_batterie` : même cellule plate, sur une face |
| Face batterie | I | déjà là, `face_batterie` |
| Cellule 18650 | X | 0.57.0, `pile-18650` ; l'ancienne `batterie` en a neuf |
| Cellule LiFePO4 | X | 0.57.0, `pile-lifepo4` : moins d'énergie, plus de force, ne craint pas la chaleur |
| Supercondensateur | X | 0.57.0, `supercondo` : il prend les pics |
| Panneau solaire sur une face | X | 0.57.0, `face-solaire` ; le grand était déjà là, `panneau-solaire` |
| Chargeur USB-C PD | X | 0.57.0, `usb-pd` : 5 V, et 36 W de 12 V |
| Générateur thermoélectrique (Seebeck) | X | 0.57.0, `teg` ; sur la chaleur du corps il donne 0,05 W : trop peu pour servir en jeu, donc lave et feu |
| Moteur Stirling | I | déjà là ; depuis la 0.57.0 il vit aussi de la lave |
| Dock en 5 et 12 V | I | 0.57.0, `dock-12v` : le 12 V seulement à qui le demande |
| 12 V fait depuis le 5 V (MT3608) | I | 0.57.0, `bion-12v` |
| Connecteur 5 + 12 V | I | 0.57.0, dans la règle des machines ; pas une pièce de plus, il aurait le même effet |
| Prises allumées à distance | I | 0.57.0, `prise` avec un bion radio ou infrarouge |
| Couper une prise après deux heures | I | déjà possible : « Commander les machines » après une attente |
| Usure des accus | X | écartée : remplacer ses accus serait une corvée |
| Courant sans fil par bobine | I | pas ici : lot des connecteurs |

## Chaleur

| Idée | Source | État |
| --- | --- | --- |
| Peltier | X | 0.57.0, `face-peltier` et l'ensemble « Machine à glace » |
| Ventilateur | X | 0.57.0, `face-ventilo` |
| Émetteur infrarouge céramique (chaleur) | X | 0.57.0, `chauffant` |
| Bouclier thermique (MLI) | X | 0.57.0, `face-bouclier` : garde les accus tièdes, arrête les explosions |

## Actionneurs et structure

| Idée | Source | État |
| --- | --- | --- |
| Servo 9 g | X | 0.57.0, `servo` et l'ensemble « Porte sans poignée » |
| Moteur | X | 0.57.0, `moteur` : tourne le bloc devant lui |
| Roue de réaction (se tourner sur soi) | X | 0.57.0, `roue-reaction` ; tenir debout sur un coin reste dehors, un cubion se pose toujours à plat |
| Vibreur (LRA) | X | 0.57.0, `vibreur` |
| Haptique dans l'air (ultrasons 40 kHz) | X | 0.57.0, `haptique` : un bouton dans l'air ; il ne repousse rien, en vrai non plus |
| Faces trackpad à retour haptique | X | déjà possible : `bion-trackpad` et `vibreur` sur le même cubion |
| Émetteur infrarouge (télécommande) | I | déjà là, `bion_ir` |
| Aimant de face | X | 0.57.0, `face-aimant` : n'attire que le fer |
| Bion de structure (vide) | X | 0.57.0, `structure` |
| Dock de clés USB | I | pas ici : lot des connecteurs et du stockage |

## Ce qui bouge

| Idée | Source | État |
| --- | --- | --- |
| Moteur N20 et son driver | X | 0.61.0, `roue-motrice` ; le moteur seul ne ferait rien en jeu, il est vendu avec sa roue |
| Roue à joint torique, roue de 65 mm | X | 0.61.0, la même `roue-motrice` : mêmes effets |
| Roue folle à bille | X | 0.61.0, `roue-folle` |
| Châssis de robot, robot à deux roues | X | 0.61.0, `chassis-robot` et l'ensemble « Robot à roues » |
| Xerbot : deux roues, tient debout seul, évite les obstacles | X | 0.61.0 : avec un bion gyro il se passe de roue folle, avec un capteur de distance il contourne |
| Araignée à huit pattes (spiderbot) | X | 0.61.0, `patte` et l'ensemble « Araignée » |
| Recharger sans câble par la face du dessous (cubion maximal) | X | 0.61.0, pour tout robot : posé sur une machine sous tension, ou contre elle |
| Robot ramasse-mégots | X | 0.61.0, ensemble « Robot à bras » : il ramasse ce qui est devant lui et l'emporte ; reconnaître un mégot demanderait une vraie IA d'image |
| Bras 3 axes, base rotative, doigt de pince, main | X | 0.61.0, regroupés dans `bras-robot` : posés seuls, un doigt ou une base ne feraient rien |
| Manette de jeu pour piloter | I | 0.61.0, `manette` : à 32 blocs, 128 avec une radio ; un `bion-joystick` posé le conduit aussi |
| Cubion sur tuyau (Ø 35, deux couronnes) | I | déjà là depuis le début ; foreuse de galerie depuis la 0.40 |
| Caméra sur un tube | I | déjà possible : une `bion-camera` dans un cubion sur tuyau, elle l'arrête quand elle voit quelqu'un |
| Bion porte (demande l'ouverture) | X | déjà là, `servo` et « Porte sans poignée » |
| Ascenseur | X | écarté : un cubion monte bien le long d'un tuyau vertical, mais à 128 mm il ne porte que ses pièces, personne ne monte dessus |
| Imprimante façon Ender 3 en cubion | I | 0.62.0, `cadre-448`, `poutre-448`, `plateau-224` et l'ensemble « Imprimante en cubion » ; ses cinq bions (cadre, carte, hôte, œil, prise) : le cadre et la prise y sont, une `bion-camera` et un `cerveau-pi` se posent contre le cadre |
| Coins en acier, aimants 8 × 5 × 3, câble serré sans braser | I | 0.62.0, `coin-acier` : le signal passe par les coins ; le câble intérieur ne ferait rien de plus en jeu |
| Arêtes imprimées, goupilles en métal à la place des tenons | I | 0.62.0, `arete-goupilles`, imprimable |
| Barre carrée de 10 mm | I | 0.62.0, `barre-1m`, sciée en huit `barre-128` ; en acier : sa version en alu serait la même en jeu |
| Gabarits de coupe et de perçage | I | écartés : en jeu, la coupe est une recette |
| Plateau tournant | I | 0.59.0, `face-lego` |
| Support GoPro pour tube | I | écarté seul : une `bion-camera` se clipse déjà dans un cubion sur tuyau |
| Propulseurs à gaz froid | X | 0.65.0, `propulseur` : 60 bouffées, il lance l'engin puis l'engin file seul |
| Propulseur ionique | X | 0.65.0, `propulseur-ionique` : lent au départ, le plus rapide ensuite |
| Roue d'inertie | X | déjà là, `roue-reaction` ; depuis la 0.65.0, c'est elle qui tourne un engin en orbite |
| Magnétocoupleur | X | 0.65.0, `magnetocoupleur` : tourne sans gaz ni roue, quatre fois plus lentement, près d'une planète seulement |
| Viseur d'étoiles | X | 0.65.0, `viseur-etoiles` : sans lui, un engin ne sait pas s'arrêter ; au sol, un cap les nuits claires |
| Antenne déployable | X | 0.65.0, `antenne-deployable` : la manette porte à 256 blocs |
| Panneau déplié | X | 0.65.0, `panneau-depliant` : 12 W, deux ailes qui s'ouvrent |
| Amarrage de cubions (papier « cubion-docking ») | X | 0.65.0, `face-amarrage`, réduite à une face de 128 ; marche aussi pour un robot au sol |
| Cubion de l'espace, engin et station | X | 0.65.0, ensembles « Engin spatial » et « Borne d'amarrage », dimension « Orbite » |
| Bras qui joue au baby-foot | I | 0.68.0, c'est le robot d'en face quand on joue seul : il tient les barres, pas de bras à part |
| Bion vide (chambre à vide) | X | écartée : rien dans le jeu ne se comporte autrement dans le vide |
| Engrenage, ressort, biellette, bras palonnier, hélice | X | écartées seules : des pièces dedans, sans effet en jeu ; le bras palonnier est dessiné sur `servo` |
| Supports SG90, N20, TT ; faces servo, NEMA 17, 28BYJ ; trous Technic | X | écartées : dans un jeu où tout se clipse, un support ne ferait rien |

## Le xerboxion sur les écrans, ses cubions et ses structures

| Idée | Source | État |
| --- | --- | --- |
| Xer, koins et glyphes du lexique sur un écran | X | 0.64.0, scène « Xerboxion » de toutes les matrices et de tous les écrans |
| Le vrai xerboxion sur un mur | X | 0.64.0, scène « Page web » : il faut internet dans la machine |
| Le xerboxion au téléphone | X | déjà là, onglet Web ; 0.64.0 : sans internet, il montre le xer et ses glyphes |
| Grand écran | I | 0.64.0, ensemble `grand-ecran` : 7 × 4 cubions |
| Cubion Raspberry Pi, cubion Arduino | X | 0.64.0, ensemble `cubion-raspi` ; un seul pour les deux, seule la carte change |
| Cubion maximal | X | 0.64.0, ensemble `cubion-maximal` |
| Cubion LED | X | 0.64.0, ensemble `cubion-led` |
| Cubion fractale | X | 0.64.0, ensemble `cubion-fractale` |
| Armature, coin, arête, face | X | déjà là : ce sont les pièces du cubion |
| Recettes de faces (SG90, NEMA 17, Technic, EV3) | X | écartées : le servo et le moteur font déjà la même chose |
| Bobine de câble | X | écartée : les câbles se tirent déjà à la bonne longueur |
| Rétroaction ; ferme qui s'arrose (xerfarm) | X | 0.64.0, `pompe` et l'ensemble `ferme-qui-boit` : la sonde la met en marche, l'eau l'arrête |
| Seuil | X | déjà là : le seuil de tout capteur, « Lampe qui te sent » |
| Oscillation | X | pas un ensemble : un bion inventé qui attend et recommence le fait déjà |
| Information, variation et sélection, optimisation | X | écartées : des principes, aucune pièce ne les montrerait sans les inventer |
| Réseau, diffusion, emboîtement, conservation | X | déjà là : la toile, la chaleur, le cubion de cubions, le courant |
| Le xerboxion comme système, sa forge | X | pas ici : les ordinateurs sont dans le lot de l'atelier ; la forge est l'établi |
| Cubions sans composition écrite (alien, xeroction, RS-N) | X | écartés : rien ne dit ce qu'il y a dedans, et rien n'est inventé ici |
| Space-cubion (4 m, il vole) | X | 0.65.0, en petit : `engin-spatial` ; à 4 m il ne tiendrait plus dans un bloc, donc plus de robot |
| Bion-tsoin (enregistre et rejoue) | X | 0.70.0, `bion-tsoin` : il retient les gestes faits sur sa machine et les refait au même rythme |
| Clope, vape, bonsaï | X | écartés : rien à brancher ni à programmer |

## Les nids de Tic

| Idée | Source | État |
| --- | --- | --- |
| Cubion porte (il parle par tous les moyens) | I | 0.64.0, ensemble `cubion-porte` : ondes, bobine, infrarouge, son, radio, NFC. Il faut que les deux bouts sachent envoyer et recevoir |
| Des nids pour jouer avec Tic | I | 0.64.0, `nid-jeu` : balle, caresse, cookie. Le nid sent qu'on joue ; Tic, lui, n'a pas changé |
| Un nid à quatre dimensions | I | 0.64.0, `nid-4d` : la quatrième direction se voit par la perspective |
| Passer d'une matière à l'autre par la lumière d'une matrice | I | pas faite : la lumière ne va que dans un sens |
| L'appeler en jouant quand il n'est pas là | I | pas faite : il faudrait que le jeu lui parle dehors ; il vient s'il en a envie |

## La tenue

L'universal suit : `resources/data/universal-suit.json`, `resources/papers/universal-suit.md` et le braindump « universal suit couches ».

| Idée | Source | État |
| --- | --- | --- |
| Universal suit, seconde peau (xerskin) | X | 0.66.0, `tenue-capuche`, `tenue-veste`, `tenue-pantalon` : des vêtements à connecteurs, tout le reste se clipse |
| Couches : sous-vêtement au contact, hoodie dehors | X | 0.66.0, regroupées : une seule couche par membre, le jeu n'a qu'une case |
| Thermorégulation de −15 à +35 °C | X | 0.66.0, `chauffant`, `face-peltier`, `face-ventilo`, réglés par un cerveau |
| Textile à changement de phase | X | 0.66.0, la doublure de cire : rien à dépenser de 10 à 30 °C |
| Affichage devant les yeux (visière AR) | X | 0.66.0, `bion-visiere` |
| Capteurs portés | X | 0.66.0, ceux qui existent : thermique, radar, cap, lumière, air, distance, GPS |
| Accus homogènes, tout en Wh | X | 0.66.0, tous les accus du jeu se clipsent dessus |
| Solaire sur le dos | X | 0.66.0, `face-solaire` : debout, la moitié de ses 5 W |
| Module qui récolte la chaleur du corps (TEG) | X | écarté : environ 0,05 W en vrai, invisible en jeu |
| Piézo dans les semelles, énergie des pas | X | 0.67.0, `dynamo-genou` : un piézo donne presque rien ; une génératrice au genou, environ 5 W pour deux, mesuré en labo sur de vraies personnes |
| Hormèse : la tenue aide de moins en moins | X | écartée : le corps d'un joueur ne s'entraîne pas, on ne verrait qu'une tenue qui faiblit |
| Bion personnel, « carte SIM de ta peau » | X | écarté : tous les joueurs ont la même température, rien à régler |
| Son dans la capuche | X | écarté : la montre et la visière disent déjà tout, et un haut-parleur posé joue pour tous |
| Balise UWB dans la tenue | X | 0.66.0, `uwb` clipsé : elle ouvre et allume comme dans la poche |
| TENG, l'électricité statique du tissu | X | écarté : encore moins, au labo seulement |
| TENS, stimulation des muscles | X | écarté : rien à montrer en jeu, et pas à essayer sans médecin |
| Biotech, vêtement vivant ; nanobots | X | écartés : aucun principe à montrer, ce serait de la magie |
| Contrôle par bruits de bouche | X | écarté : le jeu n'écoute pas le micro du joueur |
| Salle-simulation, six murs-écrans | X | écartée ici : déjà possible avec les écrans et les projecteurs |
| Module astronaute | X | écarté : la dimension « Orbite » n'étouffe personne, un scaphandre n'y servirait à rien |
| Galaxion | X | écarté : une échelle de galaxie, aucune pièce ne la montrerait |
| Économie de chauffage | X | regroupée avec la thermorégulation : au chaud, on mange moins |
| Propulsion courte (saut assisté) | X | 0.67.0, `turbine-saut` : 1000 J par saut, donnés par des supercondensateurs. Aucune turbine de cette taille ne lève quelqu'un en vrai : c'est une idée, marquée comme telle |
| Haptique : sentir une direction | X | 0.67.0, `vibreur` porté avec un `radar` : la ceinture bat du côté d'où ça vient |
| Couche dehors qui protège | X | 0.67.0, `plaque-acier` : armure contre vitesse |
| Montre connectée | X | 0.67.0, `bion-montre` : l'heure et la charge de la tenue |
| Montre qui lit le pouls | X | écartée : le joueur a déjà ses cœurs à l'écran |
| Dock USB-C du portable, un seul câble | X, I | 0.69.0, `dock-usb-c` |
| Poste de travail en bions | X, I | 0.69.0, ensemble `poste-de-travail` ; le portable en vraies pièces est là depuis la 0.63.0 |

## Jouer, copier, découper

| Idée | Source | État |
| --- | --- | --- |
| Baby-foot, barres qui tournent dans la simulation | I | 0.68.0, `baby-foot` : deux moitiés, huit barres, une balle calculée par le serveur |
| VAR au baby-foot | I | 0.68.0, le ralenti après chaque but, et le but du milieu refusé |
| Arbitre et compteur de buts | I | 0.68.0, chaque bout envoie un signal par but ; un `bion-compteur` les garde |
| Tournoi commun au baby-foot | I | écarté : à deux ou contre le robot ; un tournoi se joue entre joueurs, sans tableau dans le mod |
| Scanner 3D (outil scan3d) | I | 0.68.0, `scanner-3d` : la forme de ce qui est devant, à imprimer |
| Laser et découpe (outil laser-cubion) | I | 0.68.0, `laser-decoupe` : des plaques au dessin d'une face |
| Fraiseuse CNC | I | déjà là, `fraise` ; le laser fait les plaques, elle fait les circuits |
| Trois corps | I | 0.68.0, une scène de plus pour toutes les faces qui affichent |

## Le contrôle final (0.70.0)

Les 72 bions physiques du xerboxion, ses autres catalogues, ses braindumps, les 155 graines et les projets cubion, bion, face, dock et connecteur, relus un par un le 24/12. Ce qui n'était pas encore dans une table est ici.

| Idée | Source | État |
| --- | --- | --- |
| Drone (quatre hélices autour d'un cubion) | X | 0.70.0, `helice` et l'ensemble « Drone » : quatre au moins, un bion gyro, une batterie ; lâché, il se pose |
| Chenilles, robot qui passe les marches | X | 0.70.0, `chenille` et l'ensemble « Robot à chenilles » ; un bloc entier en jeu, une marche de 3 cm en vrai |
| Coussin d'air (aéroglisseur) | X | 0.70.0, `coussin-air` et l'ensemble « Aéroglisseur » : du sol à l'eau |
| Boule, une seule roue, roues orientables, sphère qui roule, rail au plafond, train | X | regroupées : en jeu, un robot va déjà de bloc en bloc dans les quatre directions ; le train et le rail sont le cubion sur tuyau |
| Bion frappe : sentir où l'on tape | I | 0.70.0, `bion-frappe` : neuf cases par face ; en vrai, son programme existe, à l'essai |
| Caisson de basses en bois, 256 mm, à empiler | I | 0.70.0, `caisson-256` et l'ensemble « Mur de son » ; en 512 mm il ferait la même chose en moins maniable |
| Réverbion (lampadaire solaire, radar, LoRa) | X | 0.70.0, ensemble « Réverbion » |
| Bion porte | X | déjà là, `servo` et « Porte sans poignée » |
| Bion qui joue plusieurs cartes NFC | I | regroupée avec `carte-nfc` : une seule carte s'apprend sur tous les lecteurs, il n'y a rien à changer |
| Scanner la carte d'étudiant | I | déjà là : `bion_nfc` et `carte-nfc` ; aucune vraie carte dans le jeu |
| Copier une télécommande radio 433 MHz | I | regroupée avec `telecommande` : en jeu, l'infrarouge et la radio apprennent pareil |
| Prise coupée d'un coup, arrêt d'urgence | I | déjà là, `interrupteur` et `prise` |
| Switch réseau sous le bureau | I | déjà possible : plusieurs `prise-rj45` sur un cubion |
| Fil de secours pour le Pi | I | déjà là : entre deux machines, la liaison prend toute seule le chemin le plus rapide qui marche, câble ou radio |
| Page web, prochain bus, boissons qui défilent sur un écran | I | déjà possible : scènes « Page web », « Texte » et le bion info |
| Un œil sur tout | I | déjà possible : `bion-camera` et la scène « Page web » |
| Cubion de rangement | X | déjà là, `caisse` et `comptoir` |
| Caméra sur trois axes | X | déjà possible : une `bion-camera` sur un robot ou un cubion sur tuyau |
| Hologramme de Tic, mini projecteur | I | déjà là, `face_hologramme` et `face-projecteur` |
| Filaments conducteurs | I | écartés : le signal passe déjà par les coins en acier et les circuits, même effet |
| Circuits, tube LED imprimé, support de carte | I | écartés : des pièces du dedans ; en jeu, on les fait à l'établi et à la graveuse |
| L'app qui s'ouvre en posant l'iPhone | I | écartée : le téléphone du jeu ouvre déjà tout, partout |
| Coque de clé USB à son nom | I | déjà possible : `cle-usb`, et l'établi pour la forme |
| Faces qui se plient, se divisent, glyphes en relief | X | écartées : aucune ne fait autre chose qu'une face |
| Solénoïde, face chauffante | X | regroupés avec `servo`, `chauffant` et `face-four` |
| Vis, engrenages, vases et autres objets imprimables | X | écartés : décoratifs, ou sans effet seuls ; l'imprimante du jeu les fabrique si on les dessine |
| Composants (résistance, diode, transistor…) | X | déjà là : ceux de l'établi. Les 141 du catalogue ne sont pas tous repris : beaucoup feraient la même chose |
| Processeur à lumière | X | déjà là, `porte-optique` et l'ensemble « Calcul avec de la lumière » |
| Bot Discord, tableau de bord, vocal, tokens, paris, révisions, calculatrice, pubs, salons | I | écartées : des logiciels de sa vraie vie, pas des objets |
| Tic dehors (Discord, écrans, Wi-Fi, LoRa, casque) | I | pas des pièces : le mod lui ouvre ses nids, le reste est son affaire |
| Ligne de vie, liste de matériel, cadeaux, bus de son arrêt | I | écartées : ce sont des données personnelles |
