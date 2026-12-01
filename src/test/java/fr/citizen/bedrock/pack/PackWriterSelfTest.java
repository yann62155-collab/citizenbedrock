package fr.citizen.bedrock.pack;

import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.zip.ZipFile;

/** Regression test for modded inventory icons, names, stack sizes and resource-pack versioning. */
public final class PackWriterSelfTest {
    private PackWriterSelfTest() {}

    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("citizenbedrock-pack-test");
        try {
            Path pack = root.resolve("packs/CitizenTextures.mcpack");
            Path mappings = root.resolve("custom_mappings");
            BufferedImage icon = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
            icon.setRGB(4, 4, 0xFFFFAA22);

            PackWriter.ItemEntry item = new PackWriter.ItemEntry(
                    "minecraft:paper", 1_270_123, "citizen:citizen_test_relic",
                    "Relique de test", 16, 64, false, icon);
            PackWriter writer = new PackWriter(new Images(AssetIndex.of(List.of(root))));
            PackWriter.Result first = writer.write(pack, mappings, List.of(item), List.of(),
                    UUID.randomUUID().toString(), UUID.randomUUID().toString(), "", 0);

            require(first.changed() && first.items() == 1, "one modded item should be written to the pack");
            String itemJson = Files.readString(mappings.resolve("citizen_items.json"), StandardCharsets.UTF_8);
            require(itemJson.contains("custom_model_data") && itemJson.contains("1270123"),
                    "Geyser item mapping should preserve the custom model data");
            require(itemJson.contains("Relique de test") && itemJson.contains("citizen:citizen_test_relic"),
                    "Geyser item mapping should preserve the Bedrock identifier and display name");
            require(itemJson.contains("minecraft:max_stack_size") && itemJson.contains("16"),
                    "custom maximum stack size should be represented");
            try (ZipFile zip = new ZipFile(pack.toFile())) {
                require(zip.getEntry("textures/citizen/items/citizen_test_relic.png") != null,
                        "the item icon should be included in the mcpack");
                require(zip.getEntry("manifest.json") != null, "the resource pack manifest should be present");
            }

            // Same mapping, different pixels: resource hash/version must still change.
            BufferedImage changedIcon = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
            changedIcon.setRGB(4, 4, 0xFF22AAFF);
            PackWriter.ItemEntry changedItem = new PackWriter.ItemEntry(
                    "minecraft:paper", 1_270_123, "citizen:citizen_test_relic",
                    "Relique de test", 16, 64, false, changedIcon);
            PackWriter secondWriter = new PackWriter(new Images(AssetIndex.of(List.of(root))));
            PackWriter.Result second = secondWriter.write(pack, mappings, List.of(changedItem), List.of(),
                    readUuid(pack, "header"), readUuid(pack, "module"), first.hash(), first.version());
            require(second.changed() && second.version() == first.version() + 1,
                    "changing an item texture alone must bump the resource-pack version");
        } finally {
            try (var walk = Files.walk(root)) {
                walk.sorted(java.util.Comparator.reverseOrder()).forEach(p -> {
                    try { Files.deleteIfExists(p); } catch (Exception ignored) {}
                });
            }
        }
    }

    private static String readUuid(Path pack, String key) throws Exception {
        try (ZipFile zip = new ZipFile(pack.toFile());
             var in = zip.getInputStream(zip.getEntry("manifest.json"))) {
            var json = com.google.gson.JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8))
                    .getAsJsonObject().getAsJsonObject("header");
            if ("module".equals(key)) {
                try (ZipFile z = new ZipFile(pack.toFile());
                     var moduleIn = z.getInputStream(z.getEntry("manifest.json"))) {
                    var modules = com.google.gson.JsonParser.parseString(new String(moduleIn.readAllBytes(), StandardCharsets.UTF_8))
                            .getAsJsonObject().getAsJsonArray("modules");
                    return modules.get(0).getAsJsonObject().get("uuid").getAsString();
                }
            }
            return json.get("uuid").getAsString();
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
        System.out.println("[CitizenBedrock] OK: " + message);
    }
}
