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

    /** Variante correspondant aux propriétés d'un état (null si blockstate multipart ou introuvable). */
    public Variant variant(String blockId, Map<String, String> props) {
        String n = norm(blockId);
        int c = n.indexOf(':');
        JsonObject bs = assets.json("assets/" + n.substring(0, c) + "/blockstates/" + n.substring(c + 1) + ".json");
        if (bs == null || !bs.has("variants") || !bs.get("variants").isJsonObject()) return null;
        for (Map.Entry<String, JsonElement> e : bs.getAsJsonObject("variants").entrySet()) {
            if (!matches(e.getKey(), props)) continue;
            JsonElement v = e.getValue();
            if (v.isJsonArray()) {
                JsonArray a = v.getAsJsonArray();
                if (a.isEmpty()) return null;
                v = a.get(0);
            }
            if (!v.isJsonObject()) return null;
            JsonObject o = v.getAsJsonObject();
            if (!o.has("model")) return null;
            return new Variant(norm(o.get("model").getAsString()),
                    o.has("x") ? o.get("x").getAsInt() : 0, o.has("y") ? o.get("y").getAsInt() : 0);
        }
        return null;
    }

    private static boolean matches(String key, Map<String, String> props) {
        if (key.isEmpty() || key.equals("normal")) return true;
        for (String pair : key.split(",")) {
            int eq = pair.indexOf('=');
            if (eq < 0) return false;
            String value = props.get(pair.substring(0, eq).trim());
            if (value == null || !value.equals(pair.substring(eq + 1).trim())) return false;
        }
        return true;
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

    // ------------------------------------------------------------------ formes 3D

    /** Face d'un élément : texture (ns:chemin), uv Java (0..16, null = automatique), teinte. */
    public record ShapeFace(String texture, double[] uv, boolean tinted) {
    }

    /** Élément (pavé) d'un modèle Java, en pixels 0..16. rotAxis = null si pas de rotation. */
    public record ShapeElement(double[] from, double[] to, String rotAxis, double rotAngle, double[] rotOrigin, Map<String, ShapeFace> faces) {
    }

    /** Modèle 3D non cubique (meubles, déco, plantes...). */
    public record Shape(List<ShapeElement> elements) {
        public String key() {
            StringBuilder sb = new StringBuilder("S");
            for (ShapeElement e : elements) {
                sb.append(java.util.Arrays.toString(e.from())).append(java.util.Arrays.toString(e.to()))
                        .append(e.rotAxis()).append(e.rotAngle()).append(java.util.Arrays.toString(e.rotOrigin()));
                for (Map.Entry<String, ShapeFace> f : new java.util.TreeMap<>(e.faces()).entrySet()) {
                    sb.append(f.getKey()).append('=').append(f.getValue().texture()).append(java.util.Arrays.toString(f.getValue().uv()))
                            .append(f.getValue().tinted() ? "t" : "");
                }
                sb.append(';');
            }
            return Integer.toHexString(sb.toString().hashCode()) + Integer.toHexString(sb.length());
        }

        public double[] bounds() {
            double[] b = {16, 16, 16, 0, 0, 0};
            for (ShapeElement e : elements) {
                for (int i = 0; i < 3; i++) {
                    b[i] = Math.min(b[i], Math.min(e.from()[i], e.to()[i]));
                    b[i + 3] = Math.max(b[i + 3], Math.max(e.from()[i], e.to()[i]));
                }
            }
            for (int i = 0; i < 6; i++) b[i] = Math.max(0, Math.min(16, b[i]));
            return b;
        }
    }

    /** Gabarits vanilla non cubiques (absents des fichiers des mods). */
    private static JsonArray builtinElements(String model) {
        String json = switch (model) {
            case "minecraft:block/cross", "minecraft:block/tinted_cross" -> {
                String tint = model.endsWith("tinted_cross") ? ",\"tintindex\":0" : "";
                yield "[{\"from\":[0.8,0,8],\"to\":[15.2,16,8],\"rotation\":{\"origin\":[8,8,8],\"axis\":\"y\",\"angle\":45},"
                        + "\"faces\":{\"north\":{\"uv\":[0,0,16,16],\"texture\":\"#cross\"" + tint + "},\"south\":{\"uv\":[0,0,16,16],\"texture\":\"#cross\"" + tint + "}}},"
                        + "{\"from\":[8,0,0.8],\"to\":[8,16,15.2],\"rotation\":{\"origin\":[8,8,8],\"axis\":\"y\",\"angle\":45},"
                        + "\"faces\":{\"west\":{\"uv\":[0,0,16,16],\"texture\":\"#cross\"" + tint + "},\"east\":{\"uv\":[0,0,16,16],\"texture\":\"#cross\"" + tint + "}}}]";
            }
            case "minecraft:block/carpet" -> "[{\"from\":[0,0,0],\"to\":[16,1,16],\"faces\":{\"down\":{\"texture\":\"#wool\"},"
                    + "\"up\":{\"texture\":\"#wool\"},\"north\":{\"texture\":\"#wool\"},\"south\":{\"texture\":\"#wool\"},"
                    + "\"west\":{\"texture\":\"#wool\"},\"east\":{\"texture\":\"#wool\"}}}]";
            default -> null;
        };
        return json == null ? null : com.google.gson.JsonParser.parseString(json).getAsJsonArray();
    }

    /** Forme 3D d'un modèle à éléments (null si inutilisable sur console). */
    public Shape shape(String modelId) {
        Map<String, String> textures = new HashMap<>();
        String current = norm(modelId);
        JsonArray elements = null;
        for (int depth = 0; depth < 25 && current != null; depth++) {
            if (CUBE_TEMPLATES.containsKey(current)) return null;
            JsonArray builtin = builtinElements(current);
            if (builtin != null) {
                elements = builtin;
                break;
            }
            JsonObject m = model(current);
            if (m == null) return null;
            if (m.has("textures") && m.get("textures").isJsonObject()) {
                for (Map.Entry<String, JsonElement> e : m.getAsJsonObject("textures").entrySet()) {
                    if (e.getValue().isJsonPrimitive()) textures.putIfAbsent(e.getKey(), e.getValue().getAsString());
                }
            }
            if (m.has("elements") && m.get("elements").isJsonArray()) {
                elements = m.getAsJsonArray("elements");
                break;
            }
            current = m.has("parent") ? norm(m.get("parent").getAsString()) : null;
        }
        if (elements == null || elements.isEmpty() || elements.size() > 48) return null;
        List<ShapeElement> out = new ArrayList<>();
        for (JsonElement je : elements) {
            if (!je.isJsonObject()) return null;
            JsonObject el = je.getAsJsonObject();
            double[] from = vec(el, "from");
            double[] to = vec(el, "to");
            if (from == null || to == null) return null;
            for (int i = 0; i < 3; i++) {
                // la console refuse les formes qui sortent d'une boîte de 30 pixels
                if (from[i] < -7 || to[i] > 23 || to[i] < -7 || from[i] > 23) return null;
            }
            String axis = null;
            double angle = 0;
            double[] origin = {8, 8, 8};
            if (el.has("rotation") && el.get("rotation").isJsonObject()) {
                JsonObject r = el.getAsJsonObject("rotation");
                angle = r.has("angle") ? r.get("angle").getAsDouble() : 0;
                axis = angle == 0 ? null : r.has("axis") ? r.get("axis").getAsString() : null;
                double[] o = vec(r, "origin");
                if (o != null) origin = o;
            }
            Map<String, ShapeFace> faces = new LinkedHashMap<>();
            if (el.has("faces") && el.get("faces").isJsonObject()) {
                for (Map.Entry<String, JsonElement> fe : el.getAsJsonObject("faces").entrySet()) {
                    if (!FACES.contains(fe.getKey()) || !fe.getValue().isJsonObject()) continue;
                    JsonObject f = fe.getValue().getAsJsonObject();
                    if (!f.has("texture")) continue;
                    String tex = resolve(f.get("texture").getAsString(), textures);
                    if (tex == null || !textureExists(tex)) continue;
                    double[] uv = null;
                    if (f.has("uv") && f.get("uv").isJsonArray() && f.getAsJsonArray("uv").size() == 4) {
                        JsonArray a = f.getAsJsonArray("uv");
                        uv = new double[]{a.get(0).getAsDouble(), a.get(1).getAsDouble(), a.get(2).getAsDouble(), a.get(3).getAsDouble()};
                    }
                    faces.put(fe.getKey(), new ShapeFace(tex, uv, f.has("tintindex")));
                }
            }
            if (!faces.isEmpty()) out.add(new ShapeElement(from, to, axis, angle, origin, faces));
        }
        return out.isEmpty() ? null : new Shape(out);
    }

    private static double[] vec(JsonObject o, String key) {
        if (!o.has(key) || !o.get(key).isJsonArray()) return null;
        JsonArray a = o.getAsJsonArray(key);
        if (a.size() != 3) return null;
        try {
            return new double[]{a.get(0).getAsDouble(), a.get(1).getAsDouble(), a.get(2).getAsDouble()};
        } catch (RuntimeException e) {
            return null;
        }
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
