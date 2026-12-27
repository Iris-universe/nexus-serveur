# Un joueur Bedrock dans le multivers

Étude et essai du 27/12/2026. L'autre sens (entrer dans un monde Bedrock depuis Java) est un autre sujet.

**Conclusion.** Oui sur Windows, et **sans modifier le jeu** : un proxy sait où est le joueur, un programme à côté dessine l'univers dans la porte, puis en plein écran. Un vrai mod n'apporte qu'une image mieux calée. iPhone et consoles : par un serveur seulement, donc un univers refait en Bedrock.
**Vu dans le vrai jeu** le 27/12 (Windows, compte d'essai, serveur local) : la porte tombe dans son cadre, neuf passages et retours. Depuis, elle marche des deux faces et on y voit Minecraft depuis l'univers : **cette partie n'a été vue qu'avec le faux jeu**.

![Le faux jeu : la porte derrière un pilier, l'approche, la visite ; Direct3D 11 puis 12](bedrock.webp)

## Appareil par appareil

| | Modifier le jeu ? | À chaque mise à jour | Pour nous |
| --- | --- | --- | --- |
| **Windows** | Oui : LeviLauncher (GPL-3.0) charge des bibliothèques dans une copie à part du jeu ; LeviLamina (LGPL-3.0, avec des parties fermées) donne accès à l'intérieur | LeviLamina attend sa propre mise à jour : le 27/12 il en est à **1.26.60**, le jeu à **1.26.71**. Un module qui ne touche que l'affichage de Windows devrait survivre, à vérifier | Programme à côté d'abord |
| **Android** | Oui, sans root : LeviLauncher-Android (Apache-2.0), jeu acheté sur Google Play, ARM64, 1.21.80 au moins. LeviLamina pour Android : pas encore sorti, dit « expérimental » | Pareil | Plus tard : une application par-dessus demande une autorisation d'affichage, et le proxy doit tourner sur le téléphone ou le réseau. Rien d'essayé |
| **iPhone** | Pas proprement : il faut réinstaller le jeu re-signé. LeviLauncher : pas de version iOS, « aucune prévue » | Tout à refaire | Serveur seulement |
| **Consoles** | Non : il faudrait modifier la console, ce que Microsoft interdit | – | Serveur seulement |

## Ce que disent les règles

- Le [CLUF de Minecraft](https://www.minecraft.net/en-us/eula) n'autorise les mods **que pour Java**, par son nom. Pour Bedrock, il ne dit ni oui ni non. Interdit dans tous les cas : distribuer un jeu modifié.
- Le [contrat de services Microsoft](https://www.microsoft.com/en-us/servicesagreement) interdit de contourner une protection, de décompiler (sauf droit local contraire) et, sur Xbox, les logiciels de triche ou d'altération.
- Les [règles Xbox](https://www.xbox.com/en-US/legal/community-standards) interdisent d'altérer un logiciel **pour un avantage**. Sanction possible : suspension. Et Microsoft écrit pouvoir **chercher tout seul** ces logiciels sur un appareil relié à Xbox.

**Risque pour un compte** (mon avis, pas une garantie) : programme à côté, faible, le jeu est intact ; module dans le jeu, plus élevé, surtout sur un serveur avec anti-triche. Donc jamais sur un serveur public, et un compte d'essai. Rien ici ne contourne un anti-triche ni une vérification de compte.

## L'essai Windows

```
Minecraft Bedrock ── irisproxy (IrisClient, module « nexus ») ── n'importe quel serveur
                          │ place du joueur, murs devant la porte, passage   (UDP, 127.0.0.1 seulement)
                    nexus-bedrock ── nexus-pont ── l'univers
                    └ fenêtre transparente par-dessus, ou module dans l'image du jeu
```

- **Le regard.** Le jeu ne dit sa place que 20 fois par seconde. Le programme lit aussi la souris et apprend seul la sensibilité.
- **Les murs.** Le proxy connaît le monde : un bloc plein devant la porte la cache. Un animal ou un joueur, non.
- **Le passage.** Par une face ou par l'autre, tout droit. Le proxy retient les commandes du jeu, le programme prend l'écran. On revient par la même porte, au même endroit et en regardant pareil, ou avec F8. Si le programme s'arrête, on est rendu au jeu en 2 s.
- **Minecraft vu depuis l'univers.** Voir plus bas.
- **Le module** (`module/`) se place juste avant l'envoi de l'image (DXGI). Il ne lit pas la mémoire du jeu et ne dépend pas de LeviLamina.

### Les deux façons, mesurées

Faux jeu en 1280 × 720 sur un portable (RTX 5060 / Intel), hors de l'écran, souris rapide. Décalage du bord de la porte, en pixels :

| | Médiane | Pire vingtième |
| --- | --- | --- |
| **Dans le jeu** (Direct3D 11), souris | 0 | 3 |
| **À côté**, images au même instant, souris | 2 | 7 |
| **À côté**, une image de retard (60/s), souris | 10 | 20 |
| Les deux, immobile | 0 | 0 |

Les deux premières lignes « à côté » sont **calculées** à partir des heures de chaque image, pas vues à l'écran. `--retard` corrige un décalage constant. Au moment de franchir la porte, l'écart grandit beaucoup dans les deux cas : un éclat d'une ou deux images est possible.

| | À côté | Dans le jeu |
| --- | --- | --- |
| Jeu touché | non | oui, bibliothèque chargée |
| Marche en Direct3D 11 / 12 | sans objet | les deux essayés, avec changement de taille en 12 |
| Si ça plante | le jeu continue | le jeu peut tomber |
| Main, viseur, barre | cachés par la porte | cachés aussi : l'image du jeu est déjà finie |
| Vrai plein écran exclusif | non | oui |

**Choix : à côté.** Le module reste en réserve si le calage déplaît en vrai. Passer derrière la main et les créatures demanderait LeviLamina, donc d'attendre ses mises à jour.

### Minecraft par la porte du retour

![Depuis l'usine, le faux jeu dans la porte](bedrock-retour.webp)

Pendant la visite, le jeu continue de dessiner sous notre fenêtre. Le proxy pose sa caméra (paquet de la commande `/camera`, chez le joueur seulement) où se tiendrait le visiteur de l'autre côté ; le programme prend l'image de la fenêtre du jeu et la met dans l'ouverture.

- **Pas de capture de soi-même** : Windows donne l'image de la fenêtre du jeu, pas de l'écran. Seulement pendant une visite, et elle reste sur la carte graphique.
- **Le retard** est mesuré à chaque entrée, la porte dans le dos : la caméra regarde le ciel un instant, on compte jusqu'à la première image changée. Chaque image est ensuite posée d'après l'endroit où était la caméra à ce moment-là, et la caméra vise où le visiteur sera.
- **Un bloc entre la caméra et la porte** : la caméra avance vers la porte jusqu'à voir toute l'ouverture. À plus de 24 blocs, elle n'accompagne plus.
- **Le champ de vision** du jeu passe à 90° le temps de la visite. Barre, viseur et corps du joueur sont cachés chez lui, puis rendus.
- **Sans image** (Windows refuse, jeu réduit) : l'ancien voile turquoise.

Écart entre un poteau du jeu et sa vraie place, faux jeu, image de 720 de haut, retard mesuré de 93 ms :

| | Médiane | Pire vingtième |
| --- | --- | --- |
| Arrêté | 1 à 2 px | 5 px |
| En marchant | 2 à 5 px | 10 à 21 px |
| Caméra rapprochée par un bloc | 14 px | 22 px |
| En marchant, PC occupé ailleurs (25 images du jeu par seconde) | 6 à 9 px | 39 à 44 px |

**Limites.** Un objet proche se plie un peu quand on fait des pas de côté ou que la caméra est rapprochée : l'image est plate, on ne connaît pas ses distances. Un coup de souris vif le nez dans la porte peut étirer le bord de l'image.

### Ce que l'essai du 27/12 a montré

900 images du vrai jeu. Le calage est bon, à quelques pixels, tête immobile ou qui tourne. Corrigé depuis :
- après un retour, la sensibilité de la souris était mal apprise pendant quelques secondes (jusqu'à −5,8° par point au lieu de 0,13°) : la porte suivait mal ;
- au retour, le regard était remis droit, dos à la porte : il est maintenant gardé ;
- à l'entrée, l'œil avançait d'un coup d'un dixième de seconde de marche : il glisse. Au retour, la dernière image du jeu tient l'écran jusqu'à ce qu'il ait repris sa vue. L'éclat lui-même ne se voit pas dans trois images par seconde : à juger en jouant.

Reste : la porte passe devant la main, la barre, les bulles d'aide et les créatures.

### Vérifié

- Dessin, porte derrière un pilier, passage, promenade, retour en marchant : faux jeu, Direct3D 11 ; Direct3D 12 pour l'image et le passage.
- Les deux faces, et Minecraft dans la porte : faux jeu dans une vraie fenêtre hors de l'écran, capture Windows comprise (`essais-retour.py`).
- Avec le **serveur Bedrock officiel 1.26.71**, un robot, le vrai proxy et la vraie usine (`tests/nexus.sh` d'IrisClient) : cadre, champ de vision, commandes retenues, retour dos à la porte. Le serveur garde le dernier mot : on revient à un demi-bloc près.

### Pas vérifié : il faut le vrai jeu

1. La caméra libre et son champ de vision obéissent-ils comme supposé, pendant que le corps est retenu ?
2. Le corps du joueur est-il bien invisible ? Une armure pourrait rester.
3. Le liseré jaune de Windows autour d'une fenêtre dont on prend l'image : retiré si Windows l'accepte.
4. La touche Échap pendant la visite.

### Pas fait

Univers « jeux » (Freedoom, LibreQuake : refusés avec un message), autres visiteurs, menus, sons, particules, ombres, manette. Le module dans le jeu garde le voile turquoise.

### Lancer

```
usine --ecoute 127.0.0.1:26500
irisproxy -remote SERVEUR:PORT -listen 127.0.0.1:19170     # le jeu rejoint localhost:19170
nexus-bedrock --journal                                    # puis, dans le chat : .porte
```
Module : `nexus-bedrock --module`, et `nexus_bedrock.dll` dans une copie du jeu de LeviLauncher (jamais fait).
Compiler : `cargo build --release --target x86_64-pc-windows-gnu --workspace` dans `jeux/bedrock`. Essais : `cargo test`, puis `faux-jeu` (NEXUS_ESSAI=1 : sans rien montrer ; 2 : vraie fenêtre hors de l'écran, pour la capture), `essais-ecart.py` et `essais-retour.py`.

Essai en un double-clic : `jeux/bedrock/essai/` avec, à côté, `usine.exe`, `irisproxy.exe`, `nexus-bedrock.exe` et le serveur officiel dans `serveur/` (port 19693, `online-mode=false`, `enable-lan-visibility=true` : sans lui, le proxy ne le voit pas). `porte.ps1 -Prepare` crée le monde ; `porte.ps1 -Robot` (avec `robot.exe`, le robot d'IrisClient) vérifie tout sans le jeu, des deux faces : 15 points, dessin compris mais hors de l'écran.

## Sans rien installer : iPhone, consoles

Ce qu'un serveur peut montrer seul, d'après le protocole. Rien de cette partie n'a été essayé.

| Moyen | Donne | Limite |
| --- | --- | --- |
| Blocs et entités avec un pack de ressources | un univers reconstruit, ses machines qui bougent | pack à accepter ; les maillages libres (`poly_mesh`) sont peu documentés, avec [un défaut ouvert sur les triangles](https://mojira.dev/MCPE-186053) |
| Construire la pièce derrière la porte | voir à travers, pour de vrai | seulement le voisinage de la porte, en blocs |
| Changer de dimension ou transférer vers un autre serveur | aller dans un autre monde | un écran de chargement ; rien n'est vu avant |
| Caméra, fondu, champ de vision | cacher la coupure | – |
| Images de la scène envoyées en direct | – | trop lent et trop lourd pour une porte |

Une console n'a pas de champ « adresse du serveur » : il faut passer par un ami Xbox.

**Recommandation.** Un seul traducteur scène → Bedrock, côté serveur : formes en entités, murs en blocs invisibles, commandes en intentions. La porte montre une petite pièce construite avec les vraies couleurs de l'univers, puis fondu et transfert. Ce n'est pas la vraie scène, mais tout le monde entre, dans le **même univers** que les autres. À faire après l'essai Windows, sur un univers simple (l'usine), pas sur un jeu.
