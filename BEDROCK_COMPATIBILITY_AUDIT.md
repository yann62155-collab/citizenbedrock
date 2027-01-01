# Audit de compatibilité Bedrock — Citizen

Branche de travail : `feature/bedrock-full-content-and-command-items`

## Périmètre confirmé

- Un seul objet « Cahier Citizen » pour les joueurs Bedrock.
- Le cahier ouvre un menu de services joueurs organisé en rubriques avec retour au menu principal.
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

**Correction importante : le Rift appartient à CitizenGuilds.** Il n'existe pas de mod CitizenRift séparé à intégrer. Le dépôt GitHub CitizenGuilds contient le mécanisme de Rift, le portail et la classe `RiftHorn`.

Attention à la différence entre le dépôt et l'archive installée : le fichier `citizenguilds-0.1.0.jar` de `claude.zip` ne contient ni `RiftHorn.class`, ni `sounds.json`, ni `rift_spawn.ogg`, ni le dossier `bedrock_pack`. Le code source GitHub ne sera donc pas actif sur le serveur tant que le JAR CitizenGuilds correspondant n'aura pas été recompilé et remplacé.

## État des versions vérifié le 1er janvier 2027

- **Geyser** : la page officielle de téléchargement annonce le build **#1360 du 30 décembre 2026**, pour Java 26.4.1 et Bedrock 26.40–26.71. Les changements affichés incluent des corrections de particules et de poussières, de tags d'objets et d'empilement d'objets. Les mappings de biomes personnalisés sont désormais documentés officiellement ; CitizenBedrock les installe seulement si les classes attendues sont réellement présentes dans le JAR.
- **Floodgate** : la page officielle publie également une build datée du 31 décembre 2026, avec un artefact NeoForge. Floodgate sert à l'identité/liaison des comptes Bedrock ; il ne convertit pas les textures, modèles, sons ou biomes. CitizenBedrock embarque sa propre vérification Floodgate et son pont Geyser/ViaProxy ; ne pas remplacer ses clés ni ses paramètres d'authentification sans migration dédiée.
- **CitizenGuilds** : le dépôt source est passé à **0.5.1**, release GitHub **build-344 du 13 décembre 2026**. L'artefact publié est `citizenguilds-0.5.1.jar`. Le code source contient maintenant `RiftHorn.java`, `assets/citizenguilds/sounds.json`, `rift_spawn.ogg` et `bedrock_pack/`. L'archive serveur analysée précédemment contenait encore `citizenguilds-0.1.0.jar` : c'est une divergence de déploiement à corriger sur le serveur, pas une preuve que les fonctions Rift sont déjà actives en production.
- **Inventaire des autres mods Citizen et mods tiers** : les nombres et versions listés ci-dessous proviennent de l'archive `claude.zip` précédemment fournie. Aucun manifeste JAR récent du serveur de production n'est disponible dans ce contrôle ; il est donc impossible de confirmer les versions installées actuellement de chaque mod tiers, ou d'affirmer qu'aucune régression de mod n'est apparue depuis cette archive.

La version Geyser publiée vise les protocoles Java/Bedrock récents alors que le serveur Citizen reste en NeoForge 1.21.1 ; le pont utilise ViaProxy avec `target-version: 1.21-1.21.1`. Cette traduction de protocole doit être conservée et testée sur le serveur réel : la date du build Geyser seule ne prouve pas la compatibilité complète de chaque mod 1.21.1.

## Inventaire des dimensions et mondes de l'archive

Le scan des 116 JAR de `claude.zip` trouve les définitions de dimension suivantes :

- `citizenguilds:dungeon` : dimension des donjons Citizen.
- `mahoutsukai:reality_marble` : dimension Reality Marble de Mahou Tsukai.
- `minecraft:overworld` : définition Overworld fournie/modifiée par Terralith.

Mahou Tsukai fournit également un `dimension_type` personnalisé. Le Nether et l'End vanilla restent des dimensions de base du jeu, mais plusieurs mods changent leur contenu ou leur génération.

Le scan des datapacks de l'archive trouve **210 identifiants `worldgen/biome` uniques** (95 identifiants `terralith`, 36 redéfinitions d'identifiants `minecraft` fournies par Terralith, 71 `regions_unexplored`, 3 `netherex`, 2 `luminous_nether`, 1 `fishofthieves`, 1 `mahoutsukai` et 1 placeholder `terrablender`), **161 structures**, **1 150 configured features**, **1 294 placed features**, **108 density functions**, **338 processor lists**, **1 209 template pools** et **1 noise setting**. Ces nombres sont un inventaire de fichiers JSON, pas un nombre de mondes déjà convertis.

Détails des dimensions observées :
- `citizenguilds:dungeon` : générateur plat, couches bedrock/deepslate, type de dimension `minecraft:the_end`. Geyser doit donc présenter cette dimension avec le profil visuel de l'End, pas avec un ciel personnalisé du Rift.
- `mahoutsukai:reality_marble` : générateur bruité, biome source fixe `mahoutsukai:marble`, dimension type `mahoutsukai:reality_marble`, hauteur 256 et min_y 0. La hauteur respecte les multiples de 16 exigés par Geyser ; la génération de cette dimension n'est toutefois pas reproduite par le client Bedrock.
- `minecraft:overworld` : définition Terralith avec sélection de biomes pilotée par le bruit. Bedrock reçoit les chunks générés par le serveur Java, mais ses biomes inconnus ne reçoivent pas automatiquement leurs couleurs personnalisées.

Geyser représente une dimension Java personnalisée avec l'un de ses profils de dimension Bedrock (Overworld, Nether ou End) ; il ne convertit pas son générateur Java en générateur Bedrock. Ses contraintes de hauteur imposent aussi des bornes alignées sur 16 blocs. Le rapport automatique `citizenbedrock/pack/world-compatibility.json` inventorie les ressources de worldgen et détaille pour chaque dimension détectée son type, son générateur, son type de source de biomes, les limites `min_y`/`height` lorsqu'elles sont disponibles, la validité des contraintes de hauteur Geyser et le profil de dimension Bedrock de repli. Il ne convertit toutefois pas le générateur Java en génération Bedrock.

Conséquence : il ne suffit pas de copier les textures. Les dimensions Citizen Guilds et Mahou Tsukai, ainsi que les biomes Terralith, Regions Unexplored, NetherEx et Luminous Nether, doivent être traités par adaptations spécifiques et tests en jeu.

## Génération des structures : fonctionnement côté console

Point important : **les structures ne doivent pas être régénérées par le client Bedrock**. Citizen tourne sur un serveur Java NeoForge ; c'est donc le serveur qui exécute Terralith, Repurposed Structures, Ice and Fire, Medieval Buildings et les autres générateurs. Geyser transmet ensuite les chunks déjà générés au joueur Bedrock. Convertir chaque structure Java en fichier de génération Bedrock `.mcstructure` serait une mauvaise approche pour ce serveur et ne ferait pas fonctionner les worldgen Java.

L'archive `claude.zip` contient **3 552 fichiers de structures NBT/SNBT** répartis dans 14 mods. Les plus gros ensembles repérés sont :

| Mod | Fichiers de structures |
|---|---:|
| Repurposed Structures | 3 162 |
| Terralith | 173 |
| Bosses of Rise | 63 |
| Luminous Nether | 53 |
| Improved Pillager Outpost | 44 |
| Ice and Fire | 26 |
| Fish of Thieves | 7 |
| Medieval Buildings Nether Edition | 6 |
| Farmer's Delight | 5 |
| Medieval Buildings | 5 |
| Medieval Buildings End Edition | 5 |
| Autres mods | 3 |

Le rapport automatique `pack/world-compatibility.json` inventorie maintenant aussi les fichiers `data/<namespace>/structure/*.nbt` et `structures/*.nbt`, en plus des définitions `worldgen/structure` et `worldgen/template_pool`. Il indique explicitement que la génération reste côté serveur Java et que la validation Bedrock porte sur la traduction des chunks : blocs, états, entités, dimensions et effets visuels.

Le Rift reçoit désormais deux adaptations supplémentaires côté Bedrock : `citizenguilds:rift_mechanism` est représenté par un cristal de l'End, et `citizenguilds:rift_sky_state` déclenche une cicatrice lumineuse approximative avec des particules vanilla Geyser. Ce n'est pas le shader/traitement caméra du client Java, mais une représentation compatible avec les particules Bedrock. Le son `assets/citizenguilds/sounds/rift_spawn.ogg` et son événement `sounds.json` sont présents dans le dépôt CitizenGuilds actuel ; le convertisseur Bedrock peut donc les embarquer. L'audio reste à vérifier sur un vrai client console.

**Travail restant sur cette partie :** vérifier les blocs et entités utilisés par les palettes de structures, puis tester en jeu les structures représentatives sur un client Bedrock. Une structure peut bien apparaître dans le monde tout en contenant des blocs que Geyser remplace ou rend incorrectement.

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

## Biomes : inventaire détaillé et stratégie de compatibilité

Le nouveau générateur `BiomeCompatibilityAudit` écrit `pack/biome-compatibility.json` à chaque génération du pack. Pour chaque définition trouvée dans `data/<namespace>/worldgen/biome/*.json`, il conserve l'identifiant Java, le climat (température/précipitations), les couleurs d'eau/herbe/feuillage/ciel/brouillard disponibles, les ambiances sonores et les particules. Il produit aussi une suggestion de profil visuel vanilla, avec niveau de confiance et justification. Ces suggestions sont diagnostiques : elles ne sont pas appliquées aux chunks.

### Comportement réel du Geyser officiel vérifié — mise à jour du 1er janvier 2027

La documentation officielle actuelle de Geyser décrit les mappings de biomes personnalisés comme une fonctionnalité prise en charge. Sur NeoForge, Geyser enregistre au démarrage les biomes fournis par les datapacks, mods et plugins et génère un pack Bedrock pour leurs effets visuels. Le format JSON officiel est `format_version: 1`, avec une entrée `biomes` par identifiant Java ; les couleurs, le brouillard et certaines particules sont transférés dans la mesure des champs pris en charge.

CitizenBedrock produit déjà `pack/geyser-custom-biomes.json` dans ce format. Au démarrage, `BridgeManager` vérifie la présence des classes officielles `BiomeMappingsReader_v1` et `GeyserCustomBiomeDefinition` dans le JAR Geyser avant de copier le fichier vers `runtime/plugins/Geyser/custom_mappings/citizenbedrock_biomes.json`. Cette détection correspond aux classes présentes dans le dépôt source actuel de Geyser. Si elles sont absentes, le mapping n'est pas installé et Geyser reste intact.

**Correction apportée pendant cet audit :** le rapport et les commentaires de `BiomeCompatibilityAudit` ne décrivent plus cette fonction comme une simple PR non fusionnée. Le mapping est maintenant qualifié de format officiel pris en charge, avec installation conditionnelle au contrôle réel du JAR. Aucun identifiant de biome expérimental n'est envoyé sans vérification de capacité.

Limites restantes :
- Les biomes Java sont toujours générés côté serveur ; Bedrock reçoit les chunks traduits, pas un générateur de monde Java converti.
- Les effets sonores/musique de biome et les types de particules Java arbitraires ne sont pas tous représentables. Le mapping Bedrock de précipitations ambiantes ne prend en charge que cendres et spores définies par Geyser.
- Les rendus classique et Vibrant Visuals ne traitent pas toutes les couleurs et valeurs de brouillard de la même façon ; Geyser documente notamment des limites Vibrant Visuals.
- Les mappings ne garantissent pas qu'un pack soit accepté par chaque appareil ou version Bedrock. Il faut vérifier le journal Geyser, l'envoi du pack et les biomes réellement vus sur des clients.

**À valider en environnement réel :** le redémarrage du pont intégré, la présence du fichier dans `custom_mappings`, le nombre de mappings chargés dans les logs Geyser et les rendus de biomes Terralith, Regions Unexplored, NetherEx, Luminous Nether, Fish of Thieves et Mahou Tsukai sur un client Bedrock classique et, si possible, Vibrant Visuals.

## Commandes joueur vérifiées dans les sources des mods

Le pont Hibou Postal a été aligné sur le payload réel de la version source : `OpenOwlery.contacts` (et non `directory`). Les envois réutilisent les payloads `SendLetter` et `SendParcel` enregistrés par le mod. Le pont des guildes a également été aligné sur `GuildNetwork.Request` / `GuildNetwork.Snapshot` : les actions passent par le gestionnaire serveur du mod, les fiches membres utilisent les UUID (y compris hors ligne) et chaque action reçoit un nouvel état.

- **Citizen Economy** : `/ceconomy bank`, `/ceconomy company`, `/ceconomy create` et `/ceconomy announcements` sont documentées dans `docs/COMMANDES.md`. La commande `/ceconomy web` n'y est pas documentée : elle a donc été retirée du cahier. Les branches `admin`, `treasury` et les outils staff sont exclues.
- **Citizen Quêtes** : `/quete` et `/quete abandonner`. La racine `/quetes` est réservée OP et n'est pas ajoutée.
- **Citizen Medical** : `/medical` affiche son propre état. `examiner` et `soigner` dépendent du rôle médecin ; les commandes de blessure, guérison globale, hôpital et rechargement sont réservées OP.
- **Citizen Factions** : `/factions` ouvre l'interface joueur ; `liste`, `membres` et `dragons` sont des commandes joueur documentées. Les branches `admin` sont exclues.
- **Citizen Mancie** : `/sorts` affiche le grimoire ; `/sort <id>` lance un sort connu. L'adaptation du cahier appelle le lanceur uniquement pour les sorts déjà appris.
- **Citizen Guilds** : l'interface Java est décrite comme accessible par N ; l'adaptation Bedrock utilise un pont dédié. Les commandes de gestion `/guild` ne sont pas exposées comme commandes staff dans le cahier.
- **Citizen Vote** : `/vote`, `/vote top` et `/vote stats` sont documentées pour les joueurs.
- **Citizen Voix** : `/voix` génère/renvoie un code vocal au joueur ; l'ouverture de la page web dépend du service vocal et de son URL configurée.
- **Citizen Craft** : le cahier ouvre un livre de recettes Bedrock construit à partir des recettes réellement enregistrées par le serveur.

`/historique` est une commande native de CitizenBedrock (historique des 150 derniers messages) et reste proposée aux joueurs console. Seule l'action `/ceconomy web` a été retirée, car elle n'est pas documentée dans `citizeneconomy/docs/COMMANDES.md`.
- **Citizen Vote** : `/vote`, `/vote verifier`, `/vote top`, `/vote stats`. Toute la branche `/vote admin` est exclue.
- **Citizen Factions** : `/factions` ouvre l'interface joueur ; les sous-commandes `/factions admin` sont protégées par `Admins::is`. Les contrôles de faction et de grade sont aussi revérifiés dans l'interface.
- **Citizen Voice** : `/voix` est la commande joueur ; les sous-commandes statut/code/voir/déconnecter/recharger sont réservées au staff.
- **CitizenHub** : le raccourci `/citizen` n'est pas utilisé comme rubrique du cahier, car sa découverte automatique ajoute aussi les commandes staff pour les comptes qui ont les permissions.

Les autres rubriques sont ajoutées uniquement après vérification de leur commande ou de leur API de menu. Une fonctionnalité qui n'a pas de commande joueur dédiée peut être reliée directement à son API serveur dans une adaptation spécifique.

## État du code CitizenBedrock observé

- PackBuilder parcourt les répertoires `assets` des mods chargés.
- PackWriter génère un `.mcpack` et les mappings Geyser d'objets/blocs.
- Les icônes d'objets et les modèles de blocs sont convertis automatiquement lorsque leur structure est prise en charge : cubes pleins, cuboïdes partiels ou multiples, textures directionnelles propres à chaque cuboïde, rotations UV et rotations d'éléments simples sur un seul axe, y compris `rescale=true`.
- Les textures de blocs animées verticales avec `.png.mcmeta` sont maintenant exportées en flipbooks Bedrock ; les durées variables sont représentées par répétition des frames.
- Le bilan `pack/bedrock-build-report.json` compte les objets détectés/convertis, les états de blocs, les textures animées, les sons, les adaptations spéciales et le nombre de définitions de biomes auditées.\n- `pack/biome-compatibility.json` détaille chaque biome Java et propose un profil vanilla indicatif ; aucune suggestion n'est présentée comme une conversion active.
- Les tests de régression couvrent les conditions multipart `AND`/`OR`, la priorité des variantes les plus spécifiques, les durées d'animation, l'export des sons, les dalles partielles, les textures différentes par cuboïde, la fusion multipart, les rotations d'éléments avec pivot et `rescale=true`, ainsi que le renouvellement du pack après une modification de texture.
- DragonPack contient une adaptation spécifique des modèles/animations de dragons Ice and Fire.
- GatePack contient une adaptation du portail de donjon de CitizenGuilds.
- Les affiches disposent déjà d'une adaptation d'affichage.
- La génération du pack ne couvre pas automatiquement tous les formats de modèles Java, les entités, les dimensions, les biomes, les particules ou les sons.

Limites techniques relevées :
- ModelResolver traite les blockstates `variants` (en choisissant la variante la plus spécifique), ainsi que les blockstates `multipart` avec conditions `AND`/`OR` imbriquées. Plusieurs pièces applicables peuvent être fusionnées lorsque leurs rotations de blockstate sont identiques ; chaque cuboïde conserve ensuite ses propres textures directionnelles. Les assemblages avec rotations de blockstate différentes restent ignorés.
- Les modèles d'un ou plusieurs cuboïdes sont convertis avec des textures directionnelles indépendantes par cuboïde. Chaque face de chaque cube reçoit son propre `material_instance` Bedrock ; les rotations UV des faces (0°, 90°, 180°, 270°) et les rotations géométriques simples autour d'un seul axe avec pivot sont exportées. `rescale=true` est converti en ajustement des dimensions perpendiculaires à l'axe avant rotation. Les bornes de collision/sélection sont calculées à partir des coins transformés. Les dalles, tapis, plaques de pression et trappes simples sont aussi reconnues via leurs parents vanilla. Restent notamment les rotations de blockstate différentes entre pièces multipart, les choix pondérés (un choix déterministe est retenu), les formes dépassant les limites du modèle et les rendus spéciaux.
- Terralith et Regions Unexplored nécessitent une stratégie de correspondance de biomes Bedrock, pas une simple copie de textures. Les biomes Java inconnus doivent rester sur le mécanisme de repli vanilla de Geyser : ajouter des identifiants de biomes Bedrock personnalisés au mapping Geyser n'est pas retenu sans tests clients spécifiques, car cela peut provoquer une déconnexion/crash lors du chargement des chunks.
- Un pack de ressources Bedrock ne peut pas exécuter le code Java d'un mod. Les interactions, génération et comportements doivent être traduits côté serveur ou remplacés par des équivalents Bedrock.
- Les sons doivent être déclarés dans le pack Bedrock et déclenchés par une adaptation serveur/client compatible ; copier uniquement les OGG ne suffit pas.

## Vérification du son de corne du Rift

Le dépôt GitHub `citizenguilds` contient la classe `RiftHorn` :
- `DungeonService.placePortal` appelle `RiftHorn.play(server, ground)` ;
- le rayon est lu depuis `DungeonData.hornRadius()` ; la valeur par défaut et la valeur de repli au chargement d'une ancienne sauvegarde sont bien **1 000 blocs** ;
- le paquet sonore Java est envoyé avec `SoundSource.MASTER`, indépendant du curseur « Musique » ;
- le code source prépare aussi un pack Bedrock `CitizenGuildsSons.mcpack` dans le dossier Geyser.

**Blocage de déploiement :** le JAR `citizenguilds-0.1.0.jar` de l'archive reçue ne contient pas cette classe, le fichier OGG, ni le pack Bedrock. Il faut donc reconstruire et installer le JAR CitizenGuilds contenant ces ressources avant de considérer la corne comme fonctionnelle sur Java ou Bedrock.

Le convertisseur générique CitizenBedrock copie également les OGG déclarés dans les `sounds.json` des mods chargés, dans son propre pack ; le test de régression vérifie désormais la copie du fichier et la catégorie Bedrock `neutral` (hors curseur Musique). Le déclenchement côté Bedrock et l'acceptation des deux packs doivent encore être testés sur un vrai client console.

## Développement en cours

1. Cahier unique réservé aux joueurs Bedrock, remis à la connexion et après réapparition ; menu organisé en rubriques Économie, Aventure, Communauté et Guides.
2. Suppression de la boutique du menu et du bouton d'administration des guildes.
3. Forçage de l'acceptation du pack de ressources Geyser.
4. Génération d'un inventaire des dimensions, biomes, structures NBT/SNBT et ressources de worldgen dans `pack/world-compatibility.json` ; contrôler les palettes des structures et les blocs reçus côté Bedrock.
5. Inventaire dynamique des assets par namespace et famille dans `bedrock-build-report.json` ; bilan sonore détaillant événements convertis, OGG manquants, références d'événements en chaîne ignorées et variantes mal formées.
6. Étude et adaptations par familles : blocs/objets (incluant textures animées), biomes, entités, sons, dimensions et interfaces.
7. Finaliser l'adaptation Bedrock du Rift directement dans CitizenGuilds : portail, faille céleste, particules et corne.
8. Vérification des mises à jour des mods et mise à jour des mappings/adaptations à chaque évolution.

## Critères de validation

- Compilation NeoForge 1.21.1 / 21.1.215 réussie.
- Pack chargé par Geyser et imposé à la connexion.
- Tests sur un vrai client Bedrock (console si possible), pas uniquement sur Java.
- Contrôle visuel des objets, blocs, armures, créatures, portail de guilde, faille, biomes et sons.
- Vérification qu'aucune commande administrative n'est exposée par le cahier.
- Toute ressource non convertie est signalée dans les logs plutôt que présentée comme compatible.
