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

    /** Rotation d'un élément de modèle Java autour d'un pivot, sur un seul axe. */
    public record ElementRotation(String axis, double angle, double[] origin, boolean rescale) {
        public ElementRotation(String axis, double angle, double[] origin) {
            this(axis, angle, origin, false);
        }
        public ElementRotation {
            origin = origin.clone();
        }
    }

    /** Un cuboïde dans le repère du modèle Java (0..16). */
    public record Cuboid(double[] from, double[] to, Map<String, Integer> uvRotations,
                         Map<String, double[]> faceUvs, ElementRotation rotation, CubeFaces faces) {
        public Cuboid(double[] from, double[] to) {
            this(from, to, Map.of(), Map.of(), null, null);
        }

        public Cuboid(double[] from, double[] to, Map<String, Integer> uvRotations) {
            this(from, to, uvRotations, Map.of(), null, null);
        }

        public Cuboid(double[] from, double[] to, Map<String, Integer> uvRotations, ElementRotation rotation) {
            this(from, to, uvRotations, Map.of(), rotation, null);
        }

        public Cuboid(double[] from, double[] to, Map<String, Integer> uvRotations,
                      ElementRotation rotation, CubeFaces faces) {
            this(from, to, uvRotations, Map.of(), rotation, faces);
        }

        public Cuboid {
            from = from.clone();
            to = to.clone();
            uvRotations = Map.copyOf(uvRotations);
            Map<String, double[]> uvCopy = new HashMap<>();
            faceUvs.forEach((face, uv) -> uvCopy.put(face, uv.clone()));
            faceUvs = Map.copyOf(uvCopy);
        }

        public boolean rotated() {
            return rotation != null && Math.abs(rotation.angle()) > 1.0e-6;
        }
    }

    /** Géométrie Bedrock composée de cuboïdes pouvant chacun posséder leurs propres textures par face. */
    public record BlockShape(CubeFaces faces, List<Cuboid> cuboids) {
        public BlockShape(CubeFaces faces, double[] from, double[] to) {
            this(faces, List.of(new Cuboid(from, to, Map.of(), null, faces)));
        }

        public double[] from() {
            double[] out = {16, 16, 16};
            for (Cuboid cube : cuboids) {
                double[][] bounds = bounds(cube);
                for (int i = 0; i < 3; i++) out[i] = Math.min(out[i], bounds[0][i]);
            }
            return out;
        }

        public double[] to() {
            double[] out = {0, 0, 0};
            for (Cuboid cube : cuboids) {
                double[][] bounds = bounds(cube);
                for (int i = 0; i < 3; i++) out[i] = Math.max(out[i], bounds[1][i]);
            }
            return out;
        }

        private static double[][] bounds(Cuboid cube) {
            double[] min = {Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY};
            double[] max = {Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY};
            double[] from = cube.from(), to = cube.to();
            for (int mask = 0; mask < 8; mask++) {
                double[] p = {
                        (mask & 1) == 0 ? from[0] : to[0],
                        (mask & 2) == 0 ? from[1] : to[1],
                        (mask & 4) == 0 ? from[2] : to[2]
                };
                ElementRotation r = cube.rotation();
                if (r != null && Math.abs(r.angle()) > 1.0e-6) {
                    double[] o = r.origin();
                    if (r.rescale()) {
                        double factor = 1.0 / Math.cos(Math.toRadians(Math.abs(r.angle())));
                        switch (r.axis()) {
                            case "x" -> { p[1] = o[1] + (p[1] - o[1]) * factor; p[2] = o[2] + (p[2] - o[2]) * factor; }
                            case "y" -> { p[0] = o[0] + (p[0] - o[0]) * factor; p[2] = o[2] + (p[2] - o[2]) * factor; }
                            case "z" -> { p[0] = o[0] + (p[0] - o[0]) * factor; p[1] = o[1] + (p[1] - o[1]) * factor; }
                            default -> { }
                        }
                    }
                    double x = p[0] - o[0], y = p[1] - o[1], z = p[2] - o[2];
                    double a = Math.toRadians(r.angle()), c = Math.cos(a), s = Math.sin(a);
                    switch (r.axis()) {
                        case "x" -> { p[1] = o[1] + y * c - z * s; p[2] = o[2] + y * s + z * c; }
                        case "y" -> { p[0] = o[0] + x * c + z * s; p[2] = o[2] - x * s + z * c; }
                        case "z" -> { p[0] = o[0] + x * c - y * s; p[1] = o[1] + x * s + y * c; }
                        default -> { }
                    }
                }
                for (int i = 0; i < 3; i++) {
                    min[i] = Math.min(min[i], p[i]);
                    max[i] = Math.max(max[i], p[i]);
                }
            }
            return new double[][]{min, max};
        }

        public boolean fullCube() {
            if (cuboids.size() != 1 || cuboids.get(0).rotated()) return false;
            double[] from = from();
            double[] to = to();
            return close(from[0], 0) && close(from[1], 0) && close(from[2], 0)
                    && close(to[0], 16) && close(to[1], 16) && close(to[2], 16);
        }

        public String key() {
            StringBuilder key = new StringBuilder(faces.key());
            for (Cuboid cube : cuboids) {
                key.append(java.util.Arrays.toString(cube.from())).append(java.util.Arrays.toString(cube.to()))
                        .append(new java.util.TreeMap<>(cube.uvRotations()))
                        .append(cube.faces() == null ? faces.key() : cube.faces().key());
                new java.util.TreeMap<>(cube.faceUvs()).forEach((face, uv) ->
                        key.append(face).append(java.util.Arrays.toString(uv)));
                if (cube.rotation() != null) {
                    key.append(cube.rotation().axis()).append(cube.rotation().angle()).append(cube.rotation().rescale())
                            .append(java.util.Arrays.toString(cube.rotation().origin()));
                }
            }
            return key.toString();
        }
    }

    private static boolean close(double a, double b) {
        return Math.abs(a - b) < 1.0e-5;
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
     * Résout une variante classique ou un état multipart à pièce unique.
     * Les états composites sont exposés par variants() et ne sont fusionnés
     * que lorsque les textures et rotations de toutes les pièces sont compatibles.
     */
    public Variant variant(String blockId, Map<String, String> props) {
        List<Variant> variants = variants(blockId, props);
        return variants == null || variants.size() != 1 ? null : variants.get(0);
    }

    /** Toutes les pièces multipart applicables, dans l'ordre du fichier Java. */
    public List<Variant> variants(String blockId, Map<String, String> props) {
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
            Variant selected = best == null ? null : parseVariant(best.getValue());
            return selected == null ? null : List.of(selected);
        }
        if (!bs.has("multipart") || !bs.get("multipart").isJsonArray()) return null;
        List<Variant> selected = new ArrayList<>();
        for (JsonElement element : bs.getAsJsonArray("multipart")) {
            if (!element.isJsonObject()) continue;
            JsonObject part = element.getAsJsonObject();
            if (part.has("when") && !matchesWhen(part.get("when"), props)) continue;
            if (!part.has("apply")) continue;
            JsonElement apply = part.get("apply");
            if (apply.isJsonArray()) {
                JsonArray choices = apply.getAsJsonArray();
                if (choices.isEmpty()) return null;
                apply = choices.get(0); // Choix déterministe pour un modèle pondéré.
            }
            Variant variant = parseVariant(apply);
            if (variant == null) return null;
            selected.add(variant);
        }
        return selected.isEmpty() ? null : List.copyOf(selected);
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

    /**
     * Fusionne les pièces d'un blockstate multipart lorsque leur rendu peut être
     * représenté par une géométrie unique. Chaque cuboïde conserve ses textures
     * par face et les rotations de bloc doivent être identiques.
     */
    public BlockShape blockShape(List<Variant> variants) {
        if (variants == null || variants.isEmpty()) return null;
        List<Cuboid> cuboids = new ArrayList<>();
        CubeFaces firstFaces = null;
        Variant first = variants.get(0);
        for (Variant variant : variants) {
            if (variant.x() != first.x() || variant.y() != first.y()) return null;
            BlockShape shape = blockShape(variant.model());
            if (shape == null) return null;
            if (firstFaces == null) firstFaces = shape.faces();
            cuboids.addAll(shape.cuboids());
            if (cuboids.size() > 128) return null;
        }
        return firstFaces == null ? null : new BlockShape(firstFaces, List.copyOf(cuboids));
    }

    /**
     * Résout les textures et la forme d'un bloc, y compris ses différents cuboïdes.
     * Les formes simples (dalles, tapis, plaques de pression, trappes) peuvent
     * ainsi être rendues avec une géométrie Bedrock au lieu d'être ignorées.
     */
    public BlockShape blockShape(String modelId) {
        CubeFaces full = cube(modelId);
        if (full != null) return new BlockShape(full, new double[]{0, 0, 0}, new double[]{16, 16, 16});

        Map<String, String> textures = new HashMap<>();
        String current = norm(modelId);
        for (int depth = 0; depth < 25 && current != null; depth++) {
            BlockShape synthetic = syntheticShape(current, textures);
            if (synthetic != null) return synthetic;

            JsonObject m = model(current);
            if (m == null) return null;
            if (m.has("textures") && m.get("textures").isJsonObject()) {
                for (Map.Entry<String, JsonElement> e : m.getAsJsonObject("textures").entrySet()) {
                    if (e.getValue().isJsonPrimitive()) textures.putIfAbsent(e.getKey(), e.getValue().getAsString());
                }
            }
            if (m.has("elements") && m.get("elements").isJsonArray()) {
                JsonArray elements = m.getAsJsonArray("elements");
                if (elements.isEmpty() || elements.size() > 128) return null;
                List<Cuboid> cuboids = new ArrayList<>();
                CubeFaces commonFaces = null;
                String particle = textures.get("particle");
                for (JsonElement elementValue : elements) {
                    if (!elementValue.isJsonObject()) return null;
                    JsonObject element = elementValue.getAsJsonObject();
                    if (!element.has("faces") || !element.get("faces").isJsonObject()) return null;
                    ElementRotation elementRotation = parseElementRotation(element);
                    if (element.has("rotation") && elementRotation == null) return null;
                    double[] from = vector(element, "from");
                    double[] to = vector(element, "to");
                    for (int i = 0; i < 3; i++) {
                        if (from[i] < 0 || to[i] > 16 || to[i] <= from[i]) return null;
                    }
                    JsonObject sourceFaces = element.getAsJsonObject("faces");
                    Map<String, String> faceTextures = new HashMap<>();
                    Map<String, Integer> uvRotations = new HashMap<>();
                    Map<String, double[]> faceUvs = new HashMap<>();
                    Set<String> tinted = new java.util.HashSet<>();
                    for (String face : FACES) {
                        if (!sourceFaces.has(face)) {
                            if (particle == null) return null;
                            faceTextures.put(face, particle);
                            continue;
                        }
                        JsonObject definition = sourceFaces.getAsJsonObject(face);
                        if (!definition.has("texture")) return null;
                        int uvRotation = definition.has("rotation") ? definition.get("rotation").getAsInt() : 0;
                        if (uvRotation != 0 && uvRotation != 90 && uvRotation != 180 && uvRotation != 270) return null;
                        if (uvRotation != 0) uvRotations.put(face, uvRotation);
                        if (definition.has("uv")) {
                            JsonArray uv = definition.getAsJsonArray("uv");
                            if (uv.size() != 4) return null;
                            double u1 = uv.get(0).getAsDouble(), v1 = uv.get(1).getAsDouble();
                            double u2 = uv.get(2).getAsDouble(), v2 = uv.get(3).getAsDouble();
                            if (!Double.isFinite(u1) || !Double.isFinite(v1) || !Double.isFinite(u2) || !Double.isFinite(v2)
                                    || u2 < u1 || v2 < v1) return null;
                            faceUvs.put(face, new double[]{u1, v1, u2, v2});
                        }
                        faceTextures.put(face, definition.get("texture").getAsString());
                        if (definition.has("tintindex")) tinted.add(face);
                    }
                    CubeFaces resolved = build(faceTextures, textures, tinted);
                    if (resolved == null) return null;
                    if (commonFaces == null) commonFaces = resolved;
                    cuboids.add(new Cuboid(from, to, uvRotations, faceUvs, elementRotation, resolved));
                }
                return commonFaces == null ? null : new BlockShape(commonFaces, List.copyOf(cuboids));
            }
            current = m.has("parent") ? norm(m.get("parent").getAsString()) : null;
        }
        return null;
    }

    private static ElementRotation parseElementRotation(JsonObject element) {
        if (!element.has("rotation")) return null;
        if (!element.get("rotation").isJsonObject()) return null;
        JsonObject rotation = element.getAsJsonObject("rotation");
        if (!rotation.has("origin") || !rotation.has("axis") || !rotation.has("angle")) return null;
        boolean rescale = rotation.has("rescale") && rotation.get("rescale").getAsBoolean();
        String axis = rotation.get("axis").getAsString();
        if (!Set.of("x", "y", "z").contains(axis)) return null;
        double angle = rotation.get("angle").getAsDouble();
        if (!Double.isFinite(angle) || angle < -45 || angle > 45) return null;
        double step = angle / 22.5;
        if (Math.abs(step - Math.rint(step)) > 1.0e-6) return null;
        double[] origin = vector(rotation, "origin");
        for (double coordinate : origin) if (coordinate < -16 || coordinate > 32) return null;
        return new ElementRotation(axis, angle, origin, rescale);
    }

    private static double[] vector(JsonObject object, String key) {
        JsonArray array = object.getAsJsonArray(key);
        if (array == null || array.size() != 3) throw new IllegalArgumentException("Vecteur invalide: " + key);
        return new double[]{array.get(0).getAsDouble(), array.get(1).getAsDouble(), array.get(2).getAsDouble()};
    }

    /** Quelques parents vanilla ne sont pas présents dans les JAR de mods : leurs formes sont définies ici. */
    private BlockShape syntheticShape(String parent, Map<String, String> textures) {
        Map<String, String> template = new HashMap<>();
        double[] from;
        double[] to;
        switch (parent) {
            case "minecraft:block/slab" -> {
                from = new double[]{0, 0, 0}; to = new double[]{16, 8, 16};
                template.put("up", "#top"); template.put("down", "#bottom");
                for (String face : List.of("north", "south", "east", "west")) template.put(face, "#side");
            }
            case "minecraft:block/slab_top" -> {
                from = new double[]{0, 8, 0}; to = new double[]{16, 16, 16};
                template.put("up", "#top"); template.put("down", "#bottom");
                for (String face : List.of("north", "south", "east", "west")) template.put(face, "#side");
            }
            case "minecraft:block/carpet" -> {
                from = new double[]{0, 0, 0}; to = new double[]{16, 1, 16};
                for (String face : FACES) template.put(face, "#wool");
            }
            case "minecraft:block/pressure_plate_up", "minecraft:block/pressure_plate_down" -> {
                from = new double[]{1, 0, 1}; to = new double[]{15, 1, 15};
                for (String face : FACES) template.put(face, "#texture");
            }
            case "minecraft:block/button", "minecraft:block/button_pressed" -> {
                from = new double[]{6, 6, 6}; to = new double[]{10, 10, 10};
                for (String face : FACES) template.put(face, "#texture");
            }
            case "minecraft:block/trapdoor_bottom" -> {
                from = new double[]{0, 0, 0}; to = new double[]{16, 3, 16};
                for (String face : FACES) template.put(face, "#texture");
            }
            case "minecraft:block/trapdoor_top" -> {
                from = new double[]{0, 13, 0}; to = new double[]{16, 16, 16};
                for (String face : FACES) template.put(face, "#texture");
            }
            case "minecraft:block/trapdoor_open" -> {
                from = new double[]{0, 0, 0}; to = new double[]{16, 16, 3};
                for (String face : FACES) template.put(face, "#texture");
            }
            default -> { return null; }
        }
        CubeFaces resolved = build(template, textures, Set.of());
        return resolved == null ? null : new BlockShape(resolved, from, to);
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
            if (!face.has("texture") || face.has("uv")) return null;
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
