# Audit de compatibilité Bedrock — Citizen

Branche de travail : `feature/bedrock-full-content-and-command-items`

## Périmètre confirmé

- Un seul objet « Cahier Citizen » pour les joueurs Bedrock.
- Le cahier ouvre un menu de services joueurs.
- Aucun accès aux commandes / écrans d'administration.
- CitizenBoutique est désactivé du cahier pour le moment.
- CitizenChasse ne reçoit pas de bouton : le mod est déjà utilisable en jeu.
- Pas de raccourcis pour CitizenMétiers, CitizenAura, CitizenNoms, CitizenInventaire, CitizenRealisme, CitizenMap, CitizenMondes et CitizenStatues, conformément aux consignes.
- Les fonctionnalités Java doivent être conservées côté Java ; les adaptations ne s'activent que pour les sessions Bedrock.

## Inventaire de l'archive reçue

Archive analysée : `claude.zip`, 116 fichiers JAR, dont 39 mods dont l'identifiant commence par `citizen`.

Mods Citizen présents dans cette archive :

`citizenadmin`, `citizenaffiches`, `citizenartefacts`, `citizenaura`, `citizenbackport`, `citizenbedrock`, `citizenboutique`, `citizenchasse`, `citizenchunk`, `citizencinematics`, `citizenconstruction`, `citizencraft`, `citizendiscord`, `citizeneclipse`, `citizeneconomy`, `citizenfactions`, `citizenfonderie`, `citizenguilds`, `citizenhoraires`, `citizenhub`, `citizeninventaire`, `citizenlogs`, `citizenmancie`, `citizenmap`, `citizenmedical`, `citizenmenuiserie`, `citizenmetiers`, `citizenmondes`, `citizennoms`, `citizennourriture`, `citizenquetes`, `citizenrealisme`, `citizenstarter`, `citizenstatues`, `citizentab`, `citizentailleur`, `citizenvoice`, `citizenvote`, `citizenworldbuilder`.

Versions importantes de l'archive :
- CitizenBedrock : 1.11.0
- Ice and Fire : 2.1.13-beta.10
- Regions Unexplored : 0.5.6.1
- Terralith : 2.5.8
- NetherEx : 1.2.4
- Luminous Nether : 1.3.4

**CitizenRift n'est pas présent dans le ZIP reçu.** Son dépôt GitHub est séparé et doit être audité directement.

## Mesures de ressources observées dans les JAR

Comptage des fichiers d'assets dans les JAR de l'archive (textures PNG/TGA, modèles JSON, sons OGG/WAV, fichiers de biomes, blockstates) :

| Mod | Textures | Modèles | Sons | Biomes | Blockstates |
|---|---:|---:|---:|---:|---:|
| Ice and Fire | 1 344 | 750 | 252 | 5 | 129 |
| Regions Unexplored | 1 006 | 2 296 | 0 | 227 | 844 |
| Terralith | 0 | 0 | 0 | 500 | 0 |
| NetherEx | 140 | 382 | 0 | 8 | 116 |

Ces nombres décrivent les fichiers présents dans les JAR, pas le nombre de ressources déjà compatibles avec Bedrock.

Analyse des définitions audio Java de l'archive : 602 événements déclarés, 1 157 variantes OGG directement référencées et 241 références sans fichier OGG correspondant. Le convertisseur Bedrock ajouté traite les variantes OGG simples ; les références d'événements en chaîne et les formats non OGG restent à examiner séparément.

## Commandes joueur vérifiées dans les sources des mods

- **Citizen Economy** : `/ceconomy bank`, `/ceconomy company`, `/ceconomy create`, `/ceconomy announcements`, `/ceconomy web`. Les branches `admin`, `treasury`, `chest` et les outils Discord staff sont exclues du cahier.
- **Citizen Quêtes** : `/quete` et `/quete abandonner`. La racine `/quetes` est réservée OP et n'est pas ajoutée.
- **Citizen Medical** : `/medical` affiche son propre état. `examiner` et `soigner` dépendent du rôle médecin ; les commandes de blessure, guérison globale, hôpital et rechargement sont réservées OP.
- **Citizen Vote** : `/vote`, `/vote verifier`, `/vote top`, `/vote stats`. Toute la branche `/vote admin` est exclue.
- **Citizen Factions** : `/factions` ouvre l'interface joueur ; les sous-commandes `/factions admin` sont protégées par `Admins::is`. Les contrôles de faction et de grade sont aussi revérifiés dans l'interface.
- **Citizen Voice** : `/voix` est la commande joueur ; les sous-commandes statut/code/voir/déconnecter/recharger sont réservées au staff.
- **CitizenHub** : le raccourci `/citizen` n'est pas utilisé comme rubrique du cahier, car sa découverte automatique ajoute aussi les commandes staff pour les comptes qui ont les permissions.

Les autres rubriques sont ajoutées uniquement après vérification de leur commande ou de leur API de menu. Une fonctionnalité qui n'a pas de commande joueur dédiée peut être reliée directement à son API serveur dans une adaptation spécifique.

## État du code CitizenBedrock observé

- PackBuilder parcourt les répertoires `assets` des mods chargés.
- PackWriter génère un `.mcpack` et les mappings Geyser d'objets/blocs.
- Les icônes d'objets et les modèles de blocs simples sont convertis automatiquement.
- DragonPack contient une adaptation spécifique des modèles/animations de dragons Ice and Fire.
- GatePack contient une adaptation du portail de donjon de CitizenGuilds.
- Les affiches disposent déjà d'une adaptation d'affichage.
- La génération du pack ne couvre pas automatiquement tous les formats de modèles Java, les entités, les dimensions, les biomes, les particules ou les sons.

Limites techniques relevées :
- ModelResolver traite les blockstates `variants` simples ; les blockstates `multipart` ne sont pas résolus par cette voie.
- Les modèles de blocs complexes/non cubiques ne sont pas tous convertibles par le rendu de cubes actuel.
- Terralith et Regions Unexplored nécessitent une stratégie de correspondance de biomes Bedrock, pas une simple copie de textures.
- Un pack de ressources Bedrock ne peut pas exécuter le code Java d'un mod. Les interactions, génération et comportements doivent être traduits côté serveur ou remplacés par des équivalents Bedrock.
- Les sons doivent être déclarés dans le pack Bedrock et déclenchés par une adaptation serveur/client compatible ; copier uniquement les OGG ne suffit pas.

## Vérification du son de corne du Rift

Le dépôt `citizenguilds`, branche `feature/rift-viking-horn-1000-blocks`, contient déjà :
- l'événement Java `citizenguilds:rift_spawn` ;
- un déclenchement dans `DungeonService.playRiftSpawnHorn` pour les joueurs de l'Overworld situés à 1 000 blocs maximum ;
- un appel `playNotifySound` avec `SoundSource.MASTER`, donc indépendant du curseur « Musique » côté Java.

**Blocage constaté :** la branche déclare le son dans `sounds.json`, mais le fichier audio `assets/citizenguilds/sounds/rift_spawn.ogg` n'est pas présent dans cette branche et le JAR CitizenGuilds fourni dans l'archive ne contient pas non plus de ressource sonore. L'événement ne peut donc pas produire le son attendu tant que l'OGG réel n'est pas ajouté.

CitizenBedrock reçoit maintenant un convertisseur générique des définitions `sounds.json` et copie les fichiers OGG présents vers le pack Bedrock, avec une catégorie audio neutre pour que les sons d'événement ne dépendent pas du curseur Musique. Le son de corne précis restera à valider dès que son fichier audio sera disponible.

## Développement en cours

1. Cahier unique réservé aux joueurs Bedrock, remis à la connexion et après réapparition.
2. Suppression de la boutique du menu et du bouton d'administration des guildes.
3. Forçage de l'acceptation du pack de ressources Geyser.
4. Correction de la génération du pack pour qu'un échec ne bloque pas définitivement les tentatives suivantes.
5. Étude et adaptations par familles : blocs/objets, biomes, entités, sons, dimensions et interfaces.
6. Audit direct du dépôt CitizenRift, notamment le mécanisme de faille, ses particules et le son de corne.
7. Vérification des mises à jour des mods et mise à jour des mappings/adaptations à chaque évolution.

## Critères de validation

- Compilation NeoForge 1.21.1 / 21.1.215 réussie.
- Pack chargé par Geyser et imposé à la connexion.
- Tests sur un vrai client Bedrock (console si possible), pas uniquement sur Java.
- Contrôle visuel des objets, blocs, armures, créatures, portail de guilde, faille, biomes et sons.
- Vérification qu'aucune commande administrative n'est exposée par le cahier.
- Toute ressource non convertie est signalée dans les logs plutôt que présentée comme compatible.
