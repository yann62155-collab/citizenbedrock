package fr.citizen.bedrock.pack;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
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
    private static volatile boolean riftModel;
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

    /** The Citizen golden armillary Rift model is included in the Bedrock pack. */
    public static boolean hasRiftModel() {
        return riftModel;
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
        if (!fr.citizen.bedrock.BedrockConfig.VALUES.packTextures) {
            summary = "désactivé dans la configuration";
            built = true;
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
            WorldCompatibilityAudit.Summary worldAudit = null;
            try {
                worldAudit = WorldCompatibilityAudit.write(root);
            } catch (java.io.IOException auditError) {
                CitizenBedrock.LOGGER.warn("[Citizen Bedrock] Rapport de compatibilité des mondes impossible à écrire.", auditError);
            }

            int biomeDefinitions = 0;
            try {
                biomeDefinitions = BiomeCompatibilityAudit.write(root);
            } catch (java.io.IOException biomeAuditError) {
                CitizenBedrock.LOGGER.warn("[Citizen Bedrock] Rapport détaillé des biomes impossible à écrire.", biomeAuditError);
            }

            AssetIndex assets = AssetIndex.of(roots);
            try {
                EntityModelCompatibilityAudit.Summary entityAudit = EntityModelCompatibilityAudit.write(root, assets);
                CitizenBedrock.LOGGER.info("[Citizen Bedrock] Audit des modèles d'entités Bedrock : {}.", entityAudit.compact());
            } catch (java.io.IOException entityAuditError) {
                CitizenBedrock.LOGGER.warn("[Citizen Bedrock] Rapport des modèles d'entités impossible à écrire.", entityAuditError);
            }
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
            int moddedBlocks = 0;
            int moddedBlockStates = 0;
            for (Block block : BuiltInRegistries.BLOCK) {
                if (RemapTables.isVanilla(BuiltInRegistries.BLOCK.getKey(block))) continue;
                moddedBlocks++;
                moddedBlockStates += block.getStateDefinition().getPossibleStates().size();
            }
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
            GeckoLibEntityPack.Result entityPack = GeckoLibEntityPack.build(assets, writer, root);
            CitizenBedrock.LOGGER.info("[Citizen Bedrock] Ressources de créatures Bedrock préparées : {}.", entityPack.compact());
            SoundPack.Result soundAudit = SoundPack.buildDetailed(assets, writer);
            int sounds = soundAudit.copiedVariants();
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
            boolean rift = gate;
            if (rift) RiftPack.build(writer);
            PackWriter.Result result = writer.write(packFile, geyserFolder.resolve("custom_mappings"), items, slots,
                    ids.get("header").getAsString(), ids.get("module").getAsString(),
                    ids.has("hash") ? ids.get("hash").getAsString() : "", ids.has("version") ? ids.get("version").getAsInt() : 0);
            ids.addProperty("hash", result.hash());
            ids.addProperty("version", result.version());
            Files.createDirectories(idsFile.getParent());
            Files.writeString(idsFile, GSON.toJson(ids), StandardCharsets.UTF_8);
            writeBuildReport(root, assets, sorted.size(), moddedBlocks, moddedBlockStates,
                    slots.size(), result, soundAudit, biomeDefinitions, dragons, gate, entityPack);

            itemModels = cmds;
            dragonModels = dragons > 0;
            gateModel = gate;
            riftModel = rift;
            summary = result.items() + " objets, " + result.blocks() + " états de blocs, " + result.animatedTextures() + " textures animées" + (sounds > 0 ? ", " + sounds + " sons" : "") + (dragons > 0 ? ", " + dragons + " modèles de dragons" : "")
                    + (worldAudit != null ? ", audit mondes : " + worldAudit.compact() : "")
                    + " (pack v" + result.version()
                    + (result.changed() ? ", mis à jour" : "") + ")";
            built = true;
            CitizenBedrock.LOGGER.info("[Citizen Bedrock] Pack de textures console : {} en {} ms.", summary, System.currentTimeMillis() - start);
        } catch (Exception e) {
            summary = "erreur : " + e;
            CitizenBedrock.LOGGER.error("[Citizen Bedrock] Pack de textures console impossible (affichage simplifié conservé)", e);
        }
    }

    private static void writeBuildReport(Path root, AssetIndex assets, int discoveredItems,
                                          int discoveredBlocks, int discoveredBlockStates, int uniqueBlockLooks,
                                          PackWriter.Result result, SoundPack.Result soundAudit, int biomeDefinitions, int dragons, boolean gate,
                                          GeckoLibEntityPack.Result entityPack) {
        JsonObject report = new JsonObject();
        report.addProperty("status", "PACK_GENERATED_CLIENT_VALIDATION_REQUIRED");
        report.addProperty("generated_at_epoch_ms", System.currentTimeMillis());
        report.addProperty("loaded_mod_asset_files", assets.size());
        report.addProperty("modded_items_discovered", discoveredItems);
        report.addProperty("modded_items_with_generated_icon", result.items());
        report.addProperty("modded_items_without_generated_icon", Math.max(0, discoveredItems - result.items()));
        report.addProperty("modded_blocks_discovered", discoveredBlocks);
        report.addProperty("modded_block_states_discovered", discoveredBlockStates);
        report.addProperty("unique_supported_block_appearances", uniqueBlockLooks);
        report.addProperty("simple_partial_block_geometry_enabled", true);
        report.addProperty("single_axis_element_rotation_enabled", true);
        report.addProperty("compatible_multipart_geometry_enabled", true);
        report.addProperty("per_cuboid_material_instances_enabled", true);
        report.addProperty("explicit_face_uv_rectangles_enabled", true);
        report.addProperty("rotated_element_rescale_supported", true);
        report.addProperty("mapped_block_states", result.blocks());
        report.addProperty("block_states_not_mapped_by_simple_geometry_converter",
                Math.max(0, discoveredBlockStates - result.blocks()));
        report.addProperty("block_textures", result.textures());
        report.addProperty("animated_block_textures", result.animatedTextures());
        report.addProperty("bedrock_sound_events_written", soundAudit.eventsWritten());
        report.addProperty("bedrock_sound_variants", soundAudit.copiedVariants());
        report.addProperty("sound_files_missing", soundAudit.missingFiles());
        report.addProperty("sound_event_references_skipped", soundAudit.skippedEventReferences());
        report.addProperty("sound_variants_malformed", soundAudit.malformedVariants());
        report.addProperty("ice_and_fire_dragon_models", dragons);
        report.addProperty("geckolib_entity_geometries_packaged", entityPack.geometries());
        report.addProperty("geckolib_entity_textures_packaged", entityPack.textures());
        report.addProperty("geckolib_entity_animations_packaged", entityPack.animations());
        report.addProperty("geckolib_entity_geyser_mappings_registered", 0);
        report.addProperty("geckolib_entity_client_definitions_created", 0);
        report.addProperty("geckolib_entity_rendering_ready", false);
        report.addProperty("geckolib_entity_conversion_report", "pack/entity-pack-conversion.json");
        report.addProperty("citizen_guild_portal_model", gate);
        report.addProperty("citizen_golden_rift_armillary_model", gate);
        // Intégrations détectées sans dépendance de compilation : les deux mods restent facultatifs.
        report.addProperty("citizen_cinematics_mod_loaded", ModList.get().isLoaded("citizencinematics"));
        report.addProperty("citizen_cinematics_bedrock_bridge", true);
        report.addProperty("citizen_voice_mod_loaded", ModList.get().isLoaded("citizenvoice"));
        report.addProperty("citizen_voice_bedrock_detection_api", true);
        report.addProperty("java_biome_definitions_audited", biomeDefinitions);
        report.addProperty("geyser_custom_biome_mappings_prepared", biomeDefinitions);
        report.addProperty("geyser_custom_biome_mapping_file", "pack/geyser-custom-biomes.json");
        report.addProperty("geyser_custom_biome_mapping_schema", "Geyser PR #6829 / format_version 1");
        report.addProperty("geyser_custom_biome_mappings_active", false);
        report.addProperty("resource_pack_version", result.version());
        report.addProperty("resource_pack_sha256_prefix", result.hash());

        // Inventaire détaillé des ressources réellement retenues par l'index d'assets.
        // Il sert à mesurer les familles présentes, sans prétendre qu'elles sont toutes converties.
        Map<String, Integer> assetsByNamespace = new java.util.TreeMap<>();
        Map<String, Integer> assetsByCategory = new java.util.TreeMap<>();
        for (String assetPath : assets.paths()) {
            if (!assetPath.startsWith("assets/")) continue;
            String relative = assetPath.substring("assets/".length());
            int separator = relative.indexOf('/');
            if (separator <= 0) continue;
            String namespace = relative.substring(0, separator);
            String resource = relative.substring(separator + 1);
            assetsByNamespace.merge(namespace, 1, Integer::sum);

            String category;
            if (resource.startsWith("textures/") && resource.endsWith(".png")) category = "textures_png";
            else if (resource.startsWith("models/") && resource.endsWith(".json")) category = "models_json";
            else if (resource.startsWith("blockstates/") && resource.endsWith(".json")) category = "blockstates_json";
            else if (resource.startsWith("sounds/") && resource.endsWith(".ogg")) category = "sounds_ogg";
            else if (resource.endsWith("/sounds.json") || resource.equals("sounds.json")) category = "sound_definitions";
            else if (resource.startsWith("geo/") && resource.endsWith(".json")) category = "geometries_json";
            else if (resource.startsWith("animations/") && resource.endsWith(".json")) category = "animations_json";
            else if (resource.startsWith("particles/") && resource.endsWith(".json")) category = "particles_json";
            else if (resource.startsWith("lang/") && resource.endsWith(".json")) category = "translations_json";
            else if (resource.startsWith("font/")) category = "fonts";
            else if (resource.startsWith("atlases/")) category = "atlases";
            else if (resource.startsWith("shaders/")) category = "shaders";
            else category = "other";
            assetsByCategory.merge(category, 1, Integer::sum);
        }
        JsonObject namespaceCounts = new JsonObject();
        assetsByNamespace.forEach(namespaceCounts::addProperty);
        report.add("asset_files_by_namespace", namespaceCounts);
        JsonObject categoryCounts = new JsonObject();
        assetsByCategory.forEach(categoryCounts::addProperty);
        report.add("asset_files_by_category", categoryCounts);
        report.addProperty("asset_inventory_scope", "Index effectif : premier fichier retenu par chemin assets/ lorsque plusieurs mods fournissent le même chemin.");
        JsonArray limitations = new JsonArray();
        limitations.add("Les blocs à un ou plusieurs cuboïdes sont convertis avec textures directionnelles propres à chaque cuboïde (dont dalles, tapis, plaques de pression, trappes et modèles multipart compatibles). Les rotations d’éléments sur un seul axe, avec pivot, y compris rescale=true, sont prises en charge. Restent à adapter : rotations de blockstate différentes entre pièces multipart, choix multipart pondérés (choix déterministe) et rendus spéciaux.");
        limitations.add("Les textures des géométries partielles simples sont normalisées en 16x16 ; les textures des cubes classiques conservent leur résolution et leurs animations.");
        limitations.add("Les biomes Java sont détaillés dans biome-compatibility.json et un mapping Geyser expérimental est généré dans geyser-custom-biomes.json ; son activation exige une version de Geyser intégrant la PR #6829.");
        limitations.add("Les dimensions, structures et générateurs Java sont inventoriés séparément mais ne sont pas exécutés par Bedrock.");
        limitations.add("Les entités et animations Java ne sont pas toutes converties ; les adaptations spécifiques (dragons, portail) sont comptabilisées séparément.");
        limitations.add("Ce rapport confirme la génération du pack, pas son chargement réel sur Xbox, PlayStation, Switch ou mobile.");
        report.add("known_limitations", limitations);
        try {
            Path output = root.resolve("pack").resolve("bedrock-build-report.json");
            Files.createDirectories(output.getParent());
            Files.writeString(output, GSON.toJson(report), StandardCharsets.UTF_8);
        } catch (java.io.IOException e) {
            CitizenBedrock.LOGGER.warn("[Citizen Bedrock] Impossible d'écrire le bilan de génération du pack.", e);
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

    /** Choisit un état vanilla réservé pour chaque apparence de bloc moddé prise en charge. */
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

        // 2) apparences des blocs moddés (états identiques à l'écran = même emplacement)
        Map<String, List<BlockState>> byLook = new LinkedHashMap<>();
        Map<String, PackWriter.BlockLook> looks = new HashMap<>();
        List<Block> blocks = new ArrayList<>();
        for (Block b : BuiltInRegistries.BLOCK) {
            if (!RemapTables.isVanilla(BuiltInRegistries.BLOCK.getKey(b))) blocks.add(b);
        }
        // les mods Citizen d'abord, au cas où les emplacements manqueraient
        blocks.sort(Comparator.comparing((Block b) -> !BuiltInRegistries.BLOCK.getKey(b).getNamespace().startsWith("citizen"))
                .thenComparing(b -> BuiltInRegistries.BLOCK.getKey(b).toString()));
        for (Block block : blocks) {
            String id = BuiltInRegistries.BLOCK.getKey(block).toString();
            for (BlockState state : block.getStateDefinition().getPossibleStates()) {
                try {
                    List<ModelResolver.Variant> variants = models.variants(id, properties(state));
                    if (variants == null || variants.isEmpty()) continue;
                    ModelResolver.Variant v = variants.get(0);
                    ModelResolver.BlockShape shape = models.blockShape(variants);
                    if (shape == null) continue;
                    float hardness = state.getDestroySpeed(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
                    PackWriter.BlockLook look = new PackWriter.BlockLook(shape, v.x(), v.y(), state.getLightEmission(), hardness);
                    looks.putIfAbsent(look.key(), look);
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

        // 3) attribution : blocs à casse instantanée sur les fils de redstone, les autres d'abord sur les blocs musicaux
        int note = 0, wire = 0, missing = 0;
        for (Map.Entry<String, List<BlockState>> e : byLook.entrySet()) {
            PackWriter.BlockLook look = looks.get(e.getKey());
            BlockState slot;
            if (look.hardness() > 0 && note < noteSlots.size()) slot = noteSlots.get(note++);
            else if (wire < wireSlots.size()) slot = wireSlots.get(wire++);
            else if (note < noteSlots.size()) slot = noteSlots.get(note++);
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
