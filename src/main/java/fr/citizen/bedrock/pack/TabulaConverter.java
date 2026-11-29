package fr.citizen.bedrock.pack;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Convertit les modèles Tabula (.tbl, utilisés par Ice and Fire) en géométrie Bedrock,
 * et les poses Tabula (vol, marche...) en animations Bedrock.
 *
 * Repères : Java (ModelPart) a l'axe Y vers le bas et l'origine des pieds à y = 24 ;
 * Bedrock a l'axe Y vers le haut et l'axe X inversé.
 */
public final class TabulaConverter {
    /** Un cube Tabula avec sa position absolue (somme des points de rotation des parents). */
    record Part(String key, String name, String parentKey, double[] position, double[] absolute, double[] offset,
                int[] dims, double[] rotation, int[] uv, boolean mirror, double inflate) {
    }

    public record Model(int textureWidth, int textureHeight, List<Part> parts) {
    }

    private TabulaConverter() {
    }

    /** Lit le model.json contenu dans un fichier .tbl (zip). */
    public static Model read(byte[] tbl) throws IOException {
        JsonObject root = null;
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(tbl))) {
            ZipEntry e;
            while ((e = zip.getNextEntry()) != null) {
                if (e.getName().equals("model.json")) {
                    root = JsonParser.parseString(new String(zip.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
                    break;
                }
            }
        }
        if (root == null) throw new IOException("model.json absent");
        List<Part> parts = new ArrayList<>();
        Map<String, Integer> seen = new HashMap<>();
        for (JsonElement c : root.getAsJsonArray("cubes")) walk(c.getAsJsonObject(), null, new double[3], "", parts, seen);
        return new Model(root.get("textureWidth").getAsInt(), root.get("textureHeight").getAsInt(), parts);
    }

    private static void walk(JsonObject c, String parentKey, double[] parentAbs, String path, List<Part> out, Map<String, Integer> seen) {
        String name = c.get("name").getAsString();
        String p = path.isEmpty() ? name : path + "/" + name;
        // même nom à la même place (ex. deux « Horn ») : on numérote
        int n = seen.merge(p, 1, Integer::sum);
        String key = n == 1 ? p : p + "#" + n;
        double[] pos = vec(c, "position");
        double[] abs = {parentAbs[0] + pos[0], parentAbs[1] + pos[1], parentAbs[2] + pos[2]};
        double[] dimsD = vec(c, "dimensions");
        JsonArray tx = c.getAsJsonArray("txOffset");
        Part part = new Part(key, name, parentKey, pos, abs, vec(c, "offset"),
                new int[]{(int) Math.round(dimsD[0]), (int) Math.round(dimsD[1]), (int) Math.round(dimsD[2])},
                vec(c, "rotation"), new int[]{tx.get(0).getAsInt(), tx.get(1).getAsInt()},
                c.has("txMirror") && c.get("txMirror").getAsBoolean(), c.has("mcScale") ? c.get("mcScale").getAsDouble() : 0);
        boolean hidden = c.has("hidden") && c.get("hidden").getAsBoolean();
        if (!hidden) out.add(part);
        if (c.has("children")) {
            for (JsonElement ch : c.getAsJsonArray("children")) walk(ch.getAsJsonObject(), key, abs, p, out, seen);
        }
    }

    private static double[] vec(JsonObject o, String key) {
        JsonArray a = o.getAsJsonArray(key);
        return new double[]{a.get(0).getAsDouble(), a.get(1).getAsDouble(), a.get(2).getAsDouble()};
    }

    /** Nom de bone Bedrock (unique, caractères simples). */
    static String bone(String key) {
        StringBuilder sb = new StringBuilder();
        for (char ch : key.toLowerCase(java.util.Locale.ROOT).toCharArray()) {
            sb.append(Character.isLetterOrDigit(ch) ? ch : '_');
        }
        return sb.toString();
    }

    /** Géométrie Bedrock « geometry.<id> ». Toutes les pièces sont sous un bone « root » (pour l'échelle). */
    public static JsonObject geometry(String identifier, Model model) {
        return geometry(identifier, model, 1.0);
    }

    /** @param boundsScale agrandissement appliqué ensuite au bone « root » (pour ne pas faire disparaître le modèle trop tôt) */
    public static JsonObject geometry(String identifier, Model model, double boundsScale) {
        JsonObject geo = new JsonObject();
        geo.addProperty("format_version", "1.12.0");
        JsonArray list = new JsonArray();
        JsonObject g = new JsonObject();
        JsonObject desc = new JsonObject();
        desc.addProperty("identifier", identifier);
        desc.addProperty("texture_width", model.textureWidth());
        desc.addProperty("texture_height", model.textureHeight());
        double bw = Math.max(4, 8 * boundsScale);
        desc.addProperty("visible_bounds_width", Math.round(bw));
        desc.addProperty("visible_bounds_height", Math.round(bw * 0.8));
        desc.add("visible_bounds_offset", arr(0, bw * 0.3, 0));
        g.add("description", desc);
        JsonArray bones = new JsonArray();
        JsonObject root = new JsonObject();
        root.addProperty("name", "root");
        root.add("pivot", arr(0, 0, 0));
        bones.add(root);
        for (Part p : model.parts()) {
            JsonObject b = new JsonObject();
            b.addProperty("name", bone(p.key()));
            b.addProperty("parent", p.parentKey() == null ? "root" : bone(p.parentKey()));
            double[] a = p.absolute();
            b.add("pivot", arr(-a[0], 24 - a[1], a[2]));
            if (p.rotation()[0] != 0 || p.rotation()[1] != 0 || p.rotation()[2] != 0) {
                b.add("rotation", arr(-p.rotation()[0], -p.rotation()[1], p.rotation()[2]));
            }
            JsonArray cubes = new JsonArray();
            JsonObject cube = new JsonObject();
            double[] o = p.offset();
            int[] d = p.dims();
            cube.add("origin", arr(-(a[0] + o[0] + d[0]), 24 - (a[1] + o[1] + d[1]), a[2] + o[2]));
            cube.add("size", arr(d[0], d[1], d[2]));
            cube.add("uv", arr(p.uv()[0], p.uv()[1]));
            if (p.inflate() != 0) cube.addProperty("inflate", p.inflate());
            if (p.mirror()) cube.addProperty("mirror", true);
            cubes.add(cube);
            b.add("cubes", cubes);
            bones.add(b);
        }
        g.add("bones", bones);
        list.add(g);
        geo.add("minecraft:geometry", list);
        return geo;
    }

    /**
     * Différence entre une pose et le modèle de base, pour chaque pièce (rotation et position) :
     * c'est ce qu'une animation Bedrock ajoute à la pose de repos.
     */
    public static Map<String, double[][]> delta(Model base, Model pose) {
        Map<String, Part> byKey = new HashMap<>();
        for (Part p : pose.parts()) byKey.put(p.key(), p);
        Map<String, double[][]> out = new LinkedHashMap<>();
        for (Part b : base.parts()) {
            Part p = byKey.get(b.key());
            if (p == null) continue;
            double[] rot = {-(p.rotation()[0] - b.rotation()[0]), -(p.rotation()[1] - b.rotation()[1]), p.rotation()[2] - b.rotation()[2]};
            double[] pos = {-(p.position()[0] - b.position()[0]), -(p.position()[1] - b.position()[1]), p.position()[2] - b.position()[2]};
            if (isZero(rot) && isZero(pos)) continue;
            out.put(bone(b.key()), new double[][]{rot, pos});
        }
        return out;
    }

    private static boolean isZero(double[] v) {
        return Math.abs(v[0]) < 0.01 && Math.abs(v[1]) < 0.01 && Math.abs(v[2]) < 0.01;
    }

    /** Animation en boucle passant par plusieurs poses (images clés régulières). */
    public static JsonObject keyframes(List<Map<String, double[][]>> frames, double length) {
        JsonObject anim = new JsonObject();
        anim.addProperty("loop", true);
        anim.addProperty("animation_length", length);
        JsonObject bones = new JsonObject();
        java.util.Set<String> all = new java.util.LinkedHashSet<>();
        for (Map<String, double[][]> f : frames) all.addAll(f.keySet());
        int n = frames.size();
        for (String bone : all) {
            JsonObject rot = new JsonObject();
            JsonObject pos = new JsonObject();
            boolean anyPos = false;
            for (int i = 0; i <= n; i++) {
                double[][] v = frames.get(i % n).getOrDefault(bone, new double[][]{{0, 0, 0}, {0, 0, 0}});
                String t = String.format(java.util.Locale.ROOT, "%.4f", length * i / n);
                rot.add(t, arr(v[0][0], v[0][1], v[0][2]));
                pos.add(t, arr(v[1][0], v[1][1], v[1][2]));
                if (!isZero(v[1])) anyPos = true;
            }
            JsonObject b = new JsonObject();
            b.add("rotation", rot);
            if (anyPos) b.add("position", pos);
            bones.add(bone, b);
        }
        anim.add("bones", bones);
        return anim;
    }

    /** Pose fixe (assis, plané...). */
    public static JsonObject pose(Map<String, double[][]> pose) {
        JsonObject anim = new JsonObject();
        anim.addProperty("loop", true);
        JsonObject bones = new JsonObject();
        for (Map.Entry<String, double[][]> e : pose.entrySet()) {
            JsonObject b = new JsonObject();
            b.add("rotation", arr(e.getValue()[0][0], e.getValue()[0][1], e.getValue()[0][2]));
            if (!isZero(e.getValue()[1])) b.add("position", arr(e.getValue()[1][0], e.getValue()[1][1], e.getValue()[1][2]));
            bones.add(e.getKey(), b);
        }
        anim.add("bones", bones);
        return anim;
    }

    static JsonArray arr(double... v) {
        JsonArray a = new JsonArray();
        for (double d : v) a.add(Math.round(d * 10000.0) / 10000.0);
        return a;
    }
}
