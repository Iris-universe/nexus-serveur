# Une porte vers un monde Bedrock

Depuis Minecraft Java avec le mod : on voit le monde Bedrock dans la porte avant d'y entrer, on passe sans écran de chargement, on y joue, on revient par la même porte.

| | |
| --- | --- |
| Poser la destination | sur le serveur : `/nexus bedrock ajouter ID "HÔTE:PORT" Nom` (opérateur), puis une porte ou une tablette comme vers un autre univers. `retirer ID`, `liste` |
| Accepter | devant la porte, le jeu demande une fois par adresse : **[Y aller]**. Ce serveur verra ton compte Bedrock |
| Relier son compte | `/bedrock connecter` : une page Microsoft et un code. `/bedrock oublier` l'efface, avec les accords |
| Où j'en suis | `/bedrock` |
| Voir ses blocs et ses créatures à lui | **[Les montrer]**, ou `/bedrock habits` : le jeu recharge ses images une fois |
| Revenir | par la porte, « Revenir à la porte » dans le menu Échap, ou `/bedrock revenir` |

Chaque monde garde son sac, sa vie et sa place : rien ne passe de l'un à l'autre. Pendant la visite, le corps attend à la porte, protégé.

## Comment ça marche

```
le jeu (mod nexus, MIT) ── connexion ordinaire ──> la passerelle (GPL-3, un programme à part) ── Bedrock ──> le monde
```

- **La passerelle** : [ViaProxy](https://github.com/ViaVersion/ViaProxy) officiel, [ViaBedrock](https://github.com/RaphiMC/ViaBedrock) dans la version [Peaks](https://github.com/Peaks2000/ViaBedrockPeaks) (l'amont ne sait pas déplacer un objet dans un coffre) et un petit greffon. Le mod la lance quand on approche d'une porte Bedrock, et l'arrête avec le jeu. Elle est dans `nexus/passerelle-bedrock` du dossier du jeu ; sans elle, la porte le dit et rien d'autre ne change.
- **Deux parties vivent à la fois** (`client/Escale`) : celle de Java, celle de Bedrock. Passer, c'est les échanger entre deux images. L'autre est dessinée à chaque image dans le cadre (`client/Glace`).
- **On y est dès qu'on regarde** : pour montrer le monde, le jeu s'y connecte. Les gens de là-bas voient donc ton personnage devant la porte avant que tu passes. Il repart 15 s après que tu t'es éloigné.

## Le compte et la sécurité

- Le compte Microsoft ne quitte pas l'ordinateur du joueur : la passerelle le garde (`saves.json`, lisible de lui seul), le mod n'en connaît que le nom, un serveur du nexus rien du tout. Aucun jeton n'est écrit dans un journal.
- La passerelle n'écoute que `127.0.0.1` et n'obéit qu'au jeu qui l'a lancée (secret tiré à chaque lancement).
- Sans compte, elle ne va que vers un serveur de cette machine qui l'accepte (`online-mode=false`).
- Une porte ne peut pas viser le réseau privé d'un visiteur.
- ViaBedrock tient la liste des serveurs qui bannissent ces clients : elle est respectée, on n'essaie pas de passer quand même. Aucun contournement d'anti-triche ni de vérification de compte.
- Les habits d'un addon : modèles et images seulement, dans leur espace de noms, 96 Mo et 12 000 fichiers au plus, images de 2048 au plus. Ni shader, ni police, ni son, ni texte. Les scripts d'un addon tournent sur le serveur Bedrock, jamais ici.

## Où l'on peut aller

| Monde | |
| --- | --- |
| Serveur Bedrock (BDS, hébergeur) | oui, par `HÔTE:PORT` |
| Monde ouvert sur le même réseau (téléphone, PC) | prévu : `nethernet-lan://HÔTE:PORT`, par une porte de ton propre jeu (monde solo) ; pas essayé sur un vrai téléphone |
| Monde d'un ami Xbox | pas encore. Le transport existe (`nethernet-xbox://`), mais le numéro change à chaque partie : il faut le lire dans les parties de ses amis, avec son compte |
| Realms | pas encore. ViaProxy sait lister et rejoindre les Realms dont on est membre, avec son compte : il reste à le brancher dans le greffon |
| Hive, CubeCraft et autres grands serveurs | à éviter : beaucoup bannissent ces clients |

## Ce qui a été essayé

Le 28/12/2026, le vrai jeu (1.21.1, mod compris) et le serveur Bedrock officiel 1.26.71.1, sur un portable à puce intégrée :

| | |
| --- | --- |
| Voir par la porte, dans les deux sens | oui |
| Passer | 0 à 9 ms, sans écran ; revenir pareil |
| Premier démarrage de la passerelle | 10 s environ, puis 5 à 10 s pour le monde |
| Marcher, sauter, s'accroupir | oui ; le serveur corrige un à trois pas en entrant (0,4 bloc environ), puis aucun. Dans une session sur quatre, l'ordinateur déjà chargé, il en corrigeait 2 à 9 en quatre secondes de marche |
| Casser, poser, ouvrir un coffre, prendre, parler | oui, vérifié du côté du serveur |
| Mourir là-bas | on s'y réveille ; la partie Java n'a rien perdu. La porte suit : elle s'ouvre toujours là où est son corps là-bas |
| Le serveur Bedrock s'arrête pendant la visite | retour à la porte. S'il disparaît d'un coup : 28 s avant de le savoir |
| Quitter la partie, ou serveur Java coupé, depuis le monde Bedrock | tout se ferme comme d'habitude, la passerelle aussi |
| Avec un paquet de shaders (Iris) | on passe et on joue, mais la porte reste voilée : on ne voit pas à travers. Environ 60 images par seconde devant la porte, 37 dans le monde Bedrock (MakeUp, puce intégrée) |
| Images par seconde, en 1080p | 430 à 470 sans la porte à l'écran, 205 à 233 devant (deux mondes dessinés), 313 à 336 dans le monde Bedrock |

Les addons, avec un petit addon d'essai :

| | |
| --- | --- |
| Bloc plein à sa texture | oui |
| Bloc à forme | oui |
| Créature : forme et texture | oui, immobile : les animations de Bedrock ne sont pas jouées |
| Objet | son image |
| Menu (formulaire) | un coffre à cliquer ; la réponse arrive au serveur |
| Paquet qui change l'habillage du jeu (interface, sons, textures ordinaires) | non, exprès : il changerait aussi le côté Java |

Un bloc plein d'addon emprunte un état inutilisé du bloc musical : tant que ces habits sont chargés, un bloc musical accordé peut porter la texture d'un addon côté Java.

Pas essayé : un vrai compte Microsoft, une porte posée dans un monde solo, un serveur à mille joueurs, une carte NVIDIA, Windows.

## Les versions

Suivie : **Bedrock 1.26.70** (essayée avec le serveur officiel 1.26.71.1). Bedrock change de protocole presque à chaque version : un monde plus récent refuse l'entrée tant que la passerelle n'a pas suivi.

À chaque mise à jour de Bedrock :

1. attendre que ViaBedrock ou Peaks la suive (souvent quelques jours) ;
2. mettre à jour `ViaProxy.jar`, puis Peaks : `rustines/BASE` dit sur quel commit nos rustines s'appliquent, les y reporter, compiler, remplacer `jars/` ;
3. changer la version dans `client/Traducteur` si elle a bougé ;
4. rejouer `essais/essai.sh` de la passerelle (un robot : 12 contrôles), puis `outils/banc-pc/essai-bedrock.py` (le vrai jeu).
