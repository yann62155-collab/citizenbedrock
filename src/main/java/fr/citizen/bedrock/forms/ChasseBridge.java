package fr.citizen.bedrock.forms;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;

/**
 * Citizen Chasse sur console : ramasser une carcasse (touche sur PC) en s'accroupissant puis en interagissant,
 * et voir son poids (affiché par le mod sur PC) dans la barre d'action.
 */
public final class ChasseBridge {
    private ChasseBridge() {
    }

    public static boolean isCarcass(Entity e) {
        var key = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType());
        return key != null && key.getNamespace().equals("citizenchasse") && key.getPath().contains("carcass");
    }

    /** Même règles que le mod : à moins de 6 blocs, dans l'inventaire, sinon message « inventaire plein ». */
    public static boolean pickup(ServerPlayer player, Entity carcass) {
        if (!isCarcass(carcass) || carcass.isRemoved() || player.isSpectator() || player.distanceToSqr(carcass) > 36.0) return false;
        try {
            ItemStack item = (ItemStack) carcass.getClass().getMethod("toItem").invoke(carcass);
            if (item == null || item.isEmpty()) return false;
            if (!player.getInventory().add(item)) {
                player.displayClientMessage(Component.translatable("message.citizenchasse.inventory_full"), true);
                return true;
            }
            carcass.discard();
            player.displayClientMessage(Component.literal("§aCarcasse ramassée."), true);
            return true;
        } catch (ReflectiveOperationException | ClassCastException e) {
            return false;
        }
    }

    /** Poids envoyé au client PC : affiché sur console quand on regarde la carcasse de près. */
    public static void weight(ServerPlayer player, int entityId, float weight) {
        Entity e = player.level().getEntity(entityId);
        if (e == null || !isCarcass(e) || player.distanceToSqr(e) > 64) return;
        player.displayClientMessage(Component.literal("§6Carcasse : §f" + String.format(java.util.Locale.FRENCH, "%.1f", weight)
                + " kg §7— accroupis-toi et interagis pour la ramasser"), true);
    }
}
