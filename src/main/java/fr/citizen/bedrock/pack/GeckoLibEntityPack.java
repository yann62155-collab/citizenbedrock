package fr.citizen.bedrock.pack;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Packages GeckoLib's Bedrock-shaped geometry/animation data and textures into the
 * generated pack. This is an asset conversion stage only: Geyser entity registration
 * is deliberately reported separately and is not implied by these files existing.
 */
public final class GeckoLibEntityPack {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private GeckoLibEntityPack() {
    }

    public record Result(int geometries, int textures, int animations, int skipped) {
        public String compact() {
            return geometries + " géométries, " + textures + " textures, " + animations
                    + " animations préparées (" + skipped + " ignorées)";
        }
    }

    public static Result build(AssetIndex assets, PackWriter writer, Path reportRoot) throws IOException {
        List<String> paths = assets.paths();
        List<String> animationPaths = paths.stream()
                .filter(p -> p.contains("/animations/") && p.endsWith(".json")).toList();
        List<String> texturePaths = paths.stream()
                .filter(p -> p.contains("/textures/") && p.toLowerCase(Locale.ROOT).endsWith(".png")).toList();
        JsonArray entries = new JsonArray();
        int geometries = 0, textures = 0, animations = 0, skipped = 0;

        for (String sourcePath : paths) {
            String lower = sourcePath.toLowerCase(Locale.ROOT);
            if (!lower.contains("/geo/") || !lower.endsWith(".json")) continue;
            JsonObject source = assets.json(sourcePath);
            if (source == null || !source.has("minecraft:geometry")
                    || !source.get("minecraft:geometry").isJsonArray()) {
                skipped++;
                continue;
            }
            String relative = sourcePath.substring("assets/".length());
            int slash = relative.indexOf('/');
            if (slash < 1) { skipped++; continue; }
            String namespace = relative.substring(0, slash);
            String filename = relative.substring(relative.lastIndexOf('/') + 1);
            String stem = filename.toLowerCase(Locale.ROOT).replace(".geo.json", "").replace(".json", "");
            String token = identifierToken(source);
            if (token.isBlank()) token = speciesToken(stem);
            String safe = sanitize(namespace + "_" + token);
            String geometryId = "geometry.citizen." + safe;

            JsonObject geometry = source.deepCopy();
            JsonArray geoArray = geometry.getAsJsonArray("minecraft:geometry");
            boolean renamed = false;
            for (var element : geoArray) {
                if (!element.isJsonObject()) continue;
                JsonObject geo = element.getAsJsonObject();
                if (!geo.has("description") || !geo.get("description").isJsonObject()) continue;
                geo.getAsJsonObject("description").addProperty("identifier", geometryId);
                renamed = true;
            }
            if (!renamed) { skipped++; continue; }
            String geometryOutput = "models/entity/citizen/generated/" + safe + ".geo.json";
            writer.addJson(geometryOutput, geometry);
            geometries++;

            String textureSource = choose(texturePaths, namespace, token, stem);
            String textureOutput = null;
            if (textureSource != null) {
                BufferedImage image = readPng(assets.read(textureSource));
                if (image != null) {
                    textureOutput = "textures/citizen/entities/" + safe + ".png";
                    writer.addFile(textureOutput, Images.png(image));
                    textures++;
                }
            }

            List<String> matched = matching(animationPaths, namespace, token, stem);
            JsonArray animationOutputs = new JsonArray();
            for (String animationSource : matched) {
                JsonObject animation = assets.json(animationSource);
                if (animation == null || !animation.has("animations") || !animation.get("animations").isJsonObject()) continue;
                String animationName = sanitize(animationSource.substring(animationSource.lastIndexOf('/') + 1)
                        .replace(".json", ""));
                String output = "animations/citizen/generated/" + safe + "_" + animationName + ".animation.json";
                writer.addJson(output, animation);
                animationOutputs.add(output);
                animations++;
            }

            JsonObject entry = new JsonObject();
            entry.addProperty("java_namespace", namespace);
            entry.addProperty("source_geometry", sourcePath);
            entry.addProperty("bedrock_geometry_identifier", geometryId);
            entry.addProperty("geometry_file", geometryOutput);
            if (textureSource != null) entry.addProperty("source_texture", textureSource);
            if (textureOutput != null) entry.addProperty("texture_file", textureOutput);
            entry.add("animation_files", animationOutputs);
            entry.addProperty("geyser_entity_mapping", "NOT_REGISTERED");
            entry.addProperty("rendering_status", textureOutput == null
                    ? "GEOMETRY_ONLY_MISSING_TEXTURE" : "ASSETS_PACKAGED_ENTITY_MAPPING_REQUIRED");
            entries.add(entry);
        }

        JsonObject report = new JsonObject();
        report.addProperty("status", "BEDROCK_ASSETS_PACKAGED_ENTITY_MAPPING_NOT_REGISTERED");
        report.addProperty("geometries_packaged", geometries);
        report.addProperty("textures_packaged", textures);
        report.addProperty("animations_packaged", animations);
        report.addProperty("geometries_skipped", skipped);
        report.addProperty("client_entity_definitions_created", 0);
        report.addProperty("geyser_entity_mappings_registered", 0);
        report.add("entities", entries);
        Path output = reportRoot.resolve("pack").resolve("entity-pack-conversion.json");
        Files.createDirectories(output.getParent());
        Files.writeString(output, GSON.toJson(report), StandardCharsets.UTF_8);
        return new Result(geometries, textures, animations, skipped);
    }

    private static String choose(List<String> paths, String namespace, String token, String stem) {
        String prefix = "assets/" + namespace + "/";
        String identified = paths.stream().filter(p -> p.startsWith(prefix))
                .filter(p -> p.toLowerCase(Locale.ROOT).contains(token)).findFirst().orElse(null);
        return identified != null ? identified : paths.stream().filter(p -> p.startsWith(prefix))
                .filter(p -> p.toLowerCase(Locale.ROOT).contains(stem)).findFirst().orElse(null);
    }

    private static List<String> matching(List<String> paths, String namespace, String token, String stem) {
        String prefix = "assets/" + namespace + "/";
        List<String> identified = paths.stream().filter(p -> p.startsWith(prefix))
                .filter(p -> p.toLowerCase(Locale.ROOT).contains(token)).limit(8).toList();
        if (!identified.isEmpty()) return identified;
        return paths.stream().filter(p -> p.startsWith(prefix))
                .filter(p -> p.toLowerCase(Locale.ROOT).contains(stem)).limit(8).toList();
    }

    private static BufferedImage readPng(byte[] bytes) {
        if (bytes == null) return null;
        try {
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(bytes));
            return image == null ? null : Images.toArgb(image);
        } catch (IOException | RuntimeException ignored) {
            return null;
        }
    }

    private static String identifierToken(JsonObject source) {
        JsonArray geometries = source.getAsJsonArray("minecraft:geometry");
        for (var element : geometries) {
            if (!element.isJsonObject()) continue;
            JsonObject geometry = element.getAsJsonObject();
            if (!geometry.has("description") || !geometry.get("description").isJsonObject()) continue;
            JsonObject description = geometry.getAsJsonObject("description");
            if (!description.has("identifier")) continue;
            String identifier = description.get("identifier").getAsString();
            int dot = identifier.lastIndexOf('.');
            String token = dot >= 0 ? identifier.substring(dot + 1) : identifier;
            if (!token.isBlank()) return token.toLowerCase(Locale.ROOT);
        }
        return "";
    }

    private static String speciesToken(String stem) {
        String normalized = stem.replace("_geo", "").replace("_geometry", "");
        String[] parts = normalized.split("[_\\-.]");
        return parts.length == 0 ? normalized : parts[parts.length - 1];
    }

    private static String sanitize(String value) {
        String result = value.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_.-]", "_");
        return result.isBlank() ? "entity" : result;
    }
}
