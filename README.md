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

## Audit des modèles d'entités Bedrock

Au démarrage, le générateur écrit `citizenbedrock/pack/entity-model-compatibility.json`. Ce rapport recense les géométries GeckoLib et animations trouvées dans les mods, en signalant les candidats Mutant Monsters et animaux. Il s'agit d'un inventaire de ressources : un modèle listé n'est pas encore converti ni affiché sur Bedrock. Les conversions doivent aussi fournir une définition d'entité Bedrock et un mapping Geyser sans remplacer visuellement les créatures vanilla.

## Intégrations Citizen sans navigateur

### CitizenCinematics
- Le mod intercepte les événements de lancement et d'arrêt de CitizenCinematics.
- Les joueurs Bedrock reçoivent uniquement des titres/sous-titres Minecraft natifs via Geyser.
- Aucun serveur HTTP, lien, QR code, navigateur, lecture JPEG/Ogg ou port de cinématique n'est utilisé.
- Limite actuelle : la vidéo .cine et la caméra cinématique complète ne sont pas reproduites sur Bedrock. Elles restent visibles uniquement sur les clients Java. Le titre natif sert d'annonce, pas de remplacement vidéo.

### CitizenVoice
- CitizenVoice reste natif pour les clients Java qui ont le mod.
- Aucun serveur web vocal, lien, code, QR code ou navigateur n'est lancé ni envoyé.
- Les clients Bedrock via Geyser ne disposent pas actuellement d'un client microphone/audio natif compatible : le vocal Bedrock est donc explicitement indisponible, plutôt que de les rediriger vers un site.
- Les distances et le chuchotement continuent de fonctionner pour les clients Java équipés de CitizenVoice.

## Pour les autres mods Citizen
`fr.citizen.bedrock.BedrockPlayers.isBedrock(player)` indique si un joueur est sur console.
