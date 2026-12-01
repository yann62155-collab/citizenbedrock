package fr.citizen.bedrock.forms;

import fr.citizen.bedrock.BedrockPlayers;
import fr.citizen.bedrock.web.WebServer;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.ModList;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Cahier Citizen des joueurs Bedrock : accès aux fonctions disponibles sur le serveur sans saisir de commandes.
 */
public final class QuickMenu {
    private static final long DOUBLE_TAP_MS = 450;
    private static final Map<UUID, Long> LAST_SNEAK = new ConcurrentHashMap<>();
    private static final Map<UUID, Boolean> WAS_SNEAKING = new ConcurrentHashMap<>();

    private record Entry(String label, String icon, Runnable action) {
    }

    private record Category(String label, String icon, List<Entry> entries) {
    }

    private QuickMenu() {
    }

    /** Appelé à chaque tick pour les joueurs console : détecte le double accroupissement. */
    public static void tick(ServerPlayer player) {
        boolean sneaking = player.isShiftKeyDown();
        boolean was = WAS_SNEAKING.getOrDefault(player.getUUID(), false);
        WAS_SNEAKING.put(player.getUUID(), sneaking);
        if (!sneaking || was) return; // on ne compte que le moment où il s'accroupit
        long now = System.currentTimeMillis();
        Long last = LAST_SNEAK.put(player.getUUID(), now);
        if (last != null && now - last <= DOUBLE_TAP_MS && player.containerMenu == player.inventoryMenu) {
            LAST_SNEAK.remove(player.getUUID());
            open(player);
        }
    }

    public static void forget(UUID uuid) {
        LAST_SNEAK.remove(uuid);
        WAS_SNEAKING.remove(uuid);
    }

    public static void open(ServerPlayer player) {
        if (!BedrockPlayers.isBedrock(player)) return;
        ModList mods = ModList.get();
        List<Category> categories = new ArrayList<>();

        List<Entry> services = new ArrayList<>();
        if (mods.isLoaded("citizeneconomy")) {
            services.add(new Entry("Banque & monnaie", "textures/items/gold_ingot", () -> run(player, "ceconomy bank")));
            services.add(new Entry("Mes entreprises", "textures/items/chest", () -> run(player, "ceconomy company")));
            services.add(new Entry("Créer une entreprise", "textures/items/book_writable", () -> run(player, "ceconomy create")));
            services.add(new Entry("Annonces du royaume", "textures/items/paper", () -> run(player, "ceconomy announcements")));
            services.add(new Entry("Panneau de mon entreprise", "textures/items/book_writable", () -> run(player, "ceconomy web")));
        }
        if (!services.isEmpty()) categories.add(new Category("Économie & entreprises", "textures/items/gold_ingot", services));

        List<Entry> adventure = new ArrayList<>();
        if (mods.isLoaded("citizenquetes")) adventure.add(new Entry("Mes quêtes", "textures/items/book_writable", () -> run(player, "quete")));
        if (mods.isLoaded("citizenfactions")) adventure.add(new Entry("Ma faction", "textures/items/banner_pattern", () -> run(player, "factions")));
        if (mods.isLoaded("citizenguilds")) adventure.add(new Entry("Ma guilde", "textures/items/iron_sword", () -> CitizenExtrasBridge.openGuild(player)));
        if (mods.isLoaded("citizenmancie")) adventure.add(new Entry("Grimoire des sorts", "textures/items/book_enchanted", () -> CitizenExtrasBridge.openSpells(player)));
        if (mods.isLoaded("iceandfire")) adventure.add(new Entry("Bestiaire", "textures/items/book_normal", () -> BestiaryBridge.openFromInventory(player)));
        if (mods.isLoaded("citizenmedical")) adventure.add(new Entry("Mon état de santé", "textures/items/paper", () -> run(player, "medical")));
        if (!adventure.isEmpty()) categories.add(new Category("Aventure & personnage", "textures/items/iron_sword", adventure));

        List<Entry> community = new ArrayList<>();
        if (mods.isLoaded("hiboupostal")) community.add(new Entry("Envoyer une lettre", "textures/items/feather", () -> CitizenModsBridge.openOwlery(player)));
        if (mods.isLoaded("citizenvote")) {
            community.add(new Entry("Voter pour Citizen", "textures/items/emerald", () -> run(player, "vote")));
            community.add(new Entry("Classement des votes", "textures/items/paper", () -> run(player, "vote top")));
            community.add(new Entry("Mes votes", "textures/items/paper", () -> run(player, "vote stats")));
        }
        community.add(new Entry("Relire le chat", "textures/items/paper", () -> run(player, "historique")));
        if (mods.isLoaded("citizenvoice")) community.add(new Entry("Chat vocal", "textures/items/villagebell", () -> run(player, "voix")));
        if (WebServer.running()) community.add(new Entry("Cinématiques", "textures/items/painting", () ->
                player.sendSystemMessage(Component.literal("§6[Cinématiques] §eOuvre sur ton téléphone : §fhttp://" + WebServer.address()))));
        if (player.getVehicle() != null) community.add(0, new Entry("Descendre de ta monture", "textures/items/saddle",
                () -> fr.citizen.bedrock.ConsoleMounts.dismount(player)));
        if (!community.isEmpty()) categories.add(new Category("Courrier & communauté", "textures/items/feather", community));

        List<Entry> tools = new ArrayList<>();
        if (mods.isLoaded("citizencraft")) tools.add(new Entry("Livre des recettes", "textures/blocks/crafting_table_front", () -> CraftBook.open(player)));
        tools.add(new Entry("Aide console", "textures/items/compass_item", () -> help(player)));
        categories.add(new Category("Guides & outils", "textures/items/compass_item", tools));

        BedrockForms.Simple form = BedrockForms.simple("Cahier Citizen",
                "§7Ton registre personnel. Choisis une rubrique pour retrouver les services du royaume.");
        for (Category category : categories) {
            form.button(category.label() + "\\n§8" + category.entries().size() + " service(s)", category.icon());
        }
        form.onClick(i -> {
            if (i >= 0 && i < categories.size()) openCategory(player, categories.get(i));
        }).send(player);
    }

    private static void openCategory(ServerPlayer player, Category category) {
        BedrockForms.Simple form = BedrockForms.simple(category.label(), "§7Sélectionne le service souhaité.");
        for (Entry entry : category.entries()) form.button(entry.label(), entry.icon());
        form.button("§8« Retour au Cahier Citizen");
        form.onClick(i -> {
            if (i >= 0 && i < category.entries().size()) category.entries().get(i).action().run();
            else open(player);
        }).send(player);
    }

    private static void run(ServerPlayer player, String command) {
        player.server.getCommands().performPrefixedCommand(player.createCommandSourceStack(), command);
    }

    private static void help(ServerPlayer player) {
        BedrockForms.simple("Aide console", String.join("\n",
                "§6Cahier Citizen :§r ouvre le cahier depuis ton inventaire.",
                "§6Chat :§r croix directionnelle droite pour écrire, §f/historique§r pour relire.",
                "§6PNJ :§r clic droit (ou un coup) pour leur parler.",
                "§6Affiches :§r accroupi + clic droit pour choisir l'image.",
                "§6Lettres :§r clic droit sur une lettre scellée pour la lire.",
                "§6Colis :§r en fermant le carton, on te demande le destinataire.",
                "§6Machines des mods :§r elles s'ouvrent comme un coffre.",
                "§6Guilde, faction et grimoire :§r dans ce cahier.",
                "§6Statue guide :§r approche-toi, la liste des voyages s'ouvre.",
                "§6Dragon / hippogriffe :§r regarde en haut ou en bas en avançant pour voler, saute pour décoller,"
                        + " frappe pour cracher le souffle, accroupi au sol pour descendre."))
                .button("§8« Retour").onClick(i -> open(player)).send(player);
    }
}
