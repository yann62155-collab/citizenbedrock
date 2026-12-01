package fr.citizen.bedrock.pack;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.neoforged.fml.ModList;
import net.neoforged.neoforgespi.language.IModFileInfo;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

/**
 * Builds a detailed, conservative inventory of Java data-pack biomes.
 *
 * Stock Geyser currently has no public custom-biome registration API. Unknown Java biome
 * IDs therefore fall back to a dimension-appropriate vanilla biome. This audit preserves
 * the Java biome definitions and proposes a visual vanilla profile without claiming that
 * profile is applied to Bedrock.
 */
public final class BiomeCompatibilityAudit {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private record BiomeSource(String id, String namespace, JsonObject definition) {
    }

    private record Profile(String id, String confidence, String reason) {
    }

    private BiomeCompatibilityAudit() {
    }

    public static int write(Path root) throws IOException {
        Map<String, BiomeSource> biomes = new TreeMap<>();
        Map<String, Integer> duplicateDefinitions = new TreeMap<>();
        int unreadable = 0;

        for (IModFileInfo info : ModList.get().getModFiles()) {
            try {
                Path data = info.getFile().findResource("data");
                if (data == null || !Files.isDirectory(data)) continue;
                try (Stream<Path> walk = Files.walk(data)) {
                    for (Path file : walk.filter(Files::isRegularFile).toList()) {
                        String relative = data.relativize(file).toString().replace('\\', '/');
                        String[] parts = relative.split("/", 2);
                        if (parts.length != 2 || !parts[1].startsWith("worldgen/biome/") || !parts[1].endsWith(".json")) continue;

                        String path = parts[1].substring("worldgen/biome/".length());
                        String id = parts[0] + ":" + path.substring(0, path.length() - ".json".length());
                        try {
                            JsonElement parsed = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), JsonElement.class);
                            if (parsed == null || !parsed.isJsonObject()) {
                                unreadable++;
                                continue;
                            }
                            if (biomes.containsKey(id)) duplicateDefinitions.merge(id, 1, Integer::sum);
                            biomes.put(id, new BiomeSource(id, parts[0], parsed.getAsJsonObject()));
                        } catch (Exception ignored) {
                            unreadable++;
                        }
                    }
                }
            } catch (RuntimeException | IOException ignored) {
                // One broken mod file must not prevent the pack from starting.
            }
        }

        JsonObject report = new JsonObject();
        report.addProperty("generated_at_utc", Instant.now().toString());
        report.addProperty("status", "INVENTORIED_ONLY_STOCK_GEYSER_CUSTOM_BIOME_REGISTRATION_NOT_AVAILABLE");
        report.addProperty("count", biomes.size());
        report.addProperty("unreadable_definitions", unreadable);
        report.addProperty("duplicate_resource_ids", duplicateDefinitions.size());
        report.addProperty("scope", "Java worldgen/biome JSON definitions found in loaded mod files");
        report.addProperty("official_geyser_custom_biome_registration", false);
        report.addProperty("official_geyser_unknown_biome_behavior",
                "Unknown Java biome identifiers fall back to a vanilla biome chosen from the current dimension; this does not preserve per-biome colors.");
        report.addProperty("important", "recommended_vanilla_profile is a diagnostic suggestion only. It is not installed or applied to chunks, because stock Geyser does not expose a supported custom-biome mapping API.");

        JsonArray definitions = new JsonArray();
        JsonArray experimentalMappings = new JsonArray();
        for (BiomeSource source : biomes.values()) {
            JsonObject biome = source.definition();
            JsonObject entry = new JsonObject();
            entry.addProperty("java_id", source.id());
            entry.addProperty("namespace", source.namespace());
            copyPrimitive(biome, entry, "temperature");
            copyPrimitive(biome, entry, "downfall");
            copyPrimitive(biome, entry, "has_precipitation");
            copyPrimitive(biome, entry, "precipitation");
            JsonObject effects = biome.has("effects") && biome.get("effects").isJsonObject()
                    ? biome.getAsJsonObject("effects") : new JsonObject();
            if (!effects.isEmpty()) {
                JsonObject visual = new JsonObject();
                for (String key : new String[]{"water_color", "water_fog_color", "fog_color", "sky_color",
                        "foliage_color", "grass_color", "dry_foliage_color", "grass_color_modifier"}) {
                    copyPrimitive(effects, visual, key);
                }
                if (!visual.isEmpty()) entry.add("java_effect_colors", visual);
                if (effects.has("mood_sound")) entry.add("mood_sound", effects.get("mood_sound").deepCopy());
                if (effects.has("additions_sound")) entry.add("additions_sound", effects.get("additions_sound").deepCopy());
                if (effects.has("music")) entry.add("music", effects.get("music").deepCopy());
                if (effects.has("particle")) entry.add("particle", effects.get("particle").deepCopy());
            }

            boolean vanillaIdentifier = "minecraft".equals(source.namespace());
            Profile profile = vanillaIdentifier
                    ? new Profile(source.id(), "native", "Identifiant vanilla reconnu par Geyser ; les effets personnalisés de Terralith ne sont pas garantis")
                    : recommend(source.id(), biome);
            entry.addProperty("geyser_identifier_known_as_vanilla", vanillaIdentifier);
            entry.addProperty("recommended_vanilla_visual_profile", profile.id());
            entry.addProperty("recommendation_confidence", profile.confidence());
            entry.addProperty("recommendation_reason", profile.reason());
            entry.addProperty("custom_bedrock_mapping_applied", false);
            entry.addProperty("current_geyser_translation",
                    vanillaIdentifier ? "identifiant vanilla transmis au mapping Bedrock standard"
                            : "identifiant inconnu : repli Geyser selon dimension (Overworld=ocean, Nether=nether_wastes, End=the_end)");
            definitions.add(entry);

            JsonObject mapping = new JsonObject();
            mapping.addProperty("java_id", source.id());
            mapping.addProperty("suggested_bedrock_visual_profile", profile.id());
            mapping.addProperty("confidence", profile.confidence());
            experimentalMappings.add(mapping);
        }
        report.add("biomes", definitions);
        report.add("duplicate_resource_ids", toJsonObject(duplicateDefinitions));
        report.add("vanilla_profile_suggestions", experimentalMappings);

        JsonArray limitations = new JsonArray();
        limitations.add("La génération et le biome Java restent inchangés côté serveur.");
        limitations.add("Les identifiants de biomes personnalisés ne peuvent pas être enregistrés comme nouveaux biomes Bedrock par le Geyser officiel vérifié.");
        limitations.add("Un pack de ressources Bedrock seul ne peut pas cibler de façon fiable les couleurs d'un identifiant de biome Java inconnu.");
        limitations.add("Les suggestions de profils vanilla ne modifient pas les chunks : elles servent à préparer une stratégie de compatibilité et à vérifier les biomes en jeu.");
        report.add("known_limitations", limitations);

        Path output = root.resolve("pack").resolve("biome-compatibility.json");
        Files.createDirectories(output.getParent());
        Files.writeString(output, GSON.toJson(report), StandardCharsets.UTF_8);
        return biomes.size();
    }

    private static void copyPrimitive(JsonObject source, JsonObject target, String key) {
        if (source.has(key) && source.get(key).isJsonPrimitive()) {
            target.add(key, source.get(key).deepCopy());
        }
    }

    private static JsonObject toJsonObject(Map<String, Integer> values) {
        JsonObject object = new JsonObject();
        values.forEach(object::addProperty);
        return object;
    }

    private static Profile recommend(String rawId, JsonObject definition) {
        String id = rawId.toLowerCase(Locale.ROOT);
        String path = id.substring(id.indexOf(':') + 1);
        double temperature = number(definition, "temperature", 0.8);
        double downfall = number(definition, "downfall", 0.4);

        if (contains(path, "nether", "crimson", "warped", "soul_sand", "basalt", "wastes")) {
            if (contains(path, "crimson")) return new Profile("minecraft:crimson_forest", "high", "Nom du biome Nether");
            if (contains(path, "warped")) return new Profile("minecraft:warped_forest", "high", "Nom du biome Nether");
            if (contains(path, "soul_sand")) return new Profile("minecraft:soul_sand_valley", "high", "Nom du biome Nether");
            if (contains(path, "basalt")) return new Profile("minecraft:basalt_deltas", "high", "Nom du biome Nether");
            return new Profile("minecraft:nether_wastes", "high", "Nom du biome Nether");
        }
        if (contains(path, "end", "ender", "void")) return new Profile("minecraft:the_end", "high", "Nom du biome de l'End");
        if (contains(path, "desert", "dune", "badlands", "mesa", "arid")) {
            return contains(path, "badlands", "mesa") ? new Profile("minecraft:badlands", "high", "Nom du biome aride")
                    : new Profile("minecraft:desert", "high", "Nom du biome aride");
        }
        if (contains(path, "snow", "frozen", "ice", "glacier", "tundra", "frost")) {
            return new Profile("minecraft:snowy_plains", "high", "Nom du biome froid ou enneigé");
        }
        if (contains(path, "jungle", "tropical", "rainforest")) return new Profile("minecraft:jungle", "high", "Nom du biome tropical");
        if (contains(path, "swamp", "marsh", "bog", "mangrove", "wetland")) {
            return contains(path, "mangrove") ? new Profile("minecraft:mangrove_swamp", "high", "Nom du marais à mangrove")
                    : new Profile("minecraft:swamp", "high", "Nom du biome marécageux");
        }
        if (contains(path, "ocean", "reef", "coral", "abyss", "sea")) {
            if (temperature < 0.2) return new Profile("minecraft:deep_frozen_ocean", "high", "Biome marin froid");
            if (temperature < 0.5) return new Profile("minecraft:cold_ocean", "high", "Biome marin frais");
            if (temperature > 1.2) return new Profile("minecraft:warm_ocean", "high", "Biome marin chaud");
            return new Profile("minecraft:ocean", "high", "Nom du biome marin");
        }
        if (contains(path, "savanna", "steppe")) return new Profile("minecraft:savanna", "high", "Nom du biome de savane");
        if (contains(path, "mountain", "peak", "alpine", "highland", "windswept")) {
            return new Profile("minecraft:windswept_hills", "high", "Nom du biome montagneux");
        }
        if (contains(path, "cave", "cavern", "underground")) {
            if (contains(path, "lush", "moss", "verdant")) return new Profile("minecraft:lush_caves", "high", "Nom de la grotte luxuriante");
            if (contains(path, "deep", "dark")) return new Profile("minecraft:deep_dark", "high", "Nom de la grotte profonde");
            return new Profile("minecraft:dripstone_caves", "medium", "Biome souterrain par défaut");
        }
        if (contains(path, "forest", "wood", "grove", "orchard")) return new Profile("minecraft:forest", "high", "Nom du biome forestier");
        if (contains(path, "plains", "meadow", "grassland", "prairie")) return new Profile("minecraft:plains", "high", "Nom du biome de plaine");

        if (temperature <= 0.15) return new Profile("minecraft:snowy_plains", "medium", "Température Java très basse");
        if (temperature >= 1.5 && downfall <= 0.1) return new Profile("minecraft:desert", "medium", "Biome très chaud et sec");
        if (temperature >= 0.8 && downfall >= 0.8) return new Profile("minecraft:jungle", "low", "Biome chaud et très humide");
        if (downfall >= 0.75) return new Profile("minecraft:forest", "low", "Biome humide sans catégorie explicite");
        return new Profile("minecraft:plains", "low", "Profil neutre par défaut");
    }

    private static boolean contains(String value, String... words) {
        for (String word : words) if (value.contains(word)) return true;
        return false;
    }

    private static double number(JsonObject object, String key, double fallback) {
        try {
            return object.has(key) && object.get(key).isJsonPrimitive() ? object.get(key).getAsDouble() : fallback;
        } catch (RuntimeException ignored) {
            return fallback;
        }
    }
}
