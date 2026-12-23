package fr.citizen.bedrock.pack;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import fr.citizen.bedrock.CitizenBedrock;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Vrais modèles des créatures des mods pour la console : géométrie, animations et texture de chaque créature.
 * Geyser les déclare comme créatures « citizen:... » (extension CitizenEntities) ; le serveur indique
 * quelle apparence utiliser dans l'identifiant envoyé à la console.
 */
public final class EntityModels {
    /** Marque des identifiants de créatures à modèle (32 bits hauts). */
    public static final long MARK = 0xC1712E00L;
    private static final String ROOT = "/bedrockpack/";
    private static final Map<EntityType<?>, Integer> INDEX = new HashMap<>();
    private static volatile boolean active;

    private EntityModels() {
    }

    public static boolean isModelFile(String path) {
        return path.startsWith("models/entity/citizen/") || path.startsWith("animations/citizen/")
                || path.startsWith("animation_controllers/citizen/") || path.startsWith("entity/citizen/") || path.equals("entities.json")
                || path.equals("free_states.json");
    }

    /** Ajoute au pack les créatures dont le mod est installé, et prépare l'extension Geyser. */
    public static int build(AssetIndex assets, PackWriter writer, Path geyserFolder) {
        INDEX.clear();
        active = false;
        JsonArray list;
        try (InputStream in = EntityModels.class.getResourceAsStream(ROOT + "entities.json")) {
            if (in == null) return 0;
            list = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonArray();
        } catch (IOException | RuntimeException e) {
            CitizenBedrock.LOGGER.warn("[Citizen Bedrock] Modèles de créatures illisibles : {}", e.toString());
            return 0;
        }
        List<String> ids = new ArrayList<>();
        for (JsonElement el : list) {
            JsonObject e = el.getAsJsonObject();
            ResourceLocation key = ResourceLocation.tryParse(e.get("entity").getAsString());
            if (key == null) continue;
            var type = BuiltInRegistries.ENTITY_TYPE.getOptional(key);
            if (type.isEmpty()) continue;
            byte[] texture = assets.read(e.get("texture").getAsString());
            if (texture == null) continue;
            String slug = e.get("id").getAsString().substring("citizen:".length());
            boolean ok = copy(writer, "entity/citizen/" + slug + ".entity.json", true);
            if (!ok) continue;
            copy(writer, "models/entity/citizen/" + slug + ".geo.json", false);
            copy(writer, "animations/citizen/" + slug + ".animation.json", false);
            copy(writer, "animation_controllers/citizen/" + slug + ".json", false);
            writer.addFile(e.get("pack").getAsString(), texture);
            INDEX.put(type.get(), ids.size());
            ids.add(e.get("id").getAsString());
        }
        try {
            Path ext = geyserFolder.resolve("extensions");
            Files.createDirectories(ext.resolve("citizenentities"));
            Files.writeString(ext.resolve("citizenentities").resolve("entities.txt"), String.join("\n", ids), StandardCharsets.UTF_8);
            try (InputStream jar = EntityModels.class.getResourceAsStream("/bedrockpack-ext/CitizenEntities.jar")) {
                if (jar != null) {
                    Files.copy(jar, ext.resolve("CitizenEntities.jar"), StandardCopyOption.REPLACE_EXISTING);
                    active = !ids.isEmpty();
                }
            }
        } catch (IOException e) {
            CitizenBedrock.LOGGER.warn("[Citizen Bedrock] Extension des créatures impossible : {}", e.toString());
        }
        CitizenBedrock.LOGGER.info("[Citizen Bedrock] {} créatures des mods avec leur vrai modèle sur console.", ids.size());
        return ids.size();
    }

    private static boolean copy(PackWriter writer, String path, boolean required) {
        try (InputStream in = EntityModels.class.getResourceAsStream(ROOT + path)) {
            if (in == null) return !required;
            writer.addFile(path, in.readAllBytes());
            return true;
        } catch (IOException e) {
            return !required;
        }
    }

    public static boolean hasModel(Entity entity) {
        return active && INDEX.containsKey(entity.getType());
    }

    /** Identifiant à envoyer à la console : garde le bas de l'identifiant réel, le haut dit quel modèle utiliser. */
    public static UUID markedId(Entity entity, UUID original) {
        Integer i = active ? INDEX.get(entity.getType()) : null;
        if (i == null) return original;
        return new UUID((MARK << 32) | (i & 0xFFFFFFFFL), original.getLeastSignificantBits());
    }
}
