package fr.citizen.bedrock.forms;

import fr.citizen.bedrock.BedrockSession;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.ModList;

import java.lang.reflect.Method;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Petits affichages que les mods dessinent eux-mêmes sur l'écran du PC, refaits en texte pour la console :
 * compteur de PV de Citizen Factions, ciel déchiré des failles de Citizen Guilds, saison de Serene Seasons.
 */
public final class ConsoleHud {
    private static final Map<BedrockSession, State> STATES = new ConcurrentHashMap<>();

    private ConsoleHud() {
    }

    private static final class State {
        volatile float factionMaxHp;
        String lastHp = "";
        int hpRefresh;
        Boolean rift;
        String season;
    }

    private static State state(BedrockSession session) {
        return STATES.computeIfAbsent(session, s -> new State());
    }

    public static void forget(BedrockSession session) {
        STATES.remove(session);
    }

    /**
     * Données d'un mod reçues pour une console. Retourne true si on s'en est occupé
     * (le paquet d'origine reste de toute façon illisible pour la console).
     */
    public static boolean onPayload(BedrockSession session, ServerPlayer player, CustomPacketPayload payload) {
        String id = payload.type().id().toString();
        switch (id) {
            case "citizenfactions:hp" -> {
                Object v = call(payload, "maxHp");
                if (v instanceof Float f) {
                    State st = state(session);
                    st.factionMaxHp = f;
                    st.lastHp = "";
                }
                return true;
            }
            case "citizenguilds:rift_sky_state" -> {
                if (call(payload, "active") instanceof Boolean active && player != null) {
                    State st = state(session);
                    if (st.rift == null || st.rift != active) {
                        boolean announce = st.rift != null || active; // au retour d'une faille déjà ouverte aussi
                        st.rift = active;
                        if (announce) {
                            if (active) title(player, "§5Le ciel se déchire", "§dUne faille de donjon s'est ouverte");
                            else player.sendSystemMessage(Component.literal("§7La faille dans le ciel s'est refermée."));
                        }
                    }
                }
                return true;
            }
            case "citizenalchemy:vue" -> {
                if (player != null && call(payload, "json") instanceof String json) AlchemyBridge.onView(player, json);
                return true;
            }
            case "citizenchasse:weight_sync" -> {
                if (player != null && call(payload, "entityId") instanceof Integer eid && call(payload, "weight") instanceof Float w) {
                    player.server.execute(() -> ChasseBridge.weight(player, eid, w));
                }
                return true;
            }
            default -> {
                return false;
            }
        }
    }

    /** Chaque tick, pour chaque joueur console. */
    public static void tick(ServerPlayer player, BedrockSession session) {
        State st = state(session);
        if (st.factionMaxHp > 0 && player.gameMode.isSurvival()) {
            float ratio = player.getMaxHealth() <= 0 ? 0 : Math.max(0, Math.min(1, player.getHealth() / player.getMaxHealth()));
            int hp = Math.round(ratio * st.factionMaxHp);
            int extra = player.getMaxHealth() <= 0 ? 0 : Math.round(player.getAbsorptionAmount() / player.getMaxHealth() * st.factionMaxHp);
            String color = ratio > 0.5f ? "§a" : ratio > 0.25f ? "§e" : "§c";
            String text = "§c❤ " + color + hp + (extra > 0 ? " §6+" + extra : "") + " §7/ §f" + Math.round(st.factionMaxHp);
            // on l'affiche quand la vie change, puis encore 3 secondes, et quand la vie n'est pas pleine
            if (!text.equals(st.lastHp)) {
                st.lastHp = text;
                st.hpRefresh = 60;
            }
            if (st.hpRefresh > 0 || ratio < 1f) {
                if (st.hpRefresh > 0) st.hpRefresh--;
                if (player.tickCount % 20 == 0 || st.hpRefresh == 59) {
                    player.connection.send(new ClientboundSetActionBarTextPacket(Component.literal(text)));
                }
            }
        }
        if (player.tickCount % 100 == 7) season(player, st);
    }

    /** Saison de Serene Seasons : annoncée à l'arrivée et à chaque changement (la console ne voit pas les couleurs). */
    private static void season(ServerPlayer player, State st) {
        if (!ModList.get().isLoaded("sereneseasons")) return;
        try {
            Class<?> helper = Class.forName("sereneseasons.api.season.SeasonHelper");
            Object state = helper.getMethod("getSeasonState", net.minecraft.world.level.Level.class).invoke(null, player.level());
            if (state == null) return;
            Object sub = state.getClass().getMethod("getSubSeason").invoke(state);
            String name = seasonName(String.valueOf(sub));
            if (name.equals(st.season)) return;
            boolean first = st.season == null;
            st.season = name;
            player.sendSystemMessage(Component.literal((first ? "§7Saison actuelle : " : "§6La saison change : ") + "§f" + name));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
        }
    }

    public static String seasonName(String subSeason) {
        String s = subSeason.toUpperCase(Locale.ROOT);
        String when = s.startsWith("EARLY") ? "Début " : s.startsWith("LATE") ? "Fin " : "Plein ";
        if (s.endsWith("SPRING")) return (when.equals("Plein ") ? "Plein printemps" : when + "du printemps") + " 🌸";
        if (s.endsWith("SUMMER")) return (when.equals("Plein ") ? "Plein été" : when + "de l'été") + " ☀";
        if (s.endsWith("AUTUMN")) return (when.equals("Plein ") ? "Plein automne" : when + "de l'automne") + " 🍂";
        if (s.endsWith("WINTER")) return (when.equals("Plein ") ? "Plein hiver" : when + "de l'hiver") + " ❄";
        return subSeason;
    }

    private static void title(ServerPlayer player, String title, String subtitle) {
        player.connection.send(new ClientboundSetTitlesAnimationPacket(10, 60, 20));
        player.connection.send(new ClientboundSetSubtitleTextPacket(Component.literal(subtitle)));
        player.connection.send(new ClientboundSetTitleTextPacket(Component.literal(title)));
    }

    private static Object call(Object target, String method) {
        try {
            Method m = target.getClass().getMethod(method);
            m.trySetAccessible();
            return m.invoke(target);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }
}
