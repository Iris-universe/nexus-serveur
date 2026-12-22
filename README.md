# Nexus — le serveur Minecraft moddé

Un monde où les **bions** existent en vrais blocs, même ceux qui ne marchent pas encore dans la vraie vie. On les fabrique avec
de vraies pièces, on les pose au pixel près, on commande ses composants à un vaisseau, on vend ses inventions aux autres.

Java 1.21.1, NeoForge. Tout le code d'ici est libre (MIT).

## Jouer
1. Installe [Prism Launcher](https://prismlauncher.org/) ou l'appli Modrinth.
2. Importe le fichier `nexus.mrpack` de la [dernière version](../../releases/latest) : il va chercher tous les mods tout seul.
3. Donne 5 Go de mémoire au jeu, puis entre l'adresse du serveur (liste blanche : demande une invitation).

## Dans le jeu
| | |
|---|---|
| **1 bloc = 1 cubion de 128 mm** | donc 1 pixel = 8 mm ; un bion de 32 fait un quart de bloc, il en tient 64 |
| **Poser** | un fantôme montre l'endroit exact : vert ça passe, rouge non. Accroupi + molette : tourner |
| **Reprendre** | accroupi + clic droit, main vide |
| **Signal** | micro, gyroscope, badge NFC, interface ou redstone allument le cubion et ses voisins ; la radio porte à 128 blocs ; la face RGB éclaire ; il sort de la redstone |
| **Magasin stellaire** | une borne : panier, coordonnées, 1 minute, et un vaisseau pose le colis |
| **Crédits** | 500 au départ ; le magasin rachète des minerais (1000 par jour au plus) ; `/credits`, `/credits payer` |
| **Étal** | ta boutique : elle vend même quand tu n'es pas là |
| **Cubion sur tuyau** | pose des tuyaux, pose-le dessus, il roule. On peut monter dessus |
| **Couleur** | vert : marche en vrai · orange : à l'essai · violet : seulement une idée |

Autour : Create et Aeronautics (machines qui bougent et volent), Immersive Portals (on voit à travers les portails), Tempad (la porte
orange du TVA), CC: Tweaked (ordinateurs), LittleTiles (petits blocs).

## Ajouter un bion
Une entrée dans `mod/src/main/resources/catalogue.json` (nom, taille en mm, recette, état), puis `python3 outils/ressources.py`
fabrique recette, modèle et texture. Un motif à lui se dessine dans `motif()`, un comportement se code dans `CadreBE`.

## Pourquoi ça ne lague pas
Tous les bions d'un bloc tiennent dans un seul bloc spécial, qui n'a **aucune boucle** : il se réveille sur un événement, s'éteint
par un rendez-vous. Son dessin est cuit dans le décor. Mesuré : 12 800 bions posés ne changent pas le temps par tick (≈ 5 ms).

## Travailler dessus
```
cd mod && ./gradlew build        # Java 21
outils/essais.sh                 # vérifications sur un serveur sans écran
outils/vue.sh demarrer           # vrai jeu sans écran + vitrine ; outils/photos.sh pour les captures
python3 outils/pack.py           # figer les mods, fabriquer le modpack
serveur/installer.sh             # installer ou mettre à jour le serveur (Linux, systemd), puis : nexus-mc
```

## Plusieurs machines
But : plus il y a d'appareils, plus il y a de place. Le modèle retenu : **une dimension par machine**, reliées par des portes (le jeu
sait envoyer un joueur d'un serveur à l'autre), des machines qui se font confiance. Pas encore fait.

## Licences
Le code et les images de ce dépôt : MIT. Les autres mods gardent leur licence ; aucun n'est recopié ici, `mods.lock.json` ne contient que
leurs adresses de téléchargement et leurs empreintes.
