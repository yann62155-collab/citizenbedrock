package fr.citizen.bedrock.pack;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Lit les modèles Java (blockstates + models) des mods pour savoir quelles textures
 * vont sur chaque face d'un bloc, et à quoi ressemble l'icône d'un objet.
 */
public final class ModelResolver {
    public static final List<String> FACES = List.of("up", "down", "north", "south", "east", "west");

    /** Gabarits vanilla de cubes : face -> variable de texture. */
    private static final Map<String, Map<String, String>> CUBE_TEMPLATES = new HashMap<>();

    static {
        template("block/cube", "#up", "#down", "#north", "#south", "#east", "#west");
        template("block/cube_all", "#all", "#all", "#all", "#all", "#all", "#all");
        template("block/cube_mirrored_all", "#all", "#all", "#all", "#all", "#all", "#all");
        template("block/leaves", "#all", "#all", "#all", "#all", "#all", "#all");
        template("block/cube_column", "#end", "#end", "#side", "#side", "#side", "#side");
        template("block/cube_column_horizontal", "#end", "#end", "#side", "#side", "#side", "#side");
        template("block/cube_column_mirrored", "#end", "#end", "#side", "#side", "#side", "#side");
        template("block/cube_bottom_top", "#top", "#bottom", "#side", "#side", "#side", "#side");
        template("block/cube_top", "#top", "#side", "#side", "#side", "#side", "#side");
        template("block/orientable", "#top", "#top", "#front", "#side", "#side", "#side");
        template("block/orientable_with_bottom", "#top", "#bottom", "#front", "#side", "#side", "#side");
        template("block/orientable_vertical", "#front", "#side", "#side", "#side", "#side", "#side");
    }

    private static void template(String name, String... faces) {
        Map<String, String> m = new LinkedHashMap<>();
        for (int i = 0; i < 6; i++) m.put(FACES.get(i), faces[i]);
        CUBE_TEMPLATES.put("minecraft:" + name, m);
    }

    /** Textures des 6 faces d'un bloc plein (ns:chemin), et les faces teintées (feuilles, herbe...). */
    public record CubeFaces(Map<String, String> textures, Set<String> tinted) {
        public String key() {
            StringBuilder sb = new StringBuilder();
            for (String f : FACES) sb.append(textures.get(f)).append(tinted.contains(f) ? "*" : "").append('|');
            return sb.toString();
        }
    }

    /** Variante d'un blockstate : modèle + rotations. */
    public record Variant(String model, int x, int y) {
    }

    /** Icône d'objet : soit des calques (objet plat), soit un cube (objet-bloc), soit une texture simple. */
    public record ItemIcon(List<String> layers, CubeFaces cube, String flat, boolean handheld) {
    }

    private final AssetIndex assets;

    public ModelResolver(AssetIndex assets) {
        this.assets = assets;
    }

    public static String norm(String id) {
        if (id == null) return null;
        String s = id.trim();
        if (!s.contains(":")) s = "minecraft:" + s;
        return s.toLowerCase(Locale.ROOT);
    }

    private JsonObject model(String id) {
        String n = norm(id);
        int c = n.indexOf(':');
        return assets.json("assets/" + n.substring(0, c) + "/models/" + n.substring(c + 1) + ".json");
    }

    // ------------------------------------------------------------------ blockstates

    /**
     * Résout les variantes classiques et les blockstates multipart simples.
     * Pour multipart, on ne convertit que les états ayant exactement une seule
     * partie applicable : fusionner plusieurs modèles Java en un cube Bedrock
     * plein donnerait une géométrie fausse pour les clôtures, plantes, câbles, etc.
     */
    public Variant variant(String blockId, Map<String, String> props) {
        String n = norm(blockId);
        int c = n.indexOf(':');
        JsonObject bs = assets.json("assets/" + n.substring(0, c) + "/blockstates/" + n.substring(c + 1) + ".json");
        if (bs == null) return null;
        if (bs.has("variants") && bs.get("variants").isJsonObject()) {
            Map.Entry<String, JsonElement> best = null;
            int bestSpecificity = -1;
            for (Map.Entry<String, JsonElement> e : bs.getAsJsonObject("variants").entrySet()) {
                if (!matches(e.getKey(), props)) continue;
                int specificity = e.getKey().isBlank() || e.getKey().equals("normal")
                        ? 0 : e.getKey().split(",").length;
                if (specificity > bestSpecificity) {
                    best = e;
                    bestSpecificity = specificity;
                }
            }
            return best == null ? null : parseVariant(best.getValue());
        }
        if (!bs.has("multipart") || !bs.get("multipart").isJsonArray()) return null;
        JsonObject selected = null;
        for (JsonElement element : bs.getAsJsonArray("multipart")) {
            if (!element.isJsonObject()) continue;
            JsonObject part = element.getAsJsonObject();
            if (part.has("when") && !matchesWhen(part.get("when"), props)) continue;
            if (!part.has("apply")) continue;
            if (selected != null) return null; // Plusieurs pièces forment un modèle composite non cubique.
            JsonElement apply = part.get("apply");
            if (apply.isJsonArray()) {
                JsonArray choices = apply.getAsJsonArray();
                if (choices.isEmpty()) return null;
                apply = choices.get(0); // Choix déterministe pour un modèle pondéré.
            }
            if (!apply.isJsonObject()) return null;
            selected = apply.getAsJsonObject();
        }
        if (selected == null) return null;
        return parseVariant(selected);
    }

    private static Variant parseVariant(JsonElement element) {
        if (element == null || !element.isJsonObject()) return null;
        JsonObject o = element.getAsJsonObject();
        if (!o.has("model") || !o.get("model").isJsonPrimitive()) return null;
        return new Variant(norm(o.get("model").getAsString()),
                o.has("x") ? o.get("x").getAsInt() : 0, o.has("y") ? o.get("y").getAsInt() : 0);
    }

    private static boolean matches(String key, Map<String, String> props) {
        if (key.isEmpty() || key.equals("normal")) return true;
        for (String pair : key.split(",")) {
            int eq = pair.indexOf('=');
            if (eq < 0) return false;
            String value = props.get(pair.substring(0, eq).trim());
            if (value == null || !containsAlternative(pair.substring(eq + 1).trim(), value)) return false;
        }
        return true;
    }

    /** Évalue les conditions multipart : AND entre propriétés, OR avec « | », et groupes AND/OR imbriqués. */
    private static boolean matchesWhen(JsonElement when, Map<String, String> props) {
        if (!when.isJsonObject()) return false;
        JsonObject conditions = when.getAsJsonObject();
        for (Map.Entry<String, JsonElement> condition : conditions.entrySet()) {
            String key = condition.getKey();
            JsonElement value = condition.getValue();
            if ("OR".equals(key) || "AND".equals(key)) {
                if (!value.isJsonArray() || value.getAsJsonArray().isEmpty()) return false;
                boolean any = false;
                boolean all = true;
                for (JsonElement child : value.getAsJsonArray()) {
                    boolean matched = matchesWhen(child, props);
                    any |= matched;
                    all &= matched;
                }
                if ("OR".equals(key) ? !any : !all) return false;
                continue;
            }
            if (!value.isJsonPrimitive()) return false;
            String actual = props.get(key);
            if (actual == null || !containsAlternative(value.getAsString(), actual)) return false;
        }
        return true;
    }

    private static boolean containsAlternative(String expected, String actual) {
        for (String option : expected.split("\\|")) {
            if (actual.equals(option.trim())) return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ cubes

    /** Faces d'un modèle si c'est un cube plein, sinon null. */
    public CubeFaces cube(String modelId) {
        Map<String, String> textures = new HashMap<>();
        String current = norm(modelId);
        for (int depth = 0; depth < 25 && current != null; depth++) {
            Map<String, String> template = CUBE_TEMPLATES.get(current);
            JsonObject m = template == null ? model(current) : null;
            if (template != null) {
                boolean leaves = current.endsWith("block/leaves");
                return build(template, textures, leaves ? Set.copyOf(FACES) : Set.of());
            }
            if (m == null) return null;
            if (m.has("textures") && m.get("textures").isJsonObject()) {
                for (Map.Entry<String, JsonElement> e : m.getAsJsonObject("textures").entrySet()) {
                    if (e.getValue().isJsonPrimitive()) textures.putIfAbsent(e.getKey(), e.getValue().getAsString());
                }
            }
            if (m.has("elements")) {
                return fromElements(m.getAsJsonArray("elements"), textures);
            }
            current = m.has("parent") ? norm(m.get("parent").getAsString()) : null;
        }
        return null;
    }

    private CubeFaces fromElements(JsonArray elements, Map<String, String> textures) {
        if (elements.size() != 1 || !elements.get(0).isJsonObject()) return null;
        JsonObject el = elements.get(0).getAsJsonObject();
        if (!isVec(el, "from", 0) || !isVec(el, "to", 16) || el.has("rotation") || !el.has("faces")) return null;
        JsonObject faces = el.getAsJsonObject("faces");
        Map<String, String> template = new HashMap<>();
        java.util.Set<String> tinted = new java.util.HashSet<>();
        for (String f : FACES) {
            if (!faces.has(f)) return null;
            JsonObject face = faces.getAsJsonObject(f);
            if (!face.has("texture")) return null;
            if (face.has("rotation") && face.get("rotation").getAsInt() != 0) return null;
            template.put(f, face.get("texture").getAsString());
            if (face.has("tintindex")) tinted.add(f);
        }
        return build(template, textures, tinted);
    }

    private static boolean isVec(JsonObject el, String key, int value) {
        if (!el.has(key) || !el.get(key).isJsonArray()) return false;
        JsonArray a = el.getAsJsonArray(key);
        if (a.size() != 3) return false;
        for (JsonElement e : a) if (Math.abs(e.getAsDouble() - value) > 1e-6) return false;
        return true;
    }

    private CubeFaces build(Map<String, String> template, Map<String, String> textures, Set<String> tinted) {
        Map<String, String> out = new LinkedHashMap<>();
        for (String f : FACES) {
            String tex = resolve(template.get(f), textures);
            if (tex == null || !textureExists(tex)) return null;
            out.put(f, tex);
        }
        return new CubeFaces(out, tinted);
    }

    /** « #var » -> « ns:chemin » en suivant les variables. */
    public static String resolve(String ref, Map<String, String> textures) {
        String r = ref;
        for (int i = 0; i < 12 && r != null; i++) {
            if (!r.startsWith("#")) return norm(r);
            r = textures.get(r.substring(1));
        }
        return null;
    }

    public boolean textureExists(String tex) {
        return assets.has(texturePath(tex));
    }

    public static String texturePath(String tex) {
        String n = norm(tex);
        int c = n.indexOf(':');
        return "assets/" + n.substring(0, c) + "/textures/" + n.substring(c + 1) + ".png";
    }

    // ------------------------------------------------------------------ objets

    /** Comment dessiner l'icône de l'objet « ns:nom » (null si rien d'utilisable). */
    public ItemIcon itemIcon(String itemId) {
        String n = norm(itemId);
        int c = n.indexOf(':');
        String current = n.substring(0, c) + ":item/" + n.substring(c + 1);
        Map<String, String> textures = new HashMap<>();
        boolean handheld = false;
        for (int depth = 0; depth < 25 && current != null; depth++) {
            if (current.startsWith("minecraft:item/handheld")) handheld = true;
            if (current.equals("minecraft:item/generated") || current.startsWith("minecraft:item/handheld")) break;
            Map<String, String> template = CUBE_TEMPLATES.get(current);
            if (template != null) {
                CubeFaces cube = build(template, textures, current.endsWith("block/leaves") ? Set.copyOf(FACES) : Set.of());
                if (cube != null) return new ItemIcon(List.of(), cube, null, false);
                break;
            }
            if (current.contains(":block/") && !current.startsWith("minecraft:") && textures.isEmpty()) {
                CubeFaces cube = cube(current);
                if (cube != null) return new ItemIcon(List.of(), cube, null, false);
            }
            JsonObject m = CUBE_TEMPLATES.containsKey(current) ? null : model(current);
            if (m == null) break;
            if (m.has("textures") && m.get("textures").isJsonObject()) {
                for (Map.Entry<String, JsonElement> e : m.getAsJsonObject("textures").entrySet()) {
                    if (e.getValue().isJsonPrimitive()) textures.putIfAbsent(e.getKey(), e.getValue().getAsString());
                }
            }
            current = m.has("parent") ? norm(m.get("parent").getAsString()) : null;
        }
        List<String> layers = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            String t = textures.get("layer" + i);
            if (t == null) break;
            String tex = resolve(t, textures);
            if (tex != null && textureExists(tex)) layers.add(tex);
        }
        if (!layers.isEmpty()) return new ItemIcon(layers, null, null, handheld);
        // modèle 3D (éléments, obj, geckolib...) : on prend la texture principale
        for (String key : new String[]{"particle", "all", "side", "texture", "front", "top", "0", "1"}) {
            String tex = textures.containsKey(key) ? resolve(textures.get(key), textures) : null;
            if (tex != null && textureExists(tex)) return new ItemIcon(List.of(), null, tex, handheld);
        }
        // dernière chance : une texture d'objet du même nom
        String guess = n.substring(0, c) + ":item/" + n.substring(c + 1);
        if (textureExists(guess)) return new ItemIcon(List.of(guess), null, null, handheld);
        return null;
    }
}
