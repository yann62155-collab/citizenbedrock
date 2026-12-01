package fr.citizen.bedrock.pack;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Converts ordinary Java sounds.json entries and copies their OGG files into the Bedrock pack. */
public final class SoundPack {
    private SoundPack() {}

    public record Result(int eventsWritten, int copiedVariants, int missingFiles,
                         int skippedEventReferences, int malformedVariants) {
    }

    /** Compatibility wrapper retained for existing regression tests and callers. */
    public static int build(AssetIndex assets, PackWriter writer) {
        return buildDetailed(assets, writer).copiedVariants();
    }

    /** Converts simple OGG variants and returns an explicit audit of unsupported references. */
    public static Result buildDetailed(AssetIndex assets, PackWriter writer) {
        JsonObject definitions = new JsonObject();
        Set<String> copiedFiles = new HashSet<>();
        int copiedVariants = 0;
        int missingFiles = 0;
        int skippedEventReferences = 0;
        int malformedVariants = 0;
        int eventsWritten = 0;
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
                    if (source != null && source.has("type") && "event".equals(source.get("type").getAsString())) {
                        skippedEventReferences++;
                        continue;
                    }
                    if (source != null && source.has("name")) soundName = source.get("name").getAsString();
                    else if (variant.isJsonPrimitive()) soundName = variant.getAsString();
                    else {
                        malformedVariants++;
                        continue;
                    }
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
                        missingFiles++;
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
                    eventsWritten++;
                }
            }
        }
        if (!definitions.isEmpty()) {
            JsonObject root = new JsonObject();
            root.addProperty("format_version", "1.14.0");
            root.add("sound_definitions", definitions);
            writer.addJson("sounds/sound_definitions.json", root);
        }
        return new Result(eventsWritten, copiedVariants, missingFiles, skippedEventReferences, malformedVariants);
    }
}
