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

    /** Apparence et géométrie d'un bloc moddé. */
    public record BlockLook(ModelResolver.BlockShape shape, int rotX, int rotY, int light, float hardness) {
        public String key() {
            return shape.key() + rotX + "," + rotY + "," + light + "," + Math.round(hardness * 10);
        }
    }

    /** Un état vanilla réservé (ex. « minecraft:note_block » + « instrument=bell,note=3,powered=false ») et ce qu'il affiche. */
    public record BlockSlot(String javaBlock, String properties, BlockLook look) {
    }

    public record Result(boolean changed, int version, int items, int blocks, int textures, int animatedTextures, String hash) {
    }

    private final Images images;
    private final Map<String, byte[]> files = new TreeMap<>();
    private final Map<String, String> terrainKeys = new LinkedHashMap<>();
    private final Map<String, String> renderMethods = new LinkedHashMap<>();
    private final JsonArray flipbooks = new JsonArray();

    public PackWriter(Images images) {
        this.images = images;
    }

    /** Fichier supplémentaire du pack (modèles de créatures, animations...). */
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
            String path = "textures/citizen/items/" + e.bedrockId().substring(e.bedrockId().indexOf(':') + 1);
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
        if (!flipbooks.isEmpty()) {
            files.put("textures/flipbook_textures.json", GSON.toJson(flipbooks).getBytes(StandardCharsets.UTF_8));
        }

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
                terrainKeys.size(), flipbooks.size(), hash);
    }

    /** Armure portée : « attachable » Bedrock avec la texture de l'armure du mod sur le modèle d'armure du joueur. */
    private void armor(ItemEntry e) {
        String key = e.bedrockId().substring(e.bedrockId().indexOf(':') + 1);
        String texture = "textures/citizen/armor/" + key;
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

    private JsonObject blockComponents(BlockLook look) {
        ModelResolver.CubeFaces faces = look.shape().faces();
        boolean partialGeometry = !look.shape().fullCube();
        JsonObject materials = new JsonObject();
        String common = null;
        boolean allSame = true;
        Map<String, String> keys = new LinkedHashMap<>();
        for (String face : ModelResolver.FACES) {
            String key = terrainTexture(faces.textures().get(face), faces.tinted().contains(face), partialGeometry);
            if (key == null) return null;
            keys.put(face, key);
            if (common == null) common = key;
            else if (!common.equals(key)) allSame = false;
        }
        List<Map<String, String>> cuboidKeys = new ArrayList<>();
        List<String> allTextureKeys = new ArrayList<>(keys.values());
        if (partialGeometry) {
            for (ModelResolver.Cuboid cuboid : look.shape().cuboids()) {
                ModelResolver.CubeFaces cubeFaces = cuboid.faces() == null ? faces : cuboid.faces();
                Map<String, String> perFace = new LinkedHashMap<>();
                for (String face : ModelResolver.FACES) {
                    String key = terrainTexture(cubeFaces.textures().get(face), cubeFaces.tinted().contains(face), true);
                    if (key == null) return null;
                    perFace.put(face, key);
                    allTextureKeys.add(key);
                }
                cuboidKeys.add(perFace);
            }
        }
        String method = "opaque";
        for (String key : allTextureKeys) {
            String m = renderMethods.getOrDefault(key, "opaque");
            if (m.equals("blend")) method = "blend";
            else if (m.equals("alpha_test") && !method.equals("blend")) method = "alpha_test";
        }
        JsonObject star = material(allSame ? common : keys.get("north"), method);
        materials.add("*", star);
        if (!allSame) {
            for (Map.Entry<String, String> e : keys.entrySet()) materials.add(e.getKey(), material(e.getValue(), method));
        }
        for (int i = 0; i < cuboidKeys.size(); i++) {
            for (Map.Entry<String, String> e : cuboidKeys.get(i).entrySet()) {
                materials.add(cuboidMaterialName(i, e.getKey()), material(e.getValue(), method));
            }
        }
        JsonObject o = new JsonObject();
        o.add("material_instances", materials);
        if (partialGeometry) {
            String geometry = geometryIdentifier(look);
            o.addProperty("geometry", geometry);
            addBlockGeometry(look, geometry);
        }
        double[] from = look.shape().from();
        double[] to = look.shape().to();
        JsonObject box = new JsonObject();
        box.add("origin", array(from[0] - 8, from[1], from[2] - 8));
        box.add("size", array(to[0] - from[0], to[1] - from[1], to[2] - from[2]));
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

    private static String geometryIdentifier(BlockLook look) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(look.shape().key().getBytes(StandardCharsets.UTF_8));
            return "geometry.citizen.blocks." + HexFormat.of().formatHex(digest).substring(0, 16);
        } catch (Exception e) {
            return "geometry.citizen.blocks." + Integer.toUnsignedString(look.shape().key().hashCode(), 36);
        }
    }

    /** Écrit la géométrie Bedrock des formes partielles, multi-cuboïdes et pivotées prises en charge. */
    private void addBlockGeometry(BlockLook look, String identifier) {
        String fileId = identifier.substring(identifier.lastIndexOf('.') + 1);
        JsonObject description = new JsonObject();
        description.addProperty("identifier", identifier);
        description.addProperty("texture_width", 16);
        description.addProperty("texture_height", 16);
        description.addProperty("visible_bounds_width", 2);
        description.addProperty("visible_bounds_height", 2);
        description.add("visible_bounds_offset", array(0, 1, 0));

        JsonArray cubes = new JsonArray();
        int cuboidIndex = 0;
        for (ModelResolver.Cuboid cuboid : look.shape().cuboids()) {
            double[] from = cuboid.from();
            double[] to = cuboid.to();
            ModelResolver.ElementRotation elementRotation = cuboid.rotation();
            if (elementRotation != null && elementRotation.rescale()) {
                double[] pivot = elementRotation.origin();
                double factor = 1.0 / Math.cos(Math.toRadians(Math.abs(elementRotation.angle())));
                int rotationAxis = switch (elementRotation.axis()) {
                    case "x" -> 0;
                    case "y" -> 1;
                    case "z" -> 2;
                    default -> -1;
                };
                for (int axis = 0; axis < 3; axis++) {
                    if (axis == rotationAxis) continue;
                    double a = pivot[axis] + (from[axis] - pivot[axis]) * factor;
                    double b = pivot[axis] + (to[axis] - pivot[axis]) * factor;
                    from[axis] = Math.min(a, b);
                    to[axis] = Math.max(a, b);
                }
            }
            JsonObject cube = new JsonObject();
            cube.add("origin", array(from[0] - 8, from[1], from[2] - 8));
            cube.add("size", array(to[0] - from[0], to[1] - from[1], to[2] - from[2]));
            if (elementRotation != null && Math.abs(elementRotation.angle()) > 1.0e-6) {
                double[] pivot = elementRotation.origin();
                cube.add("pivot", array(pivot[0] - 8, pivot[1], pivot[2] - 8));
                double angle = elementRotation.angle();
                cube.add("rotation", switch (elementRotation.axis()) {
                    case "x" -> array(angle, 0, 0);
                    case "y" -> array(0, angle, 0);
                    case "z" -> array(0, 0, angle);
                    default -> array(0, 0, 0);
                });
            }
            JsonObject uv = new JsonObject();
            uv.add("down", cuboidUvFace(cuboid, "down", from[0], 16 - to[2], to[0], 16 - from[2], cuboidIndex));
            uv.add("up", cuboidUvFace(cuboid, "up", from[0], from[2], to[0], to[2], cuboidIndex));
            uv.add("north", cuboidUvFace(cuboid, "north", 16 - to[0], 16 - to[1], 16 - from[0], 16 - from[1], cuboidIndex));
            uv.add("south", cuboidUvFace(cuboid, "south", from[0], 16 - to[1], to[0], 16 - from[1], cuboidIndex));
            uv.add("west", cuboidUvFace(cuboid, "west", from[2], 16 - to[1], to[2], 16 - from[1], cuboidIndex));
            uv.add("east", cuboidUvFace(cuboid, "east", 16 - to[2], 16 - to[1], 16 - from[2], 16 - from[1], cuboidIndex));
            cube.add("uv", uv);
            cubes.add(cube);
            cuboidIndex++;
        }

        JsonObject bone = new JsonObject();
        bone.addProperty("name", "root");
        bone.add("pivot", array(0, 0, 0));
        bone.add("cubes", cubes);
        JsonArray bones = new JsonArray();
        bones.add(bone);
        JsonObject geometry = new JsonObject();
        geometry.add("description", description);
        geometry.add("bones", bones);
        JsonArray geometries = new JsonArray();
        geometries.add(geometry);
        JsonObject root = new JsonObject();
        root.addProperty("format_version", "1.21.0");
        root.add("minecraft:geometry", geometries);
        files.put("models/blocks/citizen_" + fileId + ".geo.json", GSON.toJson(root).getBytes(StandardCharsets.UTF_8));
    }

    private static String cuboidMaterialName(int index, String face) {
        return "citizen_cube_" + index + "_" + face;
    }

    private static JsonObject cuboidUvFace(ModelResolver.Cuboid cuboid, String face,
                                           double defaultU1, double defaultV1, double defaultU2, double defaultV2,
                                           int cuboidIndex) {
        double[] explicit = cuboid.faceUvs().get(face);
        double u1 = explicit == null ? defaultU1 : explicit[0];
        double v1 = explicit == null ? defaultV1 : explicit[1];
        double u2 = explicit == null ? defaultU2 : explicit[2];
        double v2 = explicit == null ? defaultV2 : explicit[3];
        return uvFace(u1, v1, u2, v2, cuboid.uvRotations().getOrDefault(face, 0),
                cuboidMaterialName(cuboidIndex, face));
    }

    private static JsonObject uvFace(double u1, double v1, double u2, double v2, int rotation, String materialInstance) {
        JsonObject face = new JsonObject();
        face.add("uv", array(Math.min(u1, u2), Math.min(v1, v2)));
        face.add("uv_size", array(Math.abs(u2 - u1), Math.abs(v2 - v1)));
        if (rotation != 0) face.addProperty("uv_rotation", rotation);
        face.addProperty("material_instance", materialInstance);
        return face;
    }

    private static JsonObject material(String texture, String method) {
        JsonObject m = new JsonObject();
        m.addProperty("texture", texture);
        m.addProperty("render_method", method);
        m.addProperty("face_dimming", true);
        m.addProperty("ambient_occlusion", true);
        return m;
    }

    /** Copie une texture de bloc dans le pack (teinte appliquée si besoin). */
    private String terrainTexture(String tex, boolean tinted) {
        return terrainTexture(tex, tinted, false);
    }

    /**
     * Les géométries Bedrock simples utilisent un repère UV 16x16.
     * Pour ces seules formes, on normalise donc l'image au format 16x16 ;
     * les textures des cubes classiques conservent leur résolution d'origine.
     */
    private String terrainTexture(String tex, boolean tinted, boolean normalize16) {
        String n = ModelResolver.norm(tex);
        String key = "citizen_" + sanitize(n.replace(':', '_')) + (tinted ? "_tint" : "") + (normalize16 ? "_shape16" : "");
        if (terrainKeys.containsKey(key)) return key;
        Images.Animation animation = normalize16 ? null : images.animation(n);
        BufferedImage img = animation == null ? images.texture(n) : animation.sheet();
        if (img == null) return null;
        if (normalize16 && (img.getWidth() != 16 || img.getHeight() != 16)) {
            BufferedImage scaled = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
            java.awt.Graphics2D g = scaled.createGraphics();
            g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
            g.drawImage(img, 0, 0, 16, 16, null);
            g.dispose();
            img = scaled;
        }
        if (tinted) img = Images.tint(img, Images.FOLIAGE);
        String path = "textures/citizen/blocks/" + key.substring("citizen_".length());
        files.put(path + ".png", Images.png(img));
        terrainKeys.put(key, path);
        renderMethods.put(key, Images.renderMethod(img));
        if (animation != null) {
            JsonObject flipbook = new JsonObject();
            flipbook.addProperty("flipbook_texture", path);
            flipbook.addProperty("atlas_tile", path);
            flipbook.addProperty("ticks_per_frame", animation.ticksPerFrame());
            flipbook.addProperty("blend_frames", false);
            JsonArray frames = new JsonArray();
            animation.frames().forEach(frames::add);
            flipbook.add("frames", frames);
            flipbooks.add(flipbook);
        }
        return key;
    }

    /**
     * Produit un identifiant Bedrock stable et limite les chemins de textures générés.
     * Le suffixe SHA-256 évite les collisions entre noms longs partageant le même préfixe.
     */
    public static String sanitize(String s) {
        StringBuilder sb = new StringBuilder();
        for (char c : s.toLowerCase(Locale.ROOT).toCharArray()) {
            sb.append((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_' ? c : '_');
        }
        String safe = sb.toString();
        final int maxLength = 48;
        if (safe.length() <= maxLength) return safe;
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));
            String suffix = HexFormat.of().formatHex(digest).substring(0, 8);
            return safe.substring(0, maxLength - suffix.length() - 1) + "_" + suffix;
        } catch (Exception e) {
            return safe.substring(0, maxLength);
        }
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
}
