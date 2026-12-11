package fr.citizen.bedrock.remap;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import fr.citizen.bedrock.BedrockConfig;
import fr.citizen.bedrock.CitizenBedrock;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Inventorie au démarrage toutes les entités enregistrées par les mods.
 * Le rapport sert à préparer des adaptations Bedrock ciblées ; les substitutions
 * génériques restent actives même lorsqu'aucun modèle dédié n'existe.
 */
public final class ModEntityScanner {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private ModEntityScanner() {
    }

    public static void scan() {
        List<JsonObject> entities = new ArrayList<>();
        for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
            ResourceLocation id = BuiltInRegistries.ENTITY_TYPE.getKey(type);
            if (id == null || "minecraft".equals(id.getNamespace())) continue;

            JsonObject entry = new JsonObject();
            entry.addProperty("id", id.toString());
            entry.addProperty("namespace", id.getNamespace());
            entry.addProperty("path", id.getPath());
            entry.addProperty("width", round(type.getWidth()));
            entry.addProperty("height", round(type.getHeight()));
            entry.addProperty("bedrockStrategy", "automatic-fallback");
            entities.add(entry);
        }

        entities.sort(Comparator.comparing(e -> e.get("id").getAsString()));
        JsonArray array = new JsonArray();
        entities.forEach(array::add);

        JsonObject report = new JsonObject();
        report.addProperty("formatVersion", 1);
        report.addProperty("minecraftVersion", "1.21.1");
        report.addProperty("generatedBy", "CitizenBedrock");
        report.addProperty("totalModdedEntities", entities.size());
        report.add("entities", array);

        Path file = BedrockConfig.folder().resolve("detected-entities.json");
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, GSON.toJson(report), StandardCharsets.UTF_8);
            long namespaces = entities.stream().map(e -> e.get("namespace").getAsString()).distinct().count();
            CitizenBedrock.LOGGER.info("[Citizen Bedrock] Analyse des mods terminée : {} entités moddés dans {} mods. Rapport : {}",
                    entities.size(), namespaces, file);
        } catch (IOException e) {
            CitizenBedrock.LOGGER.error("[Citizen Bedrock] Impossible d'écrire le rapport des entités moddés : {}", file, e);
        }
    }

    private static double round(float value) {
        return Math.round(value * 100.0) / 100.0;
    }
}
