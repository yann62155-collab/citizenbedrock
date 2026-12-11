# Citizen Bedrock

Mod **serveur uniquement** (NeoForge 21.1.215, Minecraft 1.21.1) qui permet aux joueurs Bedrock
(Xbox, PlayStation, Switch, mobile, Windows) de rejoindre le serveur Citizen.

## Installation
1. Télécharger le dernier `citizenbedrock-x.x.x.jar` dans l'onglet **Releases**.
2. Le mettre dans le dossier `mods` du serveur (pas dans Citizen Updater : les joueurs PC n'en ont pas besoin).
3. Dans la gestion des ports BoxToPlay : port **30040** en TCP + UDP, port **30079** en UDP.
4. Redémarrer le serveur. Au premier démarrage, le mod télécharge Geyser et ViaProxy dans le dossier `citizenbedrock/`.

Les joueurs console se connectent à `mc312.boxtoplay.com`, port `30040`.

## Fichiers
- `config/citizenbedrock/citizenbedrock.json` : réglages (ports, adresse, conversions forcées).
- `config/citizenbedrock/key.pem` : clé secrète, **ne jamais la partager**.
- `citizenbedrock/runtime/` : programmes du pont (gérés automatiquement).

## Commandes (op)
- `/citizenbedrock statut` : état du pont et joueurs console connectés.
- `/citizenbedrock relancer` : redémarre le pont.
- `/citizenbedrock rapport` : analyse tous les mods et liste ce qui n'est pas encore adapté aux consoles (objets sans icône, blocs sans texture, créatures invisibles, menus non adaptés, données non transmises, inventaires des joueurs console). Résultat dans `config/citizenbedrock/rapports/` (dossier + `.zip`) et lien cliquable de téléchargement dans le chat.

## Pour les autres mods Citizen
`fr.citizen.bedrock.BedrockPlayers.isBedrock(player)` indique si un joueur est sur console.


## Détection automatique des mods
Au démarrage, CitizenBedrock parcourt le registre Minecraft des entités et crée
`config/citizenbedrock/detected-entities.json`. Le rapport liste les identifiants
des créatures de chaque mod ainsi que leurs dimensions, afin de préparer des adaptations
Bedrock spécifiques.

Les entités moddés continuent d'utiliser le système de remplacement automatique
(gabarit, type de créature et règles spéciales) lorsqu'aucun modèle Bedrock dédié n'existe.
La détection ne crée pas magiquement les modèles 3D, textures ou animations : ces ressources
doivent être conçues et ajoutées au pack pour obtenir une apparence fidèle.
