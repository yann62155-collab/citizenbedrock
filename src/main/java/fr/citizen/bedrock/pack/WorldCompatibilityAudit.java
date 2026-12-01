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
import java.util.ArrayList;
import java.util.List;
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
                          int configuredFeatures, int placedFeatures, int otherWorldgen) {
        public String compact() {
            return dimensions + " dimensions, " + biomes + " biomes, " + structures
                    + " structures, " + (configuredFeatures + placedFeatures) + " features";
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
        entries.put("configured_features", new TreeSet<>());
        entries.put("placed_features", new TreeSet<>());
        entries.put("noise_settings", new TreeSet<>());
        entries.put("density_functions", new TreeSet<>());
        entries.put("processor_lists", new TreeSet<>());
        entries.put("template_pools", new TreeSet<>());
        Map<String, Integer> filesByNamespace = new TreeMap<>();

        for (IModFileInfo info : ModList.get().getModFiles()) {
            try {
                Path data = info.getFile().findResource("data");
                if (data == null || !Files.isDirectory(data)) continue;
                try (Stream<Path> walk = Files.walk(data)) {
                    walk.filter(Files::isRegularFile).forEach(file -> {
                        String rel = data.relativize(file).toString().replace('\\\\', '/');
                        String[] parts = rel.split("/", 2);
                        if (parts.length != 2) return;
                        String namespace = parts[0];
                        String path = parts[1];
                        filesByNamespace.merge(namespace, 1, Integer::sum);
                        String id = namespace + ":" + path.substring(0, path.length() - (path.endsWith(".json") ? 5 : 0));
                        if (!path.endsWith(".json")) return;
                        if (path.startsWith("dimension/")) entries.get("dimensions").add(id);
                        else if (path.startsWith("dimension_type/")) entries.get("dimension_types").add(id);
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
        report.addProperty("scope", "Datapack JSON resources found inside loaded mod files");
        report.addProperty("status", "INVENTORY_ONLY_NOT_FULL_BEDROCK_COMPATIBILITY");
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
        JsonObject namespaces = new JsonObject();
        filesByNamespace.forEach(namespaces::addProperty);
        report.add("data_files_by_namespace", namespaces);

        JsonArray limitations = new JsonArray();
        limitations.add("Ce rapport inventorie les définitions Java ; il ne convertit pas leur génération de monde en format Bedrock.");
        limitations.add("Les biomes personnalisés, noise settings, density functions, structures et dimensions doivent être adaptés et testés séparément.");
        limitations.add("Les modèles de rendu, shaders, entités et comportements Java ne sont pas exécutés par un pack de ressources Bedrock.");
        report.add("known_limitations", limitations);

        Path output = root.resolve("pack").resolve("world-compatibility.json");
        Files.createDirectories(output.getParent());
        Files.writeString(output, GSON.toJson(report), StandardCharsets.UTF_8);

        return new Summary(entries.get("dimensions").size(), entries.get("dimension_types").size(),
                entries.get("biomes").size(), entries.get("structures").size(),
                entries.get("configured_features").size(), entries.get("placed_features").size(),
                entries.get("noise_settings").size() + entries.get("density_functions").size()
                        + entries.get("processor_lists").size() + entries.get("template_pools").size());
    }
}
