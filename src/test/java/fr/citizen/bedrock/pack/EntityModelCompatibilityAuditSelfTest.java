package fr.citizen.bedrock.pack;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Regression test for entity geometry classification and related asset discovery. */
public final class EntityModelCompatibilityAuditSelfTest {
    private EntityModelCompatibilityAuditSelfTest() {
    }

    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("citizenbedrock-entity-audit");
        try {
            Path assetsRoot = root.resolve("assets");
            Path geo = assetsRoot.resolve("sample/geo/creature.geo.json");
            Path animations = assetsRoot.resolve("sample/animations/mutant_creeper.animation.json");
            Path texture = assetsRoot.resolve("sample/textures/entity/mutant_creeper.png");
            Files.createDirectories(geo.getParent());
            Files.createDirectories(animations.getParent());
            Files.createDirectories(texture.getParent());
            Files.writeString(geo, """
                    {
                      "minecraft:geometry": [{
                        "description": {
                          "identifier": "geometry.mutant_creeper",
                          "texture_width": 64,
                          "texture_height": 64
                        },
                        "bones": []
                      }]
                    }
                    """, StandardCharsets.UTF_8);
            Files.writeString(animations, "{ \"animations\": {} }", StandardCharsets.UTF_8);
            Files.write(texture, new byte[]{0});

            EntityModelCompatibilityAudit.Summary summary =
                    EntityModelCompatibilityAudit.write(root, AssetIndex.of(List.of(assetsRoot)));
            if (summary.geometryFiles() != 1 || summary.animationFiles() != 1
                    || summary.mutantCandidates() != 1) {
                throw new AssertionError("Unexpected audit summary: " + summary);
            }
            Path reportPath = root.resolve("pack/entity-model-compatibility.json");
            JsonObject report = JsonParser.parseString(Files.readString(reportPath)).getAsJsonObject();
            JsonObject candidate = report.getAsJsonArray("candidates").get(0).getAsJsonObject();
            if (!candidate.get("mutant_candidate").getAsBoolean()
                    || candidate.get("animation_match_count").getAsInt() != 1
                    || candidate.get("texture_match_count").getAsInt() != 1
                    || !candidate.get("geometry_identifiers").getAsString().contains("mutant_creeper")) {
                throw new AssertionError("Entity asset associations were not discovered: " + candidate);
            }
            if (!"NOT_CONVERTED".equals(candidate.get("bedrock_conversion").getAsString())) {
                throw new AssertionError("Audit must not claim an entity model conversion.");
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
