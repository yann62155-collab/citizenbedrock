package fr.citizen.bedrock.pack;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Écrit le pack de ressources Bedrock (.mcpack) et les fichiers de correspondance Geyser
 * (objets : custom_model_data -> objet Bedrock texturé ; blocs : état vanilla réservé -> bloc Bedrock texturé).
 */
public final class PackWriter {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    /** Un objet moddé affiché avec sa vraie icône. */
    public record ItemEntry(String javaBase, int cmd, String bedrockId, String name, int maxStack, int baseMaxStack,
                            boolean handheld, BufferedImage icon, String armorSlot, BufferedImage armorTexture) {
        public ItemEntry(String javaBase, int cmd, String bedrockId, String name, int maxStack, int baseMaxStack,
                         boolean handheld, BufferedImage icon) {
            this(javaBase, cmd, bedrockId, name, maxStack, baseMaxStack, handheld, icon, null, null);
        }
    }

    /** Apparence d'un bloc plein moddé. */
    public record BlockLook(ModelResolver.CubeFaces faces, ModelResolver.Shape shape, int rotX, int rotY, int light, float hardness) {
        public BlockLook(ModelResolver.CubeFaces faces, int rotX, int rotY, int light, float hardness) {
            this(faces, null, rotX, rotY, light, hardness);
        }

        public String key() {
            return (shape != null ? shape.key() : faces.key()) + rotX + "," + rotY + "," + light + "," + Math.round(hardness * 10);
        }
    }

    /** Un état vanilla réservé (ex. « minecraft:note_block » + « instrument=bell,note=3,powered=false ») et ce qu'il affiche. */
    public record BlockSlot(String javaBlock, String properties, BlockLook look) {
    }

    public record Result(boolean changed, int version, int items, int blocks, int textures, String hash) {
    }

    private final Images images;
    private final Map<String, byte[]> files = new TreeMap<>();
    private final Map<String, String> terrainKeys = new LinkedHashMap<>();
    private final Map<String, String> renderMethods = new LinkedHashMap<>();

    public PackWriter(Images images) {
        this.images = images;
    }

    /** Fichier supplémentaire du pack (modèles de créatures, animations...). */
    /**
     * Boîte de collision/sélection Bedrock : Geyser refuse toute boîte qui dépasse le bloc (0 à 16),
     * ce qui faisait échouer toutes les apparences du même bloc réservé. On la ramène dans le bloc.
     */
    static JsonObject boundsBox(double[] b) {
        double x0 = clamp(b[0]), y0 = clamp(b[1]), z0 = clamp(b[2]);
        double x1 = clamp(b[3]), y1 = clamp(b[4]), z1 = clamp(b[5]);
        if (x1 - x0 < 1) { x0 = Math.min(x0, 15); x1 = x0 + 1; }
        if (y1 - y0 < 1) { y0 = Math.min(y0, 15); y1 = y0 + 1; }
        if (z1 - z0 < 1) { z0 = Math.min(z0, 15); z1 = z0 + 1; }
        JsonObject box = new JsonObject();
        JsonArray origin = new JsonArray();
        // Bedrock : x inversé par rapport à Java, origine au centre du bloc
        origin.add(round(8 - x1));
        origin.add(round(y0));
        origin.add(round(z0 - 8));
        box.add("origin", origin);
        JsonArray size = new JsonArray();
        size.add(round(x1 - x0));
        size.add(round(y1 - y0));
        size.add(round(z1 - z0));
        box.add("size", size);
        return box;
    }

    private static double clamp(double v) {
        return Math.max(0, Math.min(16, v));
    }

    public void addFile(String path, byte[] content) {
        files.put(path, content);
    }

    public void addJson(String path, JsonObject json) {
        files.put(path, GSON.toJson(json).getBytes(StandardCharsets.UTF_8));
    }

    /**
     * @param previousHash empreinte du pack précédent (pour savoir s'il a changé)
     * @param previousVersion version précédente : +1 si le contenu change (les consoles retéléchargent)
     */
    public Result write(Path packFile, Path mappingsDir, List<ItemEntry> items, List<BlockSlot> blocks,
                        String headerUuid, String moduleUuid, String previousHash, int previousVersion) throws IOException {
        // ----- objets
        JsonObject itemTextures = new JsonObject();
        itemTextures.addProperty("resource_pack_name", "citizen");
        itemTextures.addProperty("texture_name", "atlas.items");
        JsonObject itemData = new JsonObject();
        itemTextures.add("texture_data", itemData);
        Map<String, JsonArray> byBase = new TreeMap<>();
        for (ItemEntry e : items) {
            String icon = e.bedrockId().replace(':', '.');
            String path = shortPath("textures/citizen/items/", e.bedrockId().substring(e.bedrockId().indexOf(':') + 1));
            files.put(path + ".png", Images.png(e.icon()));
            JsonObject tex = new JsonObject();
            tex.addProperty("textures", path);
            itemData.add(icon, tex);

            JsonObject def = new JsonObject();
            def.addProperty("type", "legacy");
            def.addProperty("custom_model_data", e.cmd());
            def.addProperty("bedrock_identifier", e.bedrockId());
            def.addProperty("display_name", e.name());
            JsonObject options = new JsonObject();
            options.addProperty("icon", icon);
            options.addProperty("allow_offhand", true);
            if (e.handheld()) options.addProperty("display_handheld", true);
            options.addProperty("creative_category", "items");
            def.add("bedrock_options", options);
            if (e.maxStack() != e.baseMaxStack() && e.maxStack() >= 1 && e.maxStack() <= 99 && e.baseMaxStack() > 1) {
                JsonObject components = new JsonObject();
                components.addProperty("minecraft:max_stack_size", e.maxStack());
                def.add("components", components);
            }
            byBase.computeIfAbsent(e.javaBase(), k -> new JsonArray()).add(def);
            if (e.armorSlot() != null && e.armorTexture() != null) armor(e);
        }
        files.put("textures/item_texture.json", GSON.toJson(itemTextures).getBytes(StandardCharsets.UTF_8));
        JsonObject itemMappings = new JsonObject();
        itemMappings.addProperty("format_version", 2);
        JsonObject mappedItems = new JsonObject();
        byBase.forEach(mappedItems::add);
        itemMappings.add("items", mappedItems);

        // ----- blocs
        JsonObject blockMappings = new JsonObject();
        blockMappings.addProperty("format_version", 1);
        JsonObject mappedBlocks = new JsonObject();
        Map<String, JsonObject> overridesByBlock = new TreeMap<>();
        for (BlockSlot slot : blocks) {
            JsonObject override = blockComponents(slot.look());
            if (override == null) continue;
            overridesByBlock.computeIfAbsent(slot.javaBlock(), k -> new JsonObject()).add(slot.properties(), override);
        }
        int n = 0;
        for (Map.Entry<String, JsonObject> e : overridesByBlock.entrySet()) {
            JsonObject def = new JsonObject();
            def.addProperty("name", "citizen_blocks_" + (n++));
            def.addProperty("display_name", "Bloc du royaume");
            def.addProperty("only_override_states", true);
            def.addProperty("included_in_creative_inventory", false);
            def.addProperty("place_air", true);
            def.add("state_overrides", e.getValue());
            mappedBlocks.add(e.getKey(), def);
        }
        blockMappings.add("blocks", mappedBlocks);
        JsonObject terrain = new JsonObject();
        terrain.addProperty("resource_pack_name", "citizen");
        terrain.addProperty("texture_name", "atlas.terrain");
        terrain.addProperty("padding", 8);
        terrain.addProperty("num_mip_levels", 4);
        JsonObject terrainData = new JsonObject();
        terrainKeys.forEach((key, path) -> {
            JsonObject t = new JsonObject();
            t.addProperty("textures", path);
            terrainData.add(key, t);
        });
        terrain.add("texture_data", terrainData);
        files.put("textures/terrain_texture.json", GSON.toJson(terrain).getBytes(StandardCharsets.UTF_8));

        byte[] itemJson = GSON.toJson(itemMappings).getBytes(StandardCharsets.UTF_8);
        byte[] blockJson = GSON.toJson(blockMappings).getBytes(StandardCharsets.UTF_8);

        // ----- empreinte : on ne change la version que si le contenu change
        String hash = hash(itemJson, blockJson);
        boolean changed = !hash.equals(previousHash) || !Files.exists(packFile);
        int version = changed ? previousVersion + 1 : previousVersion;

        JsonObject manifest = new JsonObject();
        manifest.addProperty("format_version", 2);
        JsonObject header = new JsonObject();
        header.addProperty("name", "Royaume de Citizen");
        header.addProperty("description", "Textures des mods du serveur Citizen");
        header.addProperty("uuid", headerUuid);
        header.add("version", version(version));
        header.add("min_engine_version", array(1, 21, 0));
        manifest.add("header", header);
        JsonArray modules = new JsonArray();
        JsonObject module = new JsonObject();
        module.addProperty("type", "resources");
        module.addProperty("uuid", moduleUuid);
        module.add("version", version(version));
        modules.add(module);
        manifest.add("modules", modules);
        files.put("manifest.json", GSON.toJson(manifest).getBytes(StandardCharsets.UTF_8));

        Files.createDirectories(mappingsDir);
        Files.createDirectories(packFile.getParent());
        if (changed) {
            writeZip(packFile);
        }
        writeIfDifferent(mappingsDir.resolve("citizen_items.json"), itemJson);
        writeIfDifferent(mappingsDir.resolve("citizen_blocks.json"), blockJson);
        return new Result(changed, version, items.size(), overridesByBlock.values().stream().mapToInt(JsonObject::size).sum(),
                terrainKeys.size(), hash);
    }

    /** Armure portée : « attachable » Bedrock avec la texture de l'armure du mod sur le modèle d'armure du joueur. */
    private void armor(ItemEntry e) {
        String key = e.bedrockId().substring(e.bedrockId().indexOf(':') + 1);
        String texture = shortPath("textures/citizen/armor/", key);
        files.put(texture + ".png", Images.png(e.armorTexture()));
        String layer = switch (e.armorSlot()) {
            case "helmet" -> "helmet_layer_visible";
            case "chestplate" -> "chest_layer_visible";
            case "leggings" -> "leg_layer_visible";
            default -> "boot_layer_visible";
        };
        JsonObject desc = new JsonObject();
        desc.addProperty("identifier", e.bedrockId());
        JsonObject materials = new JsonObject();
        materials.addProperty("default", "armor");
        materials.addProperty("enchanted", "armor_enchanted");
        desc.add("materials", materials);
        JsonObject textures = new JsonObject();
        textures.addProperty("default", texture);
        textures.addProperty("enchanted", "textures/misc/enchanted_actor_glint");
        desc.add("textures", textures);
        JsonObject geometry = new JsonObject();
        geometry.addProperty("default", "geometry.player.armor." + e.armorSlot());
        desc.add("geometry", geometry);
        JsonObject scripts = new JsonObject();
        scripts.addProperty("parent_setup", "variable." + layer + " = 0.0;");
        desc.add("scripts", scripts);
        JsonArray controllers = new JsonArray();
        controllers.add("controller.render.armor");
        desc.add("render_controllers", controllers);
        JsonObject attachable = new JsonObject();
        attachable.add("description", desc);
        JsonObject root = new JsonObject();
        root.addProperty("format_version", "1.10.0");
        root.add("minecraft:attachable", attachable);
        files.put("attachables/citizen/" + key + ".json", GSON.toJson(root).getBytes(StandardCharsets.UTF_8));
    }

    private final Map<String, String> geometries = new HashMap<>();

    /** Bloc 3D (meuble, déco, plante...) : modèle Java converti en géométrie Bedrock. */
    private JsonObject shapeComponents(BlockLook look) {
        ModelResolver.Shape shape = look.shape();
        Map<String, String> instanceByTexture = new LinkedHashMap<>();
        JsonObject materials = new JsonObject();
        String method = "alpha_test";
        boolean blend = false;
        for (ModelResolver.ShapeElement el : shape.elements()) {
            for (ModelResolver.ShapeFace f : el.faces().values()) {
                String tkey = f.texture() + (f.tinted() ? "#t" : "");
                if (instanceByTexture.containsKey(tkey)) continue;
                String terrain = terrainTexture(f.texture(), f.tinted());
                if (terrain == null) continue;
                if ("blend".equals(renderMethods.get(terrain))) blend = true;
                instanceByTexture.put(tkey, terrain);
            }
        }
        if (instanceByTexture.isEmpty()) return null;
        if (blend) method = "blend";
        int i = 0;
        Map<String, String> names = new HashMap<>();
        for (Map.Entry<String, String> e : instanceByTexture.entrySet()) {
            String name = i == 0 ? "*" : "m" + i;
            names.put(e.getKey(), name);
            JsonObject m = material(e.getValue(), method);
            m.addProperty("ambient_occlusion", false);
            materials.add(name, m);
            i++;
        }
        String geoKey = shape.key();
        String geometryId = geometries.get(geoKey);
        if (geometryId == null) {
            geometryId = "geometry.citizen.b" + geometries.size();
            geometries.put(geoKey, geometryId);
            files.put("models/blocks/citizen/b" + (geometries.size() - 1) + ".geo.json",
                    GSON.toJson(geometry(geometryId, shape, names)).getBytes(StandardCharsets.UTF_8));
        }
        JsonObject o = new JsonObject();
        o.addProperty("geometry", geometryId);
        o.add("material_instances", materials);
        JsonObject box = boundsBox(shape.bounds());
        o.add("collision_box", box);
        o.add("selection_box", box.deepCopy());
        if (look.light() > 0) o.addProperty("light_emission", Math.min(15, look.light()));
        o.addProperty("light_dampening", 0);
        if (look.rotX() != 0 || look.rotY() != 0) {
            JsonObject transformation = new JsonObject();
            transformation.add("rotation", array((360 - look.rotX()) % 360, (360 - look.rotY()) % 360, 0));
            o.add("transformation", transformation);
        }
        return o;
    }

    private static double round(double v) {
        return Math.round(v * 1000) / 1000.0;
    }

    /** Géométrie Bedrock (format 1.12) d'une forme Java : même conversion que les outils Java -> Bedrock de Geyser. */
    private static JsonObject geometry(String id, ModelResolver.Shape shape, Map<String, String> names) {
        JsonObject root = new JsonObject();
        root.addProperty("format_version", "1.12.0");
        JsonArray list = new JsonArray();
        JsonObject geo = new JsonObject();
        JsonObject desc = new JsonObject();
        desc.addProperty("identifier", id);
        desc.addProperty("texture_width", 16);
        desc.addProperty("texture_height", 16);
        desc.addProperty("visible_bounds_width", 2);
        desc.addProperty("visible_bounds_height", 2.5);
        JsonArray vo = new JsonArray();
        vo.add(0);
        vo.add(0.75);
        vo.add(0);
        desc.add("visible_bounds_offset", vo);
        geo.add("description", desc);
        JsonArray bones = new JsonArray();
        JsonObject bone = new JsonObject();
        bone.addProperty("name", "block");
        JsonArray pivot = new JsonArray();
        pivot.add(0);
        pivot.add(0);
        pivot.add(0);
        bone.add("pivot", pivot);
        JsonArray cubes = new JsonArray();
        for (ModelResolver.ShapeElement el : shape.elements()) {
            double[] f = el.from(), t = el.to();
            JsonObject cube = new JsonObject();
            JsonArray origin = new JsonArray();
            origin.add(round(8 - t[0]));
            origin.add(round(f[1]));
            origin.add(round(f[2] - 8));
            cube.add("origin", origin);
            JsonArray size = new JsonArray();
            size.add(round(t[0] - f[0]));
            size.add(round(t[1] - f[1]));
            size.add(round(t[2] - f[2]));
            cube.add("size", size);
            if (el.rotAxis() != null) {
                double[] o = el.rotOrigin();
                JsonArray p = new JsonArray();
                p.add(round(8 - o[0]));
                p.add(round(o[1]));
                p.add(round(o[2] - 8));
                cube.add("pivot", p);
                JsonArray r = new JsonArray();
                double a = el.rotAngle();
                r.add(el.rotAxis().equals("x") ? -a : 0);
                r.add(el.rotAxis().equals("y") ? -a : 0);
                r.add(el.rotAxis().equals("z") ? a : 0);
                cube.add("rotation", r);
            }
            JsonObject uv = new JsonObject();
            for (Map.Entry<String, ModelResolver.ShapeFace> fe : el.faces().entrySet()) {
                ModelResolver.ShapeFace face = fe.getValue();
                String name = names.get(face.texture() + (face.tinted() ? "#t" : ""));
                if (name == null) continue;
                double[] u = face.uv() != null ? face.uv() : autoUv(fe.getKey(), f, t);
                JsonObject fo = new JsonObject();
                JsonArray a = new JsonArray();
                JsonArray s = new JsonArray();
                if (fe.getKey().equals("up")) {
                    a.add(round(u[2]));
                    a.add(round(u[3]));
                    s.add(round(u[0] - u[2]));
                    s.add(round(u[1] - u[3]));
                } else if (fe.getKey().equals("down")) {
                    a.add(round(u[2]));
                    a.add(round(u[1]));
                    s.add(round(u[0] - u[2]));
                    s.add(round(u[3] - u[1]));
                } else {
                    a.add(round(u[0]));
                    a.add(round(u[1]));
                    s.add(round(u[2] - u[0]));
                    s.add(round(u[3] - u[1]));
                }
                fo.add("uv", a);
                fo.add("uv_size", s);
                fo.addProperty("material_instance", name);
                uv.add(fe.getKey(), fo);
            }
            cube.add("uv", uv);
            cubes.add(cube);
        }
        bone.add("cubes", cubes);
        bones.add(bone);
        geo.add("bones", bones);
        list.add(geo);
        root.add("minecraft:geometry", list);
        return root;
    }

    /** uv Java par défaut quand le modèle n'en donne pas (projection de la face sur la texture). */
    private static double[] autoUv(String face, double[] f, double[] t) {
        return switch (face) {
            case "north" -> new double[]{16 - t[0], 16 - t[1], 16 - f[0], 16 - f[1]};
            case "south" -> new double[]{f[0], 16 - t[1], t[0], 16 - f[1]};
            case "east" -> new double[]{16 - t[2], 16 - t[1], 16 - f[2], 16 - f[1]};
            case "west" -> new double[]{f[2], 16 - t[1], t[2], 16 - f[1]};
            case "up" -> new double[]{f[0], f[2], t[0], t[2]};
            default -> new double[]{f[0], 16 - t[2], t[0], 16 - f[2]};
        };
    }

    private JsonObject blockComponents(BlockLook look) {
        if (look.shape() != null) return shapeComponents(look);
        JsonObject materials = new JsonObject();
        String common = null;
        boolean allSame = true;
        Map<String, String> keys = new LinkedHashMap<>();
        for (String face : ModelResolver.FACES) {
            String key = terrainTexture(look.faces().textures().get(face), look.faces().tinted().contains(face));
            if (key == null) return null;
            keys.put(face, key);
            if (common == null) common = key;
            else if (!common.equals(key)) allSame = false;
        }
        String method = "opaque";
        for (String key : keys.values()) {
            String m = renderMethods.getOrDefault(key, "opaque");
            if (m.equals("blend")) method = "blend";
            else if (m.equals("alpha_test") && !method.equals("blend")) method = "alpha_test";
        }
        JsonObject star = material(allSame ? common : keys.get("north"), method);
        materials.add("*", star);
        if (!allSame) {
            for (Map.Entry<String, String> e : keys.entrySet()) materials.add(e.getKey(), material(e.getValue(), method));
        }
        JsonObject o = new JsonObject();
        o.add("material_instances", materials);
        // le bloc vanilla réservé peut être sans collision (fil de redstone) : on force un cube plein
        JsonObject box = new JsonObject();
        box.add("origin", array(-8, 0, -8));
        box.add("size", array(16, 16, 16));
        o.add("collision_box", box);
        o.add("selection_box", box.deepCopy());
        if (look.light() > 0) o.addProperty("light_emission", Math.min(15, look.light()));
        o.addProperty("light_dampening", method.equals("opaque") ? 15 : 1);
        // pas de « destructible_by_mining » : c'est Geyser (puis le serveur) qui règle la durée de casse
        if (look.rotX() != 0 || look.rotY() != 0) {
            JsonObject transformation = new JsonObject();
            // Java tourne dans le sens horaire, Bedrock dans le sens trigonométrique
            transformation.add("rotation", array((360 - look.rotX()) % 360, (360 - look.rotY()) % 360, 0));
            o.add("transformation", transformation);
        }
        return o;
    }

    private static JsonObject material(String texture, String method) {
        JsonObject m = new JsonObject();
        m.addProperty("texture", texture);
        m.addProperty("render_method", method);
        m.addProperty("face_dimming", true);
        m.addProperty("ambient_occlusion", true);
        return m;
    }

    /** Copie une texture de bloc dans le pack (teinte appliquée si besoin) et renvoie sa clé terrain_texture. */
    private String terrainTexture(String tex, boolean tinted) {
        String n = ModelResolver.norm(tex);
        String key = "citizen_" + sanitize(n.replace(':', '_')) + (tinted ? "_tint" : "");
        if (terrainKeys.containsKey(key)) return key;
        BufferedImage img = images.texture(n);
        if (img == null) return null;
        if (tinted) img = Images.tint(img, Images.FOLIAGE);
        String path = shortPath("textures/citizen/blocks/", key.substring("citizen_".length()));
        files.put(path + ".png", Images.png(img));
        terrainKeys.put(key, path);
        renderMethods.put(key, Images.renderMethod(img));
        return key;
    }

    public static String sanitize(String s) {
        StringBuilder sb = new StringBuilder();
        for (char c : s.toLowerCase(Locale.ROOT).toCharArray()) {
            sb.append((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_' ? c : '_');
        }
        return sb.toString();
    }

    private String hash(byte[]... extra) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            for (Map.Entry<String, byte[]> e : files.entrySet()) {
                if (e.getKey().equals("manifest.json")) continue;
                md.update(e.getKey().getBytes(StandardCharsets.UTF_8));
                md.update(e.getValue());
            }
            for (byte[] b : extra) md.update(b);
            return HexFormat.of().formatHex(md.digest()).substring(0, 32);
        } catch (Exception e) {
            return String.valueOf(System.nanoTime());
        }
    }

    private void writeZip(Path packFile) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            for (Map.Entry<String, byte[]> e : files.entrySet()) {
                ZipEntry entry = new ZipEntry(e.getKey());
                entry.setTime(0);
                zip.putNextEntry(entry);
                zip.write(e.getValue());
                zip.closeEntry();
            }
        }
        Path tmp = packFile.resolveSibling(packFile.getFileName() + ".tmp");
        Files.write(tmp, bytes.toByteArray());
        Files.move(tmp, packFile, StandardCopyOption.REPLACE_EXISTING);
    }

    private static void writeIfDifferent(Path file, byte[] content) throws IOException {
        if (Files.exists(file) && java.util.Arrays.equals(Files.readAllBytes(file), content)) return;
        Files.write(file, content);
    }

    private static JsonArray version(int v) {
        return array(1, 0, v);
    }

    private static JsonArray array(Number... values) {
        JsonArray a = new JsonArray();
        for (Number v : values) a.add(v);
        return a;
    }

    public static List<String> nothing() {
        return new ArrayList<>();
    }

    /** Chemins de 80 caractères ou plus : certaines consoles n'affichent pas la texture. On raccourcit avec une empreinte. */
    static String shortPath(String prefix, String name) {
        if ((prefix + name + ".png").length() < 76) return prefix + name;
        String hash = Integer.toHexString(name.hashCode() & 0x7fffffff);
        int keep = Math.max(8, 70 - prefix.length() - hash.length() - 5);
        return prefix + name.substring(0, Math.min(name.length(), keep)) + "_" + hash;
    }
}
