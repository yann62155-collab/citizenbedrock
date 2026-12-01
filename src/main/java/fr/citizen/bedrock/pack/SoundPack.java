package fr.citizen.bedrock.pack;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import fr.citizen.bedrock.CitizenBedrock;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Converts ordinary Java sounds.json entries and copies their OGG files into the Bedrock pack. */
public final class SoundPack {
    private SoundPack() {}

    /** @return number of Java sound-event variants copied into the pack */
    public static int build(AssetIndex assets, PackWriter writer) {
        JsonObject definitions = new JsonObject();
        Set<String> copiedFiles = new HashSet<>();
        int copiedVariants = 0;
        for (String indexPath : assets.paths()) {
            if (!indexPath.startsWith("assets/") || !indexPath.endsWith("/sounds.json")) continue;
            String namespace = indexPath.substring("assets/".length(), indexPath.length() - "/sounds.json".length());
            JsonObject javaSounds = assets.json(indexPath);
            if (javaSounds == null) continue;
            for (Map.Entry<String, JsonElement> event : javaSounds.entrySet()) {
                if (!event.getValue().isJsonObject()) continue;
                JsonObject javaEvent = event.getValue().getAsJsonObject();
                if (!javaEvent.has("sounds") || !javaEvent.get("sounds").isJsonArray()) continue;
                JsonArray bedrockVariants = new JsonArray();
                for (JsonElement variant : javaEvent.getAsJsonArray("sounds")) {
                    String soundName;
                    JsonObject source = variant.isJsonObject() ? variant.getAsJsonObject() : null;
                    if (source != null && source.has("type") && "event".equals(source.get("type").getAsString())) continue;
                    if (source != null && source.has("name")) soundName = source.get("name").getAsString();
                    else if (variant.isJsonPrimitive()) soundName = variant.getAsString();
                    else continue;
                    String soundNamespace = namespace;
                    int colon = soundName.indexOf(':');
                    if (colon >= 0) {
                        soundNamespace = soundName.substring(0, colon);
                        soundName = soundName.substring(colon + 1);
                    }
                    if (soundName.endsWith(".ogg")) soundName = soundName.substring(0, soundName.length() - 4);
                    String sourcePath = "assets/" + soundNamespace + "/sounds/" + soundName + ".ogg";
                    byte[] audio = assets.read(sourcePath);
                    if (audio == null) {
                        CitizenBedrock.LOGGER.debug("[Citizen Bedrock] Son Java ignoré (fichier OGG absent) : {}:{}", namespace, event.getKey());
                        continue;
                    }
                    String bedrockPath = "sounds/" + soundNamespace + "/" + soundName + ".ogg";
                    if (copiedFiles.add(bedrockPath)) writer.addFile(bedrockPath, audio);
                    JsonObject bedrockVariant = new JsonObject();
                    bedrockVariant.addProperty("name", "sounds/" + soundNamespace + "/" + soundName);
                    if (source != null) {
                        if (source.has("stream")) bedrockVariant.add("stream", source.get("stream"));
                        if (source.has("volume")) bedrockVariant.add("volume", source.get("volume"));
                        if (source.has("pitch")) bedrockVariant.add("pitch", source.get("pitch"));
                        if (source.has("weight")) bedrockVariant.add("weight", source.get("weight"));
                    }
                    bedrockVariants.add(bedrockVariant);
                    copiedVariants++;
                }
                if (!bedrockVariants.isEmpty()) {
                    JsonObject bedrockEvent = new JsonObject();
                    // Only the Rift's one-shot war horn must ignore the Bedrock music slider.
                    // Preserve the normal Bedrock category selection for every other mod sound.
                    if ("citizenguilds".equals(namespace) && "rift_spawn".equals(event.getKey())) {
                        bedrockEvent.addProperty("category", "neutral");
                    }
                    bedrockEvent.add("sounds", bedrockVariants);
                    definitions.add(namespace + ":" + event.getKey(), bedrockEvent);
                }
            }
        }
        if (!definitions.isEmpty()) {
            JsonObject root = new JsonObject();
            root.addProperty("format_version", "1.14.0");
            root.add("sound_definitions", definitions);
            writer.addJson("sounds/sound_definitions.json", root);
        }
        return copiedVariants;
    }
}
