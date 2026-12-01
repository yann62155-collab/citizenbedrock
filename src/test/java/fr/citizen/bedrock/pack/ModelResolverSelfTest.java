package fr.citizen.bedrock.pack;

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
            Images.Animation animation = new Images(AssetIndex.of(List.of(root))).animation("test:animated");
            require(animation != null && animation.ticksPerFrame() == 1, "animation frame-time GCD should be retained");
            require(animation.frames().equals(List.of(0, 0, 1, 1, 1)), "variable Java frame times should expand to Bedrock flipbook frames");
            require(animation.sheet().getHeight() == 32, "animated sheet must retain all source frames");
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

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
