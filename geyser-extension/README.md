# CitizenBedrock — Geyser extension

Separate extension for Geyser API 2.11.0 (experimental custom entity API).
Build with Java 21: `gradle build`.

## Installation

1. Install the extension JAR in Geyser's `extensions` directory.
2. Copy `citizen-mutants.mcpack` from the build artifact into this extension's data folder.
3. Start Geyser once to create `compatibility.properties`, then configure mappings if needed.
4. Restart Geyser after changing mappings or resource-pack files.

## Runtime mod detection

The extension watches Java entity spawn events. When it sees an entity from a mod namespace
that has no mapping, it records the namespace/entity ID in `detected-mod-entities.txt`
inside the extension data folder. New mod namespaces are also reported in the Geyser log.

## Configurable entity mappings

The generated `compatibility.properties` file uses one mapping per line:

```properties
mutantmonsters:mutant_zombie=citizen:mutant_zombie
examplemod:giant_wolf=citizen:giant_wolf
```

The left side is the exact Java entity identifier. The right side must be a custom Bedrock
entity identifier registered by this extension and defined in a Bedrock resource pack.
Restart Geyser after editing the file.

## Important limitation

Detection is automatic, but arbitrary mod entities cannot be converted faithfully into Bedrock
models by identifier alone. A working visual mapping still needs a matching Bedrock geometry,
texture, client-entity definition and animations in a resource pack. This extension does not
invent those assets or guarantee compatibility for every mod. Unmapped entities are reported,
not silently replaced with an unrelated vanilla creature.

The six Mutant Monsters mappings included here use the Citizen mutant resource pack. The models
are first-pass approximations and still need in-game testing with real Bedrock clients.
