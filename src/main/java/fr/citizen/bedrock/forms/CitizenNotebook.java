package fr.citizen.bedrock.forms;

import fr.citizen.bedrock.BedrockPlayers;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * Cahier unique remis aux joueurs Bedrock.
 * Il utilise un livre vanilla marqué côté serveur : aucun objet ni mod client supplémentaire n'est requis.
 */
public final class CitizenNotebook {
    private static final String MARKER = "citizenbedrock_notebook";

    private CitizenNotebook() {
    }

    public static void ensure(ServerPlayer player) {
        if (!BedrockPlayers.isBedrock(player)) return;
        var inventory = player.getInventory();
        boolean found = false;
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack existing = inventory.getItem(i);
            if (!isNotebook(existing)) continue;
            if (!found) {
                if (existing.getCount() > 1) existing.setCount(1);
                found = true;
            } else {
                inventory.setItem(i, ItemStack.EMPTY);
            }
        }
        if (found) return;
        ItemStack book = new ItemStack(Items.BOOK);
        book.set(DataComponents.MAX_STACK_SIZE, 1);
        book.set(DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Cahier Citizen").withStyle(net.minecraft.ChatFormatting.GOLD));
        CompoundTag tag = new CompoundTag();
        tag.putBoolean(MARKER, true);
        book.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        if (!inventory.add(book)) player.drop(book, false);
    }

    public static boolean handle(ServerPlayer player, PlayerInteractEvent.RightClickItem event) {
        if (!BedrockPlayers.isBedrock(player) || event.getHand() != InteractionHand.MAIN_HAND) return false;
        if (!isNotebook(event.getItemStack())) return false;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        QuickMenu.open(player);
        return true;
    }

    private static boolean isNotebook(ItemStack stack) {
        if (stack.isEmpty() || !stack.is(Items.BOOK)) return false;
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data != null && data.copyTag().getBoolean(MARKER);
    }
}