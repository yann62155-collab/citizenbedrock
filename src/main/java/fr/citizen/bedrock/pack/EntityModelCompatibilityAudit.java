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
        List<String> animationPaths = new ArrayList<>();
        List<String> texturePaths = new ArrayList<>();
        for (String assetPath : assets.paths()) {
            String lowerAsset = assetPath.toLowerCase(Locale.ROOT);
            if (lowerAsset.contains("/animations/") && lowerAsset.endsWith(".json")) animationPaths.add(assetPath);
            if (lowerAsset.contains("/textures/") && (lowerAsset.endsWith(".png") || lowerAsset.endsWith(".tga"))) texturePaths.add(assetPath);
        }
        animations = animationPaths.size();

        for (String path : assets.paths()) {
            String lower = path.toLowerCase(Locale.ROOT);
            if (!lower.contains("/geo/") || !lower.endsWith(".json")) continue;

            JsonObject source = assets.json(path);
            if (source == null || !source.has("minecraft:geometry")) continue;

            String relative = path.substring("assets/".length());
            int slash = relative.indexOf('/');
            String namespace = slash > 0 ? relative.substring(0, slash) : "unknown";
            String file = relative.substring(relative.lastIndexOf('/') + 1);
            String identifiers = geometryIdentifiers(source);
            String key = (namespace + ":" + file + " " + identifiers).toLowerCase(Locale.ROOT);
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
            entry.addProperty("geometry_identifiers", identifiers);
            entry.addProperty("mutant_candidate", mutant);
            String stem = file.toLowerCase(Locale.ROOT).replace(".geo.json", "").replace(".json", "");
            String assetToken = identifierToken(identifiers);
            if (assetToken.isBlank()) assetToken = speciesToken(stem);
            List<String> matchedAnimations = matchingAssets(animationPaths, namespace, stem);
            if (matchedAnimations.isEmpty()) matchedAnimations = matchingAssets(animationPaths, namespace, assetToken);
            List<String> matchedTextures = matchingAssets(texturePaths, namespace, stem);
            if (matchedTextures.isEmpty()) {
                // Les textures GeckoLib ont souvent un nom d'espèce, mais pas toujours le même dossier que la géométrie.
                matchedTextures = matchingAssets(texturePaths, namespace, assetToken);
            }
            entry.addProperty("animal_candidate", animal);
            entry.add("animation_candidates", GSON.toJsonTree(matchedAnimations));
            entry.add("texture_candidates", GSON.toJsonTree(matchedTextures));
            entry.addProperty("animation_match_count", matchedAnimations.size());
            entry.addProperty("texture_match_count", matchedTextures.size());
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
        report.addProperty("geometry_with_animation_candidates", geometries.stream().filter(g -> g.get("animation_match_count").getAsInt() > 0).count());
        report.addProperty("geometry_with_texture_candidates", geometries.stream().filter(g -> g.get("texture_match_count").getAsInt() > 0).count());
        report.addProperty("matching_method", "same namespace and filename stem; species-token fallback for textures");
        report.add("candidates", GSON.toJsonTree(geometries));

        Path output = root.resolve("pack").resolve("entity-model-compatibility.json");
        Files.createDirectories(output.getParent());
        Files.writeString(output, GSON.toJson(report), StandardCharsets.UTF_8);
        return new Summary(geometries.size(), animations, mutants, animals);
    }

    private static String geometryIdentifiers(JsonObject source) {
        StringBuilder ids = new StringBuilder();
        if (!source.has("minecraft:geometry") || !source.get("minecraft:geometry").isJsonArray()) return "";
        for (var element : source.getAsJsonArray("minecraft:geometry")) {
            if (!element.isJsonObject()) continue;
            JsonObject geometry = element.getAsJsonObject();
            if (!geometry.has("description") || !geometry.get("description").isJsonObject()) continue;
            JsonObject description = geometry.getAsJsonObject("description");
            if (description.has("identifier")) {
                if (!ids.isEmpty()) ids.append(' ');
                ids.append(description.get("identifier").getAsString());
            }
        }
        return ids.toString();
    }

    private static List<String> matchingAssets(List<String> candidates, String namespace, String token) {
        if (token == null || token.isBlank()) return List.of();
        String nsPrefix = "assets/" + namespace + "/";
        String needle = token.toLowerCase(Locale.ROOT);
        return candidates.stream()
                .filter(p -> p.startsWith(nsPrefix))
                .filter(p -> p.toLowerCase(Locale.ROOT).contains(needle))
                .limit(32)
                .toList();
    }

    private static String identifierToken(String identifiers) {
        if (identifiers == null || identifiers.isBlank()) return "";
        String[] ids = identifiers.toLowerCase(Locale.ROOT).split("\\s+");
        for (String id : ids) {
            int dot = id.lastIndexOf('.');
            String token = dot >= 0 ? id.substring(dot + 1) : id;
            if (!token.isBlank()) return token;
        }
        return "";
    }

    private static String speciesToken(String stem) {
        String normalized = stem.replace("_geo", "").replace("_geometry", "");
        String[] parts = normalized.split("[_\\-.]");
        return parts.length == 0 ? normalized : parts[parts.length - 1];
    }

    private static boolean containsAny(String value, String... tokens) {
        for (String token : tokens) if (value.contains(token)) return true;
        return false;
    }
}
