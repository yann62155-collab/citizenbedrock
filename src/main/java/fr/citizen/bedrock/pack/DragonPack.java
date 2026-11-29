package fr.citizen.bedrock.pack;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Vrais dragons d'Ice and Fire pour les joueurs console.
 *
 * La console ne connaît pas les créatures moddées : les dragons lui sont envoyés comme « dragon de l'End ».
 * Ce pack remplace l'apparence du dragon de l'End côté console par les vrais modèles d'Ice and Fire
 * (feu, glace, foudre), avec leurs 4 couleurs, et des animations tirées des poses du mod (vol, marche, au sol).
 *
 * Type et couleur sont transmis par 4 indicateurs que la console sait lire sur n'importe quelle créature :
 *   type    = accroupi (1) + sprint (2)      -> 1 feu, 2 glace, 3 foudre (0 = vrai dragon de l'End)
 *   couleur = plané (1) + nage (2)           -> 0..3 (variante du mod)
 */
public final class DragonPack {
    public static final String[] TYPES = {"fire", "ice", "lightning"};
    public static final String[][] COLORS = {
            {"red", "green", "bronze", "gray"},
            {"blue", "white", "sapphire", "silver"},
            {"electric", "amythest", "copper", "black"}};
    private static final String TYPE = "(query.is_sneaking + query.is_sprinting * 2)";
    private static final String COLOR = "(query.is_gliding + query.is_swimming * 2)";

    private DragonPack() {
    }

    /**
     * @param rootScale pour chaque type, facteur entre la taille du modèle et la boîte de collision envoyée à la console
     * @return nombre de types de dragons ajoutés
     */
    public static int build(AssetIndex assets, Images images, PackWriter writer, Map<String, Double> rootScale) {
        JsonObject animations = new JsonObject();
        JsonObject controllers = new JsonObject();
        JsonObject textures = new JsonObject();
        JsonObject geometries = new JsonObject();
        JsonArray animate = new JsonArray();
        JsonObject entityAnims = new JsonObject();
        boolean[] ok = new boolean[3];
        int count = 0;
        for (int t = 0; t < 3; t++) {
            String type = TYPES[t];
            String dir = "assets/iceandfire/models/tabula/" + type + "dragon/" + type + "dragon_";
            try {
                byte[] baseBytes = assets.read(dir + "base_male.tbl");
                if (baseBytes == null) continue;
                TabulaConverter.Model base = TabulaConverter.read(baseBytes);
                writer.addJson("models/entity/citizen_" + type + "_dragon.geo.json",
                        TabulaConverter.geometry("geometry.citizen." + type + "_dragon", base, rootScale.getOrDefault(type, 1.0)));
                geometries.addProperty(type, "geometry.citizen." + type + "_dragon");

                List<Map<String, double[][]>> fly = poses(assets, base, dir + "flight", 6);
                List<Map<String, double[][]>> walk = poses(assets, base, dir + "walk", 4);
                Map<String, double[][]> ground = pose(assets, base, dir + "ground.tbl");
                String prefix = "animation.citizen." + type + "_dragon.";
                if (!fly.isEmpty()) animations.add(prefix + "fly", TabulaConverter.keyframes(fly, 1.2));
                if (!walk.isEmpty()) animations.add(prefix + "walk", TabulaConverter.keyframes(walk, 1.4));
                if (ground != null) animations.add(prefix + "ground", TabulaConverter.pose(ground));
                JsonObject scale = new JsonObject();
                scale.addProperty("loop", true);
                JsonObject bones = new JsonObject();
                JsonObject root = new JsonObject();
                root.addProperty("scale", rootScale.getOrDefault(type, 1.0));
                bones.add("root", root);
                scale.add("bones", bones);
                animations.add(prefix + "scale", scale);

                entityAnims.addProperty(type + "_fly", prefix + (fly.isEmpty() ? "scale" : "fly"));
                entityAnims.addProperty(type + "_walk", prefix + (walk.isEmpty() ? "scale" : "walk"));
                entityAnims.addProperty(type + "_ground", prefix + (ground == null ? "scale" : "ground"));
                entityAnims.addProperty(type + "_scale", prefix + "scale");
                entityAnims.addProperty(type + "_ctrl", "controller.animation.citizen." + type + "_dragon");
                controllers.add("controller.animation.citizen." + type + "_dragon", controller(type));

                // condition : ce type (le vrai dragon de l'End, type 0, utilise le modèle de feu)
                String cond = t == 0 ? TYPE + " <= 1" : TYPE + " == " + (t + 1);
                JsonObject a1 = new JsonObject();
                a1.addProperty(type + "_ctrl", cond);
                JsonObject a2 = new JsonObject();
                a2.addProperty(type + "_scale", cond);
                animate.add(a1);
                animate.add(a2);

                for (int c = 0; c < 4; c++) {
                    BufferedImage img = images.texture("iceandfire:models/" + type + "dragon/" + COLORS[t][c] + "_4");
                    if (img == null) img = images.texture("iceandfire:models/" + type + "dragon/" + COLORS[t][c] + "_5");
                    if (img == null) continue;
                    String path = "textures/citizen/dragons/" + type + "_" + COLORS[t][c];
                    writer.addFile(path + ".png", Images.png(img));
                    textures.addProperty(type + "_" + c, path);
                }
                ok[t] = true;
                count++;
            } catch (Exception e) {
                // modèle illisible : ce type garde l'apparence du dragon de l'End
            }
        }
        if (count == 0) return 0;

        JsonObject animFile = new JsonObject();
        animFile.addProperty("format_version", "1.8.0");
        animFile.add("animations", animations);
        writer.addJson("animations/citizen_dragons.animation.json", animFile);
        JsonObject ctrlFile = new JsonObject();
        ctrlFile.addProperty("format_version", "1.10.0");
        ctrlFile.add("animation_controllers", controllers);
        writer.addJson("animation_controllers/citizen_dragons.animation_controllers.json", ctrlFile);

        // render controller : modèle selon le type, texture selon type + couleur
        String fallback = ok[0] ? "fire" : ok[1] ? "ice" : "lightning";
        JsonArray geoArray = new JsonArray();
        JsonArray texArray = new JsonArray();
        for (int t = 0; t < 4; t++) {
            String type = t == 0 ? fallback : (ok[t - 1] ? TYPES[t - 1] : fallback);
            geoArray.add("Geometry." + type);
            for (int c = 0; c < 4; c++) {
                String key = type + "_" + c;
                texArray.add("Texture." + (textures.has(key) ? key : firstTexture(textures)));
            }
        }
        JsonObject rc = new JsonObject();
        JsonObject arrays = new JsonObject();
        JsonObject geoArrays = new JsonObject();
        geoArrays.add("Array.geos", geoArray);
        JsonObject texArrays = new JsonObject();
        texArrays.add("Array.skins", texArray);
        arrays.add("geometries", geoArrays);
        arrays.add("textures", texArrays);
        rc.add("arrays", arrays);
        rc.addProperty("geometry", "Array.geos[" + TYPE + "]");
        JsonArray mats = new JsonArray();
        JsonObject mat = new JsonObject();
        mat.addProperty("*", "Material.default");
        mats.add(mat);
        rc.add("materials", mats);
        JsonArray tex = new JsonArray();
        tex.add("Array.skins[" + TYPE + " * 4 + " + COLOR + "]");
        rc.add("textures", tex);
        JsonObject rcs = new JsonObject();
        rcs.add("controller.render.citizen.dragon", rc);
        JsonObject rcFile = new JsonObject();
        rcFile.addProperty("format_version", "1.8.0");
        rcFile.add("render_controllers", rcs);
        writer.addJson("render_controllers/citizen_dragons.render_controllers.json", rcFile);

        // nouvelle définition du dragon de l'End côté console
        JsonObject desc = new JsonObject();
        desc.addProperty("identifier", "minecraft:ender_dragon");
        JsonObject materials = new JsonObject();
        materials.addProperty("default", "entity_alphatest");
        desc.add("materials", materials);
        desc.add("textures", textures);
        desc.add("geometry", geometries);
        desc.add("animations", entityAnims);
        JsonObject scripts = new JsonObject();
        scripts.add("animate", animate);
        desc.add("scripts", scripts);
        JsonArray rcList = new JsonArray();
        rcList.add("controller.render.citizen.dragon");
        desc.add("render_controllers", rcList);
        JsonObject client = new JsonObject();
        client.add("description", desc);
        JsonObject entity = new JsonObject();
        entity.addProperty("format_version", "1.10.0");
        entity.add("minecraft:client_entity", client);
        writer.addJson("entity/ender_dragon.entity.json", entity);
        return count;
    }

    private static String firstTexture(JsonObject textures) {
        return textures.keySet().iterator().next();
    }

    /** Au sol : immobile ou en marche ; en l'air : vol. */
    private static JsonObject controller(String type) {
        JsonObject states = new JsonObject();
        states.add("ground", state(type + "_ground",
                new String[]{"walk", "query.is_on_ground && query.modified_move_speed > 0.1"},
                new String[]{"fly", "!query.is_on_ground"}));
        states.add("walk", state(type + "_walk",
                new String[]{"ground", "query.is_on_ground && query.modified_move_speed <= 0.1"},
                new String[]{"fly", "!query.is_on_ground"}));
        states.add("fly", state(type + "_fly",
                new String[]{"ground", "query.is_on_ground"}));
        JsonObject ctrl = new JsonObject();
        ctrl.addProperty("initial_state", "ground");
        ctrl.add("states", states);
        return ctrl;
    }

    private static JsonObject state(String animation, String[]... transitions) {
        JsonObject s = new JsonObject();
        JsonArray anims = new JsonArray();
        anims.add(animation);
        s.add("animations", anims);
        JsonArray tr = new JsonArray();
        for (String[] t : transitions) {
            JsonObject o = new JsonObject();
            o.addProperty(t[0], t[1]);
            tr.add(o);
        }
        s.add("transitions", tr);
        s.addProperty("blend_transition", 0.3);
        return s;
    }

    private static List<Map<String, double[][]>> poses(AssetIndex assets, TabulaConverter.Model base, String prefix, int n) {
        List<Map<String, double[][]>> out = new ArrayList<>();
        for (int i = 1; i <= n; i++) {
            Map<String, double[][]> p = pose(assets, base, prefix + i + ".tbl");
            if (p != null) out.add(p);
        }
        return out;
    }

    private static Map<String, double[][]> pose(AssetIndex assets, TabulaConverter.Model base, String path) {
        byte[] bytes = assets.read(path);
        if (bytes == null) return null;
        try {
            return TabulaConverter.delta(base, TabulaConverter.read(bytes));
        } catch (Exception e) {
            return null;
        }
    }
}
