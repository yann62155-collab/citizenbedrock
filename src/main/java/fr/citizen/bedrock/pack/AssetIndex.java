package fr.citizen.bedrock.pack;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

/**
 * Index de toutes les ressources « assets/… » contenues dans les fichiers des mods.
 * Sans Minecraft : utilisable aussi bien sur le serveur que dans un test hors-jeu.
 */
public final class AssetIndex {
    private final Map<String, Path> files = new HashMap<>();
    private final Map<String, Map<String, String>> langs = new ConcurrentHashMap<>();
    private final Map<String, JsonObject> jsonCache = new ConcurrentHashMap<>();

    /** @param assetRoots dossiers « assets » de chaque mod (dans son jar) */
    public static AssetIndex of(List<Path> assetRoots) {
        AssetIndex index = new AssetIndex();
        for (Path root : assetRoots) {
            if (root == null || !Files.isDirectory(root)) continue;
            try (Stream<Path> walk = Files.walk(root)) {
                walk.filter(Files::isRegularFile).forEach(p -> {
                    String rel = root.relativize(p).toString().replace('\\', '/');
                    // le premier mod qui fournit un fichier gagne (comme le jeu sans pack de ressources)
                    index.files.putIfAbsent("assets/" + rel, p);
                });
            } catch (IOException ignored) {
            }
        }
        return index;
    }

    public int size() {
        return files.size();
    }

    /** Resource paths in deterministic order (used by the sound-pack converter). */
    public List<String> paths() {
        return files.keySet().stream().sorted().toList();
    }

    public boolean has(String path) {
        return files.containsKey(path);
    }

    public byte[] read(String path) {
        Path p = files.get(path);
        if (p == null) return null;
        try {
            return Files.readAllBytes(p);
        } catch (IOException e) {
            return null;
        }
    }

    public JsonObject json(String path) {
        JsonObject cached = jsonCache.get(path);
        if (cached != null) return cached;
        byte[] bytes = read(path);
        if (bytes == null) return null;
        try {
            JsonElement e = JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8));
            if (!e.isJsonObject()) return null;
            jsonCache.put(path, e.getAsJsonObject());
            return e.getAsJsonObject();
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Nom affiché d'une clé de traduction : français d'abord, sinon anglais. */
    public String translate(String namespace, String key) {
        Map<String, String> lang = langs.computeIfAbsent(namespace, this::loadLang);
        return lang.get(key);
    }

    private Map<String, String> loadLang(String namespace) {
        Map<String, String> out = new HashMap<>();
        for (String code : new String[]{"en_us", "fr_fr"}) { // fr_fr écrase en_us
            JsonObject o = json("assets/" + namespace + "/lang/" + code + ".json");
            if (o == null) continue;
            for (Map.Entry<String, JsonElement> e : o.entrySet()) {
                if (e.getValue().isJsonPrimitive()) out.put(e.getKey(), e.getValue().getAsString());
            }
        }
        return out;
    }
}
