package fr.citizen.bedrock.remap;

import fr.citizen.bedrock.BedrockSession;
import fr.citizen.bedrock.CitizenBedrock;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.network.protocol.game.ClientboundOpenScreenPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Menus moddés affichés aux consoles comme des coffres.
 * Les clics restent reliés aux vraies cases du menu serveur : aucune recette ou règle
 * de machine n'est exécutée côté client.
 */
public final class ContainerBridge {
    private static final MenuType<?>[] CHESTS = {
            MenuType.GENERIC_9x1, MenuType.GENERIC_9x2, MenuType.GENERIC_9x3,
            MenuType.GENERIC_9x4, MenuType.GENERIC_9x5, MenuType.GENERIC_9x6
    };
    private static final int PAGE_SIZE = 45;
    private static final int PREVIOUS_SLOT = 45;
    private static final int NEXT_SLOT = 53;

    public static final class Mapping {
        final int[] clientToServer;
        final int[] serverToClient;
        final int clientSize;
        final int[] modSlots;
        final int[] playerSlots;
        final boolean paginated;
        volatile int page;

        Mapping(int[] clientToServer, int serverSize) {
            this(clientToServer, serverSize, new int[0], new int[36], false);
        }

        Mapping(int[] clientToServer, int serverSize, int[] modSlots, int[] playerSlots, boolean paginated) {
            this.clientToServer = clientToServer;
            this.clientSize = clientToServer.length;
            this.modSlots = modSlots;
            this.playerSlots = playerSlots;
            this.paginated = paginated;
            this.serverToClient = new int[serverSize];
            Arrays.fill(this.serverToClient, -1);
            rebuildPageMap();
        }

        synchronized void rebuildPageMap() {
            Arrays.fill(clientToServer, -1);
            Arrays.fill(serverToClient, -1);
            int visible = paginated ? PAGE_SIZE : Math.min(modSlots.length, clientSize - 36);
            int start = paginated ? page * PAGE_SIZE : 0;
            int machineArea = paginated ? 54 : clientSize - 36;
            for (int c = 0; c < machineArea && c < visible; c++) {
                int index = start + c;
                if (index >= modSlots.length) break;
                int server = modSlots[index];
                clientToServer[c] = server;
                serverToClient[server] = c;
            }
            int base = paginated ? 54 : machineArea;
            for (int k = 0; k < 27; k++) {
                int server = playerSlots[9 + k];
                clientToServer[base + k] = server;
                if (server >= 0) serverToClient[server] = base + k;
            }
            for (int k = 0; k < 9; k++) {
                int server = playerSlots[k];
                clientToServer[base + 27 + k] = server;
                if (server >= 0) serverToClient[server] = base + 27 + k;
            }
        }
    }

    private ContainerBridge() {}

    public static void scheduleOpen(ServerPlayer player, BedrockSession session, ClientboundOpenScreenPacket open) {
        session.pendingContainers.add(open.getContainerId());
        player.server.execute(() -> {
            session.pendingContainers.remove(open.getContainerId());
            AbstractContainerMenu menu = player.containerMenu;
            if (menu == null || menu.containerId != open.getContainerId()) return;
            String menuId = menuId(menu);
            if (fr.citizen.bedrock.forms.EasyNpcBridge.tryShow(player, menu)) {
                fr.citizen.bedrock.diag.Diagnostics.menu(menuId, "menu Bedrock (Easy NPC)");
                session.hiddenContainers.add(menu.containerId);
                return;
            }
            if (fr.citizen.bedrock.forms.CitizenModsBridge.replaceMenu(player, menu)) {
                fr.citizen.bedrock.diag.Diagnostics.menu(menuId, "menu Bedrock (Citizen)");
                session.hiddenContainers.add(menu.containerId);
                return;
            }
            Mapping mapping = build(player, menu);
            fr.citizen.bedrock.diag.Diagnostics.menu(menuId, mapping == null ? "NON ADAPTÉ (aucune case : écran dessiné par le mod)"
                    : mapping.paginated ? "coffre paginé (" + mapping.modSlots.length + " cases)" : "coffre (" + mapping.modSlots.length + " cases)");
            if (mapping == null) {
                session.hiddenContainers.add(open.getContainerId());
                player.closeContainer();
                player.sendSystemMessage(Component.literal(fr.citizen.bedrock.BedrockConfig.VALUES.messageMenuNonAdapte));
                return;
            }
            session.containerMappings.put(menu.containerId, mapping);
            Runnable onClose = fr.citizen.bedrock.forms.CitizenModsBridge.closeAction(player, menu);
            if (onClose != null) session.closeActions.put(menu.containerId, onClose);
            int rows = mapping.paginated ? 6 : (mapping.clientSize - 36) / 9;
            player.connection.send(new ClientboundOpenScreenPacket(menu.containerId, CHESTS[rows - 1], open.getTitle()));
            menu.sendAllDataToRemote();
        });
    }

    private static String menuId(AbstractContainerMenu menu) {
        try {
            var key = net.minecraft.core.registries.BuiltInRegistries.MENU.getKey(menu.getType());
            return key == null ? menu.getClass().getName() : key.toString();
        } catch (RuntimeException e) {
            return menu.getClass().getName(); // certains menus n'ont pas de type (menu joueur)
        }
    }

    @Nullable
    private static Mapping build(ServerPlayer player, AbstractContainerMenu menu) {
        List<Integer> mod = new ArrayList<>();
        int[] playerSlots = new int[36];
        Arrays.fill(playerSlots, -1);
        for (int i = 0; i < menu.slots.size(); i++) {
            Slot slot = menu.slots.get(i);
            if (slot.container == player.getInventory()) {
                int inv = slot.getContainerSlot();
                if (inv >= 0 && inv < 36) playerSlots[inv] = i;
            } else {
                mod.add(i);
            }
        }
        if (mod.isEmpty()) return null;
        int[] modSlots = mod.stream().mapToInt(Integer::intValue).toArray();
        boolean paginated = modSlots.length > 54;
        int rows = paginated ? 6 : Math.min(6, Math.max(1, (modSlots.length + 8) / 9));
        int clientSize = rows * 9 + 36;
        int[] clientToServer = new int[clientSize];
        Arrays.fill(clientToServer, -1);
        if (!paginated) {
            for (int c = 0; c < rows * 9 && c < modSlots.length; c++) clientToServer[c] = modSlots[c];
        }
        if (paginated) {
            CitizenBedrock.LOGGER.debug("[Citizen Bedrock] Menu de {} cases affiché sur {} pages Bedrock.",
                    modSlots.length, (modSlots.length + PAGE_SIZE - 1) / PAGE_SIZE);
        }
        return new Mapping(clientToServer, menu.slots.size(), modSlots, playerSlots, paginated);
    }

    public static ClientboundContainerSetContentPacket content(Mapping m, ClientboundContainerSetContentPacket p) {
        NonNullList<ItemStack> items = NonNullList.withSize(m.clientSize, ItemStack.EMPTY);
        List<ItemStack> server = p.getItems();
        for (int c = 0; c < m.clientSize; c++) {
            int s = m.clientToServer[c];
            if (s >= 0 && s < server.size()) items.set(c, server.get(s));
        }
        if (m.paginated) {
            if (m.page > 0) {
                ItemStack previous = new ItemStack(Items.ARROW);
                previous.set(DataComponents.CUSTOM_NAME, Component.literal("§ePage précédente"));
                items.set(PREVIOUS_SLOT, previous);
            }
            int pages = (m.modSlots.length + PAGE_SIZE - 1) / PAGE_SIZE;
            ItemStack indicator = new ItemStack(Items.PAPER);
            indicator.set(DataComponents.CUSTOM_NAME, Component.literal("§fPage " + (m.page + 1) + " / " + pages));
            items.set(49, indicator);
            if (m.page + 1 < pages) {
                ItemStack next = new ItemStack(Items.ARROW);
                next.set(DataComponents.CUSTOM_NAME, Component.literal("§aPage suivante"));
                items.set(NEXT_SLOT, next);
            }
        }
        return new ClientboundContainerSetContentPacket(p.getContainerId(), p.getStateId(), items, p.getCarriedItem());
    }

    @Nullable
    public static ClientboundContainerSetSlotPacket slot(Mapping m, ClientboundContainerSetSlotPacket p) {
        int s = p.getSlot();
        if (s < 0) return p;
        int c = s < m.serverToClient.length ? m.serverToClient[s] : -1;
        if (c < 0) return null;
        return new ClientboundContainerSetSlotPacket(p.getContainerId(), p.getStateId(), c, p.getItem());
    }

    /** Change de page sans envoyer les clics des boutons fictifs au menu réel. */
    public static boolean handleNavigation(ServerPlayer player, BedrockSession session, ServerboundContainerClickPacket packet) {
        Mapping m = session.containerMappings.get(packet.getContainerId());
        if (m == null || !m.paginated || packet.getClickType() != ClickType.PICKUP
                || packet.getButtonNum() != 0) return false;
        int slot = packet.getSlotNum();
        synchronized (m) {
            if (slot == PREVIOUS_SLOT && m.page > 0) {
                m.page--;
            } else if (slot == NEXT_SLOT && m.page + 1 < (m.modSlots.length + PAGE_SIZE - 1) / PAGE_SIZE) {
                m.page++;
            } else {
                return false;
            }
            m.rebuildPageMap();
        }
        player.containerMenu.sendAllDataToRemote();
        return true;
    }

    @Nullable
    public static ServerboundContainerClickPacket click(Mapping m, ServerboundContainerClickPacket p) {
        int slot = p.getSlotNum();
        int serverSlot = slot;
        if (slot >= 0) {
            serverSlot = slot < m.clientSize ? m.clientToServer[slot] : -1;
            if (serverSlot < 0) return null;
        }
        Int2ObjectMap<ItemStack> changed = new Int2ObjectOpenHashMap<>();
        for (Int2ObjectMap.Entry<ItemStack> e : p.getChangedSlots().int2ObjectEntrySet()) {
            int c = e.getIntKey();
            int s = c >= 0 && c < m.clientSize ? m.clientToServer[c] : -1;
            if (s >= 0) changed.put(s, e.getValue());
        }
        return new ServerboundContainerClickPacket(p.getContainerId(), p.getStateId(), serverSlot, p.getButtonNum(),
                p.getClickType(), p.getCarriedItem(), changed);
    }
}
