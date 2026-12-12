package fr.citizen.bedrock.selftest;

import fr.citizen.bedrock.BedrockContext;
import fr.citizen.bedrock.BedrockData;
import fr.citizen.bedrock.BedrockPlayers;
import fr.citizen.bedrock.BedrockSession;
import fr.citizen.bedrock.CitizenBedrock;
import fr.citizen.bedrock.bridge.BridgeManager;
import fr.citizen.bedrock.floodgate.FloodgateCipher;
import fr.citizen.bedrock.floodgate.FloodgateKey;
import fr.citizen.bedrock.remap.ItemRemapper;
import fr.citizen.bedrock.remap.RemapTables;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.connection.ConnectionType;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * Autotest lancé uniquement avec -Dcitizenbedrock.selftest=true (sur GitHub Actions) :
 * démarre un vrai serveur NeoForge, vérifie chaque conversion, simule la connexion d'un joueur console,
 * vérifie que le pont Geyser démarre, puis arrête le serveur avec un code de réussite ou d'échec.
 */
public final class SelfTest {
    public static final boolean ENABLED = Boolean.getBoolean("citizenbedrock.selftest");

    private static DeferredBlock<Block> testBlock;
    private static DeferredBlock<Block> testTable;
    private static DeferredItem<Item> testItem;
    private static DeferredItem<Item> testBook;
    private static net.neoforged.neoforge.registries.DeferredHolder<net.minecraft.world.inventory.MenuType<?>, net.minecraft.world.inventory.MenuType<net.minecraft.world.inventory.ChestMenu>> testMenu;
    private static net.neoforged.neoforge.registries.DeferredHolder<net.minecraft.world.entity.EntityType<?>, net.minecraft.world.entity.EntityType<net.minecraft.world.entity.monster.Zombie>> testNpc;

    /** Canal moddé « obligatoire » : sans Citizen Bedrock, NeoForge refuserait les clients sans mods. */
    public record TestPayload() implements CustomPacketPayload {
        public static final Type<TestPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(CitizenBedrock.MODID, "selftest"));
        public static final StreamCodec<RegistryFriendlyByteBuf, TestPayload> CODEC = StreamCodec.unit(new TestPayload());

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    private static final java.util.concurrent.atomic.AtomicInteger FORM_CLICK = new java.util.concurrent.atomic.AtomicInteger(-1);
    private static final java.util.concurrent.atomic.AtomicInteger CHANNEL_BRIDGED = new java.util.concurrent.atomic.AtomicInteger(-1);
    private static final java.util.concurrent.atomic.AtomicInteger CHANNEL_OTHER = new java.util.concurrent.atomic.AtomicInteger(-1);

    private SelfTest() {
    }

    public static void registerTestContent(IEventBus modBus) {
        DeferredRegister.Blocks blocks = DeferredRegister.createBlocks(CitizenBedrock.MODID);
        DeferredRegister.Items items = DeferredRegister.createItems(CitizenBedrock.MODID);
        testBlock = blocks.registerSimpleBlock("test_block", BlockBehaviour.Properties.of().strength(1.0f));
        items.registerSimpleBlockItem(testBlock);
        testTable = blocks.registerSimpleBlock("test_table", BlockBehaviour.Properties.of().strength(1.0f).noOcclusion());
        items.registerSimpleBlockItem(testTable);
        testItem = items.registerSimpleItem("test_sword_like_item");
        testBook = items.registerSimpleItem("test_book");
        DeferredRegister<net.minecraft.world.entity.EntityType<?>> entities = DeferredRegister.create(net.minecraft.core.registries.Registries.ENTITY_TYPE, CitizenBedrock.MODID);
        testNpc = entities.register("test_npc", () -> net.minecraft.world.entity.EntityType.Builder
                .<net.minecraft.world.entity.monster.Zombie>of(net.minecraft.world.entity.monster.Zombie::new, net.minecraft.world.entity.MobCategory.MISC)
                .sized(0.6f, 1.95f).build("test_npc"));
        entities.register(modBus);
        DeferredRegister<net.minecraft.world.inventory.MenuType<?>> menus = DeferredRegister.create(net.minecraft.core.registries.Registries.MENU, CitizenBedrock.MODID);
        testMenu = menus.register("test_machine", () -> new net.minecraft.world.inventory.MenuType<net.minecraft.world.inventory.ChestMenu>(
                (id, inv) -> new net.minecraft.world.inventory.ChestMenu(testMenu.get(), id, inv, new net.minecraft.world.SimpleContainer(9), 1),
                net.minecraft.world.flag.FeatureFlags.DEFAULT_FLAGS));
        menus.register(modBus);
        modBus.addListener(net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent.class,
                event -> event.put(testNpc.get(), net.minecraft.world.entity.monster.Zombie.createAttributes().build()));
        blocks.register(modBus);
        items.register(modBus);
        // Étape de configuration qui ne se termine jamais sans client moddé (comme certains mods réels)
        modBus.addListener(net.neoforged.neoforge.network.event.RegisterConfigurationTasksEvent.class, event ->
                event.register(new net.neoforged.neoforge.network.configuration.ICustomConfigurationTask() {
                    @Override
                    public void run(java.util.function.Consumer<CustomPacketPayload> sender) {
                        // attend une réponse qui ne viendra jamais
                    }

                    @Override
                    public Type type() {
                        return new Type(ResourceLocation.fromNamespaceAndPath(CitizenBedrock.MODID, "selftest_blocking_task"));
                    }
                }));
        modBus.addListener(RegisterPayloadHandlersEvent.class, event ->
                event.registrar("1").playToClient(TestPayload.TYPE, TestPayload.CODEC, (payload, context) -> {
                }));
    }

    public static void run(MinecraftServer server) {
        Thread thread = new Thread(() -> {
            int code = 0;
            try {
                execute(server);
                CitizenBedrock.LOGGER.info("[Citizen Bedrock] SELFTEST OK");
            } catch (Throwable t) {
                code = 1;
                CitizenBedrock.LOGGER.error("[Citizen Bedrock] SELFTEST FAILED", t);
            }
            BridgeManager.stop();
            Runtime.getRuntime().halt(code);
        }, "CitizenBedrock-Autotest");
        thread.setDaemon(true);
        thread.start();
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
        CitizenBedrock.LOGGER.info("[Citizen Bedrock] [test] OK : {}", message);
    }

    private static void execute(MinecraftServer server) throws Exception {
        // 1. Les classes modifiées doivent se charger (une erreur de mixin ferait échouer ici)
        for (String name : new String[]{
                "net.minecraft.server.network.ServerHandshakePacketListenerImpl",
                "net.minecraft.server.network.ServerLoginPacketListenerImpl",
                "net.minecraft.server.network.ServerCommonPacketListenerImpl",
                "net.minecraft.server.network.ServerGamePacketListenerImpl",
                "net.minecraft.network.protocol.handshake.ClientIntentionPacket",
                "net.minecraft.network.PacketEncoder",
                "net.minecraft.world.item.ItemStack$1",
                "net.minecraft.world.item.ItemStack$2",
                "net.minecraft.tags.TagNetworkSerialization$NetworkPayload",
                "net.neoforged.neoforge.network.configuration.CheckExtensibleEnums",
                "net.neoforged.neoforge.network.configuration.CheckFeatureFlags"}) {
            Class.forName(name, true, SelfTest.class.getClassLoader());
        }
        check(true, "toutes les classes modifiées se chargent");

        // 2. Chiffrement compatible Floodgate
        String plain = String.join("\0", "1.21.50", "Test Xbox", "2535411111111111", "11", "fr_FR", "0", "3", "127.0.0.1", "null", "0", "-1", "null");
        String encrypted = FloodgateCipher.encrypt(plain, FloodgateKey.get());
        BedrockData data = BedrockData.parse(FloodgateCipher.decrypt(encrypted, FloodgateKey.get()));
        check("Test Xbox".equals(data.username()) && "Xbox".equals(data.deviceName()), "déchiffrement des données console");

        // 3. Conversions avec une session console simulée
        BedrockSession fake = new BedrockSession(data);
        BedrockContext.forceAny(true);
        try {
            BlockState modded = testBlock.get().defaultBlockState();
            int moddedId = Block.getId(modded);
            check(moddedId >= RemapTables.vanillaStateCount(), "le bloc de test est bien moddé (id " + moddedId + ")");
            int converted = BedrockContext.with(fake, () -> Block.getId(modded));
            check(converted < RemapTables.vanillaStateCount(), "état de bloc moddé converti en vanilla (" + converted + ")");
            check(Block.getId(Blocks.OAK_PLANKS.defaultBlockState()) == BedrockContext.with(fake, () -> Block.getId(Blocks.OAK_PLANKS.defaultBlockState())),
                    "les blocs vanilla ne changent pas");

            int itemId = BedrockContext.with(fake, () -> BuiltInRegistries.ITEM.getId(testItem.get()));
            check(itemId == BuiltInRegistries.ITEM.getId(ItemRemapper.fallbackItem(testItem.get())), "identifiant d'objet moddé converti");

            // Objet : écriture réseau pour console puis relecture
            ItemStack original = new ItemStack(testItem.get(), 3);
            RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), server.registryAccess(), ConnectionType.OTHER);
            BedrockContext.with(fake, () -> {
                ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, original);
                return null;
            });
            ItemStack decoded = ItemStack.OPTIONAL_STREAM_CODEC.decode(buf);
            check(ItemRemapper.isVanilla(decoded.getItem()) && decoded.getCount() == 3, "objet moddé envoyé comme " + BuiltInRegistries.ITEM.getKey(decoded.getItem()));
            check(decoded.has(DataComponents.CUSTOM_NAME) && ItemRemapper.isStandIn(decoded), "l'objet garde son nom et sa marque");
            ItemStack vanilla = new ItemStack(Items.DIAMOND, 2);
            RegistryFriendlyByteBuf buf2 = new RegistryFriendlyByteBuf(Unpooled.buffer(), server.registryAccess(), ConnectionType.OTHER);
            BedrockContext.with(fake, () -> {
                ItemStack.OPTIONAL_STREAM_CODEC.encode(buf2, vanilla);
                return null;
            });
            check(ItemStack.isSameItemSameComponents(ItemStack.OPTIONAL_STREAM_CODEC.decode(buf2), vanilla), "objet vanilla inchangé");

            // Section de chunk : petite palette, puis palette globale (> 256 états différents)
            checkSection(fake, false);
            checkSection(fake, true);
        } finally {
            BedrockContext.forceAny(false);
        }

        // Page web des cinématiques (désactivée pour l'instant : port 30053 pris par Citizen Voix)
        if (fr.citizen.bedrock.BedrockConfig.VALUES.portCinematiques > 0) {
            try (java.net.Socket web = new java.net.Socket("127.0.0.1", fr.citizen.bedrock.BedrockConfig.VALUES.portCinematiques)) {
                web.getOutputStream().write("GET /status HTTP/1.1\r\nHost: test\r\n\r\n".getBytes(java.nio.charset.StandardCharsets.UTF_8));
                String reply = new String(web.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
                check(reply.startsWith("HTTP/1.1 200") && reply.contains("\"playing\":false"), "page web des cinématiques en ligne");
            }
            try (java.net.Socket web = new java.net.Socket("127.0.0.1", fr.citizen.bedrock.BedrockConfig.VALUES.portCinematiques)) {
                web.getOutputStream().write("GET / HTTP/1.1\r\nHost: test\r\n\r\n".getBytes(java.nio.charset.StandardCharsets.UTF_8));
                String reply = new String(web.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
                check(reply.contains("Cinématiques du Royaume"), "page web servie");
            }
        }

        // Livre de recettes console : vanilla uniquement, recettes à cases vides gardées (pioche...)
        {
            var all = new java.util.ArrayList<>(server.getRecipeManager().getRecipes());
            var filtered = fr.citizen.bedrock.remap.RecipeFilter.filter(
                    new net.minecraft.network.protocol.game.ClientboundUpdateRecipesPacket(all), server.registryAccess());
            java.util.Set<String> ids = new java.util.HashSet<>();
            filtered.getRecipes().forEach(h -> ids.add(h.id().toString()));
            check(ids.contains("minecraft:wooden_pickaxe") && ids.contains("minecraft:crafting_table") && ids.contains("minecraft:furnace"),
                    "recettes vanilla gardées pour les consoles (" + filtered.getRecipes().size() + " / " + all.size() + ")");
        }

        // Registre des enchantements : un enchantement moddé qui cite un objet moddé ne doit plus casser la console
        {
            net.minecraft.nbt.CompoundTag ench = new net.minecraft.nbt.CompoundTag();
            ench.putString("supported_items", "create:potato_cannon");
            ench.putString("exclusive_set", "#create:potato_enchants");
            ench.putInt("max_level", 3);
            var packet = new net.minecraft.network.protocol.configuration.ClientboundRegistryDataPacket(
                    net.minecraft.core.registries.Registries.ENCHANTMENT,
                    java.util.List.of(new net.minecraft.core.RegistrySynchronization.PackedRegistryEntry(
                            ResourceLocation.parse("create:capacity"), java.util.Optional.of(ench))));
            var clean = fr.citizen.bedrock.remap.RegistrySanitizer.sanitize(packet);
            net.minecraft.nbt.CompoundTag out = (net.minecraft.nbt.CompoundTag) clean.entries().get(0).data().orElseThrow();
            check(out.getString("supported_items").startsWith("#minecraft:") && !out.contains("exclusive_set") && out.getInt("max_level") == 3
                    && clean.entries().get(0).id().toString().equals("create:capacity"), "enchantement moddé nettoyé pour la console (numéros conservés)");
        }

        // /citizenbedrock rapport : dossier + archive, téléchargeable sur la page web
        {
            java.nio.file.Path zip = fr.citizen.bedrock.diag.CompatReport.generate(java.util.List.of());
            check(java.nio.file.Files.size(zip) > 200 && java.nio.file.Files.isRegularFile(
                    zip.resolveSibling(zip.getFileName().toString().replace(".zip", "")).resolve("LISEZMOI.txt")), "rapport de compatibilité généré");
            String lisez = java.nio.file.Files.readString(zip.resolveSibling(zip.getFileName().toString().replace(".zip", "")).resolve("LISEZMOI.txt"));
            check(lisez.contains("MODS À ADAPTER"), "rapport lisible");
            CitizenBedrock.LOGGER.info("[Citizen Bedrock] [test] Rapport :\n{}", lisez);
            if (fr.citizen.bedrock.BedrockConfig.VALUES.portCinematiques > 0) {
                try (java.net.Socket web = new java.net.Socket("127.0.0.1", fr.citizen.bedrock.BedrockConfig.VALUES.portCinematiques)) {
                    web.getOutputStream().write(("GET /rapport/" + zip.getFileName() + " HTTP/1.1\r\nHost: test\r\n\r\n").getBytes(java.nio.charset.StandardCharsets.UTF_8));
                    byte[] reply = web.getInputStream().readAllBytes();
                    String head = new String(reply, 0, Math.min(reply.length, 300), java.nio.charset.StandardCharsets.ISO_8859_1);
                    check(head.startsWith("HTTP/1.1 200") && head.contains("application/zip"), "rapport téléchargeable par lien");
                }
                try (java.net.Socket web = new java.net.Socket("127.0.0.1", fr.citizen.bedrock.BedrockConfig.VALUES.portCinematiques)) {
                    web.getOutputStream().write("GET /rapport/../citizenbedrock.json HTTP/1.1\r\nHost: test\r\n\r\n".getBytes(java.nio.charset.StandardCharsets.UTF_8));
                    String reply = new String(web.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
                    check(reply.startsWith("HTTP/1.1 404"), "aucun autre fichier accessible par le lien du rapport");
                }
            }
        }

        // 4. Connexion d'un faux joueur console sur le vrai serveur (poignée de main, login, configuration, jeu)
        server.submit(() -> {
            BlockPos spawn = server.overworld().getSharedSpawnPos();
            server.overworld().setBlockAndUpdate(spawn.above(2), testBlock.get().defaultBlockState());
            net.minecraft.world.entity.monster.Zombie npc = testNpc.get().create(server.overworld());
            if (npc != null) {
                npc.setNoAi(true);
                npc.setCustomName(net.minecraft.network.chat.Component.literal("Enzo"));
                npc.moveTo(spawn.getX() + 2.5, spawn.getY() + 1, spawn.getZ() + 0.5);
                server.overworld().addFreshEntity(npc);
            }
        }).get(30, TimeUnit.SECONDS);
        UUID expected = new UUID(0L, Long.parseLong(data.xuid()));
        // Plusieurs joueurs console en même temps (en plus du joueur principal)
        java.util.List<java.util.concurrent.CompletableFuture<FakeBedrockClient.Result>> others = new java.util.ArrayList<>();
        for (int k = 1; k <= 4; k++) {
            String otherPlain = String.join("\0", "1.21.50", "Joueur " + k, "25354222222222" + (10 + k), "11", "fr_FR", "0", "3",
                    "127.0.0.1", "null", "0", "-1", "null");
            String otherData = FloodgateCipher.encrypt(otherPlain, FloodgateKey.get());
            String otherName = "Joueur " + k;
            others.add(java.util.concurrent.CompletableFuture.supplyAsync(() -> {
                try {
                    return new FakeBedrockClient("127.0.0.1", server.getPort(), otherData, otherName).connect(() -> { });
                } catch (java.io.IOException e) {
                    throw new java.io.UncheckedIOException(e);
                }
            }));
        }
        FakeBedrockClient client = new FakeBedrockClient("127.0.0.1", server.getPort(), encrypted, "Test Xbox");
        FakeBedrockClient.Result result = client.connect(() -> {
            ServerPlayer player = server.getPlayerList().getPlayer(expected);
            if (player != null) {
                player.server.execute(() -> fr.citizen.bedrock.forms.BedrockForms.simple("Test", "Menu de test")
                        .button("Premier").button("Second")
                        .onClick(i -> FORM_CLICK.set(i)).send(player));
                player.server.execute(() -> {
                    net.minecraft.world.SimpleContainer machine = new net.minecraft.world.SimpleContainer(9);
                    machine.setItem(4, new ItemStack(Items.DIAMOND, 5));
                    player.openMenu(new net.minecraft.world.SimpleMenuProvider((id, inv, p) ->
                            new net.minecraft.world.inventory.ChestMenu(testMenu.get(), id, inv, machine, 1),
                            net.minecraft.network.chat.Component.literal("Machine de test")),
                            buf -> buf.writeVarInt(9)); // ouverture « avancée » NeoForge (sacs à dos, Create...)
                });
                // Un mod qui envoie des données sur son canal à un joueur console ne doit pas planter le serveur
                PacketDistributor.sendToPlayer(player, new TestPayload());
                CHANNEL_BRIDGED.set(player.connection.hasChannel(net.minecraft.resources.ResourceLocation.parse(
                        fr.citizen.bedrock.forms.CitizenExtrasBridge.SHOP_SYNC)) ? 1 : 0);
                CHANNEL_OTHER.set(player.connection.hasChannel(net.minecraft.resources.ResourceLocation.parse("citizenboutique:open")) ? 1 : 0);
            }
        });
        check(CHANNEL_BRIDGED.get() == 1, "canal de la boutique annoncé présent pour la console");
        check(CHANNEL_OTHER.get() == 0, "les autres canaux restent absents pour la console");
        check(result.reachedPlay(), "le joueur console arrive en jeu (paquets reçus : " + result.summary() + ")");
        int k = 1;
        for (var f : others) {
            FakeBedrockClient.Result r = f.get(60, TimeUnit.SECONDS);
            check(r.reachedPlay() && r.disconnectReason() == null && r.chunks() > 0,
                    "joueur console simultané n°" + k++ + " en jeu (" + r.chunks() + " chunks)");
        }
        check(!result.encryptionRequested(), "pas de vérification Mojang pour le joueur console");
        check(result.chunks() > 0, "chunks reçus et convertis : " + result.chunks());
        check(result.disconnectReason() == null, "pas d'expulsion (" + result.disconnectReason() + ")");
        check(fr.citizen.bedrock.diag.Diagnostics.ERRORS.keySet().stream().noneMatch(err -> err.startsWith("ClientboundCommandsPacket")),
                "liste des commandes reconstruite pour la console sans erreur");
        for (int i = 0; i < 20 && FORM_CLICK.get() < 0; i++) Thread.sleep(250);
        check(FORM_CLICK.get() == 1, "menu Bedrock envoyé et réponse reçue (bouton " + FORM_CLICK.get() + ")");
        check(result.summary().contains("play:0x33"), "menu moddé (ouverture avancée NeoForge) affiché comme un coffre");
        check(result.summary().contains("play:0x3e"), "PNJ moddé affiché comme personnage (profil envoyé)");
        for (int i = 0; i < 20 && BedrockPlayers.isBedrock(expected); i++) {
            Thread.sleep(500);
        }
        check(!BedrockPlayers.isBedrock(expected), "le joueur est bien retiré après déconnexion");

        // 5. Le pont Geyser + ViaProxy démarre
        long deadline = System.currentTimeMillis() + TimeUnit.MINUTES.toMillis(4);
        while (BridgeManager.state() != BridgeManager.State.PRET && System.currentTimeMillis() < deadline) {
            Thread.sleep(1000);
        }
        check(BridgeManager.state() == BridgeManager.State.PRET, "pont Bedrock prêt (" + BridgeManager.versions() + ")");
        // 5b. Pack de textures console
        String pack = fr.citizen.bedrock.pack.PackBuilder.summary();
        check(!pack.startsWith("erreur") && !pack.startsWith("pas encore"), "pack de textures console : " + pack);
        check(fr.citizen.bedrock.pack.PackBuilder.cmd(testItem.get()) > 0, "objet moddé avec sa vraie icône console");
        {
            BlockState shown = RemapTables.vanillaState(testTable.get().defaultBlockState());
            check(shown.getBlock() == Blocks.NOTE_BLOCK || shown.getBlock() == Blocks.BROWN_MUSHROOM_BLOCK || shown.getBlock() == Blocks.REDSTONE_WIRE,
                    "meuble 3D envoyé sur un emplacement console (" + shown + ")");
            java.nio.file.Path packZip = BridgeManager.root().resolve("runtime/plugins/Geyser/packs/CitizenTextures.mcpack");
            boolean geo = false;
            try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(packZip.toFile())) {
                var entry = zip.getEntry("models/blocks/citizen/b0.geo.json");
                if (entry != null) {
                    String json = new String(zip.getInputStream(entry).readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
                    CitizenBedrock.LOGGER.info("[Citizen Bedrock] [test] Géométrie :\n{}", json);
                    geo = json.contains("geometry.citizen.b0") && json.contains("\"cubes\"") && json.contains("material_instance");
                }
            }
            check(geo, "modèle 3D du meuble converti pour la console");
        }
        check(RemapTables.vanillaState(testBlock.get().defaultBlockState()).getBlock() == Blocks.NOTE_BLOCK,
                "bloc moddé envoyé sur un emplacement texturé (" + RemapTables.vanillaState(testBlock.get().defaultBlockState()) + ")");
        check(java.nio.file.Files.exists(BridgeManager.root().resolve("runtime/plugins/Geyser/packs/CitizenTextures.mcpack")), "pack écrit pour Geyser");
        check(fr.citizen.bedrock.pack.PackBuilder.cmd(testBook.get()) > 0, "objet moddé avec une texture vanilla (livre) : icône sur console");
        try {
            Thread.sleep(3000);
        } catch (InterruptedException ignored) {
        }
        check(BridgeManager.MAPPING_ERRORS.isEmpty(), "Geyser accepte le pack et les correspondances " + BridgeManager.MAPPING_ERRORS);

        // 6. Le compte Xbox (onglet Amis) démarre et demande sa connexion Microsoft
        deadline = System.currentTimeMillis() + TimeUnit.MINUTES.toMillis(3);
        while (BridgeManager.xboxLoginCode().isEmpty() && System.currentTimeMillis() < deadline) {
            Thread.sleep(1000);
        }
        check(!BridgeManager.xboxLoginCode().isEmpty(), "compte Xbox démarré, code de connexion affiché");
    }

    private static void checkSection(BedrockSession fake, boolean global) {
        PalettedContainer<BlockState> container = new PalettedContainer<>(Block.BLOCK_STATE_REGISTRY,
                Blocks.AIR.defaultBlockState(), PalettedContainer.Strategy.SECTION_STATES);
        BlockState modded = testBlock.get().defaultBlockState();
        if (global) {
            int id = 1;
            for (int i = 0; i < 4096 && id < RemapTables.vanillaStateCount(); i += 3) {
                container.set(i & 15, i >> 8, (i >> 4) & 15, Block.stateById(id));
                id += 7;
            }
        }
        container.set(1, 2, 3, modded);
        container.set(4, 5, 6, Blocks.STONE.defaultBlockState());
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), net.minecraft.core.RegistryAccess.EMPTY, ConnectionType.OTHER);
        int size = BedrockContext.with(fake, () -> {
            int s = container.getSerializedSize();
            container.write(buf);
            return s;
        });
        check(size == buf.writerIndex(), "taille de section exacte (" + (global ? "palette globale" : "petite palette") + ")");
        PalettedContainer<BlockState> read = new PalettedContainer<>(Block.BLOCK_STATE_REGISTRY,
                Blocks.AIR.defaultBlockState(), PalettedContainer.Strategy.SECTION_STATES);
        if (global) {
            // Le serveur moddé a plus de bits que le client vanilla : on relit avec les règles vanilla
            int bits = buf.readByte();
            check(bits == RemapTables.globalBits(), "palette globale sur " + bits + " bits comme un client vanilla");
            return;
        }
        read.read(buf);
        check(read.get(1, 2, 3) == RemapTables.vanillaState(modded), "bloc moddé remplacé dans la section");
        check(read.get(4, 5, 6) == Blocks.STONE.defaultBlockState(), "bloc vanilla conservé dans la section");
    }
}
