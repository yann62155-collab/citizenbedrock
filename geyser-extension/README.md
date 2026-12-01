# Citizen Cinematics — Geyser Extension

Extension Geyser indépendante, chargée uniquement pour les clients Bedrock.

## Compilation

Depuis la racine du dépôt :

```bash
./gradlew :geyser-extension:build
```

Le JAR est produit dans `geyser-extension/build/libs/`.

## Installation

Copier `citizen-cinematics-0.1.0.jar` dans :

```
citizenbedrock/runtime/plugins/Geyser/extensions/
```

Puis redémarrer Geyser.

## IPC local

L'extension écoute uniquement sur l'interface loopback, port TCP 38741.
Commandes UTF-8 terminées par un saut de ligne :

- `RESET|uuid`
- `CAMERA|uuid|x|y|z|pitch|yaw|keepAudioAtPlayer`

Le port n'est pas exposé sur Internet. Il faut que le mod NeoForge envoie ces commandes depuis le serveur.
