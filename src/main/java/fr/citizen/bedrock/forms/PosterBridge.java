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
    private static final Map<String, Boolean> LOADING = new ConcurrentHashMap<>();
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL).build();

    /** Affiches montrées à un joueur : position -> cadres (1 en temps normal, 3x3 quand on la lit de près). */
    private record Shown(List<Integer> entityIds, String key, boolean big) {
    }

    private static final Map<UUID, Map<BlockPos, Shown>> SHOWN = new ConcurrentHashMap<>();
    private static final Map<UUID, Map<Integer, BlockPos>> FRAMES = new ConcurrentHashMap<>();
    private static final Map<UUID, String> LEVEL = new ConcurrentHashMap<>();
    private static final Map<String, Optional<BufferedImage>> IMAGES = new ConcurrentHashMap<>();
    private static final Map<String, byte[][]> TILES = new ConcurrentHashMap<>();
    private static final Map<Integer, Integer> NEAREST_IDX = new ConcurrentHashMap<>();
    private static int[] paletteRgb;
    private static byte[] paletteId;

    private PosterBridge() {
    }

    public static boolean enabled() {
        return ModList.get().isLoaded("citizenaffiches");
    }

    public static void tick(ServerPlayer player) {
        if (!enabled()) return;
        if (player.tickCount % 40 == 0) scan(player);
        if (player.tickCount % 4 == 0) reading(player);
    }

    /** Toutes les 2 secondes : affiches proches à montrer / enlever. */
    private static void scan(ServerPlayer player) {
        UUID id = player.getUUID();
        Map<BlockPos, Shown> shown = SHOWN.computeIfAbsent(id, k -> new ConcurrentHashMap<>());
        Map<Integer, BlockPos> frames = FRAMES.computeIfAbsent(id, k -> new ConcurrentHashMap<>());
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
        for (var e : new ArrayList<>(shown.entrySet())) {
            String key = found.get(e.getKey());
            if (key == null || !key.equals(e.getValue().key())) hide(player, e.getKey());
        }
        for (Map.Entry<BlockPos, String> e : found.entrySet()) {
            if (!shown.containsKey(e.getKey())) show(player, e.getKey(), e.getValue(), false);
        }
    }

    /**
     * Lecture, comme sur PC : regarder l'affiche de près l'agrandit (3x3 cadres, image 3 fois plus nette),
     * reculer d'un bloc la remet à sa taille.
     */
    private static void reading(ServerPlayer player) {
        Map<BlockPos, Shown> shown = SHOWN.get(player.getUUID());
        if (shown == null || shown.isEmpty()) return;
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getViewVector(1f);
        for (var e : new ArrayList<>(shown.entrySet())) {
            Vec3 c = Vec3.atCenterOf(e.getKey());
            double dist = eye.distanceTo(c);
            boolean looking = look.dot(c.subtract(eye).normalize()) > 0.86;
            boolean wantBig = e.getValue().big() ? dist <= 3.6 : (dist <= 2.6 && looking);
            if (wantBig != e.getValue().big()) {
                hide(player, e.getKey());
                show(player, e.getKey(), e.getValue().key(), wantBig);
            }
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
            hide(player, pos);
            player.gameMode.destroyBlock(pos);
        } else if (player.isShiftKeyDown()) {
            CitizenModsBridge.editPoster(player, pos);
        }
    }

    // ------------------------------------------------------------------ envoi

    private static void hide(ServerPlayer player, BlockPos pos) {
        Map<BlockPos, Shown> shown = SHOWN.get(player.getUUID());
        Map<Integer, BlockPos> frames = FRAMES.get(player.getUUID());
        if (shown == null) return;
        Shown s = shown.remove(pos);
        if (s == null) return;
        if (frames != null) s.entityIds().forEach(frames::remove);
        player.connection.send(new ClientboundRemoveEntitiesPacket(s.entityIds().stream().mapToInt(Integer::intValue).toArray()));
    }

    private static void show(ServerPlayer player, BlockPos pos, String key, boolean big) {
        BlockState state = player.level().getBlockState(pos);
        Direction facing = Direction.NORTH;
        for (var p : state.getProperties()) {
            if (p.getName().equals("facing") && state.getValue(p) instanceof Direction d) facing = d;
        }
        Direction right = facing.getCounterClockWise(); // droite du joueur qui regarde l'affiche
        int n = big ? 3 : 1;
        List<BlockPos> spots = new ArrayList<>();
        for (int row = 0; row < n; row++) {
            for (int col = 0; col < n; col++) {
                BlockPos at = pos.relative(right, col - (n - 1) / 2).above((n - 1) / 2 - row);
                // l'affiche agrandie ne recouvre que de l'air (sinon elle reste petite)
                if (!at.equals(pos) && !player.level().getBlockState(at).isAir()) {
                    show(player, pos, key, false);
                    return;
                }
                spots.add(at);
            }
        }
        byte[][] tiles = tiles(key, n);
        if (tiles == null) return; // image en cours de chargement : au prochain passage
        List<Integer> ids = new ArrayList<>();
        Map<Integer, BlockPos> frames = FRAMES.computeIfAbsent(player.getUUID(), k -> new ConcurrentHashMap<>());
        for (int i = 0; i < spots.size(); i++) {
            int mapId = MAP_IDS.computeIfAbsent(key + "#" + n + "#" + i, k -> NEXT_MAP.getAndIncrement());
            player.connection.send(new ClientboundMapItemDataPacket(new MapId(mapId), (byte) 0, true, Optional.empty(),
                    Optional.of(new MapItemSavedData.MapPatch(0, 0, 128, 128, tiles[i]))));
            BlockPos at = spots.get(i);
            int entityId = NEXT_ENTITY.getAndIncrement();
            player.connection.send(new ClientboundAddEntityPacket(entityId, UUID.randomUUID(), at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5,
                    0f, facing.toYRot(), EntityType.ITEM_FRAME, facing.get3DDataValue(), Vec3.ZERO, 0));
            ItemStack map = new ItemStack(Items.FILLED_MAP);
            map.set(DataComponents.MAP_ID, new MapId(mapId));
            player.connection.send(new ClientboundSetEntityDataPacket(entityId, List.of(
                    new SynchedEntityData.DataValue<>(8, EntityDataSerializers.ITEM_STACK, map))));
            ids.add(entityId);
            frames.put(entityId, pos);
        }
        SHOWN.computeIfAbsent(player.getUUID(), k -> new ConcurrentHashMap<>()).put(pos, new Shown(ids, key, big));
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

    /** Pixels de carte pour n x n cadres (128x128 chacun) ; null si l'image se charge encore. */
    private static byte[][] tiles(String key, int n) {
        String cacheKey = key + "#" + n;
        byte[][] cached = TILES.get(cacheKey);
        if (cached != null) return cached;
        Optional<BufferedImage> img = image(key);
        if (img == null) return null;
        byte[][] out = toMap(img.orElse(null), n);
        TILES.put(cacheKey, out);
        return out;
    }

    private static Optional<BufferedImage> image(String key) {
        if (key.isEmpty()) return Optional.empty();
        Optional<BufferedImage> cached = IMAGES.get(key);
        if (cached != null) return cached;
        if (LOADING.putIfAbsent(key, true) != null) return null;
        Thread t = new Thread(() -> {
            BufferedImage img = null;
            try {
                img = load(key);
            } catch (Exception e) {
                CitizenBedrock.LOGGER.warn("[Citizen Bedrock] Image d'affiche illisible pour la console : {}", key);
            }
            IMAGES.put(key, Optional.ofNullable(img));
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

    /**
     * Image réduite à n x 128 pixels de côté (proportions gardées, fond papier), convertie en couleurs de carte
     * avec un tramage léger (dégradés et petits textes plus lisibles), puis découpée en n x n cartes.
     */
    static byte[][] toMap(BufferedImage src, int n) {
        System.setProperty("java.awt.headless", "true");
        int size = 128 * n;
        BufferedImage canvas = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = canvas.createGraphics();
        g.setColor(new java.awt.Color(0xE8D8B0)); // papier
        g.fillRect(0, 0, size, size);
        if (src != null) {
            double s = Math.min((double) size / src.getWidth(), (double) size / src.getHeight());
            int w = Math.max(1, (int) Math.round(src.getWidth() * s)), h = Math.max(1, (int) Math.round(src.getHeight() * s));
            // réduction par moyenne de zone : bien plus nette que l'interpolation simple sur les textes
            java.awt.Image scaled = src.getScaledInstance(w, h, java.awt.Image.SCALE_AREA_AVERAGING);
            g.drawImage(scaled, (size - w) / 2, (size - h) / 2, null);
        }
        g.dispose();
        if (paletteRgb == null) buildPalette();
        float[][] err = new float[size * size][3];
        byte[] all = new byte[size * size];
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                int i = x + y * size;
                int p = canvas.getRGB(x, y);
                float r = clamp(((p >> 16) & 255) + err[i][0]), gg = clamp(((p >> 8) & 255) + err[i][1]), b = clamp((p & 255) + err[i][2]);
                int idx = nearestIndex((int) r, (int) gg, (int) b);
                all[i] = paletteId[idx];
                int c = paletteRgb[idx];
                float er = (r - ((c >> 16) & 255)) * 0.7f, eg = (gg - ((c >> 8) & 255)) * 0.7f, eb = (b - (c & 255)) * 0.7f;
                spread(err, size, x + 1, y, er, eg, eb, 7 / 16f);
                spread(err, size, x - 1, y + 1, er, eg, eb, 3 / 16f);
                spread(err, size, x, y + 1, er, eg, eb, 5 / 16f);
                spread(err, size, x + 1, y + 1, er, eg, eb, 1 / 16f);
            }
        }
        byte[][] tiles = new byte[n * n][128 * 128];
        for (int ty = 0; ty < n; ty++) {
            for (int tx = 0; tx < n; tx++) {
                byte[] tile = tiles[tx + ty * n];
                for (int y = 0; y < 128; y++) System.arraycopy(all, (ty * 128 + y) * size + tx * 128, tile, y * 128, 128);
            }
        }
        return tiles;
    }

    private static float clamp(float v) {
        return Math.max(0, Math.min(255, v));
    }

    private static void spread(float[][] err, int size, int x, int y, float r, float g, float b, float f) {
        if (x < 0 || x >= size || y >= size) return;
        float[] e = err[x + y * size];
        e[0] += r * f;
        e[1] += g * f;
        e[2] += b * f;
    }

    private static int nearestIndex(int r, int gg, int b) {
        int key = (r >> 3) << 10 | (gg >> 3) << 5 | (b >> 3);
        Integer cached = NEAREST_IDX.get(key);
        if (cached != null) return cached;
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
        NEAREST_IDX.put(key, best);
        return best;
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
        return IMAGES.size();
    }

    static boolean isBedrock(ServerPlayer p) {
        return BedrockPlayers.isBedrock(p);
    }

    static BedrockSession session(ServerPlayer p) {
        return BedrockPlayers.get(p.getUUID());
    }
}
