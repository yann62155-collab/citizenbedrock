package fr.citizen.bedrock.pack;

import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.ZipFile;

/** Verifies GeckoLib geometry, PNG texture and animation assets are packaged. */
public final class GeckoLibEntityPackSelfTest {
    private GeckoLibEntityPackSelfTest() {
    }

    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("citizenbedrock-geckolib-pack");
        try {
            Path assetsRoot = root.resolve("assets");
            Path geo = assetsRoot.resolve("sample/geo/elephant.geo.json");
            Path animation = assetsRoot.resolve("sample/animations/elephant.animation.json");
            Path texture = assetsRoot.resolve("sample/textures/entity/elephant.png");
            Files.createDirectories(geo.getParent());
            Files.createDirectories(animation.getParent());
            Files.createDirectories(texture.getParent());
            Files.writeString(geo, """
                    {
                      "format_version": "1.12.0",
                      "minecraft:geometry": [{
                        "description": {
                          "identifier": "geometry.elephant",
                          "texture_width": 64,
                          "texture_height": 64
                        },
                        "bones": []
                      }]
                    }
                    """);
            Files.writeString(animation, """
                    {
                      "format_version": "1.8.0",
                      "animations": {
                        "animation.elephant.idle": {
                          "loop": true,
                          "animation_length": 1.0,
                          "bones": {}
                        }
                      }
                    }
                    """);
            ImageIO.write(new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB), "png", texture.toFile());

            AssetIndex assets = AssetIndex.of(List.of(assetsRoot));
            Images images = new Images(assets);
            PackWriter writer = new PackWriter(images);
            GeckoLibEntityPack.Result result = GeckoLibEntityPack.build(assets, writer, root);
            if (result.geometries() != 1 || result.textures() != 1 || result.animations() != 1) {
                throw new AssertionError("Unexpected conversion result: " + result);
            }
            Path pack = root.resolve("CitizenTextures.mcpack");
            writer.write(pack, root.resolve("mappings"), List.of(), List.of(),
                    "00000000-0000-0000-0000-000000000001",
                    "00000000-0000-0000-0000-000000000002", "", 0);
            try (ZipFile zip = new ZipFile(pack.toFile())) {
                if (zip.getEntry("models/entity/citizen/generated/sample_elephant.geo.json") == null
                        || zip.getEntry("textures/citizen/entities/sample_elephant.png") == null
                        || zip.getEntry("animations/citizen/generated/sample_elephant_elephant.animation.animation.json") == null) {
                    throw new AssertionError("Generated Bedrock entity assets are missing from the pack.");
                }
            }
            String report = Files.readString(root.resolve("pack/entity-pack-conversion.json"));
            if (!report.contains("NOT_REGISTERED") || !report.contains("sample_elephant")) {
                throw new AssertionError("Conversion report must identify the packaged entity and missing Geyser registration.");
            }
        } finally {
            try (var walk = Files.walk(root)) {
                walk.sorted(java.util.Comparator.reverseOrder()).forEach(p -> {
                    try { Files.deleteIfExists(p); } catch (java.io.IOException ignored) { }
                });
            }
        }
    }
}
