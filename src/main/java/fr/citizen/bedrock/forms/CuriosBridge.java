package fr.citizen.bedrock.forms;

import com.mojang.brigadier.CommandDispatcher;
import fr.citizen.bedrock.BedrockPlayers;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * /accessoires : les emplacements Curios (bagues, colliers, ceintures, dos...) n'ont pas d'écran sur console.
 * Ce menu les montre et permet de retirer un accessoire ou d'équiper celui qu'on tient en main.
 * Curios est lu par réflexion : rien ne casse si le mod n'est pas installé.
 */
public final class CuriosBridge {
    private CuriosBridge() {
    }

    private record Slot(String type, int index, Object handler, ItemStack stack) {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        if (!ModList.get().isLoaded("curios")) return;
        dispatcher.register(Commands.literal("accessoires").executes(ctx -> {
            ServerPlayer player = ctx.getSource().getPlayerOrException();
            open(player);
            return 1;
        }));
    }

    public static void open(ServerPlayer player) {
        List<Slot> slots = slots(player);
        if (slots == null) {
            player.sendSystemMessage(Component.literal("§cAccessoires indisponibles."));
            return;
        }
        if (!BedrockPlayers.isBedrock(player)) {
            player.sendSystemMessage(Component.literal("§7Sur PC, les accessoires sont dans l'inventaire (bouton Curios)."));
            return;
        }
        ItemStack hand = player.getMainHandItem();
        StringBuilder text = new StringBuilder("Tes accessoires portés.\n");
        text.append(hand.isEmpty() ? "§7Prends un accessoire en main puis touche un emplacement vide pour l'équiper."
                : "§7En main : §f" + hand.getHoverName().getString() + "§7 — touche un emplacement vide pour l'équiper.");
        BedrockForms.Simple form = BedrockForms.simple("Accessoires", text.toString());
        for (Slot s : slots) {
            String label = slotName(s.type()) + (countOf(slots, s.type()) > 1 ? " " + (s.index() + 1) : "");
            form.button(label + "\n" + (s.stack().isEmpty() ? "§8(vide)" : "§2" + s.stack().getHoverName().getString()));
        }
        form.onClick(i -> player.server.execute(() -> click(player, slots.get(i)))).send(player);
    }

    private static void click(ServerPlayer player, Slot s) {
        try {
            ItemStack current = (ItemStack) m(s.handler(), "getStackInSlot", int.class).invoke(s.handler(), s.index());
            Method set = m(s.handler(), "setStackInSlot", int.class, ItemStack.class);
            if (!current.isEmpty()) {
                set.invoke(s.handler(), s.index(), ItemStack.EMPTY);
                if (!player.getInventory().add(current)) player.drop(current, false);
                player.sendSystemMessage(Component.literal("§a" + current.getHoverName().getString() + " retiré."));
            } else {
                ItemStack hand = player.getMainHandItem();
                if (hand.isEmpty()) {
                    player.sendSystemMessage(Component.literal("§eTiens l'accessoire en main d'abord."));
                } else if (!fits(hand, s.type())) {
                    player.sendSystemMessage(Component.literal("§c" + hand.getHoverName().getString() + " ne va pas dans cet emplacement."));
                } else {
                    set.invoke(s.handler(), s.index(), hand.split(1));
                    player.setItemInHand(InteractionHand.MAIN_HAND, hand);
                    player.sendSystemMessage(Component.literal("§aAccessoire équipé."));
                }
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            player.sendSystemMessage(Component.literal("§cAction impossible : " + e.getClass().getSimpleName()));
        }
        open(player);
    }

    private static boolean fits(ItemStack stack, String type) {
        return stack.is(TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("curios", type)))
                || stack.is(TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("curios", "curio")));
    }

    @SuppressWarnings("unchecked")
    private static List<Slot> slots(ServerPlayer player) {
        try {
            Class<?> api = Class.forName("top.theillusivec4.curios.api.CuriosApi");
            Object opt = api.getMethod("getCuriosInventory", net.minecraft.world.entity.LivingEntity.class).invoke(null, player);
            if (!(opt instanceof Optional<?> o) || o.isEmpty()) return null;
            Object inv = o.get();
            Map<String, Object> curios = (Map<String, Object>) m(inv, "getCurios").invoke(inv);
            List<Slot> out = new ArrayList<>();
            for (Map.Entry<String, Object> e : new java.util.TreeMap<>(curios).entrySet()) {
                Object handler = m(e.getValue(), "getStacks").invoke(e.getValue());
                int n = (int) m(handler, "getSlots").invoke(handler);
                Method get = m(handler, "getStackInSlot", int.class);
                for (int i = 0; i < n; i++) out.add(new Slot(e.getKey(), i, handler, (ItemStack) get.invoke(handler, i)));
            }
            return out;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            return null;
        }
    }

    /** Méthode publique accessible même si la classe d'implémentation ne l'est pas. */
    private static Method m(Object target, String name, Class<?>... types) throws NoSuchMethodException {
        Method method = target.getClass().getMethod(name, types);
        method.trySetAccessible();
        return method;
    }

    private static int countOf(List<Slot> slots, String type) {
        return (int) slots.stream().filter(s -> s.type().equals(type)).count();
    }

    private static String slotName(String type) {
        return switch (type.toLowerCase(Locale.ROOT)) {
            case "ring" -> "Bague";
            case "necklace" -> "Collier";
            case "belt" -> "Ceinture";
            case "back" -> "Dos";
            case "body" -> "Corps";
            case "bracelet" -> "Bracelet";
            case "charm" -> "Breloque";
            case "hands" -> "Mains";
            case "head" -> "Tête";
            case "feet" -> "Pieds";
            case "curio" -> "Accessoire";
            default -> Character.toUpperCase(type.charAt(0)) + type.substring(1).replace('_', ' ');
        };
    }
}
