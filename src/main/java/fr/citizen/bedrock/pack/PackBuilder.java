package fr.citizen.bedrock.pack;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import fr.citizen.bedrock.CitizenBedrock;
import fr.citizen.bedrock.remap.ItemRemapper;
import fr.citizen.bedrock.remap.RemapTables;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.TieredItem;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RedStoneWireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.block.state.properties.RedstoneSide;
import net.neoforged.fml.ModList;
import net.neoforged.neoforgespi.language.IModFileInfo;

import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Pack de textures automatique pour les joueurs console.
 *
 * Au démarrage, Citizen Bedrock lit les textures et modèles de TOUS les mods du serveur et fabrique :
 *  - un pack de ressources Bedrock (envoyé automatiquement aux consoles par Geyser) ;
 *  - les correspondances Geyser :
 *      objets : chaque objet moddé garde son objet vanilla de remplacement, avec un numéro (custom_model_data)
 *               que la console affiche avec la vraie icône et le vrai nom ;
 *      blocs  : chaque bloc plein moddé est envoyé sous un état vanilla réservé (bloc musical, fil de redstone)
 *               que la console affiche avec les vraies textures.
 * Les joueurs PC ne voient aucune différence. Ajouter un mod = le pack se met à jour au prochain démarrage.
 */
public final class PackBuilder {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final int FIRST_CMD = 1_270_000;
    private static volatile Map<Item, Integer> itemModels = Map.of();
    private static volatile boolean built;
    private static volatile boolean dragonModels;
    private static volatile boolean gateModel;
    private static String summary = "pas encore construit";

    private PackBuilder() {
    }

    /** Numéro d'apparence console d'un objet moddé (0 = aucun). */
    public static int cmd(Item item) {
        Integer v = itemModels.get(item);
        return v == null ? 0 : v;
    }

    /** Le portail 3D des donjons de guilde est dans le pack console. */
    public static boolean hasGateModel() {
        return gateModel;
    }

    /** Les vrais modèles de dragons d'Ice and Fire sont dans le pack console. */
    public static boolean hasDragonModels() {
        return dragonModels;
    }

    public static String summary() {
        return summary;
    }

    /** Construit (ou met à jour) le pack avant le lancement du pont. Sans danger si ça échoue : on garde l'ancien affichage. */
    public static synchronized void ensure(Path root, Path geyserFolder) {
        if (built) return;
        built = true;
        if (!fr.citizen.bedrock.BedrockConfig.VALUES.packTextures) {
            summary = "désactivé dans la configuration";
            return;
        }
        long start = System.currentTimeMillis();
        System.setProperty("java.awt.headless", "true");
        try {
            List<Path> roots = new ArrayList<>();
            for (IModFileInfo info : ModList.get().getModFiles()) {
                try {
                    Path assets = info.getFile().findResource("assets");
                    if (assets != null && Files.isDirectory(assets)) roots.add(assets);
                } catch (RuntimeException ignored) {
                }
            }
            // en dernier : les textures et modèles de Minecraft (les mods passent avant)
            Path vanilla = VanillaAssets.assetsRoot(root.resolve("pack"), net.minecraft.SharedConstants.getCurrentVersion().getName());
            if (vanilla != null) roots.add(vanilla);
            AssetIndex assets = AssetIndex.of(roots);
            ModelResolver models = new ModelResolver(assets);
            Images images = new Images(assets);

            Path idsFile = root.resolve("pack").resolve("ids.json");
            JsonObject ids = Files.exists(idsFile)
                    ? JsonParser.parseString(Files.readString(idsFile, StandardCharsets.UTF_8)).getAsJsonObject() : new JsonObject();
            if (!ids.has("header")) ids.addProperty("header", UUID.randomUUID().toString());
            if (!ids.has("module")) ids.addProperty("module", UUID.randomUUID().toString());
            if (!ids.has("items")) ids.add("items", new JsonObject());
            JsonObject itemIds = ids.getAsJsonObject("items");
            int next = ids.has("next") ? ids.get("next").getAsInt() : FIRST_CMD;

            // ---------------- blocs pleins
            List<PackWriter.BlockSlot> slots = new ArrayList<>();
            Map<Integer, Integer> overrides = buildBlocks(models, slots);

            RemapTables.overrideBlockStates(overrides);
            ItemRemapper.clearCache();

            // ---------------- objets
            List<PackWriter.ItemEntry> items = new ArrayList<>();
            Map<Item, Integer> cmds = new IdentityHashMap<>();
            List<Item> sorted = new ArrayList<>();
            for (Item item : BuiltInRegistries.ITEM) {
                if (!RemapTables.isVanilla(BuiltInRegistries.ITEM.getKey(item))) sorted.add(item);
            }
            sorted.sort(Comparator.comparing(i -> BuiltInRegistries.ITEM.getKey(i).toString()));
            java.util.Set<String> usedIds = new java.util.HashSet<>();
            for (Item item : sorted) {
                ResourceLocation key = BuiltInRegistries.ITEM.getKey(item);
                try {
                    ModelResolver.ItemIcon icon = models.itemIcon(key.toString());
                    BufferedImage img = icon == null ? null : render(icon, images);
                    if (img == null) continue;
                    int cmd;
                    if (itemIds.has(key.toString())) {
                        cmd = itemIds.get(key.toString()).getAsInt();
                    } else {
                        cmd = next++;
                        itemIds.addProperty(key.toString(), cmd);
                    }
                    Item base = ItemRemapper.fallbackItem(item);
                    String bedrockId = "citizen:" + PackWriter.sanitize(key.getNamespace() + "_" + key.getPath());
                    while (!usedIds.add(bedrockId)) bedrockId = bedrockId + "_";
                    String name = assets.translate(key.getNamespace(), item.getDescriptionId());
                    if (name == null || name.isBlank()) name = pretty(key.getPath());
                    boolean handheld = icon.handheld() || item instanceof TieredItem || item instanceof AxeItem;
                    String armorSlot = null;
                    BufferedImage armorTexture = null;
                    if (item instanceof net.minecraft.world.item.ArmorItem armor && base instanceof net.minecraft.world.item.ArmorItem) {
                        armorSlot = switch (armor.getType()) {
                            case HELMET -> "helmet";
                            case CHESTPLATE -> "chestplate";
                            case LEGGINGS -> "leggings";
                            case BOOTS -> "boots";
                            default -> null;
                        };
                        if (armorSlot != null) armorTexture = armorTexture(armor, images);
                    }
                    items.add(new PackWriter.ItemEntry(BuiltInRegistries.ITEM.getKey(base).toString(), cmd, bedrockId, name,
                            item.getDefaultMaxStackSize(), base.getDefaultMaxStackSize(), handheld, img,
                            armorTexture == null ? null : armorSlot, armorTexture));
                    cmds.put(item, cmd);
                } catch (RuntimeException e) {
                    CitizenBedrock.LOGGER.debug("[Citizen Bedrock] Icône impossible pour {}", key, e);
                }
            }
            ids.addProperty("next", next);

            Path packFile = geyserFolder.resolve("packs").resolve("CitizenTextures.mcpack");
            PackWriter writer = new PackWriter(images);
            UiTheme.addTo(writer);
            int modelled = EntityModels.build(assets, writer, geyserFolder);
            int dragons = 0;
            if (ModList.get().isLoaded("iceandfire")) {
                Map<String, Double> rootScale = new HashMap<>();
                for (String type : DragonPack.TYPES) {
                    var entityType = BuiltInRegistries.ENTITY_TYPE.getOptional(ResourceLocation.fromNamespaceAndPath("iceandfire", type + "_dragon"));
                    // taille du modèle = taille de rendu / 3 ; largeur de collision = largeur de base x taille x 0,35
                    entityType.ifPresent(t -> rootScale.put(type, 16.0 / (1.05 * Math.max(0.1f, t.getWidth()))));
                }
                dragons = DragonPack.build(assets, images, writer, rootScale);
            }
            boolean gate = ModList.get().isLoaded("citizenguilds");
            if (gate) GatePack.build(writer);
            PackWriter.Result result = writer.write(packFile, geyserFolder.resolve("custom_mappings"), items, slots,
                    ids.get("header").getAsString(), ids.get("module").getAsString(),
                    ids.has("hash") ? ids.get("hash").getAsString() : "", ids.has("version") ? ids.get("version").getAsInt() : 0);
            ids.addProperty("hash", result.hash());
            ids.addProperty("version", result.version());
            Files.createDirectories(idsFile.getParent());
            Files.writeString(idsFile, GSON.toJson(ids), StandardCharsets.UTF_8);

            itemModels = cmds;
            dragonModels = dragons > 0;
            gateModel = gate;
            summary = result.items() + " objets, " + result.blocks() + " blocs, " + modelled + " créatures" + (dragons > 0 ? ", " + dragons + " modèles de dragons" : "")
                    + " (pack v" + result.version()
                    + (result.changed() ? ", mis à jour" : "") + ")";
            CitizenBedrock.LOGGER.info("[Citizen Bedrock] Pack de textures console : {} en {} ms.", summary, System.currentTimeMillis() - start);
        } catch (Exception e) {
            summary = "erreur : " + e;
            CitizenBedrock.LOGGER.error("[Citizen Bedrock] Pack de textures console impossible (affichage simplifié conservé)", e);
        }
    }

    private static BufferedImage render(ModelResolver.ItemIcon icon, Images images) {
        if (!icon.layers().isEmpty()) return images.layers(icon.layers());
        if (icon.cube() != null) {
            Map<String, String> t = icon.cube().textures();
            BufferedImage top = face(images, icon.cube(), "up"), left = face(images, icon.cube(), "north"), right = face(images, icon.cube(), "east");
            if (top == null || left == null || right == null) return null;
            return Images.isometric(top, left, right);
        }
        return icon.flat() == null ? null : images.texture(icon.flat());
    }

    /** Texture d'armure du mod (format standard 64x32 ou multiple), calques superposés. */
    private static BufferedImage armorTexture(net.minecraft.world.item.ArmorItem armor, Images images) {
        try {
            boolean inner = armor.getType() == net.minecraft.world.item.ArmorItem.Type.LEGGINGS;
            BufferedImage out = null;
            for (var layer : armor.getMaterial().value().layers()) {
                ResourceLocation tex = layer.texture(inner);
                String path = tex.getPath();
                if (path.startsWith("textures/")) path = path.substring("textures/".length());
                if (path.endsWith(".png")) path = path.substring(0, path.length() - 4);
                BufferedImage img = images.texture(tex.getNamespace() + ":" + path);
                if (img == null || img.getWidth() != img.getHeight() * 2) continue;
                if (layer.dyeable()) img = Images.tint(img, 0xA06540); // couleur cuir par défaut
                if (out == null) {
                    out = new BufferedImage(img.getWidth(), img.getHeight(), BufferedImage.TYPE_INT_ARGB);
                }
                java.awt.Graphics2D g = out.createGraphics();
                g.drawImage(img, 0, 0, out.getWidth(), out.getHeight(), null);
                g.dispose();
            }
            return out;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static BufferedImage face(Images images, ModelResolver.CubeFaces cube, String face) {
        BufferedImage img = images.texture(cube.textures().get(face));
        return img != null && cube.tinted().contains(face) ? Images.tint(img, Images.FOLIAGE) : img;
    }

    // ------------------------------------------------------------------ blocs

    /** Choisit un état vanilla réservé pour chaque apparence de bloc plein moddé. */
    private static Map<Integer, Integer> buildBlocks(ModelResolver models, List<PackWriter.BlockSlot> slots) {
        Map<Integer, Integer> overrides = new HashMap<>();
        // 1) les blocs musicaux et fils de redstone réels gardent un seul état (la console ne voit pas la différence)
        BlockState noteCanonical = Blocks.NOTE_BLOCK.defaultBlockState()
                .setValue(BlockStateProperties.NOTEBLOCK_INSTRUMENT, NoteBlockInstrument.HARP)
                .setValue(BlockStateProperties.NOTE, 24).setValue(BlockStateProperties.POWERED, false);
        int noteCanonicalId = Block.BLOCK_STATE_REGISTRY.getId(noteCanonical);
        List<BlockState> noteSlots = new ArrayList<>();
        for (BlockState s : Blocks.NOTE_BLOCK.getStateDefinition().getPossibleStates()) {
            overrides.put(Block.BLOCK_STATE_REGISTRY.getId(s), noteCanonicalId);
            // la console n'accepte que 16 valeurs par propriété : 16 instruments x 16 notes x 2
            if (s.getValue(BlockStateProperties.NOTEBLOCK_INSTRUMENT).ordinal() < 16 && s.getValue(BlockStateProperties.NOTE) < 16) {
                noteSlots.add(s);
            }
        }
        List<BlockState> wireSlots = new ArrayList<>();
        for (BlockState s : Blocks.REDSTONE_WIRE.getStateDefinition().getPossibleStates()) {
            BlockState canonical = s.setValue(RedStoneWireBlock.NORTH, RedstoneSide.NONE).setValue(RedStoneWireBlock.SOUTH, RedstoneSide.NONE)
                    .setValue(RedStoneWireBlock.EAST, RedstoneSide.NONE).setValue(RedStoneWireBlock.WEST, RedstoneSide.NONE);
            overrides.put(Block.BLOCK_STATE_REGISTRY.getId(s), Block.BLOCK_STATE_REGISTRY.getId(canonical));
            if (s != canonical) wireSlots.add(s);
        }

        // 1b) blocs de champignon géant : 63 états de plus chacun (pleins, avec collision). Les vrais gardent un seul état.
        List<BlockState> mushroomSlots = new ArrayList<>();
        for (Block mushroom : List.of(Blocks.BROWN_MUSHROOM_BLOCK, Blocks.RED_MUSHROOM_BLOCK, Blocks.MUSHROOM_STEM)) {
            BlockState canonical = mushroom.defaultBlockState();
            int canonicalId = Block.BLOCK_STATE_REGISTRY.getId(canonical);
            for (BlockState s : mushroom.getStateDefinition().getPossibleStates()) {
                overrides.put(Block.BLOCK_STATE_REGISTRY.getId(s), canonicalId);
                if (s != canonical) mushroomSlots.add(s);
            }
        }

        // 1c) états invisibles à l'œil réutilisés : distance des feuilles (pleines), âge du feu (traversable),
        //     puissance de la cible (pleine). Les vrais blocs gardent leur apparence exacte.
        List<BlockState> extraSolid = new ArrayList<>();
        List<BlockState> extraPassable = new ArrayList<>();
        for (Block b : BuiltInRegistries.BLOCK) {
            if (b instanceof net.minecraft.world.level.block.LeavesBlock && RemapTables.isVanilla(BuiltInRegistries.BLOCK.getKey(b))) {
                reuse(b, overrides, extraSolid, st -> st.setValue(net.minecraft.world.level.block.LeavesBlock.DISTANCE, 7)
                        .setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, false));
            }
        }
        reuse(Blocks.FIRE, overrides, extraPassable, st -> st.setValue(net.minecraft.world.level.block.FireBlock.AGE, 0));
        reuse(Blocks.TARGET, overrides, extraSolid, st -> st.setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.POWER, 0));
        // âge, puissance ou armement invisibles à l'œil
        reuse(Blocks.CACTUS, overrides, extraSolid, st -> st.setValue(BlockStateProperties.AGE_15, 0));
        reuse(Blocks.FARMLAND, overrides, extraSolid, st -> st.setValue(BlockStateProperties.MOISTURE, st.getValue(BlockStateProperties.MOISTURE) > 0 ? 7 : 0));
        reuse(Blocks.SUGAR_CANE, overrides, extraPassable, st -> st.setValue(BlockStateProperties.AGE_15, 0));
        for (Block vine : List.of(Blocks.KELP, Blocks.TWISTING_VINES, Blocks.WEEPING_VINES, Blocks.CAVE_VINES)) {
            // la console n'accepte que 16 valeurs par propriété : âges 1 à 15 seulement
            List<BlockState> tmp = new ArrayList<>();
            reuse(vine, overrides, tmp, st -> st.setValue(BlockStateProperties.AGE_25, 0));
            for (BlockState st : tmp) if (st.getValue(BlockStateProperties.AGE_25) < 16) extraPassable.add(st);
        }
        reuse(Blocks.TRIPWIRE, overrides, extraPassable, st -> st.setValue(BlockStateProperties.DISARMED, false).setValue(BlockStateProperties.POWERED, false));
        reuse(Blocks.LIGHT_WEIGHTED_PRESSURE_PLATE, overrides, extraPassable, st -> st.setValue(BlockStateProperties.POWER, 0));
        reuse(Blocks.HEAVY_WEIGHTED_PRESSURE_PLATE, overrides, extraPassable, st -> st.setValue(BlockStateProperties.POWER, 0));
        // portes, trappes et portillons : « alimenté » ne change rien à l'écran (utilisés en dernier recours)
        List<BlockState> lastResort = new ArrayList<>();
        for (Block b : BuiltInRegistries.BLOCK) {
            if (!RemapTables.isVanilla(BuiltInRegistries.BLOCK.getKey(b))) continue;
            if (b instanceof net.minecraft.world.level.block.SaplingBlock) {
                reuse(b, overrides, extraPassable, st -> st.setValue(BlockStateProperties.STAGE, 0));
            } else if (b instanceof net.minecraft.world.level.block.DoorBlock || b instanceof net.minecraft.world.level.block.TrapDoorBlock
                    || b instanceof net.minecraft.world.level.block.FenceGateBlock) {
                reuse(b, overrides, lastResort, st -> st.setValue(BlockStateProperties.POWERED, false));
            }
        }

        // 1d) autres états que la console affiche à l'identique (liste tirée des correspondances de Geyser)
        addFreeStates(overrides, List.of(noteSlots, wireSlots, mushroomSlots, extraSolid, extraPassable, lastResort),
                extraSolid, extraPassable, lastResort);

        // 2) apparences des blocs moddés (états identiques à l'écran = même emplacement)
        Map<String, List<BlockState>> byLook = new LinkedHashMap<>();
        Map<String, PackWriter.BlockLook> looks = new HashMap<>();
        List<Block> blocks = new ArrayList<>();
        for (Block b : BuiltInRegistries.BLOCK) {
            if (!RemapTables.isVanilla(BuiltInRegistries.BLOCK.getKey(b))) blocks.add(b);
        }
        // priorité si les emplacements manquent : mods Citizen, déco de Noël, meubles, Create, nature, le reste
        blocks.sort(Comparator.comparingInt((Block b) -> priority(BuiltInRegistries.BLOCK.getKey(b).getNamespace()))
                .thenComparing(b -> BuiltInRegistries.BLOCK.getKey(b).toString()));
        Map<String, Boolean> solidLook = new HashMap<>();
        for (Block block : blocks) {
            String id = BuiltInRegistries.BLOCK.getKey(block).toString();
            for (BlockState state : block.getStateDefinition().getPossibleStates()) {
                try {
                    ModelResolver.Variant v = models.variant(id, properties(state));
                    if (v == null) continue;
                    ModelResolver.CubeFaces faces = models.cube(v.model());
                    float hardness = state.getDestroySpeed(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
                    PackWriter.BlockLook look;
                    boolean solid;
                    if (faces != null) {
                        look = new PackWriter.BlockLook(faces, v.x(), v.y(), state.getLightEmission(), hardness);
                        solid = true;
                    } else {
                        // meubles, déco, plantes : modèle 3D, sauf les blocs dont l'équivalent vanilla a déjà la bonne forme
                        // et le bon comportement (escaliers, dalles, portes, barrières...)
                        if (keepsVanillaShape(block)) continue;
                        ModelResolver.Shape shape = models.shape(v.model());
                        if (shape == null) continue;
                        look = new PackWriter.BlockLook(null, shape, v.x(), v.y(), state.getLightEmission(), hardness);
                        double[] b = shape.bounds();
                        solid = !state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty()
                                && b[4] - b[1] >= 10 && b[3] - b[0] >= 8 && b[5] - b[2] >= 8;
                    }
                    looks.putIfAbsent(look.key(), look);
                    solidLook.putIfAbsent(look.key(), solid);
                    byLook.computeIfAbsent(look.key(), k -> new ArrayList<>()).add(state);
                } catch (RuntimeException ignored) {
                }
            }
        }

        // 2b) portails des mods (donjons de guilde, portail de l'effroi...) : invisibles ou en particules côté PC,
        //     la console ne verrait rien -> portail du Nether (violet, animé, sans collision)
        for (Block block : blocks) {
            ResourceLocation key = BuiltInRegistries.BLOCK.getKey(block);
            String path = key.getPath();
            boolean portal = path.contains("portal") || (path.endsWith("_gate") && !path.contains("fence") && key.getNamespace().startsWith("citizen"));
            if (!portal) continue;
            for (BlockState state : block.getStateDefinition().getPossibleStates()) {
                int id = Block.BLOCK_STATE_REGISTRY.getId(state);
                boolean alongZ = false;
                for (Property<?> p : state.getProperties()) {
                    String v = valueName(state, p);
                    if ((p.getName().equals("axis") && v.equals("z")) || (p.getName().equals("facing") && (v.equals("east") || v.equals("west")))) {
                        alongZ = true;
                    }
                }
                if (key.getNamespace().equals("citizenguilds") && ModList.get().isLoaded("citizenguilds")) {
                    // le portail de guilde est dessiné par sa créature 3D : ses blocs restent invisibles et traversables
                    overrides.put(id, Block.BLOCK_STATE_REGISTRY.getId(Blocks.STRUCTURE_VOID.defaultBlockState()));
                    continue;
                }
                overrides.put(id, Block.BLOCK_STATE_REGISTRY.getId(Blocks.NETHER_PORTAL.defaultBlockState()
                        .setValue(BlockStateProperties.HORIZONTAL_AXIS, alongZ ? net.minecraft.core.Direction.Axis.Z : net.minecraft.core.Direction.Axis.X)));
            }
        }

        // 3) attribution : blocs pleins / gros meubles sur les blocs musicaux puis champignons (collision),
        //    petits objets, plantes et blocs à casse instantanée sur les fils de redstone (traversables)
        List<BlockState> solidSlots = new ArrayList<>(noteSlots);
        solidSlots.addAll(mushroomSlots);
        solidSlots.addAll(extraSolid);
        wireSlots.addAll(extraPassable);
        int note = 0, wire = 0, last = 0, missing = 0;
        for (Map.Entry<String, List<BlockState>> e : byLook.entrySet()) {
            PackWriter.BlockLook look = looks.get(e.getKey());
            boolean solid = solidLook.getOrDefault(e.getKey(), true) && look.hardness() > 0;
            BlockState slot;
            if (solid && note < solidSlots.size()) slot = solidSlots.get(note++);
            else if (wire < wireSlots.size()) slot = wireSlots.get(wire++);
            else if (note < solidSlots.size()) slot = solidSlots.get(note++);
            else if (last < lastResort.size()) slot = lastResort.get(last++);
            else {
                missing++;
                continue;
            }
            int slotId = Block.BLOCK_STATE_REGISTRY.getId(slot);
            for (BlockState s : e.getValue()) overrides.put(Block.BLOCK_STATE_REGISTRY.getId(s), slotId);
            slots.add(new PackWriter.BlockSlot(BuiltInRegistries.BLOCK.getKey(slot.getBlock()).toString(), propertyString(slot), look));
        }
        if (missing > 0) {
            CitizenBedrock.LOGGER.warn("[Citizen Bedrock] {} apparences de blocs sans emplacement console (affichage simplifié).", missing);
        }
        return overrides;
    }

    /**
     * Les états d'un bloc qui ne changent rien à l'œil deviennent des emplacements : chaque état réel est affiché
     * comme son état « canonique », les autres sont libres pour les blocs moddés.
     */
    private static void reuse(Block block, Map<Integer, Integer> overrides, List<BlockState> slots,
                              java.util.function.UnaryOperator<BlockState> canonical) {
        for (BlockState st : block.getStateDefinition().getPossibleStates()) {
            BlockState canon = canonical.apply(st);
            if (canon == st) continue;
            overrides.put(Block.BLOCK_STATE_REGISTRY.getId(st), Block.BLOCK_STATE_REGISTRY.getId(canon));
            slots.add(st);
        }
    }

    private static void addFreeStates(Map<Integer, Integer> overrides, List<List<BlockState>> existing,
                                      List<BlockState> solid, List<BlockState> passable, List<BlockState> lastResort) {
        com.google.gson.JsonArray list;
        try (java.io.InputStream in = PackBuilder.class.getResourceAsStream("/bedrockpack/free_states.json")) {
            if (in == null) return;
            list = com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8)).getAsJsonArray();
        } catch (Exception e) {
            return;
        }
        java.util.Set<BlockState> used = new java.util.HashSet<>();
        for (List<BlockState> l : existing) used.addAll(l);
        java.util.Set<Integer> targets = new java.util.HashSet<>(overrides.values());
        int added = 0;
        for (var el : list) {
            var pair = el.getAsJsonArray();
            BlockState state = parseState(pair.get(0).getAsString());
            BlockState canon = parseState(pair.get(1).getAsString());
            if (state == null || canon == null || state == canon || state.getBlock() != canon.getBlock()) continue;
            int sid = Block.BLOCK_STATE_REGISTRY.getId(state);
            int cid = Block.BLOCK_STATE_REGISTRY.getId(canon);
            if (used.contains(state) || used.contains(canon) || targets.contains(sid) || overrides.containsKey(sid)) continue;
            if (overrides.containsKey(cid) && !overrides.get(cid).equals(cid)) continue;
            overrides.put(sid, cid);
            targets.add(cid);
            used.add(state);
            Block b = state.getBlock();
            if (b instanceof net.minecraft.world.level.block.DoorBlock || b instanceof net.minecraft.world.level.block.TrapDoorBlock
                    || b instanceof net.minecraft.world.level.block.FenceGateBlock) {
                lastResort.add(state);
            } else if (state.getCollisionShape(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, net.minecraft.core.BlockPos.ZERO).isEmpty()) {
                passable.add(state);
            } else {
                solid.add(state);
            }
            added++;
        }
        CitizenBedrock.LOGGER.info("[Citizen Bedrock] {} emplacements de blocs supplémentaires.", added);
    }

    @org.jetbrains.annotations.Nullable
    private static BlockState parseState(String text) {
        try {
            return net.minecraft.commands.arguments.blocks.BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(),
                    "minecraft:" + text, false).blockState();
        } catch (Exception e) {
            return null;
        }
    }

    private static int priority(String namespace) {
        if (namespace.startsWith("citizen") || namespace.equals("hiboupostal")) return 0;
        if (namespace.contains("christmas") || namespace.contains("holiday") || namespace.contains("seasonal")) return 1;
        if (namespace.contains("furniture") || namespace.startsWith("mcw")) return 2;
        if (namespace.startsWith("create")) return 3;
        if (namespace.equals("regions_unexplored")) return 4;
        return 5;
    }

    /** Blocs dont l'équivalent vanilla choisi par le pont a déjà la bonne forme et la bonne collision. */
    private static boolean keepsVanillaShape(Block block) {
        return block instanceof net.minecraft.world.level.block.StairBlock || block instanceof net.minecraft.world.level.block.SlabBlock
                || block instanceof net.minecraft.world.level.block.FenceBlock || block instanceof net.minecraft.world.level.block.FenceGateBlock
                || block instanceof net.minecraft.world.level.block.WallBlock || block instanceof net.minecraft.world.level.block.DoorBlock
                || block instanceof net.minecraft.world.level.block.TrapDoorBlock || block instanceof net.minecraft.world.level.block.IronBarsBlock
                || block instanceof net.minecraft.world.level.block.ButtonBlock || block instanceof net.minecraft.world.level.block.BasePressurePlateBlock
                || block instanceof net.minecraft.world.level.block.LadderBlock || block instanceof net.minecraft.world.level.block.LiquidBlock
                || block instanceof net.minecraft.world.level.block.BedBlock || block instanceof net.minecraft.world.level.block.SignBlock
                || block instanceof net.minecraft.world.level.block.CropBlock || block instanceof net.minecraft.world.level.block.ScaffoldingBlock
                || block instanceof net.minecraft.world.level.block.ChestBlock || block instanceof net.minecraft.world.level.block.ShulkerBoxBlock
                || block instanceof net.minecraft.world.level.block.RailBlock || block instanceof net.minecraft.world.level.block.BaseRailBlock
                || block instanceof net.minecraft.world.level.block.LeverBlock || block instanceof net.minecraft.world.level.block.TorchBlock;
    }

    /** Propriétés d'un état (nom -> valeur) comme dans les fichiers blockstates. */
    public static Map<String, String> properties(BlockState state) {
        Map<String, String> out = new LinkedHashMap<>();
        for (Property<?> p : state.getProperties()) out.put(p.getName(), valueName(state, p));
        return out;
    }

    /** « a=1,b=2 » trié par nom, comme Geyser l'attend. */
    private static String propertyString(BlockState state) {
        List<String> parts = new ArrayList<>();
        properties(state).entrySet().stream().sorted(Map.Entry.comparingByKey())
                .forEach(e -> parts.add(e.getKey() + "=" + e.getValue()));
        return String.join(",", parts);
    }

    private static <T extends Comparable<T>> String valueName(BlockState state, Property<T> p) {
        return p.getName(state.getValue(p));
    }

    private static String pretty(String path) {
        String s = path.replace('_', ' ').replace('/', ' ');
        return s.isEmpty() ? path : s.substring(0, 1).toUpperCase(Locale.ROOT) + s.substring(1);
    }
}
