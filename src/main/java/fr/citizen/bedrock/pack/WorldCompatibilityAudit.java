package fr.citizen.bedrock.pack;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.neoforged.fml.ModList;
import net.neoforged.neoforgespi.language.IModFileInfo;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Stream;

/**
 * Inventories modded world-generation data for the Bedrock compatibility report.
 *
 * This is deliberately an audit, not a claim that Java dimension/world-generation
 * definitions can be executed by Bedrock. The report makes unsupported areas visible
 * instead of silently labelling every dimension as compatible.
 */
public final class WorldCompatibilityAudit {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    public record Summary(int dimensions, int dimensionTypes, int biomes, int structures,
                          int structureTemplates, int configuredFeatures, int placedFeatures, int otherWorldgen) {
        public String compact() {
            return dimensions + " dimensions, " + biomes + " biomes, " + structures
                    + " structures, " + structureTemplates + " templates, "
                    + (configuredFeatures + placedFeatures) + " features";
        }
    }

    private WorldCompatibilityAudit() {
    }

    public static Summary write(Path root) throws IOException {
        Map<String, TreeSet<String>> entries = new TreeMap<>();
        entries.put("dimensions", new TreeSet<>());
        entries.put("dimension_types", new TreeSet<>());
        entries.put("biomes", new TreeSet<>());
        entries.put("structures", new TreeSet<>());
        entries.put("structure_templates", new TreeSet<>());
        entries.put("configured_features", new TreeSet<>());
        entries.put("placed_features", new TreeSet<>());
        entries.put("noise_settings", new TreeSet<>());
        entries.put("density_functions", new TreeSet<>());
        entries.put("processor_lists", new TreeSet<>());
        entries.put("template_pools", new TreeSet<>());
        Map<String, Integer> filesByNamespace = new TreeMap<>();
        Map<String, JsonObject> dimensionDefinitions = new TreeMap<>();
        Map<String, JsonObject> dimensionTypeDefinitions = new TreeMap<>();

        for (IModFileInfo info : ModList.get().getModFiles()) {
            try {
                Path data = info.getFile().findResource("data");
                if (data == null || !Files.isDirectory(data)) continue;
                try (Stream<Path> walk = Files.walk(data)) {
                    walk.filter(Files::isRegularFile).forEach(file -> {
                        String rel = data.relativize(file).toString().replace('\\', '/');
                        String[] parts = rel.split("/", 2);
                        if (parts.length != 2) return;
                        String namespace = parts[0];
                        String path = parts[1];
                        filesByNamespace.merge(namespace, 1, Integer::sum);
                        String id = namespace + ":" + path.substring(0, path.lastIndexOf('.') >= 0 ? path.lastIndexOf('.') : path.length());
                        if ((path.startsWith("structure/") || path.startsWith("structures/"))
                                && (path.endsWith(".nbt") || path.endsWith(".snbt"))) {
                            entries.get("structure_templates").add(id);
                            return;
                        }
                        if (!path.endsWith(".json")) return;
                        if (path.startsWith("dimension/")) {
                            entries.get("dimensions").add(id);
                            try {
                                JsonObject definition = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), JsonObject.class);
                                if (definition != null) dimensionDefinitions.put(id, definition);
                            } catch (Exception ignoredJson) {
                                // Keep the ID in the inventory even if its JSON cannot be parsed.
                            }
                        } else if (path.startsWith("dimension_type/")) {
                            entries.get("dimension_types").add(id);
                            try {
                                JsonObject definition = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), JsonObject.class);
                                if (definition != null) dimensionTypeDefinitions.put(id, definition);
                            } catch (Exception ignoredJson) {
                                // Keep the ID in the inventory even if its JSON cannot be parsed.
                            }
                        }
                        else if (path.startsWith("worldgen/biome/")) entries.get("biomes").add(id);
                        else if (path.startsWith("worldgen/structure/")) entries.get("structures").add(id);
                        else if (path.startsWith("worldgen/configured_feature/")) entries.get("configured_features").add(id);
                        else if (path.startsWith("worldgen/placed_feature/")) entries.get("placed_features").add(id);
                        else if (path.startsWith("worldgen/noise_settings/")) entries.get("noise_settings").add(id);
                        else if (path.startsWith("worldgen/density_function/")) entries.get("density_functions").add(id);
                        else if (path.startsWith("worldgen/processor_list/")) entries.get("processor_lists").add(id);
                        else if (path.startsWith("worldgen/template_pool/")) entries.get("template_pools").add(id);
                    });
                }
            } catch (RuntimeException | IOException ignored) {
                // A broken mod resource must not prevent the Bedrock bridge from starting.
            }
        }

        JsonObject report = new JsonObject();
        report.addProperty("generated_at_utc", Instant.now().toString());
        report.addProperty("scope", "Worldgen JSON definitions and NBT structure templates found inside loaded mod files");
        report.addProperty("status", "JAVA_SERVER_GENERATION_INVENTORIED_BEDROCK_CHUNK_TRANSLATION_REQUIRED");
        report.addProperty("generation_architecture", "The Java server performs biome, feature, structure and dimension generation. Bedrock clients receive translated chunks through Geyser; the Bedrock resource pack does not generate a second world.");
        report.addProperty("java_server_generates_structures", true);
        report.addProperty("bedrock_client_generates_structures", false);
        report.addProperty("structure_templates_converted_to_mcstructure", false);
        JsonObject counts = new JsonObject();
        JsonObject resources = new JsonObject();
        for (Map.Entry<String, TreeSet<String>> entry : entries.entrySet()) {
            counts.addProperty(entry.getKey(), entry.getValue().size());
            JsonArray values = new JsonArray();
            entry.getValue().forEach(values::add);
            resources.add(entry.getKey(), values);
        }
        report.add("counts", counts);
        report.add("resources", resources);

        JsonArray dimensionDetails = new JsonArray();
        for (Map.Entry<String, JsonObject> entry : dimensionDefinitions.entrySet()) {
            JsonObject definition = entry.getValue();
            JsonObject detail = new JsonObject();
            detail.addProperty("id", entry.getKey());
            String type = definition.has("type") ? definition.get("type").getAsString() : "unknown";
            detail.addProperty("type", type);
            JsonObject generator = definition.has("generator") && definition.get("generator").isJsonObject()
                    ? definition.getAsJsonObject("generator") : new JsonObject();
            detail.addProperty("generator", generator.has("type") ? generator.get("type").getAsString() : "unknown");
            JsonObject biomeSource = generator.has("biome_source") && generator.get("biome_source").isJsonObject()
                    ? generator.getAsJsonObject("biome_source") : new JsonObject();
            if (biomeSource.has("type")) detail.addProperty("biome_source", biomeSource.get("type").getAsString());
            JsonObject typeDefinition = dimensionTypeDefinitions.get(type);
            if (typeDefinition != null && typeDefinition.has("min_y") && typeDefinition.has("height")) {
                int minY = typeDefinition.get("min_y").getAsInt();
                int height = typeDefinition.get("height").getAsInt();
                detail.addProperty("min_y", minY);
                detail.addProperty("height", height);
                detail.addProperty("bedrock_height_constraints_valid", minY % 16 == 0 && height % 16 == 0);
            } else {
                // Vanilla dimension types are built into Minecraft and are not shipped as mod datapack JSON.
                int minY = switch (type) {
                    case "minecraft:overworld" -> -64;
                    case "minecraft:the_nether", "minecraft:the_end" -> 0;
                    default -> Integer.MIN_VALUE;
                };
                int height = switch (type) {
                    case "minecraft:overworld" -> 384;
                    case "minecraft:the_nether", "minecraft:the_end" -> 256;
                    default -> -1;
                };
                if (minY != Integer.MIN_VALUE) {
                    detail.addProperty("min_y", minY);
                    detail.addProperty("height", height);
                    detail.addProperty("bedrock_height_constraints_valid", minY % 16 == 0 && height % 16 == 0);
                }
            }
            String skybox = "overworld";
            if ("minecraft:the_nether".equals(type)) skybox = "nether";
            else if ("minecraft:the_end".equals(type)) skybox = "end";
            else if (typeDefinition != null && typeDefinition.has("effects")) {
                String effects = typeDefinition.get("effects").getAsString();
                if ("minecraft:the_nether".equals(effects)) skybox = "nether";
                else if ("minecraft:the_end".equals(effects)) skybox = "end";
            }
            detail.addProperty("geyser_bedrock_dimension_fallback", skybox);
            detail.addProperty("world_generation_converted", false);
            dimensionDetails.add(detail);
        }
        report.add("dimension_details", dimensionDetails);

        JsonArray dimensionTypeDetails = new JsonArray();
        for (Map.Entry<String, JsonObject> entry : dimensionTypeDefinitions.entrySet()) {
            JsonObject source = entry.getValue();
            JsonObject detail = new JsonObject();
            detail.addProperty("id", entry.getKey());
            for (String key : new String[]{"min_y", "height", "logical_height", "effects", "ultrawarm", "natural", "has_skylight", "has_ceiling"}) {
                if (source.has(key)) detail.add(key, source.get(key));
            }
            if (source.has("min_y") && source.has("height")) {
                int minY = source.get("min_y").getAsInt();
                int height = source.get("height").getAsInt();
                detail.addProperty("geyser_height_constraints_valid", minY % 16 == 0 && height % 16 == 0);
            }
            dimensionTypeDetails.add(detail);
        }
        report.add("dimension_type_details", dimensionTypeDetails);

        JsonObject namespaces = new JsonObject();
        filesByNamespace.forEach(namespaces::addProperty);
        report.add("data_files_by_namespace", namespaces);

        JsonArray limitations = new JsonArray();
        limitations.add("La génération du monde reste exécutée par le serveur Java : les clients Bedrock reçoivent les chunks générés via Geyser. Une conversion des fichiers NBT en .mcstructure côté client n'est donc pas nécessaire pour voir les constructions générées.");
        limitations.add("La compatibilité visuelle dépend de la traduction Geyser des blocs et entités présents dans les chunks. Les identifiants sans équivalent Bedrock peuvent être remplacés ou mal rendus.");
        limitations.add("Les biomes personnalisés, dimensions, effets de ciel et éléments de génération propres aux mods doivent être validés en jeu via un client Bedrock.");
        limitations.add("Les modèles de rendu, shaders, entités et comportements Java ne sont pas exécutés par un pack de ressources Bedrock.");
        report.add("known_limitations", limitations);

        Path output = root.resolve("pack").resolve("world-compatibility.json");
        Files.createDirectories(output.getParent());
        Files.writeString(output, GSON.toJson(report), StandardCharsets.UTF_8);

        return new Summary(entries.get("dimensions").size(), entries.get("dimension_types").size(),
                entries.get("biomes").size(), entries.get("structures").size(), entries.get("structure_templates").size(),
                entries.get("configured_features").size(), entries.get("placed_features").size(),
                entries.get("noise_settings").size() + entries.get("density_functions").size()
                        + entries.get("processor_lists").size() + entries.get("template_pools").size());
    }
}
