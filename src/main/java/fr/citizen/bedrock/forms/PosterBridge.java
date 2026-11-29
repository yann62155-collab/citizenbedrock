package fr.citizen.bedrock.forms;

import fr.citizen.bedrock.BedrockPlayers;
import fr.citizen.bedrock.BedrockSession;
import fr.citizen.bedrock.CitizenBedrock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundMapItemDataPacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforgespi.language.IModFileInfo;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Affiches (Citizen Affiches) pour les joueurs console.
 *
 * Sur PC l'image est dessinée par le jeu du joueur. La console ne sait pas le faire : on lui montre à la place
 * de chaque affiche un cadre contenant une carte dont les pixels sont l'image de l'affiche
 * (le cadre et la carte n'existent que chez ce joueur console, le monde ne change pas).
 * Frapper le cadre casse l'affiche, accroupi + clic droit permet de choisir l'image (opérateurs).
 */
public final class PosterBridge {
    private static final int RANGE = 48;
    private static final AtomicInteger NEXT_ENTITY = new AtomicInteger(2_100_000_000);
    private static final AtomicInteger NEXT_MAP = new AtomicInteger(1_900_000);
    /** clé d'image -> numéro de carte (partagé entre joueurs). */
    private static final Map<String, Integer> MAP_IDS = new ConcurrentHashMap<>();
    private static final Map<String, byte[]> COLORS = new ConcurrentHashMap<>();
    private static final Map<String, Boolean> LOADING = new ConcurrentHashMap<>();
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL).build();

    /** Affiches montrées à un joueur : position -> cadre. */
    private record Shown(int entityId, String key) {
    }

    private static final Map<UUID, Map<BlockPos, Shown>> SHOWN = new ConcurrentHashMap<>();
    private static final Map<UUID, Map<Integer, BlockPos>> FRAMES = new ConcurrentHashMap<>();
    private static final Map<UUID, String> LEVEL = new ConcurrentHashMap<>();

    private PosterBridge() {
    }

    public static boolean enabled() {
        return ModList.get().isLoaded("citizenaffiches");
    }

    /** Toutes les 2 secondes : affiches proches à montrer / enlever. */
    public static void tick(ServerPlayer player) {
        if (!enabled() || player.tickCount % 40 != 0) return;
        UUID id = player.getUUID();
        Map<BlockPos, Shown> shown = SHOWN.computeIfAbsent(id, k -> new HashMap<>());
        Map<Integer, BlockPos> frames = FRAMES.computeIfAbsent(id, k -> new HashMap<>());
        String level = player.level().dimension().location().toString();
        if (!level.equals(LEVEL.put(id, level))) {
            // changement de monde : les anciens cadres ont disparu côté console
            shown.clear();
            frames.clear();
        }
        Map<BlockPos, String> found = new HashMap<>();
        ChunkPos center = player.chunkPosition();
        int r = RANGE / 16 + 1;
        for (int cx = center.x - r; cx <= center.x + r; cx++) {
            for (int cz = center.z - r; cz <= center.z + r; cz++) {
                LevelChunk chunk = player.serverLevel().getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    if (!isPoster(be)) continue;
                    if (be.getBlockPos().distSqr(player.blockPosition()) > RANGE * RANGE) continue;
                    found.put(be.getBlockPos().immutable(), imageOf(be));
                }
            }
        }
        List<Integer> remove = new ArrayList<>();
        for (var it = shown.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            String key = found.get(e.getKey());
            if (key == null || !key.equals(e.getValue().key())) {
                remove.add(e.getValue().entityId());
                frames.remove(e.getValue().entityId());
                it.remove();
            }
        }
        if (!remove.isEmpty()) player.connection.send(new ClientboundRemoveEntitiesPacket(remove.stream().mapToInt(Integer::intValue).toArray()));
        for (Map.Entry<BlockPos, String> e : found.entrySet()) {
            if (shown.containsKey(e.getKey())) continue;
            byte[] colors = colors(e.getValue());
            if (colors == null) continue; // image en cours de chargement : au prochain passage
            int entityId = NEXT_ENTITY.getAndIncrement();
            show(player, e.getKey(), e.getValue(), colors, entityId);
            shown.put(e.getKey(), new Shown(entityId, e.getValue()));
            frames.put(entityId, e.getKey());
        }
    }

    public static void forget(UUID id) {
        SHOWN.remove(id);
        FRAMES.remove(id);
        LEVEL.remove(id);
    }

    /** Cadre factice d'affiche visé par le joueur console (null sinon). */
    public static BlockPos posterOfFrame(ServerPlayer player, int entityId) {
        Map<Integer, BlockPos> frames = FRAMES.get(player.getUUID());
        return frames == null ? null : frames.get(entityId);
    }

    /** Coup ou clic sur le cadre : casser l'affiche, ou (accroupi) choisir son image. */
    public static void interact(ServerPlayer player, BlockPos pos, boolean attack) {
        if (attack) {
            player.gameMode.destroyBlock(pos);
        } else if (player.isShiftKeyDown()) {
            CitizenModsBridge.editPoster(player, pos);
        }
    }

    // ------------------------------------------------------------------ envoi

    private static void show(ServerPlayer player, BlockPos pos, String key, byte[] colors, int entityId) {
        int mapId = MAP_IDS.computeIfAbsent(key, k -> NEXT_MAP.getAndIncrement());
        player.connection.send(new ClientboundMapItemDataPacket(new MapId(mapId), (byte) 0, true, Optional.empty(),
                Optional.of(new MapItemSavedData.MapPatch(0, 0, 128, 128, colors))));
        BlockState state = player.level().getBlockState(pos);
        Direction facing = Direction.NORTH;
        for (var p : state.getProperties()) {
            if (p.getName().equals("facing") && state.getValue(p) instanceof Direction d) facing = d;
        }
        player.connection.send(new ClientboundAddEntityPacket(entityId, UUID.randomUUID(), pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                0f, facing.toYRot(), EntityType.ITEM_FRAME, facing.get3DDataValue(), Vec3.ZERO, 0));
        ItemStack map = new ItemStack(Items.FILLED_MAP);
        map.set(DataComponents.MAP_ID, new MapId(mapId));
        player.connection.send(new ClientboundSetEntityDataPacket(entityId, List.of(
                new SynchedEntityData.DataValue<>(8, EntityDataSerializers.ITEM_STACK, map))));
    }

    // ------------------------------------------------------------------ affiches

    private static boolean isPoster(BlockEntity be) {
        var key = BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(be.getType());
        return key != null && key.getNamespace().equals("citizenaffiches");
    }

    private static String imageOf(BlockEntity be) {
        try {
            Object v = be.getClass().getMethod("getImage").invoke(be);
            return v == null ? "" : (String) v;
        } catch (ReflectiveOperationException | RuntimeException e) {
            CompoundTag tag = be.saveWithoutMetadata(be.getLevel().registryAccess());
            return tag.getString("image");
        }
    }

    // ------------------------------------------------------------------ images -> carte

    /** Pixels de carte (128x128, couleurs de carte Minecraft) ; null si l'image se charge encore. */
    private static byte[] colors(String key) {
        byte[] cached = COLORS.get(key);
        if (cached != null) return cached;
        if (key.isEmpty()) {
            byte[] blank = toMap(null);
            COLORS.put(key, blank);
            return blank;
        }
        if (LOADING.putIfAbsent(key, true) != null) return null;
        Thread t = new Thread(() -> {
            BufferedImage img = null;
            try {
                img = load(key);
            } catch (Exception e) {
                CitizenBedrock.LOGGER.warn("[Citizen Bedrock] Image d'affiche illisible pour la console : {}", key);
            }
            COLORS.put(key, toMap(img));
            LOADING.remove(key);
        }, "CitizenBedrock-Affiche");
        t.setDaemon(true);
        t.start();
        return null;
    }

    private static BufferedImage load(String key) throws Exception {
        byte[] bytes = null;
        String lower = key.toLowerCase(java.util.Locale.ROOT);
        if (lower.startsWith("http://") || lower.startsWith("https://")) {
            HttpResponse<byte[]> r = HTTP.send(HttpRequest.newBuilder(URI.create(key)).timeout(Duration.ofSeconds(20))
                    .header("User-Agent", "CitizenBedrock").build(), HttpResponse.BodyHandlers.ofByteArray());
            if (r.statusCode() == 200 && r.body().length < 8_000_000) bytes = r.body();
        } else if (lower.startsWith("site:")) {
            String path = key.substring(5);
            if (path.matches("[a-z0-9_-]{1,48}/[a-z0-9_-]{1,64}\\.(png|jpg)")) {
                Path p = FMLPaths.GAMEDIR.get().resolve("citizenaffiches_images").resolve(path).normalize();
                if (Files.exists(p)) bytes = Files.readAllBytes(p);
            }
        } else {
            String k = key.contains(":") ? key : "citizenaffiches:" + key;
            String ns = k.substring(0, k.indexOf(':')), name = k.substring(k.indexOf(':') + 1);
            String rel = "assets/" + ns + "/textures/affiches/" + name + ".png";
            for (IModFileInfo info : ModList.get().getModFiles()) {
                Path p = info.getFile().findResource(rel.split("/"));
                if (p != null && Files.exists(p)) {
                    bytes = Files.readAllBytes(p);
                    break;
                }
            }
        }
        return bytes == null ? null : ImageIO.read(new ByteArrayInputStream(bytes));
    }

    /** Image réduite à 128x128 (proportions gardées, fond papier) puis convertie en couleurs de carte. */
    private static byte[] toMap(BufferedImage src) {
        System.setProperty("java.awt.headless", "true");
        BufferedImage canvas = new BufferedImage(128, 128, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = canvas.createGraphics();
        g.setColor(new java.awt.Color(0xE8D8B0)); // papier
        g.fillRect(0, 0, 128, 128);
        if (src != null) {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            double s = Math.min(128.0 / src.getWidth(), 128.0 / src.getHeight());
            int w = Math.max(1, (int) Math.round(src.getWidth() * s)), h = Math.max(1, (int) Math.round(src.getHeight() * s));
            g.drawImage(src, (128 - w) / 2, (128 - h) / 2, w, h, null);
        }
        g.dispose();
        byte[] out = new byte[128 * 128];
        for (int y = 0; y < 128; y++) {
            for (int x = 0; x < 128; x++) out[x + y * 128] = nearest(canvas.getRGB(x, y));
        }
        return out;
    }

    private static int[] paletteRgb;
    private static byte[] paletteId;
    private static final Map<Integer, Byte> NEAREST = new ConcurrentHashMap<>();

    private static byte nearest(int argb) {
        int key = ((argb >> 19) & 31) << 10 | ((argb >> 11) & 31) << 5 | ((argb >> 3) & 31);
        Byte cached = NEAREST.get(key);
        if (cached != null) return cached;
        if (paletteRgb == null) buildPalette();
        int r = (argb >> 16) & 255, gg = (argb >> 8) & 255, b = argb & 255;
        int best = 0;
        long bestD = Long.MAX_VALUE;
        for (int i = 0; i < paletteRgb.length; i++) {
            int c = paletteRgb[i];
            int dr = ((c >> 16) & 255) - r, dg = ((c >> 8) & 255) - gg, db = (c & 255) - b;
            long d = 3L * dr * dr + 4L * dg * dg + 2L * db * db;
            if (d < bestD) {
                bestD = d;
                best = i;
            }
        }
        NEAREST.put(key, paletteId[best]);
        return paletteId[best];
    }

    private static synchronized void buildPalette() {
        if (paletteRgb != null) return;
        List<Integer> rgb = new ArrayList<>();
        List<Byte> ids = new ArrayList<>();
        for (int id = 1; id < 64; id++) {
            MapColor color = MapColor.byId(id);
            if (color == null || color == MapColor.NONE || color.col == 0) continue;
            for (MapColor.Brightness brightness : MapColor.Brightness.values()) {
                int m = brightness.modifier;
                int r = ((color.col >> 16) & 255) * m / 255, g = ((color.col >> 8) & 255) * m / 255, b = (color.col & 255) * m / 255;
                rgb.add((r << 16) | (g << 8) | b);
                ids.add(color.getPackedId(brightness));
            }
        }
        int[] pr = new int[rgb.size()];
        byte[] pi = new byte[ids.size()];
        for (int i = 0; i < pr.length; i++) {
            pr[i] = rgb.get(i);
            pi[i] = ids.get(i);
        }
        paletteId = pi;
        paletteRgb = pr;
    }

    /** Pour la commande d'état / tests. */
    public static int cachedImages() {
        return COLORS.size();
    }

    static boolean isBedrock(ServerPlayer p) {
        return BedrockPlayers.isBedrock(p);
    }

    static BedrockSession session(ServerPlayer p) {
        return BedrockPlayers.get(p.getUUID());
    }
}
