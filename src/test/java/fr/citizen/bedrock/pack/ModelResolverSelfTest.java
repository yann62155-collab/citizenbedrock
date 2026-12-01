package fr.citizen.bedrock.pack;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/** Small dependency-free regression test for the blockstate resolver. */
public final class ModelResolverSelfTest {
    private ModelResolverSelfTest() {
    }

    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("citizenbedrock-model-test");
        try {
            Path blockstates = root.resolve("test/blockstates");
            Files.createDirectories(blockstates);
            Files.writeString(blockstates.resolve("single.json"), """
                    {
                      "multipart": [
                        {
                          "when": { "facing": "north|south", "powered": "true" },
                          "apply": { "model": "test:block/cube", "y": 90 }
                        }
                      ]
                    }
                    """, StandardCharsets.UTF_8);
            Files.writeString(blockstates.resolve("multiple.json"), """
                    {
                      "multipart": [
                        { "when": { "powered": "true" }, "apply": { "model": "test:block/cube" } },
                        { "when": { "facing": "north" }, "apply": { "model": "test:block/other" } }
                      ]
                    }
                    """, StandardCharsets.UTF_8);
            Files.writeString(blockstates.resolve("multiple_compatible.json"), """
                    {
                      "multipart": [
                        { "when": { "powered": "true" }, "apply": { "model": "test:block/two_cuboids" } },
                        { "when": { "facing": "north" }, "apply": { "model": "test:block/two_cuboids_different" } }
                      ]
                    }
                    """, StandardCharsets.UTF_8);
            Files.writeString(blockstates.resolve("variant.json"), """
                    {
                      "variants": {
                        "facing=north,powered=true": { "model": "test:block/cube", "x": 180 }
                      }
                    }
                    """, StandardCharsets.UTF_8);
            Files.writeString(blockstates.resolve("nested.json"), """
                    {
                      "multipart": [
                        {
                          "when": {
                            "OR": [
                              { "facing": "north" },
                              { "AND": [ { "facing": "south" }, { "powered": "true" } ] }
                            ]
                          },
                          "apply": [
                            { "model": "test:block/cube", "y": 180 },
                            { "model": "test:block/other", "y": 90 }
                          ]
                        }
                      ]
                    }
                    """, StandardCharsets.UTF_8);
            Files.writeString(blockstates.resolve("specific.json"), """
                    {
                      "variants": {
                        "": { "model": "test:block/default" },
                        "facing=north": { "model": "test:block/specific", "y": 90 }
                      }
                    }
                    """, StandardCharsets.UTF_8);

            Path textures = root.resolve("test/textures");
            Files.createDirectories(textures);
            Path blockModels = root.resolve("test/models/block");
            Files.createDirectories(blockModels);
            Files.writeString(blockModels.resolve("half_slab.json"), """
                    {
                      "parent": "block/slab",
                      "textures": {
                        "top": "test:block/slab_top",
                        "bottom": "test:block/slab_bottom",
                        "side": "test:block/slab_side",
                        "particle": "test:block/slab_side"
                      }
                    }
                    """, StandardCharsets.UTF_8);
            for (String texture : List.of("slab_top", "slab_bottom", "slab_side")) {
                BufferedImage image = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
                ImageIO.write(image, "png", texturesPath(root, texture).toFile());
            }
            Files.writeString(blockModels.resolve("two_cuboids.json"), """
                    {
                      "textures": { "particle": "test:block/slab_side" },
                      "elements": [
                        {
                          "from": [0, 0, 0], "to": [16, 8, 16],
                          "faces": {
                            "down": {"texture": "test:block/slab_side"},
                            "up": {"texture": "test:block/slab_side"},
                            "north": {"texture": "test:block/slab_side"},
                            "south": {"texture": "test:block/slab_side"},
                            "east": {"texture": "test:block/slab_side"},
                            "west": {"texture": "test:block/slab_side"}
                          }
                        },
                        {
                          "from": [0, 8, 8], "to": [16, 16, 16],
                          "faces": {
                            "down": {"texture": "test:block/slab_side"},
                            "up": {"texture": "test:block/slab_side"},
                            "north": {"texture": "test:block/slab_side"},
                            "south": {"texture": "test:block/slab_side"},
                            "east": {"texture": "test:block/slab_side"},
                            "west": {"texture": "test:block/slab_side"}
                          }
                        }
                      ]
                    }
                    """, StandardCharsets.UTF_8);
            Files.writeString(blockModels.resolve("two_cuboids_different.json"), """
                    {
                      "textures": { "particle": "test:block/slab_side" },
                      "elements": [
                        {
                          "from": [0, 0, 0], "to": [16, 8, 16],
                          "faces": {
                            "down": {"texture": "test:block/slab_side"},
                            "up": {"texture": "test:block/slab_side"},
                            "north": {"texture": "test:block/slab_side"},
                            "south": {"texture": "test:block/slab_side"},
                            "east": {"texture": "test:block/slab_side"},
                            "west": {"texture": "test:block/slab_side"}
                          }
                        },
                        {
                          "from": [0, 8, 8], "to": [16, 16, 16],
                          "faces": {
                            "down": {"texture": "test:block/slab_top"},
                            "up": {"texture": "test:block/slab_top"},
                            "north": {"texture": "test:block/slab_top"},
                            "south": {"texture": "test:block/slab_top"},
                            "east": {"texture": "test:block/slab_top"},
                            "west": {"texture": "test:block/slab_top"}
                          }
                        }
                      ]
                    }
                    """, StandardCharsets.UTF_8);

            BufferedImage animatedSheet = new BufferedImage(16, 32, BufferedImage.TYPE_INT_ARGB);
            ImageIO.write(animatedSheet, "png", textures.resolve("animated.png").toFile());
            Files.writeString(textures.resolve("animated.png.mcmeta"), """
                    {
                      "animation": {
                        "frametime": 2,
                        "frames": [
                          { "index": 0, "time": 2 },
                          { "index": 1, "time": 3 }
                        ]
                      }
                    }
                    """, StandardCharsets.UTF_8);

            Path soundFolder = root.resolve("citizenguilds/sounds");
            Files.createDirectories(soundFolder);
            Files.write(soundFolder.resolve("rift_spawn.ogg"), new byte[]{79, 103, 103, 83});
            Files.writeString(root.resolve("citizenguilds/sounds.json"), """
                    {
                      "rift_spawn": {
                        "sounds": [
                          { "name": "citizenguilds:rift_spawn", "stream": true }
                        ]
                      }
                    }
                    """, StandardCharsets.UTF_8);
            Path otherSounds = root.resolve("other/sounds");
            Files.createDirectories(otherSounds);
            Files.write(otherSounds.resolve("ambient.ogg"), new byte[]{79, 103, 103, 83});
            Files.writeString(root.resolve("other/sounds.json"), """
                    {
                      "ambient": {
                        "sounds": [ "other:ambient" ]
                      }
                    }
                    """, StandardCharsets.UTF_8);

            JsonObject javaBiome = JsonParser.parseString("""
                    {
                      "temperature": 0.8,
                      "downfall": 0.9,
                      "has_precipitation": true,
                      "effects": {
                        "sky_color": 7907327,
                        "fog_color": 12638463,
                        "water_fog_color": 329011,
                        "water_color": 4159204,
                        "particle": {"options": {"type": "minecraft:white_ash"}, "probability": 0.1},
                        "grass_color": 6200000,
                        "foliage_color": 5000000,
                        "mood_sound": {"sound": "minecraft:ambient.cave"}
                      }
                    }
                    """).getAsJsonObject();
            JsonObject geyserBiome = BiomeCompatibilityAudit.toGeyserMapping("terralith:lavender_forest", javaBiome);
            require(geyserBiome.has("effects") && geyserBiome.getAsJsonObject("effects").has("water_color"),
                    "Geyser biome mapping should preserve water and foliage effect colors");
            require(geyserBiome.has("attributes")
                            && geyserBiome.getAsJsonObject("attributes").has("minecraft:visual/sky_color")
                            && geyserBiome.getAsJsonObject("attributes").has("minecraft:visual/fog_color")
                            && geyserBiome.getAsJsonObject("attributes").has("minecraft:visual/water_fog_color"),
                    "1.21.1 biome sky and fog colors should be translated to Geyser visual attributes");
            require(geyserBiome.getAsJsonObject("geyser").get("bedrock_identifier").getAsString()
                            .startsWith("citizenbedrock:biome_"),
                    "custom Bedrock biome identifiers should be namespaced and deterministic");
            require("white_ash".equals(geyserBiome.getAsJsonObject("geyser")
                            .getAsJsonObject("precipitation").get("type").getAsString()),
                    "known Java white ash ambience should map to Bedrock white ash precipitation");
            JsonObject vanillaOverride = BiomeCompatibilityAudit.toGeyserMapping("minecraft:forest", javaBiome);
            require(!vanillaOverride.getAsJsonObject("geyser").get("bedrock_identifier").getAsString().equals("minecraft:forest"),
                    "modded overrides of vanilla Java biome IDs must use a safe custom Bedrock identifier");

            ModelResolver resolver = new ModelResolver(AssetIndex.of(List.of(root)));
            ModelResolver.Variant multipart = resolver.variant("test:single",
                    Map.of("facing", "south", "powered", "true"));
            require(multipart != null, "single multipart state should resolve");
            require("test:block/cube".equals(multipart.model()), "multipart model id should be retained");
            require(multipart.y() == 90, "multipart rotation should be retained");
            require(resolver.variant("test:single", Map.of("facing", "east", "powered", "true")) == null,
                    "non-matching multipart state should not resolve");
            require(resolver.variant("test:multiple", Map.of("facing", "north", "powered", "true")) == null,
                    "composite multipart state must not be flattened to a false full cube");
            List<ModelResolver.Variant> compatibleParts = resolver.variants("test:multiple_compatible",
                    Map.of("facing", "north", "powered", "true"));
            require(compatibleParts != null && compatibleParts.size() == 2,
                    "all applicable multipart pieces should be retained");
            ModelResolver.BlockShape combinedMultipart = resolver.blockShape(compatibleParts);
            require(combinedMultipart != null && combinedMultipart.cuboids().size() == 4,
                    "compatible multipart pieces should merge into one multi-cuboid shape");
            require(!combinedMultipart.cuboids().get(0).faces().key()
                            .equals(combinedMultipart.cuboids().get(3).faces().key()),
                    "multipart geometry should preserve different textures across combined models");
            require(resolver.blockShape(resolver.variants("test:multiple",
                            Map.of("facing", "north", "powered", "true"))) == null,
                    "multipart pieces with incompatible textures should remain unsupported");

            ModelResolver.Variant classic = resolver.variant("test:variant",
                    Map.of("facing", "north", "powered", "true"));
            require(classic != null && classic.x() == 180, "classic variant parsing must remain supported");

            ModelResolver.Variant nestedOr = resolver.variant("test:nested",
                    Map.of("facing", "north", "powered", "false"));
            require(nestedOr != null && nestedOr.y() == 180, "nested OR condition should match");
            ModelResolver.Variant nestedAnd = resolver.variant("test:nested",
                    Map.of("facing", "south", "powered", "true"));
            require(nestedAnd != null, "nested AND condition should match");
            require(resolver.variant("test:nested", Map.of("facing", "south", "powered", "false")) == null,
                    "nested AND condition should reject partial matches");

            ModelResolver.Variant specific = resolver.variant("test:specific", Map.of("facing", "north"));
            require(specific != null && "test:block/specific".equals(specific.model()) && specific.y() == 90,
                    "most-specific variant must win over the empty fallback");
            ModelResolver.BlockShape halfSlab = resolver.blockShape("test:block/half_slab");
            require(halfSlab != null && !halfSlab.fullCube(), "vanilla slab parent should resolve to a partial block shape");
            require(halfSlab.from()[1] == 0 && halfSlab.to()[1] == 8,
                    "bottom slab geometry should occupy the lower half of the block");
            ModelResolver.BlockShape twoCuboids = resolver.blockShape("test:block/two_cuboids");
            require(twoCuboids != null && twoCuboids.cuboids().size() == 2,
                    "multi-cuboid models with shared face textures should be preserved");
            ModelResolver.BlockShape differentCuboidTextures =
                    new ModelResolver(AssetIndex.of(List.of(root))).blockShape("test:block/two_cuboids_different");
            require(differentCuboidTextures != null && differentCuboidTextures.cuboids().size() == 2
                            && !differentCuboidTextures.cuboids().get(0).faces().key()
                            .equals(differentCuboidTextures.cuboids().get(1).faces().key()),
                    "each cuboid should retain its own directional texture set");
            Files.writeString(blockModels.resolve("uv_rotated.json"), """
                    {
                      "textures": { "particle": "test:block/slab_side" },
                      "elements": [{
                        "from": [0, 0, 0], "to": [16, 8, 16],
                        "faces": {
                          "down": {"texture": "test:block/slab_side"},
                          "up": {"texture": "test:block/slab_side", "rotation": 90},
                          "north": {"texture": "test:block/slab_side"},
                          "south": {"texture": "test:block/slab_side"},
                          "east": {"texture": "test:block/slab_side"},
                          "west": {"texture": "test:block/slab_side"}
                        }
                      }]
                    }
                    """, StandardCharsets.UTF_8);
            ModelResolver.BlockShape uvRotated = new ModelResolver(AssetIndex.of(List.of(root))).blockShape("test:block/uv_rotated");
            require(uvRotated != null && uvRotated.cuboids().get(0).uvRotations().get("up") == 90,
                    "Java face UV rotations should be retained for Bedrock geometry");
            Files.writeString(blockModels.resolve("uv_explicit.json"), """
                    {
                      "textures": { "particle": "test:block/slab_side" },
                      "elements": [{
                        "from": [0, 0, 0], "to": [16, 8, 16],
                        "faces": {
                          "down": {"texture": "test:block/slab_side"},
                          "up": {"texture": "test:block/slab_side", "uv": [1, 2, 9, 10]},
                          "north": {"texture": "test:block/slab_side"},
                          "south": {"texture": "test:block/slab_side"},
                          "east": {"texture": "test:block/slab_side"},
                          "west": {"texture": "test:block/slab_side"}
                        }
                      }]
                    }
                    """, StandardCharsets.UTF_8);
            ModelResolver.BlockShape explicitUv = new ModelResolver(AssetIndex.of(List.of(root))).blockShape("test:block/uv_explicit");
            require(explicitUv != null && explicitUv.cuboids().get(0).faceUvs().containsKey("up")
                            && explicitUv.cuboids().get(0).faceUvs().get("up")[0] == 1
                            && explicitUv.cuboids().get(0).faceUvs().get("up")[3] == 10,
                    "explicit Java UV rectangle should be retained for its face");

            Files.writeString(blockModels.resolve("element_rotated.json"), """
                    {
                      "textures": { "particle": "test:block/slab_side" },
                      "elements": [{
                        "from": [4, 4, 4], "to": [12, 12, 12],
                        "rotation": { "origin": [8, 8, 8], "axis": "z", "angle": 22.5 },
                        "faces": {
                          "down": {"texture": "test:block/slab_side"},
                          "up": {"texture": "test:block/slab_side"},
                          "north": {"texture": "test:block/slab_side"},
                          "south": {"texture": "test:block/slab_side"},
                          "east": {"texture": "test:block/slab_side"},
                          "west": {"texture": "test:block/slab_side"}
                        }
                      }]
                    }
                    """, StandardCharsets.UTF_8);
            ModelResolver.BlockShape elementRotated = new ModelResolver(AssetIndex.of(List.of(root))).blockShape("test:block/element_rotated");
            require(elementRotated != null && elementRotated.cuboids().get(0).rotated()
                            && "z".equals(elementRotated.cuboids().get(0).rotation().axis()),
                    "single-axis Java element rotation should be parsed");
            Files.writeString(blockModels.resolve("element_rescaled.json"), """
                    {
                      "textures": { "particle": "test:block/slab_side" },
                      "elements": [{
                        "from": [4, 4, 4], "to": [12, 12, 12],
                        "rotation": { "origin": [8, 8, 8], "axis": "z", "angle": 22.5, "rescale": true },
                        "faces": {
                          "down": {"texture": "test:block/slab_side"},
                          "up": {"texture": "test:block/slab_side"},
                          "north": {"texture": "test:block/slab_side"},
                          "south": {"texture": "test:block/slab_side"},
                          "east": {"texture": "test:block/slab_side"},
                          "west": {"texture": "test:block/slab_side"}
                        }
                      }]
                    }
                    """, StandardCharsets.UTF_8);
            ModelResolver.BlockShape elementRescaled = new ModelResolver(AssetIndex.of(List.of(root))).blockShape("test:block/element_rescaled");
            require(elementRescaled != null && elementRescaled.cuboids().get(0).rotation().rescale(),
                    "Java element rescale flag should be parsed and retained");
            require(elementRescaled.from()[0] < elementRotated.from()[0]
                            && elementRescaled.to()[0] > elementRotated.to()[0],
                    "rescale=true should expand transformed geometry bounds");
            require(elementRotated.from()[0] < 4 && elementRotated.to()[0] > 12,
                    "rotated element bounds should include the transformed corners");
            PackWriter geometryWriter = new PackWriter(new Images(AssetIndex.of(List.of(root))));
            PackWriter.BlockLook slabLook = new PackWriter.BlockLook(halfSlab, 0, 0, 0, 1.5f);
            Path geometryPack = root.resolve("out/geometry.mcpack");
            Path geometryMappings = root.resolve("out/geometry-mappings");
            geometryWriter.write(geometryPack, geometryMappings, List.of(),
                    List.of(new PackWriter.BlockSlot("minecraft:note_block",
                            "instrument=harp,note=0,powered=false", slabLook)),
                    "00000000-0000-0000-0000-000000000003",
                    "00000000-0000-0000-0000-000000000004", "", 0);
            try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(geometryPack.toFile())) {
                require(zip.stream().anyMatch(entry -> entry.getName().startsWith("models/blocks/citizen_")
                                && entry.getName().endsWith(".geo.json")),
                        "partial block geometry must be written into the Bedrock resource pack");
            }
            PackWriter explicitUvWriter = new PackWriter(new Images(AssetIndex.of(List.of(root))));
            explicitUvWriter.write(root.resolve("out/explicit-uv.mcpack"), root.resolve("out/explicit-uv-mappings"), List.of(),
                    List.of(new PackWriter.BlockSlot("minecraft:note_block",
                            "instrument=harp,note=5,powered=false",
                            new PackWriter.BlockLook(explicitUv, 0, 0, 0, 1.0f))),
                    "00000000-0000-0000-0000-000000000015",
                    "00000000-0000-0000-0000-000000000016", "", 0);
            try (java.util.zip.ZipFile explicitUvZip = new java.util.zip.ZipFile(root.resolve("out/explicit-uv.mcpack").toFile())) {
                String explicitGeometry = new String(explicitUvZip.getInputStream(explicitUvZip.stream()
                        .filter(entry -> entry.getName().startsWith("models/blocks/citizen_")
                                && entry.getName().endsWith(".geo.json"))
                        .findFirst().orElseThrow()).readAllBytes(), StandardCharsets.UTF_8);
                JsonObject explicitRoot = JsonParser.parseString(explicitGeometry).getAsJsonObject();
                JsonObject explicitUp = explicitRoot.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject()
                        .getAsJsonArray("bones").get(0).getAsJsonObject()
                        .getAsJsonArray("cubes").get(0).getAsJsonObject()
                        .getAsJsonObject("uv").getAsJsonObject("up");
                require(explicitUp.getAsJsonArray("uv").get(0).getAsDouble() == 1
                                && explicitUp.getAsJsonArray("uv").get(1).getAsDouble() == 2
                                && explicitUp.getAsJsonArray("uv_size").get(0).getAsDouble() == 8
                                && explicitUp.getAsJsonArray("uv_size").get(1).getAsDouble() == 8,
                        "explicit Java UV rectangle should be written unchanged to Bedrock geometry");
            }
            String blockMapping = Files.readString(geometryMappings.resolve("citizen_blocks.json"));
            require(blockMapping.contains("geometry.citizen.blocks."),
                    "Geyser block mapping must reference the generated partial geometry");
            PackWriter variedTextureWriter = new PackWriter(new Images(AssetIndex.of(List.of(root))));
            variedTextureWriter.write(root.resolve("out/varied.mcpack"), root.resolve("out/varied-mappings"), List.of(),
                    List.of(new PackWriter.BlockSlot("minecraft:note_block",
                            "instrument=harp,note=4,powered=false",
                            new PackWriter.BlockLook(differentCuboidTextures, 0, 0, 0, 1.0f))),
                    "00000000-0000-0000-0000-000000000013",
                    "00000000-0000-0000-0000-000000000014", "", 0);
            try (java.util.zip.ZipFile variedZip = new java.util.zip.ZipFile(root.resolve("out/varied.mcpack").toFile())) {
                String variedGeometry = new String(variedZip.getInputStream(variedZip.stream()
                        .filter(entry -> entry.getName().startsWith("models/blocks/citizen_")
                                && entry.getName().endsWith(".geo.json"))
                        .findFirst().orElseThrow()).readAllBytes(), StandardCharsets.UTF_8);
                require(variedGeometry.contains("citizen_cube_0_up")
                                && variedGeometry.contains("citizen_cube_1_up"),
                        "each geometry cuboid face should reference its own material instance");
            }
            String variedMapping = Files.readString(root.resolve("out/varied-mappings/citizen_blocks.json"));
            require(variedMapping.contains("citizen_cube_0_up")
                            && variedMapping.contains("citizen_cube_1_up"),
                    "block mappings should define all generated per-cuboid material instances");
            PackWriter uvWriter = new PackWriter(new Images(AssetIndex.of(List.of(root))));
            uvWriter.write(root.resolve("out/uv.mcpack"), root.resolve("out/uv-mappings"), List.of(),
                    List.of(new PackWriter.BlockSlot("minecraft:note_block",
                            "instrument=harp,note=1,powered=false",
                            new PackWriter.BlockLook(uvRotated, 0, 0, 0, 1.0f))),
                    "00000000-0000-0000-0000-000000000005",
                    "00000000-0000-0000-0000-000000000006", "", 0);
            try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(root.resolve("out/uv.mcpack").toFile())) {
                String geometryJson = new String(zip.getInputStream(zip.stream()
                        .filter(entry -> entry.getName().startsWith("models/blocks/citizen_")
                                && entry.getName().endsWith(".geo.json"))
                        .findFirst().orElseThrow()).readAllBytes(), StandardCharsets.UTF_8);
                require(geometryJson.contains("\"uv_rotation\": 90"),
                        "Bedrock geometry must contain the converted face UV rotation");

            PackWriter rotatedWriter = new PackWriter(new Images(AssetIndex.of(List.of(root))));
            rotatedWriter.write(root.resolve("out/rotated.mcpack"), root.resolve("out/rotated-mappings"), List.of(),
                    List.of(new PackWriter.BlockSlot("minecraft:note_block",
                            "instrument=harp,note=2,powered=false",
                            new PackWriter.BlockLook(elementRotated, 0, 0, 0, 1.0f))),
                    "00000000-0000-0000-0000-000000000009",
                    "00000000-0000-0000-0000-000000000010", "", 0);
            try (java.util.zip.ZipFile rotatedZip = new java.util.zip.ZipFile(root.resolve("out/rotated.mcpack").toFile())) {
                String rotatedJson = new String(rotatedZip.getInputStream(rotatedZip.stream()
                        .filter(entry -> entry.getName().startsWith("models/blocks/citizen_")
                                && entry.getName().endsWith(".geo.json"))
                        .findFirst().orElseThrow()).readAllBytes(), StandardCharsets.UTF_8);
                require(rotatedJson.contains("\"pivot\"") && rotatedJson.contains("\"rotation\"")
                                && rotatedJson.contains("22.5"),
                        "Bedrock geometry must retain the rotated element pivot and angle; generated JSON: " + rotatedJson);
            PackWriter rescaledWriter = new PackWriter(new Images(AssetIndex.of(List.of(root))));
            rescaledWriter.write(root.resolve("out/rescaled.mcpack"), root.resolve("out/rescaled-mappings"), List.of(),
                    List.of(new PackWriter.BlockSlot("minecraft:note_block",
                            "instrument=harp,note=3,powered=false",
                            new PackWriter.BlockLook(elementRescaled, 0, 0, 0, 1.0f))),
                    "00000000-0000-0000-0000-000000000011",
                    "00000000-0000-0000-0000-000000000012", "", 0);
            try (java.util.zip.ZipFile rescaledZip = new java.util.zip.ZipFile(root.resolve("out/rescaled.mcpack").toFile())) {
                String rescaledJson = new String(rescaledZip.getInputStream(rescaledZip.stream()
                        .filter(entry -> entry.getName().startsWith("models/blocks/citizen_")
                                && entry.getName().endsWith(".geo.json"))
                        .findFirst().orElseThrow()).readAllBytes(), StandardCharsets.UTF_8);
                require(rescaledJson.contains("\"size\"") && rescaledJson.contains("\"rotation\""),
                        "rescaled Java elements must export adjusted dimensions and rotation to Bedrock");
            }
            }
            }

            Images.Animation animation = new Images(AssetIndex.of(List.of(root))).animation("test:animated");
            require(animation != null && animation.ticksPerFrame() == 1, "animation frame-time GCD should be retained");
            require(animation.frames().equals(List.of(0, 0, 1, 1, 1)), "variable Java frame times should expand to Bedrock flipbook frames");
            require(animation.sheet().getHeight() == 32, "animated sheet must retain all source frames");

            AssetIndex soundAssets = AssetIndex.of(List.of(root));
            PackWriter soundWriter = new PackWriter(new Images(soundAssets));
            int copiedSounds = SoundPack.build(soundAssets, soundWriter);
            require(copiedSounds == 2, "sound converter should copy both Java sound variants");
            Path packFile = root.resolve("out/CitizenTextures.mcpack");
            Path mappings = root.resolve("out/mappings");
            soundWriter.write(packFile, mappings, List.of(), List.of(),
                    "00000000-0000-0000-0000-000000000001",
                    "00000000-0000-0000-0000-000000000002", "", 0);
            try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(packFile.toFile())) {
                require(zip.getEntry("sounds/citizenguilds/rift_spawn.ogg") != null, "Rift horn file must be included in the Bedrock pack");
                require(zip.getEntry("sounds/other/ambient.ogg") != null, "other mod sounds must also be included");
                var definition = zip.getInputStream(zip.getEntry("sounds/sound_definitions.json")).readAllBytes();
                String json = new String(definition, StandardCharsets.UTF_8);
                require(json.contains("citizenguilds:rift_spawn")
                                && json.contains("category") && json.contains("neutral"),
                        "Rift horn must be declared in the Bedrock neutral category to bypass the music slider");
                require(json.contains("other:ambient"),
                        "ordinary mod sound definitions must remain present");
            }

            // Any resource payload change (not only mapping JSON) must invalidate the pack cache.
            Path hashPack = root.resolve("out/hash.mcpack");
            Path hashMappings = root.resolve("out/hash-mappings");
            PackWriter firstWriter = new PackWriter(new Images(AssetIndex.of(List.of(root))));
            firstWriter.addFile("textures/citizen/hash_probe.png", new byte[]{1, 2, 3});
            PackWriter.Result firstHash = firstWriter.write(hashPack, hashMappings, List.of(), List.of(),
                    "00000000-0000-0000-0000-000000000007",
                    "00000000-0000-0000-0000-000000000008", "", 0);
            PackWriter secondWriter = new PackWriter(new Images(AssetIndex.of(List.of(root))));
            secondWriter.addFile("textures/citizen/hash_probe.png", new byte[]{1, 2, 4});
            PackWriter.Result secondHash = secondWriter.write(hashPack, hashMappings, List.of(), List.of(),
                    "00000000-0000-0000-0000-000000000007",
                    "00000000-0000-0000-0000-000000000008", firstHash.hash(), firstHash.version());
            require(secondHash.changed() && !secondHash.hash().equals(firstHash.hash())
                            && secondHash.version() == firstHash.version() + 1,
                    "a texture-only change must update the resource pack hash and version");

            System.out.println("CitizenBedrock ModelResolverSelfTest: OK");
        } finally {
            try (var paths = Files.walk(root)) {
                paths.sorted(java.util.Comparator.reverseOrder()).forEach(path -> {
                    try {
                        Files.deleteIfExists(path);
                    } catch (Exception ignored) {
                    }
                });
            }
        }
    }

    private static Path texturesPath(Path root, String texture) throws Exception {
        Path folder = root.resolve("test/textures/block");
        Files.createDirectories(folder);
        return folder.resolve(texture + ".png");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
