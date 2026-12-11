# CitizenBedrock Mutant Monsters — Geyser extension

Separate extension for Geyser API 2.11.0 (experimental custom entity API).
Build with Java 21: `gradle build`.

Install the resulting JAR in Geyser's `extensions` directory. Put
`citizen-mutants.mcpack` in this extension's data folder before starting Geyser.

This module registers six custom Bedrock entity identifiers and maps the matching
Mutant Monsters Java entity identifiers to them. It is intentionally separate from
the NeoForge mod: custom Bedrock entity definitions and resource packs are Geyser
responsibilities.

The resource pack is not yet included in this initial scaffold. The extension logs
a warning if the pack is absent. Do not treat this build as complete visual support
until the pack's geometries, animation controllers, render controllers and original
textures have been packaged and tested on Bedrock clients.
