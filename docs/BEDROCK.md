# Un joueur Bedrock dans le multivers

Étude et essai du 27/12/2026. L'autre sens (entrer dans un monde Bedrock depuis Java) est un autre sujet.

**Conclusion.** Oui sur Windows, et **sans modifier le jeu** : un proxy sait où est le joueur, un programme à côté dessine l'univers dans la porte, puis en plein écran. Un vrai mod n'apporte qu'une image mieux calée. iPhone et consoles : par un serveur seulement, donc un univers refait en Bedrock.
**Jamais encore vu dans le vrai Minecraft Bedrock.** Tout a été mesuré avec un faux jeu et un vrai serveur Bedrock.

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
- **Le passage.** Le proxy retient les commandes du jeu, le programme prend l'écran. On revient par la même porte, ou avec F8. Si le programme s'arrête, on est rendu au jeu en 2 s.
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

### Vérifié

- Dessin, porte derrière un pilier, passage, promenade, retour en marchant : faux jeu, Direct3D 11 ; Direct3D 12 pour l'image et le passage.
- Avec le **serveur Bedrock officiel 1.26.71**, un robot, le vrai proxy et la vraie usine (`tests/nexus.sh` d'IrisClient) : cadre, champ de vision, commandes retenues, retour dos à la porte. Le serveur garde le dernier mot : on revient à un demi-bloc près.

### Pas vérifié : il faut le vrai jeu

1. La fenêtre transparente au-dessus du jeu, et son retard réel.
2. Le champ de vision imposé par le serveur agit-il sur la vue normale ? Sinon, le régler à la main à 70.
3. Le jeu glisse-t-il bien d'un tick au suivant comme supposé ? Balancement de la caméra : à couper.
4. Les commandes retenues, et la touche Échap pendant la visite.

### Pas fait

Univers « jeux » (Freedoom, LibreQuake : refusés avec un message), autres visiteurs, menus, sons, particules, ombres, manette. Vue du monde Minecraft par la porte du retour : un voile turquoise à la place.

### Lancer

```
usine --ecoute 127.0.0.1:26500
irisproxy -remote SERVEUR:PORT -listen 127.0.0.1:19170     # le jeu rejoint localhost:19170
nexus-bedrock --journal                                    # puis, dans le chat : .porte
```
Module : `nexus-bedrock --module`, et `nexus_bedrock.dll` dans une copie du jeu de LeviLauncher (jamais fait).
Compiler : `cargo build --release --target x86_64-pc-windows-gnu --workspace` dans `jeux/bedrock`. Essais : `cargo test`, puis `faux-jeu` (NEXUS_ESSAI=1 : sans rien montrer) et `essais-ecart.py`.

Essai en un double-clic : `jeux/bedrock/essai/` avec, à côté, `usine.exe`, `irisproxy.exe`, `nexus-bedrock.exe` et le serveur officiel dans `serveur/` (port 19693, `online-mode=false`, `enable-lan-visibility=true` : sans lui, le proxy ne le voit pas). `porte.ps1 -Prepare` crée le monde ; `porte.ps1 -Robot` (avec `robot.exe`, le robot d'IrisClient) vérifie tout sans le jeu : 7/7 sous Windows, dessin compris mais hors de l'écran.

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
