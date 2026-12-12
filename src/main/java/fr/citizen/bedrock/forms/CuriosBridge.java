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
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * /accessoires : les emplacements Curios et Accessories (bagues, colliers, ceintures, dos...) n'ont pas d'écran
 * sur console. Ce menu les montre et permet de retirer un accessoire ou d'équiper celui qu'on tient en main.
 * Les deux mods sont lus par réflexion : rien ne casse s'ils ne sont pas installés.
 */
public final class CuriosBridge {
    private CuriosBridge() {
    }

    private record Slot(String mod, String type, int index, Supplier<ItemStack> get, Consumer<ItemStack> set) {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        if (!ModList.get().isLoaded("curios") && !ModList.get().isLoaded("accessories")) return;
        dispatcher.register(Commands.literal("accessoires").executes(ctx -> {
            open(ctx.getSource().getPlayerOrException());
            return 1;
        }));
    }

    public static void open(ServerPlayer player) {
        if (!BedrockPlayers.isBedrock(player)) {
            player.sendSystemMessage(Component.literal("§7Sur PC, les accessoires sont dans l'inventaire."));
            return;
        }
        List<Slot> slots = new ArrayList<>(curios(player));
        Set<String> seen = new HashSet<>();
        slots.forEach(s -> seen.add(s.type()));
        for (Slot s : accessories(player)) if (!seen.contains(s.type())) slots.add(s); // pas de doublon si les deux mods partagent un emplacement
        if (slots.isEmpty()) {
            player.sendSystemMessage(Component.literal("§eTu n'as aucun emplacement d'accessoire."));
            return;
        }
        ItemStack hand = player.getMainHandItem();
        String text = "Tes accessoires portés.\n" + (hand.isEmpty()
                ? "§7Prends un accessoire en main puis touche un emplacement vide pour l'équiper."
                : "§7En main : §f" + hand.getHoverName().getString() + "§7 — touche un emplacement vide pour l'équiper.");
        BedrockForms.Simple form = BedrockForms.simple("Accessoires", text);
        for (Slot s : slots) {
            long same = slots.stream().filter(o -> o.type().equals(s.type())).count();
            String label = slotName(s.type()) + (same > 1 ? " " + (s.index() + 1) : "");
            ItemStack st = s.get().get();
            form.button(label + "\n" + (st.isEmpty() ? "§8(vide)" : "§2" + st.getHoverName().getString()));
        }
        form.onClick(i -> player.server.execute(() -> click(player, slots.get(i)))).send(player);
    }

    private static void click(ServerPlayer player, Slot s) {
        try {
            ItemStack current = s.get().get();
            if (!current.isEmpty()) {
                s.set().accept(ItemStack.EMPTY);
                if (!player.getInventory().add(current)) player.drop(current, false);
                player.sendSystemMessage(Component.literal("§a" + current.getHoverName().getString() + " retiré."));
            } else {
                ItemStack hand = player.getMainHandItem();
                if (hand.isEmpty()) {
                    player.sendSystemMessage(Component.literal("§eTiens l'accessoire en main d'abord."));
                } else if (!fits(hand, s)) {
                    player.sendSystemMessage(Component.literal("§c" + hand.getHoverName().getString() + " ne va pas dans cet emplacement."));
                } else {
                    s.set().accept(hand.split(1));
                    player.setItemInHand(InteractionHand.MAIN_HAND, hand);
                    player.sendSystemMessage(Component.literal("§aAccessoire équipé."));
                }
            }
        } catch (RuntimeException e) {
            player.sendSystemMessage(Component.literal("§cAction impossible : " + e.getClass().getSimpleName()));
        }
        open(player);
    }

    private static boolean fits(ItemStack stack, Slot s) {
        for (String ns : List.of("curios", "accessories")) {
            if (stack.is(TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath(ns, s.type())))) return true;
        }
        return stack.is(TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("curios", "curio")))
                || stack.is(TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("accessories", "any")));
    }

    @SuppressWarnings("unchecked")
    private static List<Slot> curios(ServerPlayer player) {
        List<Slot> out = new ArrayList<>();
        if (!ModList.get().isLoaded("curios")) return out;
        try {
            Class<?> api = Class.forName("top.theillusivec4.curios.api.CuriosApi");
            Object opt = api.getMethod("getCuriosInventory", net.minecraft.world.entity.LivingEntity.class).invoke(null, player);
            if (!(opt instanceof Optional<?> o) || o.isEmpty()) return out;
            Object inv = o.get();
            Map<String, Object> curios = (Map<String, Object>) m(inv, "getCurios").invoke(inv);
            for (Map.Entry<String, Object> e : new TreeMap<>(curios).entrySet()) {
                Object handler = m(e.getValue(), "getStacks").invoke(e.getValue());
                int n = (int) m(handler, "getSlots").invoke(handler);
                Method get = m(handler, "getStackInSlot", int.class);
                Method set = m(handler, "setStackInSlot", int.class, ItemStack.class);
                for (int i = 0; i < n; i++) {
                    int idx = i;
                    out.add(new Slot("curios", e.getKey(), i, () -> invoke(get, handler, idx), st -> invoke(set, handler, idx, st)));
                }
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private static List<Slot> accessories(ServerPlayer player) {
        List<Slot> out = new ArrayList<>();
        if (!ModList.get().isLoaded("accessories")) return out;
        try {
            Class<?> capClass = Class.forName("io.wispforest.accessories.api.AccessoriesCapability");
            Object cap = capClass.getMethod("get", net.minecraft.world.entity.LivingEntity.class).invoke(null, player);
            if (cap instanceof Optional<?> o) cap = o.orElse(null);
            if (cap == null) return out;
            Map<String, Object> containers = (Map<String, Object>) m(cap, "getContainers").invoke(cap);
            for (Map.Entry<String, Object> e : new TreeMap<>(containers).entrySet()) {
                Object container = e.getValue();
                Object acc = m(container, "getAccessories").invoke(container);
                if (!(acc instanceof Container inv)) continue;
                Method changed = null;
                try {
                    changed = m(container, "markChanged");
                } catch (NoSuchMethodException ignored) {
                }
                Method mark = changed;
                for (int i = 0; i < inv.getContainerSize(); i++) {
                    int idx = i;
                    out.add(new Slot("accessories", e.getKey(), i, () -> inv.getItem(idx), st -> {
                        inv.setItem(idx, st);
                        inv.setChanged();
                        if (mark != null) invoke(mark, container);
                    }));
                }
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
        }
        return out;
    }

    private static <T> T invoke(Method method, Object target, Object... args) {
        try {
            @SuppressWarnings("unchecked") T r = (T) method.invoke(target, args);
            return r;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Méthode publique accessible même si la classe d'implémentation ne l'est pas. */
    private static Method m(Object target, String name, Class<?>... types) throws NoSuchMethodException {
        Method method = target.getClass().getMethod(name, types);
        method.trySetAccessible();
        return method;
    }

    private static String slotName(String type) {
        String t = type.contains(":") ? type.substring(type.indexOf(':') + 1) : type;
        return switch (t.toLowerCase(Locale.ROOT)) {
            case "ring" -> "Bague";
            case "necklace" -> "Collier";
            case "belt" -> "Ceinture";
            case "back", "cape" -> "Dos";
            case "body" -> "Corps";
            case "bracelet", "wrist" -> "Bracelet";
            case "charm" -> "Breloque";
            case "hands", "hand" -> "Mains";
            case "head", "hat" -> "Tête";
            case "face" -> "Visage";
            case "feet", "shoes" -> "Pieds";
            case "anklet" -> "Cheville";
            case "curio", "any" -> "Accessoire";
            default -> t.isEmpty() ? type : Character.toUpperCase(t.charAt(0)) + t.substring(1).replace('_', ' ');
        };
    }
}
