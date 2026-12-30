titre: Télécharger
---
## Installer, étape par étape

Il te faut Minecraft **Java** (pas Bedrock) et un lanceur qui sait lire les modpacks. Prism Launcher est gratuit et marche sur Windows, Mac et Linux.

1. Installe [Prism Launcher](https://prismlauncher.org/download/) et connecte ton compte Minecraft.
2. Télécharge le modpack avec le gros bouton au-dessus. Ne l'ouvre pas, ne le décompresse pas.
3. Dans Prism : **Ajouter une instance**, puis **Importer**, puis choisis `{MODPACK}`. Tu peux aussi glisser le fichier sur la fenêtre.
4. Valide. Prism te dit que `{JAR}` n'est ni sur Modrinth ni sur CurseForge : c'est vrai, il vient d'ici. Tu peux vérifier sa somme de contrôle en bas de page, puis cocher **Je fais confiance** et **OK**. Il va ensuite chercher Minecraft, NeoForge et les autres mods tout seul.
5. Clic droit sur l'instance, **Modifier**, **Paramètres**, onglet **Java** : coche **Mémoire** et mets 3000 en « mémoire maximale ».
6. **Lancer**, puis **Solo**, **Créer un nouveau monde**. Minecraft prévient que des réglages sont « expérimentaux » : c'est normal, ce sont les mondes en plus du mod, réponds **Oui**. Une fois dedans, appuie sur {{touche L}} : tes premiers pas t'attendent.

{{note L'appli Modrinth marche aussi : bouton +, « From file », puis le même fichier.}}

## Mettre à jour

Télécharge le nouveau modpack et importe-le de la même façon : une nouvelle instance se crée. Copie ton dossier `saves` de l'ancienne vers la nouvelle pour garder tes mondes. Fais une copie de tes mondes avant.

## Ajouter le mod à ton propre modpack

1. Prends NeoForge {NEOFORGE} (ou plus récent en 21.1) pour Minecraft 1.21.1.
2. Mets `{JAR}` dans le dossier `mods`.
3. Ouvre `{UNIVERS}` et mets le dossier `univers` **à côté** du dossier `mods`, pas dedans. Sans lui, tu n'as que les pièces de base.
4. Ajoute [Immersive Portals](https://modrinth.com/mod/immersive-portals-neoforge) pour voir à travers les portes, et [JEI](https://modrinth.com/mod/jei) pour chercher les recettes. Le mod marche sans eux.

{{attention Avec Immersive Portals, garde les versions de Sodium et d'Iris du tableau en bas de page : les plus récentes font planter le jeu.}}

## Si ça ne marche pas

- **Le jeu se ferme au lancement** : vérifie que l'instance est bien en Minecraft 1.21.1 avec NeoForge, pas Fabric ni Forge.
- **Ça rame** : tape `/qualite leger` dans le jeu. Le mod choisit déjà un réglage au premier lancement selon ton ordinateur.
- **Un autre joueur n'arrive pas à entrer** : vous devez avoir la même version du mod.
