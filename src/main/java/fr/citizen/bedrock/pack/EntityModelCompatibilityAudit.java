package fr.citizen.bedrock.pack;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Inventorie les modèles d'entités GeckoLib disponibles dans les mods.
 * Le rapport distingue les ressources candidates des modèles réellement convertis :
 * leur présence seule ne garantit pas qu'un client Bedrock puisse les afficher.
 */
public final class EntityModelCompatibilityAudit {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private EntityModelCompatibilityAudit() {
    }

    public record Summary(int geometryFiles, int animationFiles, int mutantCandidates, int animalCandidates) {
        public String compact() {
            return geometryFiles + " géométries, " + animationFiles + " animations, "
                    + mutantCandidates + " modèles mutants candidats, " + animalCandidates + " modèles animaux candidats";
        }
    }

    public static Summary write(Path root, AssetIndex assets) throws IOException {
        List<JsonObject> geometries = new ArrayList<>();
        int animations = 0;
        int mutants = 0;
        int animals = 0;

        for (String path : assets.paths()) {
            String lower = path.toLowerCase(Locale.ROOT);
            if (lower.contains("/animations/") && lower.endsWith(".json")) animations++;
            if (!lower.contains("/geo/") || !lower.endsWith(".json")) continue;

            JsonObject source = assets.json(path);
            if (source == null || !source.has("minecraft:geometry")) continue;

            String relative = path.substring("assets/".length());
            int slash = relative.indexOf('/');
            String namespace = slash > 0 ? relative.substring(0, slash) : "unknown";
            String file = relative.substring(relative.lastIndexOf('/') + 1);
            String key = (namespace + ":" + file).toLowerCase(Locale.ROOT);
            boolean mutant = key.contains("mutant") || namespace.contains("mutant");
            boolean animal = containsAny(key, "elephant", "mammoth", "giraffe", "hippo", "lion", "tiger",
                    "leopard", "panther", "bear", "bison", "buffalo", "beaver", "raccoon", "badger",
                    "deer", "antelope", "gazelle", "ostrich", "emu", "flamingo", "crane", "stork",
                    "shark", "whale", "orca", "moanimals", "livingthings", "wildernature");
            if (mutant) mutants++;
            if (animal) animals++;

            JsonObject entry = new JsonObject();
            entry.addProperty("asset", path);
            entry.addProperty("namespace", namespace);
            entry.addProperty("file", file);
            entry.addProperty("mutant_candidate", mutant);
            entry.addProperty("animal_candidate", animal);
            entry.addProperty("bedrock_conversion", "NOT_CONVERTED");
            geometries.add(entry);
        }

        JsonObject report = new JsonObject();
        report.addProperty("status", "ASSET_INVENTORY_ONLY_NOT_BEDROCK_MODEL_SUPPORT");
        report.addProperty("geometry_files", geometries.size());
        report.addProperty("animation_files", animations);
        report.addProperty("mutant_model_candidates", mutants);
        report.addProperty("animal_model_candidates", animals);
        report.addProperty("source_format", "GeckoLib geometry JSON (minecraft:geometry)");
        report.addProperty("target_format", "Bedrock resource-pack entity geometry and client entity definitions");
        report.addProperty("conversion_status", "No entity geometry is claimed converted by this audit");
        report.add("candidates", GSON.toJsonTree(geometries));

        Path output = root.resolve("pack").resolve("entity-model-compatibility.json");
        Files.createDirectories(output.getParent());
        Files.writeString(output, GSON.toJson(report), StandardCharsets.UTF_8);
        return new Summary(geometries.size(), animations, mutants, animals);
    }

    private static boolean containsAny(String value, String... tokens) {
        for (String token : tokens) if (value.contains(token)) return true;
        return false;
    }
}
