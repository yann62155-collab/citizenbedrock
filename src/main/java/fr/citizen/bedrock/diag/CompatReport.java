package fr.citizen.bedrock.diag;

import fr.citizen.bedrock.BedrockConfig;
import fr.citizen.bedrock.BedrockPlayers;
import fr.citizen.bedrock.BedrockSession;
import fr.citizen.bedrock.CitizenBedrock;
import fr.citizen.bedrock.bridge.BridgeManager;
import fr.citizen.bedrock.pack.PackBuilder;
import fr.citizen.bedrock.remap.ItemRemapper;
import fr.citizen.bedrock.remap.RecipeFilter;
import fr.citizen.bedrock.remap.RemapTables;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.fml.ModList;
import net.neoforged.neoforgespi.language.IModInfo;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * /citizenbedrock rapport : liste tout ce qui n'est pas encore (ou mal) adapté aux consoles, mod par mod,
 * et le range dans un dossier + une archive .zip à envoyer à l'architecte.
 */
public final class CompatReport {
    public static final Pattern NAME = Pattern.compile("rapport-[0-9_-]+-[a-z0-9]{10}\\.zip");
    private static final Pattern SECRET = Pattern.compile("(?i)(token|password|mot de passe|secret|bearer|authorization|refresh)");

    private CompatReport() {
    }

    public static Path folder() {
        return BedrockConfig.folder().resolve("rapports");
    }

    /** Photo prise sur le fil du serveur (inventaires), puis écriture des fichiers à part. */
    public record PlayerSnapshot(String name, String gamertag, String device, List<String> lines) {
    }

    public static List<PlayerSnapshot> snapshotPlayers(MinecraftServer server) {
        List<PlayerSnapshot> out = new ArrayList<>();
        for (BedrockSession session : BedrockPlayers.all()) {
            ServerPlayer player = server.getPlayerList().getPlayer(session.profile().getId());
            List<String> lines = new ArrayList<>();
            if (player == null) {
                lines.add("(pas encore dans le monde)");
            } else {
                var inv = player.getInventory();
                for (int i = 0; i < inv.getContainerSize(); i++) {
                    ItemStack stack = inv.getItem(i);
                    if (stack.isEmpty()) continue;
                    String where = i < 9 ? "barre " + (i + 1) : i < 36 ? "sac " + (i - 8) : i < 40 ? "armure " + (i - 35) : "main gauche";
                    lines.add(where + " : " + describe(stack));
                }
                lines.add("menu ouvert : " + player.containerMenu.getClass().getName() + " (" + player.containerMenu.slots.size() + " cases)");
                lines.add("menu joueur : " + player.inventoryMenu.slots.size() + " cases (vanilla = 46)");
            }
            out.add(new PlayerSnapshot(session.profile().getName(), session.data().username(), session.data().deviceName(), lines));
        }
        return out;
    }

    private static String describe(ItemStack stack) {
        Item item = stack.getItem();
        String id = BuiltInRegistries.ITEM.getKey(item).toString();
        StringBuilder sb = new StringBuilder(stack.getCount() + " × " + id);
        try {
            ItemStack shown = ItemRemapper.toVanilla(stack);
            if (shown != stack) {
                sb.append(" -> console : ").append(BuiltInRegistries.ITEM.getKey(shown.getItem()));
                int cmd = ItemRemapper.isVanilla(item) ? 0 : PackBuilder.cmd(item);
                if (!ItemRemapper.isVanilla(item)) sb.append(cmd > 0 ? " (icône du mod n°" + cmd + ")" : " (SANS ICÔNE)");
            }
            int modded = 0;
            for (var e : stack.getComponentsPatch().entrySet()) {
                ResourceLocation type = BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(e.getKey());
                if (type == null || !RemapTables.isVanilla(type)) modded++;
            }
            if (modded > 0) sb.append(" [").append(modded).append(" donnée(s) de mod retirée(s) pour la console]");
        } catch (RuntimeException e) {
            sb.append(" !! ERREUR DE CONVERSION : ").append(e);
        }
        return sb.toString();
    }

    /** Génère le dossier et l'archive. Retourne le chemin de l'archive. */
    public static Path generate(List<PlayerSnapshot> players) throws IOException {
        String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm"));
        String token = randomToken();
        String name = "rapport-" + stamp + "-" + token;
        Path dir = folder().resolve(name);
        Files.createDirectories(dir);

        Map<String, ModStats> mods = new TreeMap<>();
        for (IModInfo info : ModList.get().getMods()) {
            mods.computeIfAbsent(info.getModId(), ModStats::new).version = info.getVersion().toString();
            mods.get(info.getModId()).display = info.getDisplayName();
        }

        // --- Objets
        StringBuilder items = new StringBuilder("# Objets moddés SANS icône sur console (affichés avec l'icône d'un objet vanilla)\n"
                + "# Format : objet -> objet vanilla affiché\n");
        Map<String, List<String>> itemsByMod = new TreeMap<>();
        for (Item item : BuiltInRegistries.ITEM) {
            ResourceLocation id = BuiltInRegistries.ITEM.getKey(item);
            if (id == null || RemapTables.isVanilla(id)) continue;
            ModStats st = mods.computeIfAbsent(id.getNamespace(), ModStats::new);
            st.items++;
            if (PackBuilder.cmd(item) <= 0) {
                st.itemsNoIcon++;
                itemsByMod.computeIfAbsent(id.getNamespace(), k -> new ArrayList<>())
                        .add(id + " -> " + BuiltInRegistries.ITEM.getKey(ItemRemapper.fallbackItem(item)));
            }
        }
        itemsByMod.forEach((mod, list) -> items.append("\n## ").append(mod).append(" (").append(list.size()).append(")\n")
                .append(String.join("\n", list)).append('\n'));
        write(dir, "objets-sans-icone.txt", items.toString());

        // --- Blocs
        StringBuilder blocks = new StringBuilder("# Blocs moddés sans apparence propre sur console (remplacés par un bloc vanilla qui ressemble : escaliers, dalles, portes... gardent ainsi leur forme)\n");
        Map<String, List<String>> blocksByMod = new TreeMap<>();
        for (Block block : BuiltInRegistries.BLOCK) {
            ResourceLocation id = BuiltInRegistries.BLOCK.getKey(block);
            if (id == null || RemapTables.isVanilla(id)) continue;
            ModStats st = mods.computeIfAbsent(id.getNamespace(), ModStats::new);
            st.blocks++;
            BlockState shown;
            try {
                shown = RemapTables.vanillaState(block.defaultBlockState());
            } catch (RuntimeException e) {
                shown = null;
            }
            Block b = shown == null ? null : shown.getBlock();
            boolean textured = b == Blocks.NOTE_BLOCK || b == Blocks.REDSTONE_WIRE || b == Blocks.BROWN_MUSHROOM_BLOCK
                    || b == Blocks.RED_MUSHROOM_BLOCK || b == Blocks.MUSHROOM_STEM;
            if (!textured) {
                st.blocksNoTexture++;
                blocksByMod.computeIfAbsent(id.getNamespace(), k -> new ArrayList<>())
                        .add(id + " -> " + (b == null ? "?" : BuiltInRegistries.BLOCK.getKey(b)));
            }
        }
        blocksByMod.forEach((mod, list) -> blocks.append("\n## ").append(mod).append(" (").append(list.size()).append(")\n")
                .append(String.join("\n", list)).append('\n'));
        write(dir, "blocs-sans-texture.txt", blocks.toString());

        // --- Entités
        StringBuilder entities = new StringBuilder("# Créatures / entités moddées\n# vue = ce que voit la console depuis le démarrage du serveur\n");
        Map<String, List<String>> entByMod = new TreeMap<>();
        for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
            ResourceLocation id = BuiltInRegistries.ENTITY_TYPE.getKey(type);
            if (id == null || RemapTables.isVanilla(id)) continue;
            ModStats st = mods.computeIfAbsent(id.getNamespace(), ModStats::new);
            st.entities++;
            String seen = Diagnostics.ENTITIES.get(id.toString());
            if ("cachée".equals(seen)) st.entitiesHidden++;
            AtomicInteger n = Diagnostics.ENTITY_COUNTS.get(id.toString());
            entByMod.computeIfAbsent(id.getNamespace(), k -> new ArrayList<>()).add(id + "  [" + type.getWidth() + "×" + type.getHeight() + "]  vue : "
                    + (seen == null ? "pas encore croisée par une console" : seen.equals("cachée") ? "CACHÉE (aucun équivalent)" : seen)
                    + (n == null ? "" : "  (" + n.get() + " fois)"));
        }
        entByMod.forEach((mod, list) -> entities.append("\n## ").append(mod).append('\n').append(String.join("\n", list)).append('\n'));
        write(dir, "entites.txt", entities.toString());

        // --- Menus
        StringBuilder menus = new StringBuilder("# Menus (interfaces) moddés\n");
        for (MenuType<?> type : BuiltInRegistries.MENU) {
            ResourceLocation id = BuiltInRegistries.MENU.getKey(type);
            if (id == null || RemapTables.isVanilla(id)) continue;
            ModStats st = mods.computeIfAbsent(id.getNamespace(), ModStats::new);
            st.menus++;
            String seen = Diagnostics.MENUS.get(id.toString());
            if (seen != null && seen.startsWith("NON")) st.menusBroken++;
            menus.append(id).append("  -> ").append(seen == null ? "pas encore ouvert par une console (coffre automatique prévu)" : seen).append('\n');
        }
        Diagnostics.MENUS.forEach((id, seen) -> {
            if (!id.contains(":")) menus.append(id).append("  -> ").append(seen).append('\n');
        });
        write(dir, "menus.txt", menus.toString());

        // --- Canaux réseau
        StringBuilder channels = new StringBuilder("# Données de mods envoyées aux joueurs mais impossibles à transmettre à une console\n"
                + "# (un écran, un HUD ou un effet de ce mod manque probablement sur console)\n");
        new TreeMap<>(Diagnostics.DROPPED_CHANNELS).forEach((id, n) -> {
            String ns = id.contains(":") ? id.substring(0, id.indexOf(':')) : id;
            mods.computeIfAbsent(ns, ModStats::new).channels++;
            channels.append(id).append("  (").append(n.get()).append(" fois)\n");
        });
        write(dir, "canaux-non-transmis.txt", channels.toString());

        // --- Joueurs console
        StringBuilder pl = new StringBuilder("# Joueurs console connectés au moment du rapport : inventaire tel que converti\n");
        if (players.isEmpty()) pl.append("\n(aucun joueur console connecté : refais /citizenbedrock rapport quand un joueur console est en jeu)\n");
        for (PlayerSnapshot p : players) {
            pl.append("\n## ").append(p.name()).append(" (gamertag ").append(p.gamertag()).append(", ").append(p.device()).append(")\n");
            p.lines().forEach(l -> pl.append(l).append('\n'));
        }
        write(dir, "joueurs-console.txt", pl.toString());

        // --- Pont et paquets
        StringBuilder bridge = new StringBuilder();
        bridge.append("Citizen Bedrock ").append(ModList.get().getModContainerById(CitizenBedrock.MODID)
                .map(c -> c.getModInfo().getVersion().toString()).orElse("?")).append('\n');
        bridge.append("Pont : ").append(BridgeManager.state()).append(BridgeManager.lastError().isEmpty() ? "" : " (" + BridgeManager.lastError() + ")").append('\n');
        bridge.append("Versions : ").append(BridgeManager.versions()).append('\n');
        bridge.append("Pack de textures : ").append(PackBuilder.summary()).append('\n');
        bridge.append("Recettes envoyées aux consoles : ").append(RecipeFilter.lastKept()).append(" / ").append(RecipeFilter.lastTotal()).append('\n');
        bridge.append("Joueurs console connectés : ").append(players.size()).append("\n\n## Gros paquets envoyés aux consoles\n");
        Diagnostics.BIG_PACKETS.forEach((k, v) -> bridge.append(k).append(" : ").append(v / 1024).append(" Ko\n"));
        bridge.append("\n## Erreurs de conversion\n");
        Diagnostics.ERRORS.forEach((k, v) -> bridge.append(v.get()).append(" × ").append(k).append('\n'));
        bridge.append("\n## Erreurs du pack (Geyser)\n");
        BridgeManager.MAPPING_ERRORS.forEach(l -> bridge.append(l).append('\n'));
        write(dir, "pont-et-paquets.txt", bridge.toString());

        write(dir, "pont-alertes.log", clean(BridgeManager.BRIDGE_PROBLEMS));
        write(dir, "pont-dernieres-lignes.log", clean(BridgeManager.BRIDGE_LOG));
        write(dir, "serveur-citizen-bedrock.log", serverLogLines());

        // --- Synthèse par mod
        StringBuilder summary = new StringBuilder();
        summary.append("RAPPORT DE COMPATIBILITÉ CONSOLE — Citizen Bedrock\n");
        summary.append("Généré le ").append(LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"))).append("\n\n");
        summary.append("Envoie l'archive ").append(name).append(".zip à l'architecte : elle contient tout ce qu'il faut pour adapter les mods.\n");
        summary.append("Ce rapport ne contient aucune clé ni mot de passe.\n\n");
        summary.append("Pour une analyse complète : lance ce rapport APRÈS qu'un joueur console a joué un moment\n");
        summary.append("(créatures croisées, menus ouverts, objets en main), idéalement pendant qu'il est connecté.\n\n");
        List<ModStats> todo = new ArrayList<>();
        List<ModStats> ok = new ArrayList<>();
        for (ModStats st : mods.values()) {
            if (st.id.equals("minecraft") || st.id.equals("neoforge") || st.id.equals(CitizenBedrock.MODID)) continue;
            if (st.problems() > 0) todo.add(st);
            else ok.add(st);
        }
        todo.sort(Comparator.comparingInt(ModStats::problems).reversed());
        summary.append("=== MODS À ADAPTER (").append(todo.size()).append(") — du plus urgent au moins urgent ===\n");
        for (ModStats st : todo) summary.append(st.line()).append('\n');
        summary.append("\n=== MODS SANS PROBLÈME DÉTECTÉ (").append(ok.size()).append(") ===\n");
        for (ModStats st : ok) summary.append("  ").append(st.label()).append(st.items + st.blocks + st.entities + st.menus == 0 ? " (rien à afficher : bibliothèque / serveur)" : "").append('\n');
        summary.append("\nDétails : objets-sans-icone.txt, blocs-sans-texture.txt, entites.txt, menus.txt,\n");
        summary.append("canaux-non-transmis.txt, joueurs-console.txt, pont-et-paquets.txt, pont-*.log\n");
        write(dir, "LISEZMOI.txt", summary.toString());

        Path zip = folder().resolve(name + ".zip");
        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(zip)); Stream<Path> files = Files.list(dir)) {
            for (Path f : files.sorted().toList()) {
                out.putNextEntry(new ZipEntry(name + "/" + f.getFileName()));
                Files.copy(f, out);
                out.closeEntry();
            }
        }
        cleanupOld();
        return zip;
    }

    private static String serverLogLines() {
        Path log = net.neoforged.fml.loading.FMLPaths.GAMEDIR.get().resolve("logs").resolve("latest.log");
        if (!Files.isRegularFile(log)) return "(logs/latest.log introuvable)\n";
        Deque<String> kept = new ArrayDeque<>();
        try (Stream<String> lines = Files.lines(log, StandardCharsets.UTF_8)) {
            lines.forEach(l -> {
                String lower = l.toLowerCase(Locale.ROOT);
                if (lower.contains("citizen bedrock") || lower.contains("citizenbedrock") || lower.contains("[pont]")
                        || lower.contains("compressionencoder") || lower.contains("geyser")) {
                    kept.addLast(l);
                    while (kept.size() > 1500) kept.pollFirst();
                }
            });
        } catch (IOException | java.io.UncheckedIOException e) {
            return "(lecture impossible : " + e.getMessage() + ")\n";
        }
        return clean(kept);
    }

    private static String clean(Collection<String> lines) {
        StringBuilder sb = new StringBuilder();
        for (String l : lines) {
            if (SECRET.matcher(l).find()) continue; // jamais de jeton / mot de passe dans le rapport
            sb.append(l).append('\n');
        }
        return sb.length() == 0 ? "(vide)\n" : sb.toString();
    }

    private static void write(Path dir, String file, String content) throws IOException {
        Files.writeString(dir.resolve(file), content, StandardCharsets.UTF_8);
    }

    private static String randomToken() {
        String alphabet = "abcdefghijkmnpqrstuvwxyz23456789";
        SecureRandom r = new SecureRandom();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 10; i++) sb.append(alphabet.charAt(r.nextInt(alphabet.length())));
        return sb.toString();
    }

    /** On garde les 10 derniers rapports. */
    private static void cleanupOld() {
        try (Stream<Path> files = Files.list(folder())) {
            List<Path> zips = files.filter(p -> p.getFileName().toString().endsWith(".zip"))
                    .sorted(Comparator.comparing((Path p) -> p.getFileName().toString()).reversed()).toList();
            for (int i = 10; i < zips.size(); i++) {
                Path zip = zips.get(i);
                Files.deleteIfExists(zip);
                Path dir = zip.resolveSibling(zip.getFileName().toString().replace(".zip", ""));
                if (Files.isDirectory(dir)) {
                    try (Stream<Path> inner = Files.list(dir)) {
                        for (Path f : inner.toList()) Files.deleteIfExists(f);
                    }
                    Files.deleteIfExists(dir);
                }
            }
        } catch (IOException ignored) {
        }
    }

    /** Envoie une archive de rapport (servie par la page web du port des cinématiques). */
    public static boolean serve(String fileName, OutputStream out) throws IOException {
        if (!NAME.matcher(fileName).matches()) return false;
        Path zip = folder().resolve(fileName);
        if (!Files.isRegularFile(zip)) return false;
        byte[] body = Files.readAllBytes(zip);
        fr.citizen.bedrock.web.WebServer.respondFile(out, "application/zip", body, fileName);
        return true;
    }

    private static final class ModStats {
        final String id;
        String display = "";
        String version = "";
        int items, itemsNoIcon, blocks, blocksNoTexture, entities, entitiesHidden, menus, menusBroken, channels;

        ModStats(String id) {
            this.id = id;
        }

        int problems() {
            // entités cachées, menus non adaptés et données perdues pèsent plus qu'une icône manquante
            return itemsNoIcon + blocksNoTexture + entitiesHidden * 5 + menusBroken * 10 + channels * 3;
        }

        String label() {
            return id + (display.isEmpty() || display.equalsIgnoreCase(id) ? "" : " (" + display + ")") + (version.isEmpty() ? "" : " " + version);
        }

        String line() {
            List<String> parts = new ArrayList<>();
            if (itemsNoIcon > 0) parts.add(itemsNoIcon + "/" + items + " objets sans icône");
            if (blocksNoTexture > 0) parts.add(blocksNoTexture + "/" + blocks + " blocs sans texture");
            if (entitiesHidden > 0) parts.add(entitiesHidden + " créature(s) invisible(s)");
            if (menusBroken > 0) parts.add(menusBroken + " menu(s) non adapté(s)");
            if (channels > 0) parts.add(channels + " canal(aux) de données non transmis");
            return "  " + label() + " : " + String.join(", ", parts);
        }
    }
}
